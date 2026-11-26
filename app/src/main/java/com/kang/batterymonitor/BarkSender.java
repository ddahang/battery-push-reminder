package com.kang.batterymonitor;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Bark 推送（iOS，iPhone 上的 Bark App）。
 *
 * 两条路：
 * 1) 优先 POST {server}/push，JSON 带 device_key —— bark-server v2 官方推荐，支持自建。
 * 2) 若服务端不认 /push（老版本返回 404），退回 GET /{key}/{title}/{body} 路径式。
 *
 * server 允许自建，例如 http://192.168.1.10:8080；留空则用 https://api.day.app。
 */
public final class BarkSender {

    public static final class Result {
        public final boolean ok;
        public final String message;

        public Result(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }

    private static final String DEFAULT_SERVER = "https://api.day.app";

    private BarkSender() {
    }

    public static Result send(String serverRaw, String keyRaw, String group,
                              String title, String body) {

        String key = keyRaw == null ? "" : keyRaw.trim();
        if (key.isEmpty()) {
            return new Result(false, "未填写 Bark Device Key");
        }

        String server = normalizeServer(serverRaw);

        Result post = postJson(server, key, group, title, body);
        if (post.ok || !post.message.startsWith("HTTP 404")) {
            return post;
        }
        // 老版本 bark-server 没有 /push 接口，退回路径式 GET
        return getPath(server, key, group, title, body, post.message);
    }

    // ------------------------------------------------------------ 实现

    private static Result postJson(String server, String key, String group,
                                   String title, String body) {
        HttpURLConnection conn = null;
        try {
            String json;
            try {
                JSONObject o = new JSONObject();
                o.put("device_key", key);
                o.put("title", title == null ? "电量提醒" : title);
                o.put("body", body == null ? "" : body);
                o.put("group", group == null || group.isEmpty() ? "电量哨兵" : group);
                o.put("level", "active");
                o.put("sound", "bell");
                o.put("badge", 1);
                json = o.toString();
            } catch (Exception e) {
                return new Result(false, "构造消息失败：" + e.getMessage());
            }

            byte[] payload = json.getBytes(StandardCharsets.UTF_8);
            conn = (HttpURLConnection) new URL(server + "/push").openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(payload.length);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Connection", "close");

            OutputStream os = conn.getOutputStream();
            os.write(payload);
            os.flush();
            os.close();

            int code = conn.getResponseCode();
            String text = readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());

            if (code == 404) {
                return new Result(false, "HTTP 404 " + text);
            }
            int bizCode = parseCode(text);
            if (code == 200 && (bizCode == 200 || bizCode == -1)) {
                return new Result(true, "Bark 推送成功");
            }
            if (bizCode == 400) {
                return new Result(false, "Bark 拒绝了请求：Device Key 不正确（" + text + "）");
            }
            return new Result(false, "HTTP " + code + " " + preview(text));
        } catch (Exception e) {
            return new Result(false, "网络异常：" + describe(e));
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static Result getPath(String server, String key, String group,
                                  String title, String body, String firstError) {
        HttpURLConnection conn = null;
        try {
            StringBuilder sb = new StringBuilder(server);
            sb.append('/').append(enc(key));
            sb.append('/').append(enc(title == null ? "电量提醒" : title));
            sb.append('/').append(enc(body == null ? "" : body));
            sb.append("?group=").append(enc(group == null || group.isEmpty() ? "电量哨兵" : group));
            sb.append("&level=active&sound=bell&badge=1");

            conn = (HttpURLConnection) new URL(sb.toString()).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("Connection", "close");

            int code = conn.getResponseCode();
            String text = readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            int bizCode = parseCode(text);

            if (code == 200 && (bizCode == 200 || bizCode == -1)) {
                return new Result(true, "Bark 推送成功");
            }
            return new Result(false, "推送失败（" + firstError + " / 回退 GET 亦失败：HTTP "
                    + code + " " + preview(text) + "）");
        } catch (Exception e) {
            return new Result(false, "网络异常：" + describe(e));
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    // ------------------------------------------------------------ 工具

    private static String normalizeServer(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) {
            return DEFAULT_SERVER;
        }
        // 用户可能直接粘贴了带 /push 的地址，或漏了协议头
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        if (s.endsWith("/push")) {
            s = s.substring(0, s.length() - 5);
        }
        if (!s.startsWith("http://") && !s.startsWith("https://")) {
            s = "https://" + s;
        }
        return s;
    }

    /** 路径段编码：一次性把 + 换回 %20，避免标题里的空格变成加号 */
    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return s;
        }
    }

    private static int parseCode(String text) {
        try {
            return new JSONObject(text).optInt("code", -1);
        } catch (Exception e) {
            return -1;
        }
    }

    private static String preview(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 160 ? s.substring(0, 160) + "…" : s;
    }

    private static String describe(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    private static String readAll(InputStream is) {
        if (is == null) {
            return "";
        }
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int n;
            while ((n = is.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        } finally {
            try {
                is.close();
            } catch (Exception ignored) {
            }
        }
    }
}
