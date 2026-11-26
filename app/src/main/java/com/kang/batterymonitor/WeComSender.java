package com.kang.batterymonitor;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 企业微信群机器人推送。
 *
 * 消息类型按是否要 @人 自动切换：
 * - 不 @ 任何人 → markdown（排版好看，支持标题/加粗/引用）
 * - 要 @人 / @所有人 → text（企业微信只有 text 支持 mentioned_list，markdown 不支持）
 *
 * Webhook 地址形如：
 * https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=693a91f6-7xxx-4bc4-97a0-0ec2sifa5aaa
 */
public final class WeComSender {

    public static final class Result {
        public final boolean ok;
        public final String message;

        public Result(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }

    private WeComSender() {
    }

    public static Result send(String webhookRaw, String title, String markdown,
                              String plain, String mentionedRaw, boolean mentionAll) {

        String webhook = webhookRaw == null ? "" : webhookRaw.trim();
        if (!webhook.startsWith("http://") && !webhook.startsWith("https://")) {
            return new Result(false, "企业微信 Webhook 未配置或格式不正确");
        }

        List<String> mobiles = splitList(mentionedRaw);
        boolean needMention = mentionAll || !mobiles.isEmpty();

        String body;
        try {
            JSONObject root = new JSONObject();
            if (needMention) {
                JSONObject text = new JSONObject();
                text.put("content", clip(joinTitle(title, plain), 2000));
                if (mentionAll) {
                    text.put("mentioned_list", new JSONArray().put("@all"));
                }
                if (!mobiles.isEmpty()) {
                    JSONArray arr = new JSONArray();
                    for (String m : mobiles) {
                        arr.put(m);
                    }
                    text.put("mentioned_mobile_list", arr);
                }
                root.put("msgtype", "text");
                root.put("text", text);
            } else {
                JSONObject md = new JSONObject();
                md.put("content", clip(markdown == null ? plain : markdown, 3800));
                root.put("msgtype", "markdown");
                root.put("markdown", md);
            }
            body = root.toString();
        } catch (Exception e) {
            return new Result(false, "构造消息失败：" + e.getMessage());
        }

        HttpURLConnection conn = null;
        try {
            byte[] payload = body.getBytes(StandardCharsets.UTF_8);
            conn = (HttpURLConnection) new URL(webhook).openConnection();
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

            int errcode = Integer.MIN_VALUE;
            String errmsg = "";
            try {
                JSONObject o = new JSONObject(text);
                errcode = o.optInt("errcode", Integer.MIN_VALUE);
                errmsg = o.optString("errmsg", "");
            } catch (Exception ignored) {
            }

            if (errcode == 0) {
                return new Result(true, "企业微信推送成功");
            }
            if (errcode == 93000) {
                return new Result(false, "Webhook 无效：请重新复制群机器人地址（key 不对）");
            }
            if (errcode == 45009) {
                return new Result(false, "发送太频繁，被企业微信限流（每个机器人 20 条/分钟）");
            }
            if (errcode == 40058 || errcode == 40008 || errcode == 40056) {
                return new Result(false, "请求参数被企业微信拒绝：" + errcode + " " + errmsg);
            }
            if (text.isEmpty()) {
                return new Result(false, "企业微信返回空内容（HTTP " + code + "）");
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

    // ------------------------------------------------------------ 工具

    private static String joinTitle(String title, String plain) {
        String t = title == null ? "" : title.trim();
        String p = plain == null ? "" : plain;
        if (t.isEmpty()) {
            return p;
        }
        return "【" + t + "】\n" + p;
    }

    /** 企业微信按 UTF-8 字节限制长度，这里按字符保守截断 */
    private static String clip(String s, int maxChars) {
        if (s == null) {
            return "";
        }
        return s.length() <= maxChars ? s : s.substring(0, maxChars) + "\n…（内容过长已截断）";
    }

    private static List<String> splitList(String raw) {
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
