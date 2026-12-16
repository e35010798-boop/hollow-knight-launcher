// On-screen controls layout and size editor. The touch view is the same one
// the game uses, in edit mode, so the positions and sizes saved here are what
// the player gets. Opened from the launcher settings by class name.
package dev.silksong.shell;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class ControlsEditorActivity extends Activity
{
    private FrameLayout root;
    private TouchControlsView view;
    private boolean loaded;

    @Override protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN
            | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF15121A);

        view = new TouchControlsView(this);
        view.setEditing(true);
        root.addView(view, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        root.addView(buildBar(), toolbarParams());
        setContentView(root);

        // The decor view does not exist until setContentView has installed it.
        // Asking the window for its insets controller before that is a null
        // dereference on current Android (and used to close this screen the
        // instant it opened). Hide the bars from here on.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
        {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null)
            {
                controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                controller.setSystemBarsBehavior(
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        }
        else
        {
            getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }

        view.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (loaded || right - left <= 0 || bottom - top <= 0) return;
            loaded = true;
            view.setLayout(ControlsLayout.load(this, ControlsLayout.PROFILE_NORMAL,
                root.getWidth(), root.getHeight(), null));
        });
    }

    @Override public void onBackPressed()
    {
        // Back means cancel, matching the Cancel button; only Done saves.
        finish();
    }

    private FrameLayout.LayoutParams toolbarParams()
    {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.leftMargin = dp(14);
        lp.rightMargin = dp(14);
        lp.topMargin = dp(10);
        return lp;
    }

    private LinearLayout buildBar()
    {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE615121A);
        bg.setCornerRadius(dp(14));
        bar.setBackground(bg);
        bar.setPadding(dp(10), dp(6), dp(10), dp(6));

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);

        Button cancel = makeButton("取消", 0xFF3A3340);
        cancel.setOnClickListener(v -> finish());
        Button reset = makeButton("重置", 0xFF3A3340);
        reset.setOnClickListener(v -> confirmReset());
        LinearLayout.LayoutParams resetLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        resetLp.leftMargin = dp(6);
        TextView title = new TextView(this);
        title.setText("调整手柄布局与大小");
        title.setTextColor(Color.WHITE);
        title.setTextSize(16);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.leftMargin = dp(10);
        titleLp.rightMargin = dp(10);

        Button done = makeButton("完成", 0xFFB24A57);
        done.setOnClickListener(v -> {
            ControlsLayout layout = view.getLayout();
            if (layout != null) layout.save(this);
            Toast.makeText(this, "布局已保存", Toast.LENGTH_SHORT).show();
            finish();
        });
        row1.addView(cancel);
        row1.addView(reset, resetLp);
        row1.addView(title, titleLp);
        row1.addView(done);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        row2.setPadding(0, dp(4), 0, 0);

        TextView hint = new TextView(this);
        hint.setText("点选按键后拖动位置；双指缩放，或点 − / ＋ 调整选中按键大小");
        hint.setTextColor(0xB8FFFFFF);
        hint.setTextSize(12);
        hint.setSingleLine(true);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f);

        Button smaller = makeButton("−", 0xFF3A3340);
        smaller.setOnClickListener(v -> resizeSelected(0.9f));
        smaller.setContentDescription("缩小选中按键");
        Button larger = makeButton("＋", 0xFF3A3340);
        larger.setOnClickListener(v -> resizeSelected(1.1f));
        larger.setContentDescription("放大选中按键");
        LinearLayout.LayoutParams smallerLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        smallerLp.leftMargin = dp(4);
        LinearLayout.LayoutParams largerLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        largerLp.leftMargin = dp(4);

        row2.addView(hint, hintLp);
        row2.addView(smaller, smallerLp);
        row2.addView(larger, largerLp);

        bar.addView(row1);
        bar.addView(row2);
        return bar;
    }

    private void confirmReset()
    {
        if (view == null || view.getLayout() == null) return;
        new AlertDialog.Builder(this)
            .setTitle("重置手柄布局")
            .setMessage("把按键位置和大小恢复默认？点“完成”后保存。")
            .setNegativeButton("取消", null)
            .setPositiveButton("重置", (dialog, which) -> {
                view.getLayout().reset();
                view.select(null);
                view.invalidate();
                Toast.makeText(this, "已恢复默认布局，点“完成”保存", Toast.LENGTH_SHORT).show();
            })
            .show();
    }

    private void resizeSelected(float factor)
    {
        if (view == null || view.getSelected() == null)
        {
            Toast.makeText(this, "先点选一个按键", Toast.LENGTH_SHORT).show();
            return;
        }
        view.scaleSelected(factor);
    }

    private Button makeButton(String text, int background)
    {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(14), dp(4), dp(14), dp(4));
        GradientDrawable g = new GradientDrawable();
        g.setColor(background);
        g.setCornerRadius(dp(10));
        b.setBackground(g);
        return b;
    }

    private int dp(float value)
    {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
