package com.example.nogesturenav;

import android.view.KeyEvent;

import java.util.Set;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * 系统框架进程（system_server）按键拦截：音量上 + 音量下同时按退出前台 App。
 *
 * <p>Hook PhoneWindowManager.interceptKeyBeforeQueueing，在系统层识别组合键：
 * 800ms 内音量上、下均按下时，结束当前前台任务（属于用户勾选的禁用 App）。
 * 在系统层拦截的好处是不依赖目标 App 是否被注入，且能阻止音量面板弹出。</p>
 */
public final class SystemKeyHook {

    private static volatile long lastVolumeUpAt = 0L;
    private static volatile long lastVolumeDownAt = 0L;

    private SystemKeyHook() {
    }

    public static void install(XC_LoadPackage.LoadPackageParam lpparam, final ConfigStore config) {
        Class<?> pwm = null;
        try {
            pwm = XposedHelpers.findClass("com.android.server.policy.PhoneWindowManager", lpparam.classLoader);
        } catch (Throwable t) {
            XposedBridge.log(Const.TAG + " [Framework] PhoneWindowManager not found: " + t);
            return;
        }

        final Class<?> pwmClass = pwm;
        try {
            // Android 13+ 签名: interceptKeyBeforeQueueing(KeyEvent, int) -> long
            XposedHelpers.findAndHookMethod(pwmClass, "interceptKeyBeforeQueueing", KeyEvent.class, int.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                            handleKey(param, config);
                        }
                    });
            XposedBridge.log(Const.TAG + " [Framework] interceptKeyBeforeQueueing hooked");
        } catch (Throwable t) {
            // 老版本签名可能不同，尝试 hookAllMethods
            try {
                XposedBridge.hookAllMethods(pwmClass, "interceptKeyBeforeQueueing", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                        handleKey(param, config);
                    }
                });
                XposedBridge.log(Const.TAG + " [Framework] interceptKeyBeforeQueueing hooked (all)");
            } catch (Throwable t2) {
                XposedBridge.log(Const.TAG + " [Framework] key hook failed: " + t2);
            }
        }
    }

    private static void handleKey(XC_MethodHook.MethodHookParam param, ConfigStore config) {
        try {
            if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof KeyEvent)) {
                return;
            }
            if (!config.isEnabled() || !config.volumeExit()) {
                return;
            }
            KeyEvent ev = (KeyEvent) param.args[0];
            if (ev.getAction() != KeyEvent.ACTION_DOWN || ev.getRepeatCount() != 0) {
                return;
            }
            int code = ev.getKeyCode();
            long now = System.currentTimeMillis();

            boolean combo = false;
            if (code == KeyEvent.KEYCODE_VOLUME_UP) {
                if (now - lastVolumeDownAt <= Const.COMBO_WINDOW_MS) {
                    combo = true;
                }
                lastVolumeUpAt = now;
            } else if (code == KeyEvent.KEYCODE_VOLUME_DOWN) {
                if (now - lastVolumeUpAt <= Const.COMBO_WINDOW_MS) {
                    combo = true;
                }
                lastVolumeDownAt = now;
            } else {
                return;
            }

            if (!combo) {
                return;
            }

            // 组合键命中：结束前台 App（仅当其在禁用列表）
            String fg = ForegroundDetector.current(config);
            Set<String> targets = config.targetApps();
            if (fg == null || targets.isEmpty() || !targets.contains(fg)) {
                if (Const.DEBUG) {
                    XposedBridge.log(Const.TAG + " [Framework] combo but fg not in targets: " + fg);
                }
                return;
            }

            XposedBridge.log(Const.TAG + " [Framework] combo detected, exiting: " + fg);
            forceStop(fg);
            // 返回 0：吞掉按键分发（INTERCEPT_KEY_RESULT / FLAG 由系统决定，0 通常表示不再分发）
            param.setResult(0L);
        } catch (Throwable t) {
            if (Const.DEBUG) {
                XposedBridge.log(Const.TAG + " [Framework] handleKey: " + t);
            }
        }
    }

    /**
     * 强制停止前台 App。不同 Android 版本 AMS Binder 上的签名不同，逐一尝试：
     *   forceStopPackage(String, int, String)  — Android 14+
     *   forceStopPackage(String, int)          — Android 8~13
     *   forceStopPackage(String)               — 老版本
     *   forceStopPackageAsUser(String, int)    — 兼容别名
     */
    private static void forceStop(String pkg) {
        try {
            Class<?> amClass = XposedHelpers.findClass("android.app.ActivityManager", null);
            Object am = XposedHelpers.callStaticMethod(amClass, "getService");
            int user = 0;
            try {
                user = ((Integer) XposedHelpers.callStaticMethod(amClass, "getCurrentUser")) ;
            } catch (Throwable ignored) {
            }

            Throwable last = null;
            // Android 14+: (String, int, String) — reason 传 null 避免 caller 校验
            try {
                XposedHelpers.callMethod(am, "forceStopPackage", pkg, user, null);
                XposedBridge.log(Const.TAG + " [Framework] forceStop " + pkg + " ok (3-arg)");
                return;
            } catch (Throwable t) { last = t; }
            // Android 8~13: (String, int)
            try {
                XposedHelpers.callMethod(am, "forceStopPackage", pkg, user);
                XposedBridge.log(Const.TAG + " [Framework] forceStop " + pkg + " ok (2-arg)");
                return;
            } catch (Throwable t) { last = t; }
            // forceStopPackageAsUser: (String, int)
            try {
                XposedHelpers.callMethod(am, "forceStopPackageAsUser", pkg, user);
                XposedBridge.log(Const.TAG + " [Framework] forceStop " + pkg + " ok (asUser)");
                return;
            } catch (Throwable t) { last = t; }
            // 老版本: (String)
            try {
                XposedHelpers.callMethod(am, "forceStopPackage", pkg);
                XposedBridge.log(Const.TAG + " [Framework] forceStop " + pkg + " ok (1-arg)");
                return;
            } catch (Throwable t) { last = t; }

            XposedBridge.log(Const.TAG + " [Framework] forceStop failed (all): " + last);
        } catch (Throwable t) {
            XposedBridge.log(Const.TAG + " [Framework] forceStop failed: " + t);
        }
    }
}
