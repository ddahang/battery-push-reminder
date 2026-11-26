#!/system/bin/sh
# 电量哨兵看门狗：只做一件事 —— 检测前台服务是否存活，掉了就拉起来。
# 真正的电量判断 / 钉钉推送全部在 App 内完成，本脚本不碰网络、不改系统设置。

MODDIR=${0%/*}
PKG=com.kang.batterymonitor
SVC="$PKG/.BatteryMonitorService"
PREFS="/data/data/$PKG/shared_prefs/battery_monitor_cfg.xml"
LOG=/data/adb/battery_sentinel.log
MAX_LOG=204800

log() {
  echo "$(date '+%m-%d %H:%M:%S') $*" >> "$LOG"
}

# 用户在 App 里点了「停止监控」就不要强行拉活；只有开关为 true 才守护
user_enabled() {
  [ -f "$PREFS" ] || return 1
  grep -q 'name="enabled" value="true"' "$PREFS" 2>/dev/null
}

# 必须后台化：Magisk 是串行执行各模块 service.sh 的，阻塞会拖慢别的模块
(
  # 1) 等开机完成，early boot 阶段 am/pm 不可用
  i=0
  while [ "$(getprop sys.boot_completed)" != "1" ] && [ $i -lt 180 ]; do
    sleep 5
    i=$((i + 1))
  done
  # 2) 再等一会儿，让系统把后台限制策略加载完
  sleep 30

  # 日志轮转
  if [ -f "$LOG" ] && [ "$(wc -c < "$LOG")" -gt "$MAX_LOG" ]; then
    : > "$LOG"
    log "log rotated"
  fi
  log "watchdog started (pkg=$PKG)"

  cycle=0
  while true; do
    cycle=$((cycle + 1))

    if ! pm list packages 2>/dev/null | grep -q "$PKG"; then
      [ $((cycle % 10)) -eq 1 ] && log "app not installed, skip"
    elif ! user_enabled; then
      [ $((cycle % 10)) -eq 1 ] && log "user disabled monitoring, skip"
    else
      alive=0
      if [ -n "$(pidof $PKG)" ]; then
        alive=1
      fi

      # 每 10 个周期做一次深度校验：进程在但服务没在（极端情况）也能纠正
      if [ "$alive" = "1" ] && [ $((cycle % 10)) -eq 0 ]; then
        if ! dumpsys activity services "$PKG" 2>/dev/null | grep -q "BatteryMonitorService"; then
          alive=0
          log "process alive but service missing, restart"
        fi
      fi

      if [ "$alive" = "0" ]; then
        am start-foreground-service --user 0 -n "$SVC" >/dev/null 2>&1
        log "service not running -> start requested"
      fi
    fi

    sleep 60
  done
) &

exit 0
