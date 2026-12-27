package com.taskalarm.offline;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public class AlarmReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        long taskId = intent.getLongExtra(AlarmScheduler.EXTRA_TASK_ID, -1);
        Intent svc = new Intent(context, AlarmService.class);
        svc.setAction(AlarmService.ACTION_START);
        svc.putExtra(AlarmScheduler.EXTRA_TASK_ID, taskId);
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(svc);
            else context.startService(svc);
        } catch (Exception e) {
            AlarmService.postRingingNotification(context, taskId);
        }
    }
}
