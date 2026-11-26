package com.kang.batterymonitor;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 屏幕悬浮卡片提醒（覆盖在其它应用上层）。
 *
 * 只有拿到「显示在其他应用上层」权限才会真正弹出，没权限时静默跳过，
 * 不影响通知栏横幅这条主路 —— 避免因为权限缺失导致整条提醒链断掉。
 */
public final class OverlayAlert {

    private static final long AUTO_DISMISS_MS = 8000L;

    private static WindowManager windowManager;
    private static View currentView;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable DISMISS = new Runnable() {
        @Override
        public void run() {
            dismiss();
        }
    };

    private OverlayAlert() {
    }

    public static boolean canShow(Context ctx) {
        if (Build.VERSION.SDK_INT < 23) {
            return true;
        }
        try {
            return Settings.canDrawOverlays(ctx);
        } catch (Throwable t) {
            return false;
        }
    }

    public static void show(Context ctx, String title, String body) {
        if (!canShow(ctx)) {
            return;
        }
        final Context app = ctx.getApplicationContext();
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager wm = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
                    if (wm == null) {
                        return;
                    }
                    dismiss();

                    LinearLayout card = buildCard(app, title, body, wm);

                    WindowManager.LayoutParams lp = new WindowManager.LayoutParams();
                    lp.width = WindowManager.LayoutParams.MATCH_PARENT;
                    lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
                    lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
                    lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
                    lp.format = PixelFormat.TRANSLUCENT;
                    lp.gravity = Gravity.TOP;
                    lp.y = dp(app, 64);
                    lp.horizontalMargin = 0.04f;
                    lp.verticalMargin = 0f;

                    wm.addView(card, lp);
                    windowManager = wm;
                    currentView = card;

                    MAIN.removeCallbacks(DISMISS);
                    MAIN.postDelayed(DISMISS, AUTO_DISMISS_MS);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    public static void dismiss() {
        MAIN.removeCallbacks(DISMISS);
        if (windowManager != null && currentView != null) {
            try {
                windowManager.removeViewImmediate(currentView);
            } catch (Throwable ignored) {
            }
        }
        windowManager = null;
        currentView = null;
    }

    // ------------------------------------------------------------ 视图构建

    private static LinearLayout buildCard(final Context ctx, String title, String body,
                                          final WindowManager wm) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(ctx, 16), dp(ctx, 14), dp(ctx, 16), dp(ctx, 12));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFFFFFFF);
        bg.setCornerRadius(dp(ctx, 16));
        bg.setStroke(dp(ctx, 1), 0xFFE3E8EB);
        card.setBackground(bg);
        card.setElevation(dp(ctx, 8));

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(title == null ? "电量提醒" : title);
        tvTitle.setTextColor(0xFF14212B);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tvTitle.getPaint().setFakeBoldText(true);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        head.addView(tvTitle, titleLp);

        TextView tvClose = new TextView(ctx);
        tvClose.setText("关闭");
        tvClose.setTextColor(0xFF8A99A3);
        tvClose.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvClose.setPadding(dp(ctx, 8), dp(ctx, 2), 0, dp(ctx, 2));
        tvClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss();
            }
        });
        head.addView(tvClose);
        card.addView(head);

        TextView tvBody = new TextView(ctx);
        tvBody.setText(body == null ? "" : body);
        tvBody.setTextColor(0xFF5A6B78);
        tvBody.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvBody.setLineSpacing(dp(ctx, 2), 1f);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bodyLp.topMargin = dp(ctx, 8);
        card.addView(tvBody, bodyLp);

        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams btnsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        btnsLp.topMargin = dp(ctx, 12);

        TextView btnDismiss = buildButton(ctx, "知道了", 0xFFFFFFFF, 0xFF14212B, false);
        btnDismiss.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss();
            }
        });
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        btns.addView(btnDismiss, b1);

        TextView btnOpen = buildButton(ctx, "打开应用", 0xFF146C5B, 0xFFFFFFFF, true);
        btnOpen.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss();
                try {
                    android.content.Intent i = new android.content.Intent(ctx, MainActivity.class);
                    i.setFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(i);
                } catch (Throwable ignored) {
                }
            }
        });
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        b2.leftMargin = dp(ctx, 8);
        btns.addView(btnOpen, b2);

        card.addView(btns, btnsLp);
        return card;
    }

    private static TextView buildButton(Context ctx, String text, int bgColor,
                                        int textColor, boolean filled) {
        TextView btn = new TextView(ctx);
        btn.setText(text);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        btn.setTextColor(textColor);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(0, dp(ctx, 8), 0, dp(ctx, 8));

        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(ctx, 10));
        if (filled) {
            gd.setColor(bgColor);
        } else {
            gd.setColor(0x00000000);
            gd.setStroke(dp(ctx, 1), 0xFFD9DFE3);
        }
        btn.setBackground(gd);
        return btn;
    }

    private static int dp(Context ctx, int v) {
        float d = ctx.getResources().getDisplayMetrics().density;
        return Math.round(v * d);
    }

    /** 悬浮窗背景需要一点透明度控制，这里保留工具方法避免误用纯色 */
    @SuppressWarnings("unused")
    private static int withAlpha(int color, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255)));
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color));
    }
}
