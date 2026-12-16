// AndroidRumble — make the game's vibration actually reach the device.
//
// Vibration is not broken in this port; it was never implemented for Android at
// all, and the reason is three lines deep in the game's own code:
//
//     VibrationManager.GetMixer()      -> DesktopPlatform's GamepadVibrationMixer
//     PlatformVibrationHelper.Update() -> InputManager.ActiveDevice.Vibrate(s, l)
//     InControl.InputDevice.Vibrate(float, float) { }        // empty virtual
//
// The game mixes its haptics correctly every frame and then hands the result to
// an InControl InputDevice. Only the console and native-input devices override
// Vibrate; a UnityInputDevice -- which is what every Android controller and the
// AYN Thor's own built-in pad becomes -- inherits the empty base method, so the
// values are computed and dropped on the floor. On top of that the APK did not
// request android.permission.VIBRATE, so even a correct call would have been a
// silent no-op.
//
// The device itself is perfectly capable: the AYN Thor exposes "qcom-hv-haptics"
// as a kernel input device, reachable through Android's ordinary Vibrator
// service. So this reads the values the game already computed and plays them.
//
// It deliberately reads the mixer rather than hooking anything. CurrentValues is
// public, DesktopPlatform.Update() already advances the mixer every frame, and
// VibrationManager.VibrationSetting already reflects the player's choice in the
// options menu -- so the game stays in charge of what it wants to play, how
// strongly, and whether it plays at all. Nothing here decides policy.
//
// Two motors become one amplitude, because a phone has one actuator. The larger
// of the two wins rather than their sum, so a rumble that is already at full on
// one motor does not clip.
//
// Knobs, live, for tuning without a rebuild (see TrapProbe for the same idiom):
//
//     F=/sdcard/Android/data/com.jakobkhansen.silksong/files/rumble
//     adb shell "echo 'log=1' > $F"        # log what is being played
//     adb shell "echo 'off=1' > $F"        # disable entirely
//     adb shell "echo 'scale=1.5' > $F"    # amplitude multiplier
//     adb shell "echo 'test=1' > $F"       # play a pulse now, to prove the path

#if UNITY_ANDROID && !UNITY_EDITOR
using System;
using System.Collections.Generic;
using System.IO;
using UnityEngine;

public class AndroidRumble : MonoBehaviour
{
    const string FILE = "rumble";
    const string Tag = "[AndroidRumble] ";

    // How often we are willing to talk to the vibrator. Every frame would be a
    // JNI call at 120 Hz for no benefit: the actuator cannot follow that, and
    // each vibrate() call restarts the effect. 60 ms is well under the shortest
    // haptic the game plays and cheap enough to be invisible.
    const float RefreshInterval = 0.06f;

    // Each effect is asked for slightly longer than the refresh interval so that
    // a continuous rumble has no audible gap between refreshes; the next call
    // supersedes it before it ends.
    const long EffectMs = 90;

    // Below this the actuator either does nothing or buzzes unpleasantly, and
    // the game frequently mixes down to a very small residual value.
    const float MinAmplitude = 0.02f;

    [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
    static void Bootstrap()
    {
        var go = new GameObject("AndroidRumble");
        DontDestroyOnLoad(go);
        go.AddComponent<AndroidRumble>();
    }

    AndroidJavaObject _vibrator;     // selected output: phone or the gamepad
    AndroidJavaObject _phoneVibrator;
    AndroidJavaObject _gamepadVibrator;
    int _gamepadDeviceId = -1;
    AndroidJavaClass _effectClass;
    AndroidJavaObject _attributes;
    bool _hasAmplitude;
    bool _dead;                      // JNI unavailable: stay quiet forever
    bool _classesReady;
    bool _phoneResolved;
    int _sdk = -1;
    string _source;                  // auto, phone or gamepad, read once
    float _nextTargetCheck;

    float _nextRefresh;
    float _playing = -1f;            // last amplitude handed to the device
    GamepadVibrationMixer _mixer;

    void OnDestroy()
    {
        try { Stop(); } catch (Exception) { }
        if (_gamepadVibrator != null) { _gamepadVibrator.Dispose(); _gamepadVibrator = null; }
        if (_phoneVibrator != null) { _phoneVibrator.Dispose(); _phoneVibrator = null; }
        if (_effectClass != null) { _effectClass.Dispose(); _effectClass = null; }
        if (_attributes != null) { _attributes.Dispose(); _attributes = null; }
    }

    // ─── the device ─────────────────────────────────────────────────────────

    bool EnsureClasses()
    {
        if (_classesReady) return true;
        if (_dead) return false;
        try
        {
            using (var version = new AndroidJavaClass("android.os.Build$VERSION"))
                _sdk = version.GetStatic<int>("SDK_INT");
            _effectClass = new AndroidJavaClass("android.os.VibrationEffect");
            _attributes = BuildGameAttributes();
            _classesReady = true;
            return true;
        }
        catch (Exception e)
        {
            Debug.LogWarning(Tag + "Android vibration unavailable: " + e.Message);
            _dead = true;
            return false;
        }
    }

    string Source()
    {
        if (_source != null) return _source;
        string value = null;
        try { value = SilksongPatches.Settings.GetString("rumble_source", "auto"); }
        catch (Exception) { }
        if (value == null) value = "auto";
        value = value.Trim().ToLowerInvariant();
        if (value != "auto" && value != "phone" && value != "gamepad") value = "auto";
        _source = value;
        Debug.Log(Tag + "vibration source: " + _source);
        return _source;
    }

    void UpdateTarget()
    {
        if (Time.unscaledTime < _nextTargetCheck) return;
        _nextTargetCheck = Time.unscaledTime + 0.5f;
        if (!EnsureClasses())
        {
            SwapTarget(null);
            return;
        }

        string source = Source();
        AndroidJavaObject target;
        if (source == "phone")
        {
            target = EnsurePhone();
        }
        else
        {
            target = FindGamepad();
            if (target == null && source == "auto") target = EnsurePhone();
        }
        SwapTarget(target);
    }

    void SwapTarget(AndroidJavaObject target)
    {
        if (ReferenceEquals(target, _vibrator)) return;
        Stop();
        _vibrator = target;
        _hasAmplitude = false;
        if (target == null) return;
        try { _hasAmplitude = target.Call<bool>("hasAmplitudeControl"); }
        catch (Exception) { }
    }

    AndroidJavaObject EnsurePhone()
    {
        if (_phoneResolved) return _phoneVibrator;
        _phoneResolved = true;
        try
        {
            AndroidJavaObject ctx = Context();
            if (ctx == null) return null;
            try
            {
                if (_sdk >= 31)
                {
                    // The default vibrator is the handset's. A controller's is
                    // obtained below from its InputDevice.
                    using (var mgr = ctx.Call<AndroidJavaObject>("getSystemService", "vibrator_manager"))
                        if (mgr != null) _phoneVibrator = mgr.Call<AndroidJavaObject>("getDefaultVibrator");
                }
                else
                {
                    _phoneVibrator = ctx.Call<AndroidJavaObject>("getSystemService", "vibrator");
                }
            }
            finally { ctx.Dispose(); }

            if (_phoneVibrator != null && !_phoneVibrator.Call<bool>("hasVibrator"))
            {
                _phoneVibrator.Dispose();
                _phoneVibrator = null;
            }
            if (_phoneVibrator != null)
                Debug.Log(Tag + "phone vibrator ready (sdk=" + _sdk + ")");
            else
                Debug.LogWarning(Tag + "no phone vibrator");
        }
        catch (Exception e)
        {
            Debug.LogWarning(Tag + "phone vibrator unavailable: " + e.Message);
        }
        return _phoneVibrator;
    }

    AndroidJavaObject FindGamepad()
    {
        if (_sdk < 30) return null;
        try
        {
            AndroidJavaObject ctx = Context();
            if (ctx == null) return null;
            AndroidJavaObject input = null;
            try
            {
                input = ctx.Call<AndroidJavaObject>("getSystemService", "input");
                if (input == null) return null;
                int[] ids = input.Call<int[]>("getInputDeviceIds");
                if (ids == null) { ClearGamepad(); return null; }

                int gamepadSource, joystickSource;
                using (var deviceClass = new AndroidJavaClass("android.view.InputDevice"))
                {
                    gamepadSource = deviceClass.GetStatic<int>("SOURCE_GAMEPAD");
                    joystickSource = deviceClass.GetStatic<int>("SOURCE_JOYSTICK");
                }

                for (int i = 0; i < ids.Length; i++)
                {
                    int id = ids[i];
                    AndroidJavaObject device = null;
                    try
                    {
                        device = input.Call<AndroidJavaObject>("getInputDevice", id);
                        if (device == null) continue;
                        if (device.Call<bool>("isVirtual")) continue;
                        if (_sdk >= 29 && !device.Call<bool>("isExternal")) continue;
                        string name = device.Call<string>("getName");
                        if (name != null && name.StartsWith("uinput-", StringComparison.Ordinal)) continue;
                        int sources = device.Call<int>("getSources");
                        bool gamepad = (sources & gamepadSource) == gamepadSource;
                        bool joystick = (sources & joystickSource) == joystickSource;
                        if (!gamepad && !joystick) continue;

                        if (id == _gamepadDeviceId && _gamepadVibrator != null) return _gamepadVibrator;

                        AndroidJavaObject vibrator = null;
                        try { vibrator = device.Call<AndroidJavaObject>("getVibrator"); }
                        catch (Exception) { }
                        if (vibrator == null && _sdk >= 31)
                        {
                            try
                            {
                                using (var mgr = device.Call<AndroidJavaObject>("getVibratorManager"))
                                    if (mgr != null) vibrator = mgr.Call<AndroidJavaObject>("getDefaultVibrator");
                            }
                            catch (Exception) { }
                        }
                        if (vibrator == null) continue;
                        bool hasVibrator = false;
                        try { hasVibrator = vibrator.Call<bool>("hasVibrator"); }
                        catch (Exception) { }
                        if (!hasVibrator)
                        {
                            vibrator.Dispose();
                            continue;
                        }

                        ClearGamepad();
                        _gamepadVibrator = vibrator;
                        _gamepadDeviceId = id;
                        Debug.Log(Tag + "gamepad vibrator selected (" + name + ", id=" + id + ")");
                        return _gamepadVibrator;
                    }
                    catch (Exception) { }
                    finally { if (device != null) device.Dispose(); }
                }
                ClearGamepad();
                return null;
            }
            finally
            {
                if (input != null) input.Dispose();
                ctx.Dispose();
            }
        }
        catch (Exception e)
        {
            Debug.LogWarning(Tag + "gamepad vibration scan unavailable: " + e.Message);
            return null;
        }
    }

    void ClearGamepad()
    {
        if (_gamepadVibrator != null)
        {
            _gamepadVibrator.Dispose();
            _gamepadVibrator = null;
        }
        _gamepadDeviceId = -1;
    }

    // The application context, taken from the framework rather than from Unity's
    // UnityPlayer.currentActivity: it does not depend on which player class this
    // build happens to use, and it is valid before and after the activity exists.
    static AndroidJavaObject Context()
    {
        try
        {
            using (var thread = new AndroidJavaClass("android.app.ActivityThread"))
            {
                var app = thread.CallStatic<AndroidJavaObject>("currentApplication");
                if (app != null) return app;
            }
        }
        catch (Exception) { }

        try
        {
            using (var player = new AndroidJavaClass("com.unity3d.player.UnityPlayer"))
                return player.GetStatic<AndroidJavaObject>("currentActivity");
        }
        catch (Exception) { }

        return null;
    }

    // ─── the game's side ────────────────────────────────────────────────────

    // The mixer is created with the Platform, which does not exist at assembly
    // load, and is replaced if the platform is ever rebuilt -- so re-resolve it
    // whenever we do not have a live one rather than caching it once.
    GamepadVibrationMixer Mixer()
    {
        if (_mixer != null) return _mixer;
        try { _mixer = VibrationManager.GetMixer() as GamepadVibrationMixer; }
        catch (Exception) { _mixer = null; }
        return _mixer;
    }

    void LateUpdate()
    {
        RefreshFlags();
        if (Flag("off", false)) { Stop(); return; }
        UpdateTarget();

        if (Flag("test", false) && !_testedThisFlagSet)
        {
            _testedThisFlagSet = true;
            if (_vibrator != null) { Play(1f); Debug.Log(Tag + "test pulse"); }
            return;
        }

        if (Time.unscaledTime < _nextRefresh) return;
        _nextRefresh = Time.unscaledTime + RefreshInterval;

        // The player's own setting, straight from the options menu. Off means
        // off: no call, no cost, and any effect already playing is cancelled.
        if (VibrationManager.VibrationSetting == VibrationManager.VibrationSettings.Off)
        {
            Stop();
            return;
        }

        var mixer = Mixer();
        if (mixer == null) { Stop(); return; }

        GamepadVibrationMixer.GamepadVibrationEmission.Values v = mixer.CurrentValues;

        // One actuator, two motors: take the louder rather than the sum, so a
        // clip that already drives one motor to full is not distorted.
        float amplitude = Mathf.Max(v.Small, v.Large) * Num("scale", 1f);
        amplitude = Mathf.Clamp01(amplitude);

        if (amplitude < MinAmplitude) { Stop(); return; }

        // Re-issuing an identical effect would restart it and produce a stutter,
        // so only speak up when the value has actually moved or the previous
        // effect is due to expire.
        if (_playing >= 0f && Mathf.Abs(amplitude - _playing) < 0.05f) return;

        if (_vibrator != null) Play(amplitude);
    }

    bool _testedThisFlagSet;

    // Say that this is a GAME rumble, not touch feedback.
    //
    // Vibrator.vibrate(effect) with no attributes is classified USAGE_UNKNOWN,
    // which Android scales and gates with the "touch feedback" setting. That is
    // the wrong bucket and it is not a theoretical problem: the first device
    // this was tested on had haptic_feedback_enabled=0 and
    // haptic_feedback_intensity=0 -- a very ordinary thing to switch off, since
    // it is what makes the keyboard and the UI buzz -- and every call was
    // silently dropped even though hasVibrator() and hasAmplitudeControl() both
    // reported true.
    //
    // AudioAttributes.USAGE_GAME is mapped by the framework to
    // VibrationAttributes.USAGE_MEDIA, so game rumble is governed as media
    // rather than as touch feedback. The AudioAttributes overload is used rather
    // than VibrationAttributes directly because it has been public API since 26,
    // which is this APK's minSdk, while the VibrationAttributes overload is not.
    //
    // Constants are read from the framework rather than hardcoded so a value
    // that ever differs cannot silently mean something else.
    static AndroidJavaObject BuildGameAttributes()
    {
        try
        {
            using (var attrClass = new AndroidJavaClass("android.media.AudioAttributes"))
            using (var builder = new AndroidJavaObject("android.media.AudioAttributes$Builder"))
            {
                int usageGame = attrClass.GetStatic<int>("USAGE_GAME");
                int sonification = attrClass.GetStatic<int>("CONTENT_TYPE_SONIFICATION");
                using (var withUsage = builder.Call<AndroidJavaObject>("setUsage", usageGame))
                using (var withType = withUsage.Call<AndroidJavaObject>("setContentType", sonification))
                    return withType.Call<AndroidJavaObject>("build");
            }
        }
        catch (Exception e)
        {
            // Falling back to the single-argument vibrate is still better than
            // no haptics; it just inherits the touch-feedback gating.
            Debug.LogWarning(Tag + "could not build game vibration attributes: " + e.Message);
            return null;
        }
    }

    void Play(float amplitude)
    {
        if (_vibrator == null || _effectClass == null) return;
        try
        {
            // Android takes 1..255; 0 means "stop", which is Stop()'s job.
            int amp = Mathf.Clamp(Mathf.RoundToInt(amplitude * 255f), 1, 255);
            using (var effect = _effectClass.CallStatic<AndroidJavaObject>(
                       "createOneShot", EffectMs, _hasAmplitude ? amp : -1))
            {
                if (_attributes != null) _vibrator.Call("vibrate", effect, _attributes);
                else _vibrator.Call("vibrate", effect);
            }
            _playing = amplitude;
            if (Flag("log", false))
                Debug.Log(Tag + "amp=" + amplitude.ToString("0.00") + " (" + amp + "/255)");
        }
        catch (Exception e)
        {
            Debug.LogWarning(Tag + "vibrate failed: " + e.Message);
            _playing = -1f;
        }
    }

    void Stop()
    {
        if (_playing < 0f) return;
        _playing = -1f;
        try { if (_vibrator != null) _vibrator.Call("cancel"); }
        catch (Exception) { }
    }

    // ─── knobs ──────────────────────────────────────────────────────────────

    static Dictionary<string, string> _flags = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
    static float _nextFlagRead;

    void RefreshFlags()
    {
        if (Time.unscaledTime < _nextFlagRead) return;
        _nextFlagRead = Time.unscaledTime + 1f;

        var next = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        try
        {
            string path = Path.Combine(Application.persistentDataPath, FILE);
            if (File.Exists(path))
                foreach (string tok in File.ReadAllText(path)
                             .Split(new[] { ' ', '\t', '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
                {
                    int eq = tok.IndexOf('=');
                    if (eq > 0) next[tok.Substring(0, eq)] = tok.Substring(eq + 1);
                }
        }
        catch (Exception) { return; }

        if (next.Count == 0 && _flags.Count == 0) return;
        _flags = next;
        if (!Flag("test", false)) _testedThisFlagSet = false;
    }

    static bool Flag(string key, bool fallback)
    {
        string v;
        if (!_flags.TryGetValue(key, out v)) return fallback;
        return v == "1" || v.Equals("true", StringComparison.OrdinalIgnoreCase);
    }

    static float Num(string key, float fallback)
    {
        string v; float parsed;
        if (!_flags.TryGetValue(key, out v)) return fallback;
        return float.TryParse(v, out parsed) ? parsed : fallback;
    }
}
#endif
