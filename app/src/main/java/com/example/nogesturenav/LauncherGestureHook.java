package com.example.nogesturenav;

import android.view.MotionEvent;

import java.util.Set;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Launcher 进程手势拦截（MIUI / HyperOS）。
 *
 * <p>MIUI 的全屏手势实际运行在桌面进程 com.miui.home 的 NavStubView 中：
 * 底部上滑回桌面 / 最近任务由 appTouchResolution(MotionEvent,int) 解析，
 * 侧滑返回由 GesturesBackTouchProcessor 处理。我们在这些方法入口处，
 * 根据当前前台 App 是否属于用户勾选的禁用列表，决定是否吞掉手势。</p>
 *
 * <p>同时保留 AOSP Quickstep（TouchInteractionService.onInputEvent）作为其他 ROM 的兜底。</p>
 */
public final class LauncherGestureHook {

    private static final String NAV_STUB = "com.miui.home.recents.NavStubView";
    private static final String BACK_PROCESSOR = "com.miui.home.recents.GesturesBackTouchProcessor";

    private LauncherGestureHook() {
    }

    public static void install(XC_LoadPackage.LoadPackageParam lpparam, final ConfigStore config) {
        hookNavStubPointer(lpparam, config);      // 统一入口（返回手势主拦截）
        hookMiuiAppTouch(lpparam, config);        // 上滑回桌面/最近任务精准拦截
        hookMiuiBack(lpparam, config);            // 返回手势处理器补充
        hookAospQuickstep(lpparam, config);       // AOSP 兜底
    }

    /**
     * NavStubView.onPointerEvent(MotionEvent):Z 是 MIUI 所有边缘手势的统一入口，
     * 返回 boolean 表示是否消费。命中禁用 App 时返回 false，让手势不被 stub 处理。
     */
    private static void hookNavStubPointer(final XC_LoadPackage.LoadPackageParam lpparam, final ConfigStore config) {
        try {
            Class<?> clazz = XposedHelpers.findClass(NAV_STUB, lpparam.classLoader);
            XposedHelpers.findAndHookMethod(clazz, "onPointerEvent", MotionEvent.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                            if (!shouldBlock(param.thisObject, config)) {
                                return;
                            }
                            if (!(config.blockBack() || config.blockHome() || config.blockRecents())) {
                                return;
                            }
                            MotionEvent ev = param.args.length > 0 && param.args[0] instanceof MotionEvent
                                    ? (MotionEvent) param.args[0] : null;
                            if (ev == null) {
                                return;
                            }
                            int action = ev.getActionMasked();
                            // DOWN 阶段判定并让 stub 不接管本次手势序列
                            if (action == MotionEvent.ACTION_DOWN) {
                                param.setResult(false);
                                if (Const.DEBUG) {
                                    XposedBridge.log(Const.TAG + " [Launcher] onPointerEvent -> false (blocked)");
                                }
                            }
                        }
                    });
            XposedBridge.log(Const.TAG + " [Launcher] onPointerEvent hooked");
        } catch (Throwable t) {
            XposedBridge.log(Const.TAG + " [Launcher] onPointerEvent hook failed: " + t);
        }
    }

    /** 当前前台 App 是否在禁用名单。 */
    private static boolean shouldBlock(Object navStub, ConfigStore config) {
        try {
            if (!config.isEnabled()) {
                return false;
            }
            Set<String> targets = config.targetApps();
            if (targets.isEmpty()) {
                return false;
            }
            String fg = foregroundPackage(navStub);
            if (fg == null) {
                return false;
            }
            boolean hit = targets.contains(fg);
            if (Const.DEBUG) {
                XposedBridge.log(Const.TAG + " [Launcher] fg=" + fg + " hit=" + hit);
            }
            return hit;
        } catch (Throwable t) {
            if (Const.DEBUG) {
                XposedBridge.log(Const.TAG + " [Launcher] shouldBlock: " + t);
            }
            return false;
        }
    }

    /** 通过 MIUI NavStubView 的 getRunningTaskForGesture() 精确获取前台包名。 */
    private static String foregroundPackage(Object navStub) {
        if (navStub == null) {
            return null;
        }
        try {
            Object task = XposedHelpers.callMethod(navStub, "getRunningTaskForGesture");
            if (task == null) {
                task = XposedHelpers.callMethod(navStub, "getRunningTaskForGesture", false);
            }
            if (task == null) {
                return null;
            }
            // RunningTaskInfo.topActivity / baseActivity 均为 ComponentName
            Object comp = null;
            try {
                comp = XposedHelpers.getObjectField(task, "topActivity");
            } catch (Throwable ignored) {
            }
            if (comp == null) {
                try {
                    comp = XposedHelpers.getObjectField(task, "baseActivity");
                } catch (Throwable ignored) {
                }
            }
            if (comp == null) {
                return null;
            }
            Object pkg = XposedHelpers.callMethod(comp, "getPackageName");
            return pkg == null ? null : pkg.toString();
        } catch (Throwable t) {
            if (Const.DEBUG) {
                XposedBridge.log(Const.TAG + " [Launcher] foregroundPackage: " + t);
            }
            return null;
        }
    }

    /**
     * MIUI 底部上滑回桌面 / 最近任务拦截。
     * appTouchResolution(MotionEvent,int) 是在 App 界面上滑时的手势解析入口。
     * 直接 return 原方法即可让本次上滑不触发回桌面。
     */
    private static void hookMiuiAppTouch(final XC_LoadPackage.LoadPackageParam lpparam, final ConfigStore config) {
        try {
            Class<?> clazz = XposedHelpers.findClass(NAV_STUB, lpparam.classLoader);
            XposedHelpers.findAndHookMethod(clazz, "appTouchResolution", MotionEvent.class, int.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                            if (!shouldBlock(param.thisObject, config)) {
                                return;
                            }
                            if (!config.blockHome() && !config.blockRecents()) {
                                return;
                            }
                            MotionEvent ev = (MotionEvent) param.args[0];
                            if (ev != null && shouldSwallow(ev)) {
                                param.setResult(null); // 吞掉本次手势解析
                                if (Const.DEBUG) {
                                    XposedBridge.log(Const.TAG + " [Launcher] blocked appTouch action="
                                            + ev.getAction());
                                }
                            }
                        }
                    });
            // 无 int 参数的重载是转发到上面那个，一并拦截更保险
            try {
                XposedHelpers.findAndHookMethod(clazz, "appTouchResolution", MotionEvent.class,
                        new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                                if (shouldBlock(param.thisObject, config)
                                        && (config.blockHome() || config.blockRecents())) {
                                    MotionEvent ev = (MotionEvent) param.args[0];
                                    if (ev != null && shouldSwallow(ev)) {
                                        param.setResult(null);
                                    }
                                }
                            }
                        });
            } catch (Throwable ignored) {
            }
            XposedBridge.log(Const.TAG + " [Launcher] appTouchResolution hooked");
        } catch (Throwable t) {
            XposedBridge.log(Const.TAG + " [Launcher] appTouch hook failed: " + t);
        }
    }

    /**
     * 只在按下/移动阶段吞事件，抬起阶段放行，避免 NavStubView 内部状态机紊乱。
     * 但为了真正阻止“回桌面”，MOVE 阶段必须吞（上滑判定发生在 MOVE/UP）。
     */
    private static boolean shouldSwallow(MotionEvent ev) {
        int action = ev.getActionMasked();
        return action == MotionEvent.ACTION_DOWN
                || action == MotionEvent.ACTION_MOVE
                || action == MotionEvent.ACTION_UP;
    }

    /**
     * MIUI 侧滑返回手势处理器补充拦截。
     * 真实方法：processPointerEvent(MotionEvent, GestureStubView):void（private）。
     * 命中禁用 App 时用替换实现让原方法不执行，从而不触发返回。
     */
    private static void hookMiuiBack(final XC_LoadPackage.LoadPackageParam lpparam, final ConfigStore config) {
        try {
            final Class<?> clazz = XposedHelpers.findClass(BACK_PROCESSOR, lpparam.classLoader);
            // processPointerEvent / onPointerEvent 都是 void：必须用替换模式才能真正阻止返回手势。
            // beforeHookedMethod 对 void 方法无能为力（之前只打日志所以侧滑返回没被拦住）。
            XC_MethodReplacement block = new XC_MethodReplacement() {
                @Override
                protected Object replaceHookedMethod(MethodHookParam param) throws Throwable {
                    try {
                        if (config.isEnabled() && config.blockBack() && isTargetForeground(config)) {
                            if (Const.DEBUG) {
                                XposedBridge.log(Const.TAG + " [Launcher] back BLOCKED (replace)");
                            }
                            return null; // 不执行原方法 -> 返回手势不触发
                        }
                    } catch (Throwable t) {
                        if (Const.DEBUG) {
                            XposedBridge.log(Const.TAG + " [Launcher] back replace err: " + t);
                        }
                    }
                    return XposedBridge.invokeOriginalMethod(param.method, param.thisObject, param.args);
                }
            };
            XposedBridge.hookAllMethods(clazz, "processPointerEvent", block);
            XposedBridge.hookAllMethods(clazz, "onPointerEvent", block);
            XposedBridge.log(Const.TAG + " [Launcher] back processor hooked (replace mode)");
        } catch (Throwable t) {
            if (Const.DEBUG) {
                XposedBridge.log(Const.TAG + " [Launcher] back hook skipped: " + t);
            }
        }
    }

    /**
     * GesturesBackTouchProcessor 没有直接的 navStub 引用，用独立的前台检测兜底。
     */
    private static boolean isTargetForeground(ConfigStore config) {
        try {
            Set<String> targets = config.targetApps();
            if (targets.isEmpty()) {
                return false;
            }
            String fg = ForegroundDetector.current(config);
            return fg != null && targets.contains(fg);
        } catch (Throwable t) {
            return false;
        }
    }

    /** AOSP Quickstep 兜底（非 MIUI ROM）。 */
    private static void hookAospQuickstep(final XC_LoadPackage.LoadPackageParam lpparam, final ConfigStore config) {
        try {
            final Class<?> tis = XposedHelpers.findClass(
                    "com.android.quickstep.TouchInteractionService", lpparam.classLoader);
            XposedBridge.hookAllMethods(tis, "onInputEvent", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                    if (!config.isEnabled()) {
                        return;
                    }
                    Set<String> targets = config.targetApps();
                    String fg = ForegroundDetector.current(config);
                    if (targets.isEmpty() || fg == null || !targets.contains(fg)) {
                        return;
                    }
                    // AOSP: MotionEvent 在 args[0]
                    if (param.args.length > 0 && param.args[0] instanceof MotionEvent) {
                        MotionEvent ev = (MotionEvent) param.args[0];
                        // 底边上滑且禁用回桌面：返回 true 表示消费
                        if (config.blockHome() && isFromBottom(ev)) {
                            param.setResult(true);
                            if (Const.DEBUG) {
                                XposedBridge.log(Const.TAG + " [AOSP] blocked home gesture");
                            }
                        }
                    }
                }
            });
        } catch (Throwable ignored) {
            // 非 AOSP Launcher，无 TouchInteractionService，正常
        }
    }

    private static boolean isFromBottom(MotionEvent ev) {
        // TouchInteractionService 收到的手势事件已属于系统手势区，直接视为底边手势
        return true;
    }
}
