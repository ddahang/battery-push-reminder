package com.kang.batterymonitor;

import java.io.File;

/**
 * 只做「探测」，绝不主动申请 root。
 *
 * 探测方式：看常见 su 路径与 Magisk / KernelSU / APatch 的目录是否存在。
 * 不执行 su 命令，避免弹出授权框或触发安全软件告警 ——
 * 结果只用来在界面上提示「可配合看门狗模块」，功能本身不依赖 root。
 */
public final class RootCheck {

    private static Boolean cached;

    private static final String[] ROOT_PATHS = {
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/system/bin/failsafe/su",
            "/system/sd/xbin/su",
            "/data/local/xbin/su",
            "/data/local/bin/su",
            "/system/bin/magisk",
            "/debug_ramdisk/su"
    };

    private static final String[] MANAGER_PATHS = {
            "/data/adb/magisk",
            "/data/adb/ksu",
            "/data/adb/ap",
            "/data/adb/modules"
    };

    private RootCheck() {
    }

    public static boolean hasRoot() {
        if (cached != null) {
            return cached;
        }
        boolean found = false;
        for (String p : ROOT_PATHS) {
            if (exists(p)) {
                found = true;
                break;
            }
        }
        if (!found) {
            for (String p : MANAGER_PATHS) {
                if (exists(p)) {
                    found = true;
                    break;
                }
            }
        }
        cached = found;
        return found;
    }

    /** 是否装了 Magisk 系的模块管理器（Kitsune Mask / Magisk / KernelSU 都算） */
    public static boolean hasModuleManager() {
        return exists("/data/adb/modules") || exists("/data/adb/magisk")
                || exists("/data/adb/ksu") || exists("/data/adb/ap");
    }

    private static boolean exists(String path) {
        try {
            return new File(path).exists();
        } catch (Throwable t) {
            return false;
        }
    }
}
