package com.example.nogesturenav;

import android.view.KeyEvent;
import android.view.MotionEvent;

import java.util.Set;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * SystemUI 进程侧滑返回拦截（AOSP EdgeBackGestureHandler 兜底）。
 *
 * <p>MIUI 主要走 Launcher 的 GesturesBackTouchProcessor（见 LauncherGestureHook），
 * 这里拦截 AOSP 标准的返回手势通道，作为非 MIUI / 混合 ROM 的兜底。</p>
 */
public final class SystemUIBackHook {

    private SystemUIBackHook() {
    }

    public static void install(XC_LoadPackage.LoadPackageParam lpparam, final ConfigStore config) {
        try {
            Class<?> clazz = XposedHelpers.findClass(
                    "com.android.systemui.navigationbar.gestural.EdgeBackGestureHandler",
                    lpparam.classLoader);
            XposedBridge.hookAllMethods(clazz, "onInputEvent", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                    if (!config.isEnabled() || !config.blockBack()) {
                        return;
                    }
                    Set<String> targets = config.targetApps();
                    String fg = ForegroundDetector.current(config);
                    if (targets.isEmpty() || fg == null || !targets.contains(fg)) {
                        return;
                    }
                    // onInputEvent 通常返回 boolean（是否消费）。吞掉返回手势事件。
                    param.setResult(true);
                    if (Const.DEBUG) {
                        XposedBridge.log(Const.TAG + " [SystemUI] blocked back gesture, fg=" + fg);
                    }
                }
            });
            XposedBridge.log(Const.TAG + " [SystemUI] EdgeBackGestureHandler hooked");
        } catch (Throwable t) {
            if (Const.DEBUG) {
                XposedBridge.log(Const.TAG + " [SystemUI] back hook skipped: " + t);
            }
        }
    }
}
