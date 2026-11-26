package com.kang.batterymonitor;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * 钉钉群自定义机器人推送。
 * 支持：Webhook + 加签(SEC...) + 自定义关键词 + @手机号。
 * 零第三方依赖，只用 HttpURLConnection / org.json（系统内置）。
 */
public final class DingTalkSender {

    public static final class Result {
        public final boolean ok;
        public final String message;

        public Result(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }

    private DingTalkSender() {
    }

    public static Result send(String webhookRaw, String secret, String title,
                              String markdown, String atMobiles, String keyword) {

        String webhook = webhookRaw == null ? "" : webhookRaw.trim();
        if (!webhook.startsWith("http://") && !webhook.startsWith("https://")) {
            return new Result(false, "Webhook 未配置或格式不正确");
        }

        StringBuilder content = new StringBuilder(markdown == null ? "" : markdown);
        String kw = keyword == null ? "" : keyword.trim();
        if (!kw.isEmpty() && content.indexOf(kw) < 0) {
            content.append("\n\n").append(kw);
        }

        List<String> mobiles = splitMobiles(atMobiles);
        if (!mobiles.isEmpty()) {
            content.append("\n\n");
            for (int i = 0; i < mobiles.size(); i++) {
                if (i > 0) {
                    content.append(' ');
                }
                content.append('@').append(mobiles.get(i));
            }
        }

        String body;
        try {
            JSONObject at = new JSONObject();
            at.put("atMobiles", new JSONArray(mobiles));
            at.put("isAtAll", false);

            JSONObject md = new JSONObject();
            md.put("title", title == null ? "电量提醒" : title);
            md.put("text", content.toString());

            JSONObject root = new JSONObject();
            root.put("msgtype", "markdown");
            root.put("markdown", md);
            root.put("at", at);
            body = root.toString();
        } catch (Exception e) {
            return new Result(false, "构造消息失败：" + e.getMessage());
        }

        HttpURLConnection conn = null;
        try {
            String urlString = buildSignedUrl(webhook, secret == null ? "" : secret.trim());
            byte[] payload = body.getBytes(StandardCharsets.UTF_8);

            conn = (HttpURLConnection) new URL(urlString).openConnection();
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
            InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String text = readAll(is);

            int errcode = -1;
            try {
                errcode = new JSONObject(text).optInt("errcode", -1);
            } catch (Exception ignored) {
            }

            if (errcode == 0) {
                return new Result(true, "钉钉推送成功");
            }
            if (errcode == 310000) {
                return new Result(false, "安全校验失败：请检查加签 Secret / 自定义关键词。返回：" + text);
            }
            if (text.isEmpty()) {
                return new Result(false, "钉钉返回空内容（HTTP " + code + "）");
            }
            return new Result(false, "HTTP " + code + " " + text);
        } catch (Exception e) {
            String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            return new Result(false, "网络异常：" + msg);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /** 有 secret 时按钉钉要求做 HmacSHA256 加签 */
    private static String buildSignedUrl(String webhook, String secret) throws Exception {
        if (secret.isEmpty()) {
            return webhook;
        }
        String timestamp = String.valueOf(System.currentTimeMillis());
        String stringToSign = timestamp + "\n" + secret;

        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String sign = Base64.encodeToString(
                mac.doFinal(stringToSign.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);

        String separator = webhook.contains("?") ? "&" : "?";
        return webhook + separator + "timestamp=" + timestamp
                + "&sign=" + URLEncoder.encode(sign, "UTF-8");
    }

    private static List<String> splitMobiles(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) {
            return out;
        }
        for (String part : raw.split("[,，;；\\s]+")) {
            String s = part.trim();
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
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
