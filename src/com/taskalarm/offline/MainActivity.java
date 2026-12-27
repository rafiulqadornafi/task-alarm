package com.taskalarm.offline;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

public class MainActivity extends Activity {
    private static final int REQ_SONG = 101;
    private static final int REQ_NOTIF = 102;
    private static final int TEAL = Color.parseColor("#0E7C72");
    private static final int DARK = Color.parseColor("#12312E");
    private static final int BG = Color.parseColor("#F2F7F6");
    private static final int CARD = Color.WHITE;

    private EditText nameInput;
    private Button startBtn, endBtn, startDateBtn, endDateBtn, saveBtn, cancelEditBtn;
    private TextView formTitle;
    private int startHour, startMin, endHour, endMin;
    private int startYear, startMonth, startDay;
    private int endYear, endMonth, endDay;
    private long editingId = -1;
    private LinearLayout listBox;
    private TextView songLabel, permLabel;
    private MediaPlayer preview;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override public void run() { refreshList(); refreshPerms(); handler.postDelayed(this, 20000); }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AlarmService.ensureChannel(this);
        long nowMs = System.currentTimeMillis();
        setFormTimes(nowMs, nowMs + 60L * 60 * 1000);
        buildUi();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        refreshList(); refreshPerms(); refreshSong();
        handler.removeCallbacks(ticker);
        handler.postDelayed(ticker, 20000);
    }

    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(ticker);
        stopPreview();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(22), dp(18), dp(36));
        scroll.addView(root);

        TextView title = text("⏰ Task Alarm", 30, DARK, true);
        root.addView(title);
        TextView sub = text("Set a task, and the alarm will ring when time is up. No internet needed — fully offline and free.",
                15, Color.DKGRAY, false);
        sub.setPadding(0, dp(4), 0, dp(16));
        root.addView(sub);

        // --- Add task card ---
        LinearLayout add = card();
        formTitle = text("Add Task", 20, DARK, true);
        add.addView(formTitle);
        nameInput = new EditText(this);
        nameInput.setHint("Task name (e.g. Finish studying Data Structures)");
        nameInput.setTextSize(17);
        nameInput.setSingleLine(false);
        add.addView(nameInput);
        // Separate Start Date + Start Time and End Date + End Time, so a
        // task can start today and end days later (or any future dates).
        TextView anyHint = text("Choose any start and end date/time you like — "
                + "in minutes or hours, tomorrow, next week, next month, "
                + "or any future date. There is no limit.", 15, Color.DKGRAY, false);
        anyHint.setPadding(0, dp(12), 0, 0);
        add.addView(anyHint);
        TextView startLabel = text("Start", 16, DARK, true);
        startLabel.setPadding(0, dp(14), 0, dp(4));
        add.addView(startLabel);
        LinearLayout startRow = new LinearLayout(this);
        startRow.setOrientation(LinearLayout.HORIZONTAL);
        startDateBtn = button("", Color.parseColor("#5B7C99"), v -> pickDate(true));
        startBtn = button("", TEAL, v -> pickTime(true));
        startDateBtn.setTextSize(15); startBtn.setTextSize(15);
        startDateBtn.setLayoutParams(halfParams(true));
        startBtn.setLayoutParams(halfParams(false));
        startRow.addView(startDateBtn); startRow.addView(startBtn);
        add.addView(startRow);

        TextView endLabel = text("End / Alarm", 16, DARK, true);
        endLabel.setPadding(0, dp(12), 0, dp(4));
        add.addView(endLabel);
        LinearLayout endRow = new LinearLayout(this);
        endRow.setOrientation(LinearLayout.HORIZONTAL);
        endDateBtn = button("", Color.parseColor("#8A5A99"), v -> pickDate(false));
        endBtn = button("", Color.parseColor("#B3541E"), v -> pickTime(false));
        endDateBtn.setTextSize(15); endBtn.setTextSize(15);
        endDateBtn.setLayoutParams(halfParams(true));
        endBtn.setLayoutParams(halfParams(false));
        endRow.addView(endDateBtn); endRow.addView(endBtn);
        add.addView(endRow);
        // Quick presets: start = now, end = now + preset (still editable).
        TextView quickLabel = text("Quick Shortcuts (optional — start now, finish in):", 15, DARK, true);
        quickLabel.setPadding(0, dp(12), 0, dp(6));
        add.addView(quickLabel);
        add.addView(presetRow(
                presetButton("In 30 Minutes", 30L * 60 * 1000),
                presetButton("In 1 Hour", 60L * 60 * 1000)));
        add.addView(presetRow(
                presetButton("Tomorrow", 24L * 60 * 60 * 1000),
                presetButton("In 5 Days", 5L * 24 * 60 * 60 * 1000)));

        updateTimeButtons();

        saveBtn = button("✓ Save Task & Set Alarm", TEAL, v -> saveTask());
        Button save = saveBtn;
        save.setTextSize(18);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.setMargins(0, dp(12), 0, 0);
        save.setLayoutParams(slp);
        add.addView(save);
        cancelEditBtn = button("Cancel Edit", Color.GRAY, v -> cancelEdit());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.setMargins(0, dp(8), 0, 0);
        cancelEditBtn.setLayoutParams(clp);
        cancelEditBtn.setVisibility(android.view.View.GONE);
        add.addView(cancelEditBtn);
        root.addView(add);

        // --- Song card ---
        LinearLayout song = card();
        song.addView(text("🎵 Alarm Sound", 20, DARK, true));
        songLabel = text("", 15, Color.DKGRAY, false);
        songLabel.setPadding(0, dp(6), 0, dp(10));
        song.addView(songLabel);
        song.addView(button("Choose Song from Phone / Gallery", TEAL, v -> pickSong()));
        LinearLayout songRow = new LinearLayout(this);
        songRow.setOrientation(LinearLayout.HORIZONTAL);
        Button test = button("▶ Preview", Color.parseColor("#5B7C99"), v -> togglePreview());
        Button clear = button("Use Default Tone", Color.GRAY, v -> clearSong());
        LinearLayout.LayoutParams h1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        h1.setMargins(0, dp(8), dp(6), 0); test.setLayoutParams(h1);
        LinearLayout.LayoutParams h2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        h2.setMargins(dp(6), dp(8), 0, 0); clear.setLayoutParams(h2);
        songRow.addView(test); songRow.addView(clear);
        song.addView(songRow);
        root.addView(song);

        // --- Permissions card ---
        LinearLayout perm = card();
        perm.addView(text("⚙️ Alarm Permissions", 20, DARK, true));
        permLabel = text("", 15, Color.DKGRAY, false);
        permLabel.setPadding(0, dp(6), 0, dp(10));
        perm.addView(permLabel);
        perm.addView(button("Allow Notifications", TEAL, v -> askNotif()));
        perm.addView(spacer(8));
        perm.addView(button("Exact Alarm Permission (Settings)", TEAL, v -> openExactSettings()));
        perm.addView(spacer(8));
        perm.addView(button("Full-Screen Alarm Permission (Settings)", TEAL, v -> openFullScreenSettings()));
        perm.addView(spacer(8));
        perm.addView(button("Turn Off Battery Optimization (Settings)", TEAL, v -> openBatterySettings()));
        root.addView(perm);

        TextView listTitle = text("My Tasks", 22, DARK, true);
        listTitle.setPadding(0, dp(6), 0, dp(8));
        root.addView(listTitle);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(listBox);

        setContentView(scroll);
    }

    private void pickTime(boolean isStart) {
        int h = isStart ? startHour : endHour;
        int m = isStart ? startMin : endMin;
        new TimePickerDialog(this, (view, hour, minute) -> {
            if (isStart) { startHour = hour; startMin = minute; }
            else { endHour = hour; endMin = minute; }
            updateTimeButtons();
        }, h, m, false).show();
    }

    private LinearLayout.LayoutParams halfParams(boolean left) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(left ? 0 : dp(6), dp(4), left ? dp(6) : 0, 0);
        return lp;
    }

    private LinearLayout presetRow(Button a, Button b) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        a.setLayoutParams(halfParams(true));
        b.setLayoutParams(halfParams(false));
        row.addView(a); row.addView(b);
        return row;
    }

    private Button presetButton(String label, long deltaMs) {
        Button b = button(label, Color.parseColor("#3E6B8E"), v -> applyPreset(deltaMs));
        b.setTextSize(15);
        return b;
    }

    /** Quick preset: start = now, end = now + delta. Still editable after. */
    private void applyPreset(long deltaMs) {
        long now = System.currentTimeMillis();
        setFormTimes(now, now + deltaMs);
        updateTimeButtons();
        Toast.makeText(this, "End / Alarm set to " + AlarmService.fmtDay(endMillis()),
                Toast.LENGTH_SHORT).show();
    }

    private void setFormTimes(long startMs, long endMs) {
        Calendar sc = Calendar.getInstance(); sc.setTimeInMillis(startMs);
        Calendar ec = Calendar.getInstance(); ec.setTimeInMillis(endMs);
        startYear = sc.get(Calendar.YEAR); startMonth = sc.get(Calendar.MONTH);
        startDay = sc.get(Calendar.DAY_OF_MONTH);
        startHour = sc.get(Calendar.HOUR_OF_DAY); startMin = sc.get(Calendar.MINUTE);
        endYear = ec.get(Calendar.YEAR); endMonth = ec.get(Calendar.MONTH);
        endDay = ec.get(Calendar.DAY_OF_MONTH);
        endHour = ec.get(Calendar.HOUR_OF_DAY); endMin = ec.get(Calendar.MINUTE);
    }

    private void pickDate(boolean isStart) {
        int y = isStart ? startYear : endYear;
        int mo = isStart ? startMonth : endMonth;
        int d = isStart ? startDay : endDay;
        DatePickerDialog dialog = new DatePickerDialog(this, (view, year, month, day) -> {
            if (isStart) { startYear = year; startMonth = month; startDay = day; }
            else { endYear = year; endMonth = month; endDay = day; }
            updateTimeButtons();
        }, y, mo, d);
        // No artificial cap: allow any future date (next week, next
        // month, next year, or further) for start and end alike.
        Calendar max = Calendar.getInstance();
        max.set(9999, Calendar.DECEMBER, 31, 23, 59, 59);
        dialog.getDatePicker().setMaxDate(max.getTimeInMillis());
        dialog.getDatePicker().setMinDate(0);
        dialog.show();
    }

    private long startMillis() {
        Calendar cal = Calendar.getInstance();
        cal.set(startYear, startMonth, startDay, startHour, startMin, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    private long endMillis() {
        Calendar cal = Calendar.getInstance();
        cal.set(endYear, endMonth, endDay, endHour, endMin, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    private void updateTimeButtons() {
        if (startDateBtn != null)
            startDateBtn.setText("Start Date: " + AlarmService.fmtDate(startMillis()));
        if (endDateBtn != null)
            endDateBtn.setText("End Date: " + AlarmService.fmtDate(endMillis()));
        if (startBtn != null) startBtn.setText("Start Time: " + fmtClock(startHour, startMin));
        if (endBtn != null) endBtn.setText("End Time: " + fmtClock(endHour, endMin));
    }

    private String fmtClock(int h, int m) {
        return AlarmService.fmt(AlarmScheduler.todayAt(h, m));
    }

    private void saveTask() {
        String name = nameInput.getText().toString().trim();
        if (name.isEmpty()) {
            Toast.makeText(this, "Please enter a task name", Toast.LENGTH_SHORT).show();
            return;
        }
        long start = startMillis();
        long end = endMillis();
        if (end <= start) {
            Toast.makeText(this, "End date/time must be after start date/time. "
                    + "Please choose a later end date or time.", Toast.LENGTH_LONG).show();
            return;
        }
        if (end <= System.currentTimeMillis()) {
            Toast.makeText(this, "End date/time is in the past. "
                    + "Please choose a future end date/time so the alarm can ring.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        long id = editingId != -1 ? editingId : System.currentTimeMillis();
        TaskStore.Task t = new TaskStore.Task(id, name, start, end);
        t.enabled = true; t.done = false;
        TaskStore.update(this, t);
        AlarmScheduler.schedule(this, t);
        boolean wasEdit = editingId != -1;
        cancelEdit();
        nameInput.setText("");
        Toast.makeText(this, (wasEdit ? "Task updated! " : "Alarm set! ")
                + "\"" + name + "\" — alarm will ring on " + AlarmService.fmtDay(end)
                + " (in " + dur(end - System.currentTimeMillis()) + ")",
                Toast.LENGTH_LONG).show();
        refreshList();
    }

    private void startEdit(TaskStore.Task t) {
        editingId = t.id;
        nameInput.setText(t.name);
        setFormTimes(t.startMillis, t.endMillis);
        formTitle.setText("Edit Task");
        saveBtn.setText("✓ Update Task & Set Alarm");
        cancelEditBtn.setVisibility(android.view.View.VISIBLE);
        updateTimeButtons();
        Toast.makeText(this, "Edit the task in the form above", Toast.LENGTH_SHORT).show();
    }

    private void cancelEdit() {
        editingId = -1;
        if (formTitle != null) formTitle.setText("Add Task");
        if (saveBtn != null) saveBtn.setText("✓ Save Task & Set Alarm");
        if (cancelEditBtn != null) cancelEditBtn.setVisibility(android.view.View.GONE);
        long now = System.currentTimeMillis();
        setFormTimes(now, now + 60L * 60 * 1000);
        updateTimeButtons();
    }

    private void refreshList() {
        if (listBox == null) return;
        listBox.removeAllViews();
        List<TaskStore.Task> tasks = TaskStore.load(this);
        Collections.sort(tasks, (a, b) -> Long.compare(a.endMillis, b.endMillis));
        if (tasks.isEmpty()) {
            TextView empty = text("No tasks yet. Add your first task above.",
                    16, Color.GRAY, false);
            listBox.addView(empty);
            return;
        }
        long now = System.currentTimeMillis();
        for (TaskStore.Task t : tasks) {
            LinearLayout row = card();
            TextView name = text(t.name, 21, DARK, true);
            row.addView(name);
            row.addView(text("Start: " + AlarmService.fmtDay(t.startMillis)
                    + "\nEnd / Alarm: " + AlarmService.fmtDay(t.endMillis), 15, Color.DKGRAY, false));
            String status;
            if (t.done) status = "✓ Completed";
            else if (!t.enabled) status = "Turned off";
            else if (now < t.startMillis) status = "Starts in: " + dur(t.startMillis - now)
                    + "  •  Alarm in: " + dur(t.endMillis - now);
            else if (now < t.endMillis) status = "▶ In progress • Alarm in: " + dur(t.endMillis - now);
            else status = "⏰ Time's up!";
            TextView st = text(status, 16, TEAL, true);
            st.setPadding(0, dp(4), 0, dp(8));
            row.addView(st);

            LinearLayout controls = new LinearLayout(this);
            controls.setOrientation(LinearLayout.HORIZONTAL);
            controls.setGravity(Gravity.CENTER_VERTICAL);
            Switch sw = new Switch(this);
            sw.setText("Alarm");
            sw.setTextSize(16);
            sw.setChecked(t.enabled && !t.done);
            sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
                TaskStore.Task cur = TaskStore.find(this, t.id);
                if (cur == null) return;
                cur.enabled = isChecked;
                if (isChecked) cur.done = false;
                TaskStore.update(this, cur);
                if (isChecked) {
                    long trig = AlarmScheduler.schedule(this, cur);
                    if (trig > 0) {
                        Toast.makeText(this, "Alarm on: " + AlarmService.fmtDay(trig)
                                + " (in " + dur(trig - System.currentTimeMillis()) + ")",
                                Toast.LENGTH_LONG).show();
                    } else {
                        cur.enabled = false;
                        TaskStore.update(this, cur);
                        Toast.makeText(this, "That alarm time has already passed. "
                                + "Tap Edit and choose a future end date/time.",
                                Toast.LENGTH_LONG).show();
                    }
                } else {
                    AlarmScheduler.cancel(this, cur.id);
                }
                refreshList();
            });
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            sw.setLayoutParams(swLp);
            controls.addView(sw);
            Button edit = button("Edit", Color.parseColor("#5B7C99"), v -> startEdit(t));
            controls.addView(edit);
            Button del = button("Remove", Color.parseColor("#D64545"), v -> {
                AlarmScheduler.cancel(this, t.id);
                TaskStore.delete(this, t.id);
                if (editingId == t.id) cancelEdit();
                Toast.makeText(this, "Task removed", Toast.LENGTH_SHORT).show();
                refreshList();
            });
            controls.addView(del);
            row.addView(controls);
            listBox.addView(row);
        }
    }

    private String dur(long ms) {
        long mins = Math.max(0, ms / 60000);
        long h = mins / 60, m = mins % 60;
        long days = h / 24;
        if (days >= 365) return (days / 365) + "y " + ((days % 365) / 30) + "mo";
        if (days >= 30) return (days / 30) + "mo " + (days % 30) + "d";
        if (days >= 1) return days + "d " + (h % 24) + "h";
        if (h > 0) return h + "h " + m + "m";
        if (m > 0) return m + "m";
        return "Less than 1 minute";
    }

    // --- Song ---
    private void pickSong() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("audio/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { startActivityForResult(i, REQ_SONG); }
        catch (Exception e) { Toast.makeText(this, "No app found to choose a song", Toast.LENGTH_SHORT).show(); }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SONG && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {}
            String name = queryName(uri);
            TaskStore.prefs(this).edit()
                    .putString(TaskStore.KEY_SONG_URI, uri.toString())
                    .putString(TaskStore.KEY_SONG_NAME, name)
                    .apply();
            Toast.makeText(this, "Alarm song set: " + name, Toast.LENGTH_LONG).show();
            refreshSong();
        }
    }

    private String queryName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return c.getString(idx);
            }
        } catch (Exception ignored) {}
        return "My Song";
    }

    private void refreshSong() {
        if (songLabel == null) return;
        String name = TaskStore.prefs(this).getString(TaskStore.KEY_SONG_NAME, null);
        songLabel.setText(name != null && !name.isEmpty()
                ? "Current song: " + name
                : "The phone's default alarm tone will play. Choose your favourite song if you like.");
    }

    private void clearSong() {
        stopPreview();
        TaskStore.prefs(this).edit().remove(TaskStore.KEY_SONG_URI).remove(TaskStore.KEY_SONG_NAME).apply();
        refreshSong();
        Toast.makeText(this, "Default alarm tone set", Toast.LENGTH_SHORT).show();
    }

    private void togglePreview() {
        if (preview != null) { stopPreview(); return; }
        String uriStr = TaskStore.prefs(this).getString(TaskStore.KEY_SONG_URI, null);
        Uri uri = uriStr != null ? Uri.parse(uriStr)
                : RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (uri == null) return;
        try {
            preview = new MediaPlayer();
            preview.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            preview.setDataSource(this, uri);
            preview.setOnCompletionListener(mp -> stopPreview());
            preview.prepare();
            preview.start();
            Toast.makeText(this, "Playing… tap Preview again to stop", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            stopPreview();
            Toast.makeText(this, "Could not play that song. Please choose another one.", Toast.LENGTH_LONG).show();
        }
    }

    private void stopPreview() {
        try { if (preview != null) { preview.stop(); preview.release(); } } catch (Exception ignored) {}
        preview = null;
    }

    // --- Permissions ---
    private void refreshPerms() {
        if (permLabel == null) return;
        StringBuilder sb = new StringBuilder();
        boolean notif = Build.VERSION.SDK_INT < 33
                || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        sb.append(notif ? "✓ Notifications: ON\n" : "✗ Notifications: OFF (permission needed)\n");
        sb.append(AlarmScheduler.canExact(this)
                ? "✓ Exact alarm: ON\n" : "✗ Exact alarm: OFF (turn it on in Settings)\n");
        if (Build.VERSION.SDK_INT >= 34) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            boolean fs = nm != null && nm.canUseFullScreenIntent();
            sb.append(fs ? "✓ Full-screen alarm: ON\n" : "✗ Full-screen alarm: OFF (turn it on in Settings)\n");
        }
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean batt = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        sb.append(batt ? "✓ Battery optimization: OFF (recommended)" : "• Battery optimization: ON (turn it off so the alarm rings reliably)");
        permLabel.setText(sb.toString());
    }

    private void askNotif() {
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
        } else {
            Toast.makeText(this, "Notifications are already on", Toast.LENGTH_SHORT).show();
        }
    }

    private void openExactSettings() {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                Intent i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
            }
        } catch (Exception e) { openAppSettings(); }
    }

    private void openFullScreenSettings() {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                Intent i = new Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT");
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
            } else {
                Toast.makeText(this, "No separate full-screen permission is needed on this phone", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) { openAppSettings(); }
    }

    private void openBatterySettings() {
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) { openAppSettings(); }
    }

    private void openAppSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception ignored) {}
    }

    // --- UI helpers ---
    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundColor(CARD);
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(14));
        c.setLayoutParams(lp);
        return c;
    }

    private Button button(String label, int color, android.view.View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(16);
        b.setTextColor(Color.WHITE);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackgroundColor(color);
        b.setPadding(dp(12), dp(12), dp(12), dp(12));
        b.setOnClickListener(l);
        return b;
    }

    private android.view.View spacer(int h) {
        android.view.View v = new android.view.View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h)));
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
