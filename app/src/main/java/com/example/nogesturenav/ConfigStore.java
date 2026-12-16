package com.example.nogesturenav;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

import java.util.Collections;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * 配置读取封装（运行在 Hook 注入的系统进程）。
 *
 * <p>读取优先级：
 * <ol>
 *   <li>ContentProvider（Binder query）——system_server / Launcher 都能用，无 SELinux 文件限制；</li>
 *   <li>共享文件 /data/local/tmp/nogesturenav_config ——Launcher（普通 app 域）可读的兜底。</li>
 * </ol>
 * </p>
 */
public final class ConfigStore {

    private static final String SHARED_FILE = "/data/local/tmp/nogesturenav_config";
    private static final long TTL_MS = 600L; // 缓存 600ms，避免每次手势/按键都跨进程 query

    private final Properties cache = new Properties();
    private long lastLoad = -1L;
    private Context hookContext;

    public ConfigStore() {
    }

    /**
     * 懒加载当前被注入进程自己的 Application Context。
     * 注意：不能用 getSystemContext()——它的包名是 "android"，在 Launcher 等普通进程里
     * query provider 会因「calling package android 与真实 uid 不匹配」抛 SecurityException。
     * currentApplication() 的包名与进程 uid 一致，可正常 query。
     */
    private Context context() {
        if (hookContext != null) {
            return hookContext;
        }
        try {
            Class<?> at = XposedHelpers.findClass("android.app.ActivityThread", null);
            Object cur = XposedHelpers.callStaticMethod(at, "currentActivityThread");
            if (cur == null) {
                return null;
            }
            // 优先用当前进程自己的 Application
            Context app = (Context) XposedHelpers.callMethod(cur, "getApplication");
            if (app == null) {
                app = (Context) XposedHelpers.callMethod(cur, "currentApplication");
            }
            if (app == null) {
                // system_server 里 getApplication 可能为 null，退回 system context
                app = (Context) XposedHelpers.callMethod(cur, "getSystemContext");
            }
            hookContext = app;
            return app;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 从 ContentProvider 读取配置，成功返回 true。 */
    private boolean loadFromProvider(Properties out) {
        try {
            Context ctx = context();
            if (ctx == null) {
                return false;
            }
            Cursor c = ctx.getContentResolver().query(ConfigProvider.URI, null, null, null, null);
            if (c == null) {
                return false;
            }
            Properties tmp = new Properties();
            while (c.moveToNext()) {
                String k = c.getString(0);
                String v = c.getString(1);
                if (k != null) {
                    tmp.setProperty(k, v == null ? "" : v);
                }
            }
            c.close();
            if (tmp.isEmpty()) {
                return false;
            }
            out.putAll(tmp);
            return true;
        } catch (Throwable t) {
            if (Const.DEBUG) {
                XposedBridge.log(Const.TAG + " [CFG] provider ERR: " + t);
            }
            return false;
        }
    }

    /** 从共享文件读取作为兜底。 */
    private void loadFromFile(Properties out) {
        try {
            java.io.File f = new java.io.File(SHARED_FILE);
            if (!f.exists()) {
                return;
            }
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f));
            String line;
            while ((line = r.readLine()) != null) {
                int i = line.indexOf('=');
                if (i > 0) {
                    String k = line.substring(0, i).trim();
                    String v = line.substring(i + 1).trim();
                    if (!out.containsKey(k)) { // provider 优先
                        out.setProperty(k, v);
                    }
                }
            }
            r.close();
        } catch (Throwable t) {
            if (Const.DEBUG) {
                XposedBridge.log(Const.TAG + " [CFG] file ERR: " + t);
            }
        }
    }

    private synchronized void reload() {
        long now = System.currentTimeMillis();
        if (lastLoad >= 0 && (now - lastLoad) < TTL_MS) {
            return;
        }
        lastLoad = now;
        Properties fresh = new Properties();
        boolean providerOk = loadFromProvider(fresh);
        loadFromFile(fresh); // 补缺：provider 没给出的键
        cache.clear();
        cache.putAll(fresh);
        if (Const.DEBUG && providerOk) {
            XposedBridge.log(Const.TAG + " [CFG] via provider targets=" + getRawTargets(fresh));
        }
    }

    private static String getRawTargets(Properties p) {
        String v = p.getProperty(Const.PREF_TARGET_APPS, "");
        return v.isEmpty() ? "0" : String.valueOf(v.split(",").length);
    }

    private String get(String key) {
        reload();
        return cache.getProperty(key);
    }

    public boolean isEnabled() {
        String v = get(Const.PREF_ENABLED);
        return v == null ? true : Boolean.parseBoolean(v);
    }

    public boolean blockHome() {
        String v = get(Const.PREF_BLOCK_HOME);
        return v == null ? true : Boolean.parseBoolean(v);
    }

    public boolean blockRecents() {
        String v = get(Const.PREF_BLOCK_RECENTS);
        return v == null ? true : Boolean.parseBoolean(v);
    }

    public boolean blockBack() {
        String v = get(Const.PREF_BLOCK_BACK);
        return v == null ? false : Boolean.parseBoolean(v);
    }

    public boolean volumeExit() {
        String v = get(Const.PREF_VOLUME_EXIT);
        return v == null ? true : Boolean.parseBoolean(v);
    }

    public Set<String> targetApps() {
        String v = get(Const.PREF_TARGET_APPS);
        if (v == null || v.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> s = new HashSet<String>();
        for (String x : v.split(",")) {
            String t = x.trim();
            if (!t.isEmpty()) {
                s.add(t);
            }
        }
        return s;
    }

    /** 供设置界面写入配置使用。 */
    public static android.content.SharedPreferences appPrefs(Context context) {
        return context.getSharedPreferences(Const.PREFS_NAME, Context.MODE_PRIVATE);
    }
}
