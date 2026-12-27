package com.taskalarm.offline;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class AlarmService extends Service {
    public static final String ACTION_START = "com.taskalarm.offline.START";
    public static final String ACTION_STOP = "com.taskalarm.offline.STOP";
    public static final String ACTION_SNOOZE = "com.taskalarm.offline.SNOOZE";
    public static final String ACTION_COMPLETE = "com.taskalarm.offline.COMPLETE";
    public static final String CHANNEL_ID = "task_alarm_ringing";
    public static final int NOTIF_ID = 4242;
    public static volatile long ringingTaskId = -1;

    private MediaPlayer player;
    private Vibrator vibrator;
    private PowerManager.WakeLock wakeLock;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable autoStop;

    public static String fmt(long millis) {
        return new SimpleDateFormat("h:mm a", Locale.US).format(new Date(millis));
    }
    public static String fmtDay(long millis) {
        return new SimpleDateFormat("EEE, d MMM yyyy • h:mm a", Locale.US).format(new Date(millis));
    }
    public static String fmtDate(long millis) {
        return new SimpleDateFormat("EEE, d MMM yyyy", Locale.US).format(new Date(millis));
    }

    public static void ensureChannel(Context c) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                // Re-creating the channel updates its name/description on
                // existing installs while keeping the user's channel settings.
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID, "Task Alarm", NotificationManager.IMPORTANCE_HIGH);
                ch.setDescription("Alarm when a task's time is up");
                ch.enableVibration(true);
                ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                nm.createNotificationChannel(ch);
            }
        }
    }

    private static PendingIntent servicePi(Context c, String action, long taskId, int code) {
        Intent i = new Intent(c, AlarmService.class);
        i.setAction(action);
        i.putExtra(AlarmScheduler.EXTRA_TASK_ID, taskId);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getService(c, code, i, flags);
    }

    public static Notification buildNotification(Context c, long taskId) {
        ensureChannel(c);
        TaskStore.Task t = TaskStore.find(c, taskId);
        String name = t != null ? t.name : "Task";
        String times = t != null
                ? "Start: " + fmtDay(t.startMillis) + "  •  End / Alarm: " + fmtDay(t.endMillis)
                : "";
        Intent full = new Intent(c, RingingActivity.class);
        full.putExtra(AlarmScheduler.EXTRA_TASK_ID, taskId);
        full.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent fullPi = PendingIntent.getActivity(c, 7001, full, flags);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(c, CHANNEL_ID);
        else b = new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_stat_alarm)
         .setContentTitle("⏰ " + name)
         .setContentText("Time's up! It's time to do this task. " + times)
         .setStyle(new Notification.BigTextStyle()
                 .setBigContentTitle("⏰ " + name)
                 .bigText("Time's up! It's time to do this task.\n" + times))
         .setCategory(Notification.CATEGORY_ALARM)
         .setPriority(Notification.PRIORITY_MAX)
         .setVisibility(Notification.VISIBILITY_PUBLIC)
         .setOngoing(true)
         .setAutoCancel(false)
         .setContentIntent(fullPi)
         .setFullScreenIntent(fullPi, true)
         .addAction(R.drawable.ic_stat_alarm, "Stop", servicePi(c, ACTION_STOP, taskId, 7002))
         .addAction(R.drawable.ic_stat_alarm, "Snooze 5 min", servicePi(c, ACTION_SNOOZE, taskId, 7003))
         .addAction(R.drawable.ic_stat_alarm, "Done ✓", servicePi(c, ACTION_COMPLETE, taskId, 7004));
        return b.build();
    }

    public static void postRingingNotification(Context c, long taskId) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ID, buildNotification(c, taskId));
        } catch (Exception ignored) {}
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        long taskId = intent != null ? intent.getLongExtra(AlarmScheduler.EXTRA_TASK_ID, -1) : -1;
        if (ACTION_STOP.equals(action)) { finishTask(taskId, false, false); return START_NOT_STICKY; }
        if (ACTION_COMPLETE.equals(action)) { finishTask(taskId, true, false); return START_NOT_STICKY; }
        if (ACTION_SNOOZE.equals(action)) { snooze(taskId); return START_NOT_STICKY; }
        // START ringing
        ringingTaskId = taskId;
        Notification n = buildNotification(this, taskId);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Exception e) {
            try { startForeground(NOTIF_ID, n); } catch (Exception ignored) {}
        }
        acquireWakeLock();
        startSoundAndVibration();
        if (autoStop != null) handler.removeCallbacks(autoStop);
        autoStop = () -> finishTask(ringingTaskId, false, false);
        handler.postDelayed(autoStop, 10 * 60 * 1000L);
        return START_STICKY;
    }

    private void acquireWakeLock() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TaskAlarm:ringing");
                wakeLock.acquire(11 * 60 * 1000L);
            }
        } catch (Exception ignored) {}
    }

    private void startSoundAndVibration() {
        stopSound();
        String uriStr = TaskStore.prefs(this).getString(TaskStore.KEY_SONG_URI, null);
        boolean played = false;
        if (uriStr != null && !uriStr.isEmpty()) {
            played = tryPlay(Uri.parse(uriStr));
        }
        if (!played) {
            Uri def = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (def == null) def = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            if (def != null) tryPlay(def);
        }
        try {
            vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator != null) {
                long[] pattern = {0, 700, 400, 700, 400};
                if (Build.VERSION.SDK_INT >= 26) {
                    vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0));
                } else {
                    vibrator.vibrate(pattern, 0);
                }
            }
        } catch (Exception ignored) {}
    }

    private boolean tryPlay(Uri uri) {
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            player.setDataSource(this, uri);
            player.setLooping(true);
            player.setVolume(1f, 1f);
            player.prepare();
            player.start();
            return true;
        } catch (Exception e) {
            try { if (player != null) { player.release(); player = null; } } catch (Exception ignored) {}
            return false;
        }
    }

    private void stopSound() {
        try { if (player != null) { player.stop(); player.release(); } } catch (Exception ignored) {}
        player = null;
        try { if (vibrator != null) vibrator.cancel(); } catch (Exception ignored) {}
    }

    private void cleanup() {
        if (autoStop != null) handler.removeCallbacks(autoStop);
        stopSound();
        try { if (wakeLock != null && wakeLock.isHeld()) wakeLock.release(); } catch (Exception ignored) {}
        ringingTaskId = -1;
        try { stopForeground(true); } catch (Exception ignored) {}
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIF_ID);
        } catch (Exception ignored) {}
    }

    private void finishTask(long taskId, boolean done, boolean keepEnabled) {
        TaskStore.Task t = TaskStore.find(this, taskId);
        if (t != null) {
            t.done = done;
            t.enabled = keepEnabled;
            TaskStore.update(this, t);
            AlarmScheduler.cancel(this, taskId);
        }
        cleanup();
        stopSelf();
    }

    private void snooze(long taskId) {
        TaskStore.Task t = TaskStore.find(this, taskId);
        long trigger = System.currentTimeMillis() + 5 * 60 * 1000L;
        if (t != null) {
            t.enabled = true; t.done = false;
            t.endMillis = trigger;
            TaskStore.update(this, t);
            AlarmScheduler.scheduleAt(this, t, trigger);
        }
        cleanup();
        stopSelf();
    }

    @Override public void onDestroy() {
        stopSound();
        super.onDestroy();
    }
}
