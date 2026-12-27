package com.taskalarm.offline;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class RingingActivity extends Activity {
    private long taskId = -1;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        taskId = getIntent().getLongExtra(AlarmScheduler.EXTRA_TASK_ID, -1);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);

        // Make sure the ringing service is running (e.g. opened from notification).
        if (AlarmService.ringingTaskId != taskId) {
            Intent svc = new Intent(this, AlarmService.class);
            svc.setAction(AlarmService.ACTION_START);
            svc.putExtra(AlarmScheduler.EXTRA_TASK_ID, taskId);
            try {
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc);
                else startService(svc);
            } catch (Exception ignored) {}
        }

        TaskStore.Task t = TaskStore.find(this, taskId);
        String name = t != null ? t.name : "Task";
        String times = t != null
                ? "Start: " + AlarmService.fmtDay(t.startMillis) + "\nEnd / Alarm: " + AlarmService.fmtDay(t.endMillis)
                : "";

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#0B3D3A"));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24), dp(48), dp(24), dp(32));
        scroll.addView(root);

        TextView bell = text("⏰", 56, Color.WHITE, true);
        bell.setGravity(Gravity.CENTER);
        root.addView(bell);

        TextView label = text("TIME'S UP! It's time to do this task:", 18,
                Color.parseColor("#BFEFE8"), true);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, dp(12), 0, dp(8));
        root.addView(label);

        // The task name, very large and prominent.
        TextView big = text(name, 52, Color.WHITE, true);
        big.setGravity(Gravity.CENTER);
        big.setLineSpacing(0, 1.05f);
        big.setPadding(dp(4), dp(10), dp(4), dp(10));
        root.addView(big);

        TextView timeTv = text(times, 20, Color.parseColor("#E6FFFA"), false);
        timeTv.setGravity(Gravity.CENTER);
        root.addView(timeTv);

        TextView now = text("Now: " + AlarmService.fmtDay(System.currentTimeMillis()), 16,
                Color.parseColor("#BFEFE8"), false);
        now.setGravity(Gravity.CENTER);
        now.setPadding(0, dp(10), 0, dp(28));
        root.addView(now);

        root.addView(bigButton("✓  Done", "#1FA37A", v -> act(AlarmService.ACTION_COMPLETE)));
        root.addView(spacer());
        root.addView(bigButton("Snooze 5 Minutes", "#E8A33D", v -> act(AlarmService.ACTION_SNOOZE)));
        root.addView(spacer());
        root.addView(bigButton("Stop", "#D64545", v -> act(AlarmService.ACTION_STOP)));

        setContentView(scroll);
    }

    private void act(String action) {
        Intent svc = new Intent(this, AlarmService.class);
        svc.setAction(action);
        svc.putExtra(AlarmScheduler.EXTRA_TASK_ID, taskId);
        try { startService(svc); } catch (Exception ignored) {}
        finish();
    }

    private Button bigButton(String label, String color, android.view.View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(20);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(Color.parseColor(color));
        b.setPadding(dp(16), dp(18), dp(16), dp(18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        return b;
    }

    private android.view.View spacer() {
        android.view.View v = new android.view.View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(14)));
        return v;
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(size);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
