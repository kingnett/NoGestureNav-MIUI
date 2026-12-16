package com.example.nogesturenav;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Set;

/**
 * 模块设置界面：选择要禁用手势的 App、手势类型、音量退出开关，并保存配置。
 */
public class SettingsActivity extends Activity {

    private AppListAdapter adapter;
    private CheckBox cbEnable, cbHome, cbRecents, cbBack, cbVolume;
    private TextView tvCount;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        SharedPreferences prefs = ConfigStore.appPrefs(this);
        Set<String> selected = prefs.getStringSet(Const.PREF_TARGET_APPS,
                java.util.Collections.<String>emptySet());

        cbEnable = (CheckBox) findViewById(R.id.cb_enable);
        cbHome = (CheckBox) findViewById(R.id.cb_home);
        cbRecents = (CheckBox) findViewById(R.id.cb_recents);
        cbBack = (CheckBox) findViewById(R.id.cb_back);
        cbVolume = (CheckBox) findViewById(R.id.cb_volume);
        tvCount = (TextView) findViewById(R.id.tv_count);

        cbEnable.setChecked(prefs.getBoolean(Const.PREF_ENABLED, true));
        cbHome.setChecked(prefs.getBoolean(Const.PREF_BLOCK_HOME, true));
        cbRecents.setChecked(prefs.getBoolean(Const.PREF_BLOCK_RECENTS, true));
        cbBack.setChecked(prefs.getBoolean(Const.PREF_BLOCK_BACK, false));
        cbVolume.setChecked(prefs.getBoolean(Const.PREF_VOLUME_EXIT, true));

        adapter = new AppListAdapter(this, selected);
        adapter.setOnSelectionChanged(new AppListAdapter.OnSelectionChanged() {
            @Override
            public void onChanged(int count) {
                updateCount(count);
            }
        });
        ListView list = (ListView) findViewById(R.id.list_apps);
        list.setAdapter(adapter);
        updateCount(adapter.selectedCount());

        EditText search = (EditText) findViewById(R.id.et_search);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                adapter.filter(s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        Button btnAll = (Button) findViewById(R.id.btn_select_all);
        btnAll.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                adapter.selectAll();
                updateCount(adapter.selectedCount());
            }
        });

        Button btnSave = (Button) findViewById(R.id.btn_save);
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                save();
            }
        });
    }

    private void updateCount(int count) {
        tvCount.setText("已选择 " + count + " 个应用");
    }

    private void save() {
        SharedPreferences prefs = ConfigStore.appPrefs(this);
        SharedPreferences.Editor ed = prefs.edit();
        ed.putBoolean(Const.PREF_ENABLED, cbEnable.isChecked());
        ed.putBoolean(Const.PREF_BLOCK_HOME, cbHome.isChecked());
        ed.putBoolean(Const.PREF_BLOCK_RECENTS, cbRecents.isChecked());
        ed.putBoolean(Const.PREF_BLOCK_BACK, cbBack.isChecked());
        ed.putBoolean(Const.PREF_VOLUME_EXIT, cbVolume.isChecked());
        ed.putStringSet(Const.PREF_TARGET_APPS, adapter.getSelectedPkgs());
        ed.commit();

        // 写到全局可读的共享文件，供 Launcher / system_server 进程读取
        boolean ok = writeSharedConfig();
        makePrefsWorldReadable();

        String msg = ok ? "已保存，共 " + adapter.selectedCount() + " 个应用"
                : "保存失败：无法写共享配置（请检查模块权限）";
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    /**
     * 把配置写到 /data/local/tmp/nogesturenav_config（全局可读），
     * Hook 侧 ConfigStore 直接读这个文件，绕开 XSharedPreferences 在 Android 11+ 的限制。
     */
    private boolean writeSharedConfig() {
        FileOutputStream fos = null;
        try {
            StringBuilder sb = new StringBuilder();
            sb.append(Const.PREF_ENABLED).append('=').append(cbEnable.isChecked()).append('\n');
            sb.append(Const.PREF_BLOCK_HOME).append('=').append(cbHome.isChecked()).append('\n');
            sb.append(Const.PREF_BLOCK_RECENTS).append('=').append(cbRecents.isChecked()).append('\n');
            sb.append(Const.PREF_BLOCK_BACK).append('=').append(cbBack.isChecked()).append('\n');
            sb.append(Const.PREF_VOLUME_EXIT).append('=').append(cbVolume.isChecked()).append('\n');
            sb.append(Const.PREF_TARGET_APPS).append('=');
            Set<String> sel = adapter.getSelectedPkgs();
            boolean first = true;
            for (String pkg : sel) {
                if (!first) sb.append(',');
                sb.append(pkg);
                first = false;
            }
            sb.append('\n');

            File f = new File("/data/local/tmp/nogesturenav_config");
            fos = new FileOutputStream(f, false);
            fos.write(sb.toString().getBytes("UTF-8"));
            fos.flush();
            fos.close();
            fos = null;
            // 全局可读
            Runtime.getRuntime().exec("chmod 0666 " + f.getAbsolutePath()).waitFor();
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            if (fos != null) {
                try { fos.close(); } catch (Throwable ignored) {}
            }
        }
    }

    /** 把 config.xml 权限设为 0644，作为额外兜底。 */
    private void makePrefsWorldReadable() {
        try {
            File dir = new File(getApplicationInfo().dataDir, "shared_prefs");
            File f = new File(dir, Const.PREFS_NAME + ".xml");
            if (f.exists()) {
                Runtime.getRuntime().exec("chmod 0644 " + f.getAbsolutePath()).waitFor();
            }
        } catch (Throwable ignored) {
        }
    }
}
