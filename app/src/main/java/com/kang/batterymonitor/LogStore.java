package com.kang.batterymonitor;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 轻量滚动日志，只保留最近 N 条，用于排查"为什么没收到提醒" */
public class LogStore {

    private static final String PREF_NAME = "battery_monitor_log";
    private static final String KEY = "lines";
    private static final int MAX_LINES = 60;

    private final SharedPreferences sp;

    public LogStore(Context ctx) {
        sp = ctx.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public synchronized void append(String message) {
        String time = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
        List<String> lines = new ArrayList<>();
        lines.add(time + "  " + message);
        lines.addAll(read());
        while (lines.size() > MAX_LINES) {
            lines.remove(lines.size() - 1);
        }
        sp.edit().putString(KEY, join(lines)).apply();
    }

    public List<String> read() {
        String raw = sp.getString(KEY, "");
        if (raw == null || raw.trim().isEmpty()) {
            return new ArrayList<>();
        }
        List<String> out = new ArrayList<>();
        for (String line : raw.split("\n")) {
            if (!line.trim().isEmpty()) {
                out.add(line);
            }
        }
        return out;
    }

    public void clear() {
        sp.edit().remove(KEY).apply();
    }

    private static String join(List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(lines.get(i));
        }
        return sb.toString();
    }
}
