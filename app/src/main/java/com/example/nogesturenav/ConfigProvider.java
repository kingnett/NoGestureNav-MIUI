package com.example.nogesturenav;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.util.Log;

import java.util.Set;

/**
 * 跨进程配置提供者。
 *
 * <p>system_server 受 SELinux 限制，无法读取 /data/local/tmp 下由 App 创建的文件，
 * 也无法读取本模块私有目录的 SharedPreferences。改用 exported ContentProvider，
 * Hook 侧（Launcher / system_server / SystemUI）通过 Binder query 读取配置，
 * 完全绕开文件系统的 SELinux 限制。</p>
 */
public final class ConfigProvider extends ContentProvider {

    public static final String AUTHORITY = "com.example.nogesturenav.config";
    public static final Uri URI = Uri.parse("content://" + AUTHORITY + "/config");

    private static final String COL_KEY = "key";
    private static final String COL_VAL = "value";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        MatrixCursor cursor = new MatrixCursor(new String[]{COL_KEY, COL_VAL});
        try {
            SharedPreferences p = getContext().getSharedPreferences(
                    Const.PREFS_NAME, Context.MODE_PRIVATE);
            add(cursor, Const.PREF_ENABLED, String.valueOf(p.getBoolean(Const.PREF_ENABLED, true)));
            add(cursor, Const.PREF_BLOCK_HOME, String.valueOf(p.getBoolean(Const.PREF_BLOCK_HOME, true)));
            add(cursor, Const.PREF_BLOCK_RECENTS, String.valueOf(p.getBoolean(Const.PREF_BLOCK_RECENTS, true)));
            add(cursor, Const.PREF_BLOCK_BACK, String.valueOf(p.getBoolean(Const.PREF_BLOCK_BACK, false)));
            add(cursor, Const.PREF_VOLUME_EXIT, String.valueOf(p.getBoolean(Const.PREF_VOLUME_EXIT, true)));

            StringBuilder sb = new StringBuilder();
            Set<String> targets = p.getStringSet(Const.PREF_TARGET_APPS, null);
            if (targets != null) {
                boolean first = true;
                for (String t : targets) {
                    if (!first) sb.append(',');
                    sb.append(t);
                    first = false;
                }
            }
            add(cursor, Const.PREF_TARGET_APPS, sb.toString());
        } catch (Throwable t) {
            Log.e(Const.TAG, "ConfigProvider.query: " + t);
        }
        return cursor;
    }

    private static void add(MatrixCursor c, String key, String value) {
        c.addRow(new Object[]{key, value == null ? "" : value});
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.item/nogesturenav_config";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
