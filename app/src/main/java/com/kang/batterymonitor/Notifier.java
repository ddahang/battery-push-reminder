package com.kang.batterymonitor;

/**
 * 推送统一入口：按配置依次发往已启用的通道。
 *
 * 设计要点：
 * 1. 多通道独立开关，可只开一个，也可同时开做冗余；
 * 2. 任一通道成功即视为「本次提醒已送达」，避免单通道故障导致反复轰炸；
 * 3. 返回逐通道结果，日志里能一眼看出是谁失败了。
 */
public final class Notifier {

    public static final class Result {
        /** 至少一个通道成功 */
        public final boolean ok;
        /** 成功的通道名，逗号/顿号分隔，可直接进通知文案 */
        public final String okNames;
        /** 失败明细，用于日志 */
        public final String failDetail;
        /** 一句话总结，用于 Toast / 通知正文 */
        public final String summary;

        public Result(boolean ok, String okNames, String failDetail, String summary) {
            this.ok = ok;
            this.okNames = okNames;
            this.failDetail = failDetail;
            this.summary = summary;
        }
    }

    private Notifier() {
    }

    public static Result sendAll(Config cfg, String title, String markdown, String plain) {
        StringBuilder okNames = new StringBuilder();
        StringBuilder failures = new StringBuilder();
        int attempted = 0;

        if (cfg.isDingEnabled()) {
            attempted++;
            DingTalkSender.Result r = DingTalkSender.send(
                    cfg.getWebhook(), cfg.getSecret(), title, markdown,
                    cfg.getAtMobiles(), cfg.getKeyword());
            collect(okNames, failures, Config.CH_NAME_DING, r.ok, r.message);
        }

        if (cfg.isBarkEnabled()) {
            attempted++;
            BarkSender.Result r = BarkSender.send(
                    cfg.getBarkServer(), cfg.getBarkKey(), cfg.getBarkGroup(),
                    title, plain);
            collect(okNames, failures, Config.CH_NAME_BARK, r.ok, r.message);
        }

        if (cfg.isWecomEnabled()) {
            attempted++;
            WeComSender.Result r = WeComSender.send(
                    cfg.getWecomWebhook(), title, markdown, plain,
                    cfg.getWecomMentioned(), cfg.isWecomMentionAll());
            collect(okNames, failures, Config.CH_NAME_WECOM, r.ok, r.message);
        }

        if (attempted == 0) {
            return new Result(false, "", "未启用任何推送通道",
                    "未启用任何推送通道，请至少开启一个");
        }

        String okStr = okNames.toString();
        String failStr = failures.toString();
        if (!okStr.isEmpty()) {
            String summary = failStr.isEmpty()
                    ? "已推送到 " + okStr
                    : "已推送到 " + okStr + "；失败：" + failStr;
            return new Result(true, okStr, failStr, summary);
        }
        return new Result(false, "", failStr, "推送失败：" + failStr);
    }

    private static void collect(StringBuilder okNames, StringBuilder failures,
                                String name, boolean ok, String message) {
        if (ok) {
            if (okNames.length() > 0) {
                okNames.append('、');
            }
            okNames.append(name);
        } else {
            if (failures.length() > 0) {
                failures.append("；");
            }
            failures.append(name).append("（").append(message).append("）");
        }
    }
}
