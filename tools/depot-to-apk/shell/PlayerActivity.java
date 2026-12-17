package dev.silksong.shell;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.hardware.input.InputManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.unity3d.player.IUnityPlayerLifecycleEvents;
import com.unity3d.player.UnityPlayerForActivityOrService;

// Hosts the Unity player in an Activity.
//
// Unity ships an activity that does this, as a .java file in the Android
// player module, and the build used to compile it. That is Unity's code, and
// compiling it put it in our dex -- so the APK carried Unity-authored classes.
// The whole point of this port is that it ships nothing Unity-made: the engine,
// the player classes and the game are all fetched or built on the device from
// the user's own copy. So the activity is ours, written against the player's
// public API rather than derived from theirs.
//
// The API is small and entirely public: construct the player with a Context
// and a lifecycle-events callback, hand its FrameLayout to setContentView,
// and forward the Activity lifecycle to the matching player methods.
//
// Two details are not free choices:
//
//   - The field must be called mUnityPlayer. The engine's native side looks it
//     up on the activity by name, and Unity's own source carries a comment
//     saying as much. Renaming it compiles perfectly and fails at runtime.
//
//   - com.unity3d.player.* is not in this APK. These types resolve at runtime
//     from the dex the app builds on the device out of the player module it
//     downloads (see SilksongApp and UnityDex). They are on the compile
//     classpath here and nowhere in the shipped dex, which is exactly the
//     distinction that matters.
public class PlayerActivity extends Activity
    implements IUnityPlayerLifecycleEvents, InputManager.InputDeviceListener
{
    // Name fixed by the engine's native code. Do not rename.
    protected UnityPlayerForActivityOrService mUnityPlayer;
    private SecondaryDisplay secondaryDisplay;
    private FrameLayout root;
    private TouchControlsView controls;
    private InputManager inputManager;
    private boolean gamepadWatcherRegistered;
    private TextView autoStartSplash;

    @Override protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);
        // Constructing the player is what starts the engine: it loads the
        // native libraries and brings up the render surface. Everything that
        // has to be in place first -- the staged libraries, the data package --
        // is done by GameActivity before it calls up into here.
        secondaryDisplay = new SecondaryDisplay(this);
        java.util.Map<String, String> settings = ShellSettings.read(this);
        mUnityPlayer = new UnityPlayerForActivityOrService(this, this);
        FrameLayout game = mUnityPlayer.getFrameLayout();
        root = new FrameLayout(this);
        root.addView(game, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        if (ShellSettings.bool(settings, ShellSettings.TOUCH_CONTROLS, false))
        {
            // The on-screen controls come from BilVaD1/SilksongAndroidFold
            // (MIT): the built-in key layout follows the game's PC default
            // keyboard bindings, so no new control mapping is invented here.
            controls = new TouchControlsView(this);
            controls.setKeySink(this::injectKey);
            root.addView(controls, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (r - l != or - ol || b - t != ob - ot) loadControls();
            });
            startGamepadWatcher();
        }

        setContentView(root);
        game.requestFocus();
        maybeAutoStartHollowKnight();
        if (controls != null) root.post(this::loadControls);
    }

    /**
     * Hollow Knight's prebuilt Dual Souls runtime opens on its own Hub scene.
     * The launcher's Start button sets hk_auto_start, so call HKBoot.StartGame
     * as soon as the boot scene exists. The Hub destroys itself when the game
     * scene loads, so repeating the message while the engine starts is safe.
     */
    private void maybeAutoStartHollowKnight()
    {
        Intent intent = getIntent();
        if (intent == null || !intent.getBooleanExtra("hk_auto_start", false)) return;
        if (!hasHollowKnightObb()) return;

        autoStartSplash = new TextView(this);
        autoStartSplash.setBackgroundColor(Color.BLACK);
        autoStartSplash.setTextColor(Color.WHITE);
        autoStartSplash.setTextSize(24f);
        autoStartSplash.setGravity(Gravity.CENTER);
        autoStartSplash.setText("正在启动空洞骑士…");
        root.addView(autoStartSplash, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        Handler handler = new Handler(Looper.getMainLooper());
        long[] delays = { 1500L, 2000L, 2500L, 3000L, 4000L, 5000L, 6500L };
        for (long delay : delays)
        {
            handler.postDelayed(this::sendStartGameMessage, delay);
        }
        handler.postDelayed(() -> {
            if (autoStartSplash != null) autoStartSplash.setVisibility(View.GONE);
        }, 7000L);
    }

    private boolean hasHollowKnightObb()
    {
        java.io.File dir = getObbDir();
        if (dir == null || !dir.isDirectory()) return false;
        java.io.File[] files = dir.listFiles();
        if (files == null) return false;
        for (java.io.File f : files)
        {
            if (f.isFile() && f.getName().startsWith("main.") && f.getName().endsWith(".obb")
                && f.length() > 900_000_000L)
                return true;
        }
        return false;
    }

    private void sendStartGameMessage()
    {
        try
        {
            Class<?> unity = Class.forName("com.unity3d.player.UnityPlayer");
            java.lang.reflect.Method send = unity.getMethod(
                "UnitySendMessage", String.class, String.class, String.class);
            send.invoke(null, "HKBoot", "StartGame", "");
        }
        catch (Throwable t)
        {
            android.util.Log.w("SilksongShell", "HK start message failed", t);
        }
    }

    /** Re-reads the built-in layout after the window has a real size. */
    private void loadControls()
    {
        if (controls == null || root.getWidth() <= 0 || root.getHeight() <= 0) return;
        controls.setLayout(ControlsLayout.load(this, ControlsLayout.PROFILE_NORMAL,
            root.getWidth(), root.getHeight(), null));
    }

    /**
     * Physical controllers win over the on-screen pad. Android reports both
     * Bluetooth and wired controllers as input devices with a gamepad or
     * joystick source, so one listener covers either connection. This is
     * deliberately silent: no setting or status is shown outside the game,
     * and the launcher's touch-controls preference is left untouched.
     */
    private void startGamepadWatcher()
    {
        if (controls == null) return;
        inputManager = (InputManager) getSystemService(INPUT_SERVICE);
        if (inputManager == null) return;
        inputManager.registerInputDeviceListener(this, new Handler(getMainLooper()));
        gamepadWatcherRegistered = true;
        syncGamepadVisibility();
    }

    private void syncGamepadVisibility()
    {
        if (controls == null) return;
        if (hasPhysicalGamepad())
        {
            if (controls.getVisibility() != View.GONE)
            {
                controls.releaseAll();
                controls.setVisibility(View.GONE);
            }
        }
        else if (controls.getVisibility() != View.VISIBLE)
        {
            controls.setVisibility(View.VISIBLE);
        }
    }

    private boolean hasPhysicalGamepad()
    {
        if (inputManager == null) return false;
        int[] ids = inputManager.getInputDeviceIds();
        if (ids == null) return false;
        for (int id : ids)
        {
            InputDevice device = inputManager.getInputDevice(id);
            if (device == null || device.isVirtual()) continue;
            // Xiaomi exposes a system uinput device as KEYBOARD|GAMEPAD even
            // with no controller attached. It reports IsExternal=false. Only
            // external (Bluetooth / USB / OTG) devices count, and uinput
            // vendor devices are never physical controllers.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !device.isExternal()) continue;
            String name = device.getName();
            if (name != null && name.startsWith("uinput-")) continue;
            int sources = device.getSources();
            if ((sources & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (sources & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK)
                return true;
        }
        return false;
    }

    @Override public void onInputDeviceAdded(int deviceId) { syncGamepadVisibility(); }
    @Override public void onInputDeviceRemoved(int deviceId) { syncGamepadVisibility(); }
    @Override public void onInputDeviceChanged(int deviceId) { syncGamepadVisibility(); }

    /** Sends an on-screen button as a keyboard event to Unity's legacy input. */
    private void injectKey(int keyCode, boolean down)
    {
        if (mUnityPlayer == null) return;
        long now = SystemClock.uptimeMillis();
        KeyEvent event = new KeyEvent(now, now,
            down ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP,
            keyCode, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
            KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE,
            InputDevice.SOURCE_KEYBOARD);
        mUnityPlayer.injectEvent(event);
    }

    @Override protected void onDestroy()
    {
        if (inputManager != null && gamepadWatcherRegistered)
        {
            inputManager.unregisterInputDeviceListener(this);
            gamepadWatcherRegistered = false;
        }
        if (controls != null) controls.releaseAll();
        // Before super: the player tears down the native side, and the
        // Activity is still fully alive for that.
        if (secondaryDisplay != null) secondaryDisplay.onDestroy();
        if (mUnityPlayer != null) mUnityPlayer.destroy();
        super.onDestroy();
    }

    @Override protected void onStart()
    {
        super.onStart();
        if (secondaryDisplay != null) secondaryDisplay.onStart();
        if (mUnityPlayer != null) mUnityPlayer.onStart();
    }

    @Override protected void onStop()
    {
        if (secondaryDisplay != null) secondaryDisplay.onStop();
        super.onStop();
        if (mUnityPlayer != null) mUnityPlayer.onStop();
    }

    // Called by the dual-screen patch through JNI, from Unity's thread.
    public void setSecondaryDisplayEnabled(boolean enabled)
    {
        secondaryDisplay.setEnabled(enabled);
    }

    public double[] pollSecondaryDisplayTouches()
    {
        return secondaryDisplay.poll();
    }

    @Override protected void onResume()
    {
        super.onResume();
        syncGamepadVisibility();
        if (mUnityPlayer != null) mUnityPlayer.onResume();
    }

    @Override protected void onPause()
    {
        if (controls != null) controls.releaseAll();
        super.onPause();
        if (mUnityPlayer != null) mUnityPlayer.onPause();
    }

    @Override protected void onNewIntent(Intent intent)
    {
        super.onNewIntent(intent);
        // The player reads the launch intent back off the activity, so this
        // has to be the current one before it is told about the change.
        setIntent(intent);
        if (mUnityPlayer != null) mUnityPlayer.newIntent(intent);
    }

    @Override public void onConfigurationChanged(Configuration newConfig)
    {
        super.onConfigurationChanged(newConfig);
        if (mUnityPlayer != null) mUnityPlayer.configurationChanged(newConfig);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus)
    {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus && controls != null) controls.releaseAll();
        if (mUnityPlayer != null) mUnityPlayer.windowFocusChanged(hasFocus);
    }

    @Override public void onRequestPermissionsResult(
        int requestCode, String[] permissions, int[] grantResults)
    {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (mUnityPlayer != null)
            mUnityPlayer.permissionResponse(this, requestCode, permissions, grantResults);
    }

    // Input. The render surface receives most events on its own, but events
    // that arrive at the Activity instead have to be handed over explicitly --
    // gamepad buttons and sticks in particular, which is the difference
    // between a controller working and appearing dead.

    // A controller's key repeats never reach the player (issue #17).
    //
    // Android repeats a held key: 400 ms after the press, then every 50 ms, a
    // fresh ACTION_DOWN stamped with the moment it was generated. Nothing here
    // wants them -- the game only asks whether a button is held, and InControl
    // makes its own repeats for menus -- and they do real harm. Unity's Input
    // System drops any pad event older than the last one it applied, and a
    // repeat generated just before the button is let go can reach it first
    // and look newer. The release is then thrown away: the button reads held
    // until the pad next reports anything, a tap turns into a charge slash,
    // and the next press is swallowed because the button is "already down".
    // On an AYN Thor, 15 of 42 releases timed just after a repeat stuck, and
    // none of those timed between repeats.
    //
    // Here rather than in onKeyDown: this sees every key event for the window,
    // including the ones the render surface takes on its own and the ones
    // SecondaryDisplay forwards from the second screen. Keyboards keep theirs.
    @Override public boolean dispatchKeyEvent(KeyEvent event)
    {
        if (isControllerRepeat(event.getAction(), event.getRepeatCount(), event.getSource(), event.getKeyCode()))
            return true;
        return super.dispatchKeyEvent(event);
    }

    static boolean isControllerRepeat(int action, int repeatCount, int source, int keyCode)
    {
        if (action != KeyEvent.ACTION_DOWN || repeatCount == 0) return false;
        boolean controller =
            (source & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (source & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
        boolean gamepadButton =
            (keyCode >= KeyEvent.KEYCODE_BUTTON_A && keyCode <= KeyEvent.KEYCODE_BUTTON_MODE) ||
            (keyCode >= KeyEvent.KEYCODE_BUTTON_1 && keyCode <= KeyEvent.KEYCODE_BUTTON_16);
        return controller || gamepadButton;
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event)
    {
        return injected(event) || super.onKeyDown(keyCode, event);
    }

    @Override public boolean onKeyUp(int keyCode, KeyEvent event)
    {
        return injected(event) || super.onKeyUp(keyCode, event);
    }

    @Override public boolean onGenericMotionEvent(MotionEvent event)
    {
        return injected(event) || super.onGenericMotionEvent(event);
    }

    @Override public boolean onTouchEvent(MotionEvent event)
    {
        return injected(event) || super.onTouchEvent(event);
    }

    private boolean injected(android.view.InputEvent event)
    {
        return mUnityPlayer != null && mUnityPlayer.injectEvent(event);
    }

    // IUnityPlayerLifecycleEvents. The engine calls these when it unloads or
    // quits itself, which is not the same as the Activity being destroyed.
    @Override public void onUnityPlayerUnloaded()
    {
        // Unloaded but not finished: the process stays, so drop to the
        // background rather than leaving a blank window in front of the user.
        moveTaskToBack(true);
    }

    @Override public void onUnityPlayerQuitted()
    {
        // The engine has finished shutting down. Nothing to add: the process
        // is on its way out and the Activity teardown is already running.
    }
}
