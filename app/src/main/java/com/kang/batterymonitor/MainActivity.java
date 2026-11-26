package com.kang.batterymonitor;

import android.Manifest;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ViewFlipper;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private static final int REQ_NOTIFICATION = 1001;

    /** 固定前缀：用户只填 access_token / key，完整地址在保存时拼接 */
    private static final String DING_PREFIX =
            "https://oapi.dingtalk.com/robot/send?access_token=";
    private static final String WECOM_PREFIX =
            "https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=";

    private Config cfg;
    private LogStore logStore;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    /** 回填界面时屏蔽开关回调，避免自己触发自己 */
    private boolean binding;

    private ViewFlipper flipper;

    private TextView tvLevel;
    private TextView tvPowerState;
    private TextView tvServiceState;
    private TextView tvThresholdHint;
    private ProgressBar pbLevel;

    private SwitchMaterial swEnable;

    private SwitchMaterial swLow;
    private SeekBar sbLow;
    private TextView tvLowValue;
    private SwitchMaterial swHigh;
    private SeekBar sbHigh;
    private TextView tvHighValue;
    private CheckBox cbHighCharging;
    private EditText etCooldown;

    private SwitchMaterial swLocalNotify;
    private SwitchMaterial swLocalOverlay;
    private TextView tvOverlayHint;

    private SwitchMaterial swDing;
    private View layDing;
    private EditText etWebhook;
    private EditText etSecret;
    private EditText etKeyword;
    private EditText etAtMobiles;

    private SwitchMaterial swBark;
    private View layBark;
    private EditText etBarkKey;
    private EditText etBarkServer;
    private EditText etBarkGroup;

    private SwitchMaterial swWecom;
    private View layWecom;
    private EditText etWecomWebhook;
    private EditText etWecomMentioned;
    private CheckBox cbWecomAtAll;

    private TextView tvRootState;
    private TextView tvBatteryOptState;
    private TextView tvOverlayState;
    private SwitchMaterial swBoot;
    private android.widget.ScrollView svLog;

    private Button btnBatteryOpt;
    private Button btnOverlayPerm;
    private Button btnWatchdog;
    private Button btnSave;
    private Button btnStop;
    private Button btnTest;
    private Button btnClearLog;
    private TextView tvLog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        cfg = new Config(this);
        logStore = new LogStore(this);

        bindViews();
        loadConfigToUi();
        setupListeners();
        requestNotificationPermissionIfNeeded();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshBattery();
        refreshServiceState();
        refreshEnvironment();
        refreshLog();
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private void bindViews() {
        flipper = findViewById(R.id.flipper);

        tvLevel = findViewById(R.id.tvLevel);
        tvPowerState = findViewById(R.id.tvPowerState);
        tvServiceState = findViewById(R.id.tvServiceState);
        tvThresholdHint = findViewById(R.id.tvThresholdHint);
        pbLevel = findViewById(R.id.pbLevel);

        swEnable = findViewById(R.id.swEnable);

        swLow = findViewById(R.id.swLow);
        sbLow = findViewById(R.id.sbLow);
        tvLowValue = findViewById(R.id.tvLowValue);
        swHigh = findViewById(R.id.swHigh);
        sbHigh = findViewById(R.id.sbHigh);
        tvHighValue = findViewById(R.id.tvHighValue);
        cbHighCharging = findViewById(R.id.cbHighCharging);
        etCooldown = findViewById(R.id.etCooldown);

        swLocalNotify = findViewById(R.id.swLocalNotify);
        swLocalOverlay = findViewById(R.id.swLocalOverlay);
        tvOverlayHint = findViewById(R.id.tvOverlayHint);

        swDing = findViewById(R.id.swDing);
        layDing = findViewById(R.id.layDing);
        etWebhook = findViewById(R.id.etWebhook);
        etSecret = findViewById(R.id.etSecret);
        etKeyword = findViewById(R.id.etKeyword);
        etAtMobiles = findViewById(R.id.etAtMobiles);

        swBark = findViewById(R.id.swBark);
        layBark = findViewById(R.id.layBark);
        etBarkKey = findViewById(R.id.etBarkKey);
        etBarkServer = findViewById(R.id.etBarkServer);
        etBarkGroup = findViewById(R.id.etBarkGroup);

        swWecom = findViewById(R.id.swWecom);
        layWecom = findViewById(R.id.layWecom);
        etWecomWebhook = findViewById(R.id.etWecomWebhook);
        etWecomMentioned = findViewById(R.id.etWecomMentioned);
        cbWecomAtAll = findViewById(R.id.cbWecomAtAll);

        tvRootState = findViewById(R.id.tvRootState);
        tvBatteryOptState = findViewById(R.id.tvBatteryOptState);
        tvOverlayState = findViewById(R.id.tvOverlayState);
        swBoot = findViewById(R.id.swBoot);
        svLog = findViewById(R.id.svLog);

        btnBatteryOpt = findViewById(R.id.btnBatteryOpt);
        btnOverlayPerm = findViewById(R.id.btnOverlayPerm);
        btnWatchdog = findViewById(R.id.btnWatchdog);
        btnSave = findViewById(R.id.btnSave);
        btnStop = findViewById(R.id.btnStop);
        btnTest = findViewById(R.id.btnTest);
        btnClearLog = findViewById(R.id.btnClearLog);
        tvLog = findViewById(R.id.tvLog);
    }

    private void loadConfigToUi() {
        binding = true;

        swEnable.setChecked(cfg.isEnabled());

        swLow.setChecked(cfg.isLowEnabled());
        sbLow.setProgress(cfg.getLowThreshold());
        tvLowValue.setText(cfg.getLowThreshold() + "%");

        swHigh.setChecked(cfg.isHighEnabled());
        sbHigh.setProgress(cfg.getHighThreshold());
        tvHighValue.setText(cfg.getHighThreshold() + "%");
        cbHighCharging.setChecked(cfg.isHighOnlyWhenCharging());
        etCooldown.setText(String.valueOf(cfg.getCooldownMinutes()));

        swLocalNotify.setChecked(cfg.isLocalNotifyEnabled());
        swLocalOverlay.setChecked(cfg.isOverlayEnabled());

        swDing.setChecked(cfg.isDingEnabled());
        etWebhook.setText(stripPrefix(cfg.getWebhook(), DING_PREFIX));
        etSecret.setText(cfg.getSecret());
        etKeyword.setText(cfg.getKeyword());
        etAtMobiles.setText(cfg.getAtMobiles());

        swBark.setChecked(cfg.isBarkEnabled());
        etBarkKey.setText(cfg.getBarkKey());
        String barkServer = cfg.getBarkServer();
        etBarkServer.setText("https://api.day.app".equals(barkServer) ? "" : barkServer);
        String barkGroup = cfg.getBarkGroup();
        etBarkGroup.setText("电量哨兵".equals(barkGroup) ? "" : barkGroup);

        swWecom.setChecked(cfg.isWecomEnabled());
        etWecomWebhook.setText(stripPrefix(cfg.getWecomWebhook(), WECOM_PREFIX));
        etWecomMentioned.setText(cfg.getWecomMentioned());
        cbWecomAtAll.setChecked(cfg.isWecomMentionAll());

        swBoot.setChecked(cfg.isBootEnabled());

        binding = false;

        applySectionState();
        updateThresholdHint();
    }

    private void setupListeners() {
        // 底部导航：状态 / 通道 / 更多
        BottomNavigationView nav = findViewById(R.id.bottomNav);
        nav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_status) {
                flipper.setDisplayedChild(0);
            } else if (id == R.id.nav_channels) {
                flipper.setDisplayedChild(1);
            } else if (id == R.id.nav_more) {
                flipper.setDisplayedChild(2);
            }
            return true;
        });

        sbLow.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                tvLowValue.setText(progress + "%");
                updateThresholdHint();
            }
        });
        sbHigh.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                tvHighValue.setText(progress + "%");
                updateThresholdHint();
            }
        });

        swEnable.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (binding) {
                return;
            }
            if (isChecked) {
                if (!saveConfig()) {
                    binding = true;
                    swEnable.setChecked(false);
                    binding = false;
                    return;
                }
                cfg.setEnabled(true);
                cfg.resetTriggers();
                requestNotificationPermissionIfNeeded();
                BatteryMonitorService.start(this);
                logStore.append("已保存配置并启动监控（通道：" + cfg.enabledChannelNames() + "）");
                toast("已开启监控");
            } else {
                cfg.setEnabled(false);
                BatteryMonitorService.stop(this);
                logStore.append("已手动停止监控");
                toast("已停止监控");
            }
            refreshServiceState();
            refreshLog();
        });

        swDing.setOnCheckedChangeListener((buttonView, isChecked) -> applySectionState());
        swBark.setOnCheckedChangeListener((buttonView, isChecked) -> applySectionState());
        swWecom.setOnCheckedChangeListener((buttonView, isChecked) -> applySectionState());

        swLocalOverlay.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked && !OverlayAlert.canShow(this)) {
                toast("请先授予「显示在其他应用上层」权限，否则悬浮卡片不会弹出");
                openOverlayPermissionSettings();
            }
            applySectionState();
        });

        btnSave.setOnClickListener(v -> {
            if (!saveConfig()) {
                return;
            }
            cfg.setEnabled(true);
            cfg.resetTriggers();
            binding = true;
            swEnable.setChecked(true);
            binding = false;
            requestNotificationPermissionIfNeeded();
            BatteryMonitorService.start(this);
            logStore.append("已保存配置并启动监控（通道：" + cfg.enabledChannelNames() + "）");
            toast("已开启监控");
            refreshServiceState();
            refreshEnvironment();
            refreshLog();
        });

        btnStop.setOnClickListener(v -> {
            cfg.setEnabled(false);
            BatteryMonitorService.stop(this);
            binding = true;
            swEnable.setChecked(false);
            binding = false;
            logStore.append("已手动停止监控");
            toast("已停止监控");
            refreshServiceState();
            refreshLog();
        });

        btnTest.setOnClickListener(v -> {
            if (saveConfig()) {
                sendTestMessage();
            }
        });

        btnBatteryOpt.setOnClickListener(v -> {
            if (isIgnoringBatteryOptimizations()) {
                toast("已在电池优化白名单中，无需重复设置");
            } else {
                openBatteryOptimizationSettings();
            }
        });

        btnOverlayPerm.setOnClickListener(v -> {
            if (OverlayAlert.canShow(this)) {
                toast("悬浮窗权限已授予");
            } else {
                openOverlayPermissionSettings();
            }
        });

        btnWatchdog.setOnClickListener(v -> showWatchdogDialog());

        btnClearLog.setOnClickListener(v -> {
            logStore.clear();
            refreshLog();
        });
    }

    // ------------------------------------------------------------ 通道开关联动

    private void applySectionState() {
        // 关闭的通道直接折叠参数区，只留标题行 + 开关
        layDing.setVisibility(swDing.isChecked() ? View.VISIBLE : View.GONE);
        layBark.setVisibility(swBark.isChecked() ? View.VISIBLE : View.GONE);
        layWecom.setVisibility(swWecom.isChecked() ? View.VISIBLE : View.GONE);

        if (!OverlayAlert.canShow(this)) {
            if (swLocalOverlay.isChecked()) {
                tvOverlayHint.setText("已开启，但还没授予悬浮窗权限；点下方「悬浮窗权限」后生效");
            } else {
                tvOverlayHint.setText("覆盖在其他应用上层，需要「显示在其他应用上层」权限");
            }
            tvOverlayHint.setTextColor(getColor(R.color.warn));
        } else {
            tvOverlayHint.setText("覆盖在其他应用上层，8 秒自动收起，可点「知道了」立即关闭");
            tvOverlayHint.setTextColor(getColor(R.color.text_secondary));
        }
    }

    private void updateThresholdHint() {
        tvThresholdHint.setText("低电量 ≤ " + sbLow.getProgress() + "%　·　高电量 ≥ "
                + sbHigh.getProgress() + "%");
    }

    // ------------------------------------------------------------ 保存

    private boolean saveConfig() {
        boolean ding = swDing.isChecked();
        boolean bark = swBark.isChecked();
        boolean wecom = swWecom.isChecked();
        boolean localNotify = swLocalNotify.isChecked();
        boolean localOverlay = swLocalOverlay.isChecked();

        String webhookInput = etWebhook.getText().toString().trim();
        if (ding && webhookInput.isEmpty()) {
            toast("请填写钉钉 access_token 或完整 Webhook 地址");
            return false;
        }
        // 方案 B：http 开头视为完整地址，否则视为 token 自动拼前缀
        String webhook = composeUrl(webhookInput, DING_PREFIX);

        String barkKey = etBarkKey.getText().toString().trim();
        if (bark) {
            if (barkKey.length() < 8) {
                toast("请填写 Bark 的 Device Key（Bark App 首页顶部那串）");
                return false;
            }
            String server = etBarkServer.getText().toString().trim();
            if (!server.isEmpty() && !isHttpUrl(server)) {
                toast("Bark 服务器地址需以 http:// 或 https:// 开头；用官方服务请留空");
                return false;
            }
        }

        String wecomInput = etWecomWebhook.getText().toString().trim();
        if (wecom && wecomInput.isEmpty()) {
            toast("请填写企业微信 key 或完整 Webhook 地址");
            return false;
        }
        String wecomUrl = composeUrl(wecomInput, WECOM_PREFIX);

        if (!ding && !bark && !wecom && !localNotify && !localOverlay) {
            toast("至少开启一种提醒方式（本机提醒或任一推送通道）");
            return false;
        }
        if (!swLow.isChecked() && !swHigh.isChecked()) {
            toast("请至少开启一种阈值提醒（低电量或高电量）");
            return false;
        }

        cfg.setDingEnabled(ding);
        cfg.setWebhook(webhook);
        cfg.setSecret(etSecret.getText().toString());
        cfg.setKeyword(etKeyword.getText().toString());
        cfg.setAtMobiles(etAtMobiles.getText().toString());

        cfg.setBarkEnabled(bark);
        cfg.setBarkKey(barkKey);
        cfg.setBarkServer(etBarkServer.getText().toString());
        cfg.setBarkGroup(etBarkGroup.getText().toString());

        cfg.setWecomEnabled(wecom);
        cfg.setWecomWebhook(wecomUrl);
        cfg.setWecomMentioned(etWecomMentioned.getText().toString());
        cfg.setWecomMentionAll(cbWecomAtAll.isChecked());

        cfg.setLocalNotifyEnabled(localNotify);
        cfg.setOverlayEnabled(localOverlay);
        cfg.setBootEnabled(swBoot.isChecked());

        int cooldown = 10;
        try {
            cooldown = Integer.parseInt(etCooldown.getText().toString().trim());
        } catch (Exception ignored) {
        }
        cfg.setCooldownMinutes(cooldown);

        cfg.setLowEnabled(swLow.isChecked());
        cfg.setLowThreshold(sbLow.getProgress());
        cfg.setHighEnabled(swHigh.isChecked());
        cfg.setHighThreshold(sbHigh.getProgress());
        cfg.setHighOnlyWhenCharging(cbHighCharging.isChecked());
        return true;
    }

    private static boolean isHttpUrl(String s) {
        return s != null && (s.startsWith("http://") || s.startsWith("https://"));
    }

    /** http(s) 开头视为完整地址原样使用，否则视为 token 拼接固定前缀 */
    private static String composeUrl(String input, String prefix) {
        if (isHttpUrl(input)) {
            return input;
        }
        return prefix + input;
    }

    /** 展示时把已知固定前缀剥掉，只显示 token，与输入习惯一致 */
    private static String stripPrefix(String url, String prefix) {
        if (url != null && url.startsWith(prefix)) {
            return url.substring(prefix.length());
        }
        return url == null ? "" : url;
    }

    // ------------------------------------------------------------ 测试发送

    private void sendTestMessage() {
        btnTest.setEnabled(false);
        toast("正在发送测试提醒…");

        final String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
        final String title = "电量推送提醒测试";
        final String markdown = "### 电量推送提醒 · 测试消息\n\n"
                + "- **设备**：" + Build.BRAND + " " + Build.MODEL + "\n"
                + "- **当前电量**：" + currentPct() + "%\n"
                + "- **低电量阈值**：≤ " + sbLow.getProgress() + "%\n"
                + "- **高电量阈值**：≥ " + sbHigh.getProgress() + "%\n"
                + "- **本机通知**：" + (swLocalNotify.isChecked() ? "开" : "关")
                + "　**悬浮卡片**：" + (swLocalOverlay.isChecked() ? "开" : "关") + "\n"
                + "- **时间**：" + time + "\n\n"
                + "> 收到这条消息说明通道已打通。";
        final String plain = "设备：" + Build.BRAND + " " + Build.MODEL + "\n"
                + "当前电量：" + currentPct() + "%\n"
                + "低电量阈值：≤ " + sbLow.getProgress() + "%\n"
                + "高电量阈值：≥ " + sbHigh.getProgress() + "%\n"
                + "时间：" + time + "\n\n"
                + "收到这条消息说明通道已打通。";

        // 本机两条通道先跑，用户立刻能看到效果
        if (cfg.isLocalNotifyEnabled()) {
            LocalAlert.notify(this, title, "当前 " + currentPct() + "% · 本机通知通道正常");
        }
        if (cfg.isOverlayEnabled()) {
            OverlayAlert.show(this, title, "当前 " + currentPct() + "% · 悬浮卡片通道正常");
        }

        final Config snapshot = cfg;
        final boolean anyChannel = cfg.enabledChannelCount() > 0;

        worker.execute(() -> {
            Notifier.Result result = anyChannel
                    ? Notifier.sendAll(snapshot, title, markdown, plain)
                    : new Notifier.Result(false, "", "未启用推送通道", "仅本机提醒，未启用推送通道");

            logStore.append("测试提醒：" + result.summary);

            runOnUiThread(() -> {
                btnTest.setEnabled(true);
                toast(result.summary);
                refreshLog();
            });
        });
    }

    // ------------------------------------------------------------ 状态刷新

    @SuppressWarnings("deprecation")
    private Intent readBatteryIntent() {
        return registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    }

    private int currentPct() {
        Intent intent = readBatteryIntent();
        if (intent == null) {
            return -1;
        }
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        if (level < 0 || scale <= 0) {
            return -1;
        }
        return level * 100 / scale;
    }

    private void refreshBattery() {
        Intent intent = readBatteryIntent();
        if (intent == null) {
            return;
        }
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        if (level < 0 || scale <= 0) {
            return;
        }

        int pct = level * 100 / scale;
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
        int plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        int tempRaw = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL
                || plugged != 0;

        tvLevel.setText(pct + "%");
        pbLevel.setProgress(pct);

        String tempText = tempRaw != Integer.MIN_VALUE ? "  ·  " + (tempRaw / 10.0) + "°C" : "";
        String statusText;
        if (status == BatteryManager.BATTERY_STATUS_FULL) {
            statusText = "已充满";
        } else if (charging) {
            statusText = "充电中";
        } else if (status == BatteryManager.BATTERY_STATUS_DISCHARGING) {
            statusText = "放电中";
        } else {
            statusText = "未充电";
        }
        tvPowerState.setText(statusText + tempText);
    }

    private void refreshServiceState() {
        boolean enabled = cfg.isEnabled();
        boolean running = BatteryMonitorService.running;
        if (running && enabled) {
            tvServiceState.setText("监控运行中  ·  低≤" + cfg.getLowThreshold()
                    + "%  高≥" + cfg.getHighThreshold() + "%  ·  " + cfg.enabledChannelNames());
            tvServiceState.setTextColor(getColor(R.color.ok));
        } else if (enabled) {
            // 服务启动是异步的，刚点保存时 running 还没置位；显示启动中并稍后复核
            tvServiceState.setText("正在启动监控…");
            tvServiceState.setTextColor(getColor(R.color.warn));
            tvServiceState.removeCallbacks(stateRecheck);
            tvServiceState.postDelayed(stateRecheck, 1500);
        } else {
            tvServiceState.setText("监控未运行");
            tvServiceState.setTextColor(getColor(R.color.warn));
        }
    }

    /** 服务异步启动后的延迟复核，保证「正在启动监控…」最终收敛为真实状态 */
    private final Runnable stateRecheck = new Runnable() {
        @Override
        public void run() {
            if (cfg.isEnabled() && !BatteryMonitorService.running) {
                tvServiceState.postDelayed(stateRecheck, 1500);
            } else {
                refreshServiceState();
            }
        }
    };

    private void refreshEnvironment() {
        boolean root = RootCheck.hasRoot();
        tvRootState.setText(root ? "已检测到" : "未检测到（无需 ROOT）");
        tvRootState.setTextColor(getColor(root ? R.color.ok : R.color.text_secondary));

        boolean ignoring = isIgnoringBatteryOptimizations();
        tvBatteryOptState.setText(ignoring ? "已加入白名单" : "未加入，可能被杀后台");
        tvBatteryOptState.setTextColor(getColor(ignoring ? R.color.ok : R.color.warn));

        boolean overlay = OverlayAlert.canShow(this);
        tvOverlayState.setText(overlay ? "已授予" : "未授予");
        tvOverlayState.setTextColor(getColor(overlay ? R.color.ok : R.color.warn));

        applySectionState();
    }

    private void refreshLog() {
        List<String> lines = logStore.read();
        if (lines.isEmpty()) {
            tvLog.setText("暂无日志");
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(lines.get(i));
        }
        tvLog.setText(sb.toString());
        // 自动滚到最新一条
        svLog.post(() -> svLog.fullScroll(View.FOCUS_DOWN));
    }

    // ------------------------------------------------------------ 权限

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < 33) {
            return;
        }
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATION);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIFICATION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                toast("通知权限已开启");
            } else {
                toast("未授予通知权限，本机提醒可能无法显示");
            }
        }
    }

    private boolean isIgnoringBatteryOptimizations() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void openBatteryOptimizationSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception e2) {
                toast("请到 设置 > 电池 > 电池优化 中把本应用设为不优化");
            }
        }
    }

    private void openOverlayPermissionSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            toast("请到 设置 > 应用 > 特殊权限 > 显示在其他应用上层 中授权");
        }
    }

    private void showWatchdogDialog() {
        boolean root = RootCheck.hasRoot();
        String msg = (root
                ? "已检测到 ROOT，可以刷看门狗模块让进程被杀了也能自动拉回。\n\n"
                : "当前设备未检测到 ROOT。不刷模块也能正常用：前台服务 + 开机自启 + 电池优化白名单即可。\n\n"
                + "以后如果 ROOT 了，可以这样做：\n\n")
                + "1. 打开 Magisk / Kitsune Mask 的模块页\n"
                + "2. 从本地安装 battery_sentinel-v1.1.zip\n"
                + "3. 重启手机\n\n"
                + "模块只做一件事：每分钟检查一次本应用进程，发现被系统杀掉就拉起来。"
                + "不含任何二进制，日志在 /data/adb/battery_sentinel.log。";

        new AlertDialog.Builder(this)
                .setTitle("看门狗模块说明")
                .setMessage(msg)
                .setPositiveButton("知道了", null)
                .show();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    /** SeekBar 监听的空实现，省掉两个空方法 */
    private abstract static class SimpleSeekListener implements SeekBar.OnSeekBarChangeListener {
        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {
        }

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {
        }
    }
}
