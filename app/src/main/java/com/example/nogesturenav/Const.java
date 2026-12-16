package com.example.nogesturenav;

/**
 * 全局常量。
 */
public final class Const {
    public static final String TAG = "NoGestureNav";

    /** 是否输出调试日志 */
    public static final boolean DEBUG = true;

    /** 模块自身包名（设置界面所在进程） */
    public static final String MY_PACKAGE = "com.example.nogesturenav";

    /** MIUI / HyperOS 桌面进程：手势处理实际运行在这里 */
    public static final String LAUNCHER_PACKAGE = "com.miui.home";

    /** 系统框架进程（system_server） */
    public static final String ANDROID_FRAMEWORK = "android";

    /** SystemUI 进程 */
    public static final String SYSTEM_UI = "com.android.systemui";

    // ---- 配置 SharedPreferences ----
    public static final String PREFS_NAME = "config";
    public static final String PREF_BLOCK_HOME = "block_home";         // 底部上滑回桌面
    public static final String PREF_BLOCK_RECENTS = "block_recents";   // 上滑最近任务
    public static final String PREF_BLOCK_BACK = "block_back";         // 侧滑返回
    public static final String PREF_TARGET_APPS = "target_apps";       // 目标包名集合
    public static final String PREF_VOLUME_EXIT = "volume_exit";       // 音量组合退出开关
    public static final String PREF_ENABLED = "enabled";               // 总开关

    /** 音量上/下组合键判定窗口（毫秒） */
    public static final long COMBO_WINDOW_MS = 800L;

    private Const() {
    }
}
