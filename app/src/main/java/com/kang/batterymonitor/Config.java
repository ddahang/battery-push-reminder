package com.kang.batterymonitor;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 配置与运行态标记（SharedPreferences）。
 * 运行态标记落盘，保证服务被系统回收重启后不会重复提醒。
 */
public class Config {

    /** 推送到哪些通道：三个开关互相独立，可同时开启做冗余 */
    public static final String CH_NAME_DING = "钉钉";
    public static final String CH_NAME_BARK = "Bark";
    public static final String CH_NAME_WECOM = "企业微信";

    private static final String PREF_NAME = "battery_monitor_cfg";

    private final SharedPreferences sp;

    public Config(Context ctx) {
        sp = ctx.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public boolean isEnabled() {
        return sp.getBoolean("enabled", false);
    }

    public void setEnabled(boolean v) {
        sp.edit().putBoolean("enabled", v).apply();
    }

    public boolean isLowEnabled() {
        return sp.getBoolean("low_enabled", true);
    }

    public void setLowEnabled(boolean v) {
        sp.edit().putBoolean("low_enabled", v).apply();
    }

    public int getLowThreshold() {
        return sp.getInt("low_threshold", 20);
    }

    public void setLowThreshold(int v) {
        sp.edit().putInt("low_threshold", clamp(v, 1, 99)).apply();
    }

    public boolean isHighEnabled() {
        return sp.getBoolean("high_enabled", true);
    }

    public void setHighEnabled(boolean v) {
        sp.edit().putBoolean("high_enabled", v).apply();
    }

    public int getHighThreshold() {
        return sp.getInt("high_threshold", 90);
    }

    public void setHighThreshold(int v) {
        sp.edit().putInt("high_threshold", clamp(v, 2, 100)).apply();
    }

    public boolean isHighOnlyWhenCharging() {
        return sp.getBoolean("high_only_charging", true);
    }

    public void setHighOnlyWhenCharging(boolean v) {
        sp.edit().putBoolean("high_only_charging", v).apply();
    }

    public String getWebhook() {
        String v = sp.getString("webhook", "");
        return v == null ? "" : v;
    }

    public void setWebhook(String v) {
        sp.edit().putString("webhook", v == null ? "" : v.trim()).apply();
    }

    public String getSecret() {
        String v = sp.getString("secret", "");
        return v == null ? "" : v;
    }

    public void setSecret(String v) {
        sp.edit().putString("secret", v == null ? "" : v.trim()).apply();
    }

    public String getKeyword() {
        String v = sp.getString("keyword", "");
        return v == null ? "" : v;
    }

    public void setKeyword(String v) {
        sp.edit().putString("keyword", v == null ? "" : v.trim()).apply();
    }

    public String getAtMobiles() {
        String v = sp.getString("at_mobiles", "");
        return v == null ? "" : v;
    }

    public void setAtMobiles(String v) {
        sp.edit().putString("at_mobiles", v == null ? "" : v.trim()).apply();
    }

    public int getCooldownMinutes() {
        return sp.getInt("cooldown_minutes", 10);
    }

    public void setCooldownMinutes(int v) {
        sp.edit().putInt("cooldown_minutes", clamp(v, 0, 720)).apply();
    }

    public boolean isLowTriggered() {
        return sp.getBoolean("rt_low_triggered", false);
    }

    public void setLowTriggered(boolean v) {
        sp.edit().putBoolean("rt_low_triggered", v).apply();
    }

    public boolean isHighTriggered() {
        return sp.getBoolean("rt_high_triggered", false);
    }

    public void setHighTriggered(boolean v) {
        sp.edit().putBoolean("rt_high_triggered", v).apply();
    }

    public long getLastLowSentAt() {
        return sp.getLong("rt_low_sent_at", 0L);
    }

    public void setLastLowSentAt(long v) {
        sp.edit().putLong("rt_low_sent_at", v).apply();
    }

    public long getLastHighSentAt() {
        return sp.getLong("rt_high_sent_at", 0L);
    }

    public void setLastHighSentAt(long v) {
        sp.edit().putLong("rt_high_sent_at", v).apply();
    }

    public void resetTriggers() {
        sp.edit()
                .putBoolean("rt_low_triggered", false)
                .putBoolean("rt_high_triggered", false)
                .apply();
    }

    // ------------------------------------------------------------ 本机提醒

    /** 通知栏 + 系统横幅（免权限，走 IMPORTANCE_HIGH 渠道） */
    public boolean isLocalNotifyEnabled() {
        return sp.getBoolean("local_notify", true);
    }

    public void setLocalNotifyEnabled(boolean v) {
        sp.edit().putBoolean("local_notify", v).apply();
    }

    /** 屏幕悬浮卡片（需要「显示在其他应用上层」权限） */
    public boolean isOverlayEnabled() {
        return sp.getBoolean("local_overlay", true);
    }

    public void setOverlayEnabled(boolean v) {
        sp.edit().putBoolean("local_overlay", v).apply();
    }

    public boolean isBootEnabled() {
        return sp.getBoolean("boot_enabled", true);
    }

    public void setBootEnabled(boolean v) {
        sp.edit().putBoolean("boot_enabled", v).apply();
    }

    // ------------------------------------------------------------ 通道开关

    /**
     * 老用户升级上来没有这个键，但有 Webhook 说明以前就在用钉钉 —— 默认跟随 Webhook；
     * 全新安装没有 Webhook，默认关闭，避免被迫先填钉钉才能保存。
     */
    public boolean isDingEnabled() {
        if (sp.contains("ch_ding")) {
            return sp.getBoolean("ch_ding", false);
        }
        return !getWebhook().isEmpty();
    }

    public void setDingEnabled(boolean v) {
        sp.edit().putBoolean("ch_ding", v).apply();
    }

    public boolean isBarkEnabled() {
        return sp.getBoolean("ch_bark", false);
    }

    public void setBarkEnabled(boolean v) {
        sp.edit().putBoolean("ch_bark", v).apply();
    }

    public boolean isWecomEnabled() {
        return sp.getBoolean("ch_wecom", false);
    }

    public void setWecomEnabled(boolean v) {
        sp.edit().putBoolean("ch_wecom", v).apply();
    }

    // ------------------------------------------------------------ Bark

    /** 可自建 bark-server，留空走官方 https://api.day.app */
    public String getBarkServer() {
        String v = sp.getString("bark_server", "https://api.day.app");
        return v == null || v.trim().isEmpty() ? "https://api.day.app" : v;
    }

    public void setBarkServer(String v) {
        sp.edit().putString("bark_server", v == null ? "" : v.trim()).apply();
    }

    public String getBarkKey() {
        String v = sp.getString("bark_key", "");
        return v == null ? "" : v;
    }

    public void setBarkKey(String v) {
        sp.edit().putString("bark_key", v == null ? "" : v.trim()).apply();
    }

    public String getBarkGroup() {
        String v = sp.getString("bark_group", "电量哨兵");
        return v == null || v.trim().isEmpty() ? "电量哨兵" : v;
    }

    public void setBarkGroup(String v) {
        sp.edit().putString("bark_group", v == null ? "" : v.trim()).apply();
    }

    public boolean isBarkKeyValid() {
        return getBarkKey().length() >= 8;
    }

    // ------------------------------------------------------------ 企业微信

    public String getWecomWebhook() {
        String v = sp.getString("wecom_webhook", "");
        return v == null ? "" : v;
    }

    public void setWecomWebhook(String v) {
        sp.edit().putString("wecom_webhook", v == null ? "" : v.trim()).apply();
    }

    /** @成员手机号，多个用逗号分隔 */
    public String getWecomMentioned() {
        String v = sp.getString("wecom_mentioned", "");
        return v == null ? "" : v;
    }

    public void setWecomMentioned(String v) {
        sp.edit().putString("wecom_mentioned", v == null ? "" : v.trim()).apply();
    }

    public boolean isWecomMentionAll() {
        return sp.getBoolean("wecom_mention_all", false);
    }

    public void setWecomMentionAll(boolean v) {
        sp.edit().putBoolean("wecom_mention_all", v).apply();
    }

    public boolean isWecomWebhookValid() {
        String w = getWecomWebhook();
        return w.startsWith("http://") || w.startsWith("https://");
    }

    // ------------------------------------------------------------ 通道汇总

    public int enabledChannelCount() {
        int n = 0;
        if (isDingEnabled()) {
            n++;
        }
        if (isBarkEnabled()) {
            n++;
        }
        if (isWecomEnabled()) {
            n++;
        }
        return n;
    }

    public String enabledChannelNames() {
        StringBuilder sb = new StringBuilder();
        if (isDingEnabled()) {
            sb.append(CH_NAME_DING);
        }
        if (isBarkEnabled()) {
            if (sb.length() > 0) {
                sb.append('、');
            }
            sb.append(CH_NAME_BARK);
        }
        if (isWecomEnabled()) {
            if (sb.length() > 0) {
                sb.append('、');
            }
            sb.append(CH_NAME_WECOM);
        }
        return sb.toString();
    }

    public boolean isWebhookValid() {
        String w = getWebhook();
        return w.startsWith("http://") || w.startsWith("https://");
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
