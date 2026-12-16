package com.unity3d.player;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.view.InputEvent;
import android.widget.FrameLayout;

/**
 * Compile-time stub matching the public API the shell calls. The real class
 * is fetched by the app on the device and dexed there; this stub exists only
 * because the build machine can't download Unity's Android player module.
 */
public class UnityPlayerForActivityOrService {
    public UnityPlayerForActivityOrService(Context context, IUnityPlayerLifecycleEvents events) {}
    public FrameLayout getFrameLayout() { return null; }
    public void destroy() {}
    public void onStart() {}
    public void onStop() {}
    public void onResume() {}
    public void onPause() {}
    public void newIntent(Intent intent) {}
    public void configurationChanged(Configuration newConfig) {}
    public void windowFocusChanged(boolean hasFocus) {}
    public void permissionResponse(Activity activity, int requestCode, String[] permissions, int[] grantResults) {}
    public boolean injectEvent(InputEvent event) { return false; }
}
