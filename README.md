# 电量推送提醒 (Battery Push Reminder)

手机低电量多通道推送提醒工具。在手机自动关热点 / 关机**之前**，把电量告警推送到你的另一台设备。

> **开发初衷**：我电脑用安卓手机开热点，手机设了 20% 电量自动关热点。每次都是电脑先断网，等我发现时手机已经关机了。所以做了这个 App：提前把告警推到另一台手机，断网和关机都不会发生。

## 功能

- **阈值提醒**：低电量提醒（回升 5% 自动复位可重复触发）+ 高电量 / 充满提醒（可设仅充电时触发）
- **三种推送通道，可同时开启互为冗余**：
  - 钉钉群机器人（加签 / 关键词 / @手机号）
  - Bark（iOS，支持自建服务器）
  - 企业微信群机器人（@手机号 / @所有人）
- **本机提醒**：高优先级通知横幅（锁屏亮屏）+ 可选悬浮卡片（覆盖任意应用，8 秒自动收起）
- **ROOT / 非 ROOT 双兼容**：
  - 非 ROOT：前台服务 + 开机自启 + 电池优化白名单
  - ROOT：配套 Magisk/Kitsune 看门狗模块（纯脚本 3KB 无二进制），进程被杀 1 分钟内自动拉回
- **其他**：防重复打扰间隔、Webhook 智能填写（只填 token 自动拼前缀）、敏感参数掩码切换、三页 Tab 界面

## 构建

```
环境要求：JDK 17+、Android SDK 34、Gradle 8.9
在 local.properties 写入 sdk.dir=你的SDK路径，然后：

./gradlew assembleDebug
```

或直接用 Android Studio 打开工程（首次会自动生成 Gradle Wrapper）。

## 目录结构

```
app/src/main/java/com/kang/batterymonitor/
├── MainActivity.java          # 三页 Tab 界面
├── BatteryMonitorService.java # 前台服务：监听电量、阈值判断、滞回与冷却
├── DingTalkSender.java        # 钉钉机器人（HMAC-SHA256 加签）
├── BarkSender.java            # Bark（/push POST + 路径式 GET 回退）
├── WeComSender.java           # 企业微信机器人（markdown / text 自动切换）
├── Notifier.java              # 多通道统一发送入口
├── LocalAlert.java            # 本机高优先级通知
├── OverlayAlert.java          # 悬浮卡片（SYSTEM_ALERT_WINDOW）
├── BootReceiver.java          # 开机自启
├── Config.java                # SharedPreferences 配置
├── LogStore.java              # 运行日志（200KB 轮转）
└── RootCheck.java             # ROOT 探测（只查 su 路径，不执行）
magisk/battery_sentinel/       # ROOT 看门狗模块（service.sh 每分钟拉活）
```

## 隐私说明

零第三方 SDK，无广告。所有 Webhook / Key 只存在手机本地，推送请求从你的手机直接发往你配置的通道服务器。

## License

MIT
