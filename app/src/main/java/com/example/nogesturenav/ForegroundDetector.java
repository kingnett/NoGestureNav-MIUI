package com.example.nogesturenav;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;

import java.util.List;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * 前台 App 检测（通用兜底）。
 *
 * <p>在 Launcher/system_server 进程中通过 ActivityManager.getRunningTasks 获取
 * 前台包名。MIUI 上优先用 NavStubView.getRunningTaskForGesture()（见 LauncherGestureHook），
 * 这里作为返回手势等无 navStub 引用场景的兜底。</p>
 */
public final class ForegroundDetector {

    private static String cachedContextPkg = null;

    private ForegroundDetector() {
    }

    public static String current(ConfigStore config) {
        try {
            Context ctx = currentContext();
            if (ctx == null) {
                return null;
            }
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) {
                return null;
            }
            // getRunningTasks 在部分系统需 REAL_GET_TASKS 权限；系统签名进程可用
            List<ActivityManager.RunningTaskInfo> tasks = am.getRunningTasks(1);
            if (tasks == null || tasks.isEmpty()) {
                return null;
            }
            ActivityManager.RunningTaskInfo top = tasks.get(0);
            if (top.topActivity == null) {
                return null;
            }
            String pkg = top.topActivity.getPackageName();
            if (Const.DEBUG) {
                XposedBridge.log(Const.TAG + " [Foreground] " + pkg);
            }
            return pkg;
        } catch (Throwable t) {
            if (Const.DEBUG) {
                XposedBridge.log(Const.TAG + " [Foreground] err: " + t);
            }
            return null;
        }
    }

    /** 尝试拿到一个可用的 Context（system_server / Launcher）。 */
    private static Context currentContext() {
        try {
            Object activityThread = XposedHelpers.callStaticMethod(
                    XposedHelpers.findClass("android.app.ActivityThread", null), "currentActivityThread");
            if (activityThread == null) {
                return null;
            }
            Context ctx = (Context) XposedHelpers.callMethod(activityThread, "getSystemContext");
            return ctx;
        } catch (Throwable t) {
            return null;
        }
    }
}
