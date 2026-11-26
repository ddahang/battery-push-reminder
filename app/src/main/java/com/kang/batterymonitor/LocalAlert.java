package com.kang.batterymonitor;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/**
 * 本机通知栏提醒（含系统横幅 heads-up）。
 *
 * 服务与界面共用同一份实现，避免「服务里一个版本、测试按钮里另一个版本」。
 * 渠道重要性固定 HIGH：只有 HIGH 及以上才会在屏幕顶部弹出横幅。
 */
public final class LocalAlert {

    private static final String CHANNEL_ALERT = "battery_monitor_alert";
    private static final int NOTI_ALERT = 1002;

    private LocalAlert() {
    }

    public static void ensureChannel(Context ctx) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ALERT, "电量提醒", NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("电量到达设定值时弹出横幅提醒");
        channel.enableVibration(true);
        channel.enableLights(true);
        channel.setShowBadge(true);
        nm.createNotificationChannel(channel);
    }

    public static void notify(Context ctx, String title, String text) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        ensureChannel(ctx);

        Intent intent = new Intent(ctx, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(ctx, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification notification = new Notification.Builder(ctx, CHANNEL_ALERT)
                .setSmallIcon(R.drawable.ic_stat_battery)
                .setContentTitle(title == null ? "电量推送提醒" : title)
                .setContentText(text == null ? "" : text)
                .setStyle(new Notification.BigTextStyle().bigText(text == null ? "" : text))
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_MAX)
                .setCategory(Notification.CATEGORY_ALARM)
                .setDefaults(Notification.DEFAULT_ALL)
                .setContentIntent(content)
                .setWhen(System.currentTimeMillis())
                .setShowWhen(true)
                .build();

        try {
            nm.notify(NOTI_ALERT, notification);
        } catch (Throwable ignored) {
        }
    }
}
