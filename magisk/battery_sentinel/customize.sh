SKIPUNZIP=1

ui_print "- 电量推送提醒守护 v1.1"

# 自控解压：默认解压流程会漏掉 .sh 脚本，必须显式解包
unzip -o "$ZIPFILE" -x 'META-INF/*' -d "$MODPATH" >/dev/null 2>&1

if [ ! -f "$MODPATH/service.sh" ]; then
  abort "! 脚本解压失败，请重新下载模块"
fi

set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/uninstall.sh" 0 0 0755

ui_print "- 目标应用: com.kang.batterymonitor"
ui_print "- 安装完成，重启后看门狗自动启动"
ui_print "- 日志位置: /data/adb/battery_sentinel.log"
