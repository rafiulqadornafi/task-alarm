package com.taskalarm.offline;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import java.util.Calendar;
import java.util.List;

public class AlarmScheduler {
    public static final String EXTRA_TASK_ID = "task_id";

    private static PendingIntent pendingIntent(Context c, long taskId) {
        Intent i = new Intent(c, AlarmReceiver.class);
        i.putExtra(EXTRA_TASK_ID, taskId);
        i.setAction("com.taskalarm.offline.ALARM_" + taskId);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, (int) (taskId & 0x7fffffff), i, flags);
    }

    public static boolean canExact(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }

    /** Schedule at task.endMillis. Returns trigger time, or -1 if not scheduled. */
    public static long schedule(Context c, TaskStore.Task t) {
        cancel(c, t.id);
        if (!t.enabled || t.done) return -1;
        long trigger = t.endMillis;
        // The end date/time is explicit (it may be days in the future).
        // Never move it: if it has already passed, do not schedule.
        // This also keeps boot/time-change rescheduling exact.
        if (trigger <= System.currentTimeMillis()) return -1;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return -1;
        PendingIntent pi = pendingIntent(c, t.id);
        try {
            if (canExact(c)) {
                Intent show = new Intent(c, MainActivity.class);
                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
                PendingIntent showPi = PendingIntent.getActivity(c, 9001, show, flags);
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(trigger, showPi), pi);
            } else {
                // Inexact fallback so something still fires; UI prompts for exact permission.
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
            }
        } catch (SecurityException e) {
            try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi); }
            catch (Exception ignored) { return -1; }
        }
        return trigger;
    }

    public static long scheduleAt(Context c, TaskStore.Task t, long trigger) {
        cancel(c, t.id);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return -1;
        PendingIntent pi = pendingIntent(c, t.id);
        try {
            if (canExact(c)) {
                Intent show = new Intent(c, MainActivity.class);
                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
                PendingIntent showPi = PendingIntent.getActivity(c, 9001, show, flags);
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(trigger, showPi), pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
            }
        } catch (Exception e) {
            try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi); }
            catch (Exception ignored) { return -1; }
        }
        return trigger;
    }

    public static void cancel(Context c, long taskId) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pendingIntent(c, taskId));
    }

    public static void rescheduleAll(Context c) {
        List<TaskStore.Task> tasks = TaskStore.load(c);
        for (TaskStore.Task t : tasks) {
            if (t.enabled && !t.done) schedule(c, t);
        }
    }

    public static long todayAt(int hour, int minute) {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, hour);
        cal.set(Calendar.MINUTE, minute);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }
}
