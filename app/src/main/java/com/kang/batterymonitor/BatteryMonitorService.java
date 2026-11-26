package com.kang.batterymonitor;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 常驻前台服务：监听电量变化 -> 命中阈值 -> 多通道推送（钉钉 / Bark / 企业微信）+ 本地通知。
 *
 * 关键设计：
 * 1. ACTION_BATTERY_CHANGED 是粘性广播，onCreate 时立即拿到当前电量，不必等变化。
 * 2. 滞回：低电量触发后需回升 5% 才复位，避免卡在阈值附近反复轰炸。
 * 3. 冷却：失败重试与电量抖动都有最小间隔。
 * 4. 触发标记落盘，服务被杀重启后不会重复推送。
 */
public class BatteryMonitorService extends Service {

    public static final String ACTION_STOP = "com.kang.batterymonitor.action.STOP";

    private static final String CHANNEL_SERVICE = "battery_monitor_service";
    private static final String CHANNEL_ALERT = "battery_monitor_alert";
    private static final int NOTI_SERVICE = 1001;
    private static final int NOTI_ALERT = 1002;
    private static final long TICK_INTERVAL = 60000L;
    private static final int HYSTERESIS = 5;
    private static final int KIND_LOW = 0;
    private static final int KIND_HIGH = 1;

    /** 供 UI 读取的运行状态 */
    public static volatile boolean running = false;
    public static volatile int latestPct = -1;

    private Config cfg;
    private LogStore log;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private int lastPct = -1;
    private boolean lastCharging = false;
    private String lastNotiText = "";
    private boolean receiverRegistered = false;

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent != null) {
                handleBattery(intent);
            }
        }
    };

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (lastPct >= 0) {
                evaluate(lastPct, lastCharging);
            }
            handler.postDelayed(this, TICK_INTERVAL);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        cfg = new Config(this);
        log = new LogStore(this);
        createChannels();

        startForegroundCompat(buildServiceNotification("正在监听电量变化…"));

        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        Intent sticky;
        if (Build.VERSION.SDK_INT >= 33) {
            sticky = registerReceiver(batteryReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            sticky = registerReceiver(batteryReceiver, filter);
        }
        receiverRegistered = true;
        if (sticky != null) {
            handleBattery(sticky);
        }

        handler.postDelayed(ticker, TICK_INTERVAL);
        running = true;
        log.append("监控服务已启动（低≤" + cfg.getLowThreshold() + "% / 高≥" + cfg.getHighThreshold()
                + "%  ·  通道：" + cfg.enabledChannelNames() + "）");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            cfg.setEnabled(false);
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        if (receiverRegistered) {
            try {
                unregisterReceiver(batteryReceiver);
            } catch (Exception ignored) {
            }
        }
        worker.shutdown();
        log.append("监控服务已停止");
        super.onDestroy();
    }

    // ------------------------------------------------------------ 电量处理

    private void handleBattery(Intent intent) {
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        if (level < 0 || scale <= 0) {
            return;
        }

        int pct = Math.max(0, Math.min(100, level * 100 / scale));
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
        int plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL
                || plugged != 0;

        lastPct = pct;
        lastCharging = charging;
        latestPct = pct;

        updateServiceNotification(pct, charging);
        evaluate(pct, charging);
    }

    private void evaluate(int pct, boolean charging) {
        long now = System.currentTimeMillis();
        long cooldownMs = cfg.getCooldownMinutes() * 60000L;

        if (cfg.isLowEnabled()) {
            if (pct <= cfg.getLowThreshold() && !cfg.isLowTriggered()) {
                if (now - cfg.getLastLowSentAt() >= cooldownMs) {
                    cfg.setLastLowSentAt(now);
                    alertAsync(KIND_LOW, pct, charging);
                }
            } else if (pct >= cfg.getLowThreshold() + HYSTERESIS && cfg.isLowTriggered()) {
                cfg.setLowTriggered(false);
                log.append("电量回升到 " + pct + "%，低电量提醒已复位");
            }
        }

        if (cfg.isHighEnabled()) {
            boolean chargingOk = !cfg.isHighOnlyWhenCharging() || charging;
            if (pct >= cfg.getHighThreshold() && !cfg.isHighTriggered() && chargingOk) {
                if (now - cfg.getLastHighSentAt() >= cooldownMs) {
                    cfg.setLastHighSentAt(now);
                    alertAsync(KIND_HIGH, pct, charging);
                }
            } else if (pct <= cfg.getHighThreshold() - HYSTERESIS && cfg.isHighTriggered()) {
                cfg.setHighTriggered(false);
                log.append("电量回落到 " + pct + "%，高电量提醒已复位");
            }
        }
    }

    private void alertAsync(final int kind, final int pct, final boolean charging) {
        final String title = kind == KIND_LOW ? "🔋 手机电量偏低" : "⚡ 手机电量已达标";
        final String markdown = buildMarkdown(kind, pct, charging);
        final String plain = buildPlain(kind, pct, charging);
        final Config localCfg = cfg;

        worker.execute(new Runnable() {
            @Override
            public void run() {
                final boolean localNotify = localCfg.isLocalNotifyEnabled();
                final boolean localOverlay = localCfg.isOverlayEnabled()
                        && OverlayAlert.canShow(BatteryMonitorService.this);

                Notifier.Result result = localCfg.enabledChannelCount() == 0
                        ? new Notifier.Result(false, "", "未启用推送通道", "未启用推送通道")
                        : Notifier.sendAll(localCfg, title, markdown, plain);

                // 只要有任何一条路送达（外部通道 or 本机提醒），就算本次提醒已完成，
                // 避免单通道故障时每分钟重复轰炸。
                boolean delivered = result.ok || localNotify || localOverlay;
                if (delivered) {
                    if (kind == KIND_LOW) {
                        localCfg.setLowTriggered(true);
                    } else {
                        localCfg.setHighTriggered(true);
                    }
                }

                StringBuilder line = new StringBuilder(title).append("（").append(pct).append("%）");
                if (result.ok) {
                    line.append(result.summary);
                } else if (result.failDetail != null && !result.failDetail.isEmpty()) {
                    line.append("推送失败：").append(result.failDetail);
                } else {
                    line.append(result.summary);
                }
                if (localNotify) {
                    line.append("；本机通知已弹出");
                }
                if (localOverlay) {
                    line.append("；悬浮卡片已弹出");
                }
                log.append(line.toString());

                final String notiText = "当前 " + pct + "%，" + result.summary;
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        // 本机提醒与外部推送完全解耦：一个通道都没配也能本机响
                        if (localNotify) {
                            postAlertNotification(title, notiText);
                        }
                        if (localOverlay) {
                            OverlayAlert.show(BatteryMonitorService.this, title, notiText);
                        }
                    }
                });
            }
        });
    }

    /** Bark / 企业微信 text 消息用的纯文本版本（不要 markdown 符号） */
    private String buildPlain(int kind, int pct, boolean charging) {
        String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
        String device = Build.BRAND + " " + Build.MODEL;
        String power = charging ? "充电中" : "未充电";

        if (kind == KIND_LOW) {
            return "设备：" + device + "\n"
                    + "当前电量：" + pct + "%\n"
                    + "电源状态：" + power + "\n"
                    + "触发条件：低于等于 " + cfg.getLowThreshold() + "%\n"
                    + "时间：" + time + "\n\n"
                    + "电量已低于设定值，请及时充电。";
        }
        return "设备：" + device + "\n"
                + "当前电量：" + pct + "%\n"
                + "电源状态：" + power + "\n"
                + "触发条件：高于等于 " + cfg.getHighThreshold() + "%\n"
                + "时间：" + time + "\n\n"
                + "电量已达到设定值，可以拔掉充电器了。";
    }

    private String buildMarkdown(int kind, int pct, boolean charging) {
        String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
        String device = Build.BRAND + " " + Build.MODEL;
        String power = charging ? "充电中" : "未充电";

        if (kind == KIND_LOW) {
            return "### 🔋 手机电量偏低提醒\n\n"
                    + "- **设备**：" + device + "\n"
                    + "- **当前电量**：**" + pct + "%**\n"
                    + "- **电源状态**：" + power + "\n"
                    + "- **触发条件**：低于等于 " + cfg.getLowThreshold() + "%\n"
                    + "- **时间**：" + time + "\n\n"
                    + "> 电量已低于设定值，请及时充电。";
        }
        return "### ⚡ 手机电量已达标\n\n"
                + "- **设备**：" + device + "\n"
                + "- **当前电量**：**" + pct + "%**\n"
                + "- **电源状态**：" + power + "\n"
                + "- **触发条件**：高于等于 " + cfg.getHighThreshold() + "%\n"
                + "- **时间**：" + time + "\n\n"
                + "> 电量已达到设定值，可以拔掉充电器了。";
    }

    // ------------------------------------------------------------ 通知

    private void createChannels() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }

        NotificationChannel serviceChannel = new NotificationChannel(
                CHANNEL_SERVICE, "电量监控运行状态", NotificationManager.IMPORTANCE_LOW);
        serviceChannel.setDescription("常驻通知，显示当前监听的电量");
        serviceChannel.setShowBadge(false);

        NotificationChannel alertChannel = new NotificationChannel(
                CHANNEL_ALERT, "电量提醒", NotificationManager.IMPORTANCE_HIGH);
        alertChannel.setDescription("电量到达设定值时弹出提醒");
        alertChannel.enableVibration(true);

        nm.createNotificationChannel(serviceChannel);
        nm.createNotificationChannel(alertChannel);
    }

    private PendingIntent contentIntent() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(this, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private PendingIntent stopIntent() {
        Intent intent = new Intent(this, BatteryMonitorService.class);
        intent.setAction(ACTION_STOP);
        return PendingIntent.getService(this, 1, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification buildServiceNotification(String text) {
        return new Notification.Builder(this, CHANNEL_SERVICE)
                .setSmallIcon(R.drawable.ic_stat_battery)
                .setContentTitle("电量哨兵正在运行")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(Notification.PRIORITY_LOW)
                .setContentIntent(contentIntent())
                .addAction(0, "停止监控", stopIntent())
                .build();
    }

    private void startForegroundCompat(Notification notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTI_SERVICE, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTI_SERVICE, notification);
        }
    }

    private void updateServiceNotification(int pct, boolean charging) {
        String text = pct + "%  ·  " + (charging ? "充电中" : "放电中")
                + "  ·  低≤" + cfg.getLowThreshold() + "%  高≥" + cfg.getHighThreshold() + "%";
        if (text.equals(lastNotiText)) {
            return;
        }
        lastNotiText = text;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(NOTI_SERVICE, buildServiceNotification(text));
        }
    }

    private void postAlertNotification(String title, String text) {
        LocalAlert.notify(this, title, text);
    }

    // ------------------------------------------------------------ 启动 / 停止

    public static void start(Context context) {
        Intent intent = new Intent(context, BatteryMonitorService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (Exception ignored) {
        }
    }

    public static void stop(Context context) {
        context.stopService(new Intent(context, BatteryMonitorService.class));
    }
}
