package com.kang.batterymonitor;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 开机 / 应用更新后自动恢复监控（前提是用户之前开启过） */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) {
            return;
        }
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }

        Config cfg = new Config(context);
        if (!cfg.isEnabled() || !cfg.isBootEnabled()) {
            return;
        }

        LogStore log = new LogStore(context);
        try {
            BatteryMonitorService.start(context);
            log.append("收到 " + action + "，已恢复电量监控");
        } catch (Exception e) {
            log.append("开机自启失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
    }
}
