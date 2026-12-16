package com.example.nogesturenav;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * 模块入口：根据被注入的进程分发不同的 Hook。
 *
 * <ul>
 *   <li>Launcher（com.miui.home）：拦截底部上滑回桌面 / 最近任务 / 侧滑返回；</li>
 *   <li>系统框架（android / system_server）：音量上+下组合键全局退出前台 App；</li>
 *   <li>SystemUI：补充拦截侧滑返回；</li>
 *   <li>模块自身：跳过。</li>
 * </ul>
 *
 * <p>作用域由用户在 LSPosed 中勾选；只有勾选的进程才会注入本模块。</p>
 */
public class HookMain implements IXposedHookLoadPackage {

    private static final ConfigStore CONFIG = new ConfigStore();

    @Override
    public void handleLoadPackage(final XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        if (lpparam == null || lpparam.packageName == null) {
            return;
        }
        final String pkg = lpparam.packageName;

        if (Const.MY_PACKAGE.equals(pkg)) {
            return; // 设置界面自身
        }

        try {
            if (Const.LAUNCHER_PACKAGE.equals(pkg)) {
                LauncherGestureHook.install(lpparam, CONFIG);
                XposedBridge.log(Const.TAG + " [Launcher] installed for " + pkg);
            } else if (Const.ANDROID_FRAMEWORK.equals(pkg)) {
                SystemKeyHook.install(lpparam, CONFIG);
                XposedBridge.log(Const.TAG + " [Framework] installed for " + pkg);
            } else if (Const.SYSTEM_UI.equals(pkg)) {
                SystemUIBackHook.install(lpparam, CONFIG);
                XposedBridge.log(Const.TAG + " [SystemUI] installed for " + pkg);
            }
        } catch (Throwable t) {
            XposedBridge.log(Const.TAG + " install FAILED for " + pkg + ": " + t);
        }
    }
}
