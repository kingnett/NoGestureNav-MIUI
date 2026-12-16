package com.example.nogesturenav;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 应用列表适配器：展示所有已安装 App，支持勾选与搜索过滤。
 */
public class AppListAdapter extends BaseAdapter {

    static class AppEntry {
        String label;
        String pkg;
        Drawable icon;
        boolean selected;
    }

    private final Context ctx;
    private final PackageManager pm;
    private final List<AppEntry> all = new ArrayList<AppEntry>();
    private final List<AppEntry> shown = new ArrayList<AppEntry>();
    private final Set<String> selectedPkgs;

    AppListAdapter(Context context, Set<String> selectedPkgs) {
        this.ctx = context;
        this.pm = context.getPackageManager();
        this.selectedPkgs = new HashSet<String>(selectedPkgs);
        loadApps();
        filter("");
    }

    private void loadApps() {
        List<ApplicationInfo> infos;
        try {
            infos = pm.getInstalledApplications(PackageManager.GET_META_DATA);
        } catch (Throwable t) {
            infos = new ArrayList<ApplicationInfo>();
        }
        String self = ctx.getPackageName();
        for (ApplicationInfo info : infos) {
            // 单个应用信息加载失败不能中断整个列表，否则后面的应用全部丢失
            if (info == null || info.packageName == null) {
                continue;
            }
            if (self.equals(info.packageName)) {
                continue; // 不显示模块自身
            }
            AppEntry e = new AppEntry();
            e.pkg = info.packageName;
            try {
                CharSequence label = info.loadLabel(pm);
                e.label = (label == null || label.length() == 0) ? e.pkg : label.toString();
            } catch (Throwable t) {
                e.label = e.pkg; // 名称加载失败则用包名兜底
            }
            try {
                e.icon = info.loadIcon(pm);
            } catch (Throwable t) {
                e.icon = null;
            }
            e.selected = selectedPkgs.contains(e.pkg);
            all.add(e);
        }
        Collections.sort(all, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });
    }

    void filter(String query) {
        shown.clear();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.getDefault());
        for (AppEntry e : all) {
            if (q.isEmpty()
                    || e.label.toLowerCase(Locale.getDefault()).contains(q)
                    || e.pkg.toLowerCase(Locale.getDefault()).contains(q)) {
                shown.add(e);
            }
        }
        notifyDataSetChanged();
    }

    void selectAll() {
        for (AppEntry e : shown) {
            e.selected = true;
            selectedPkgs.add(e.pkg);
        }
        notifyDataSetChanged();
    }

    Set<String> getSelectedPkgs() {
        return new HashSet<String>(selectedPkgs);
    }

    int selectedCount() {
        return selectedPkgs.size();
    }

    @Override
    public int getCount() {
        return shown.size();
    }

    @Override
    public Object getItem(int position) {
        return shown.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(final int position, View convertView, ViewGroup parent) {
        View v = convertView;
        ViewHolder h;
        if (v == null) {
            v = LayoutInflater.from(ctx).inflate(R.layout.item_app, parent, false);
            h = new ViewHolder();
            h.icon = (ImageView) v.findViewById(R.id.app_icon);
            h.name = (TextView) v.findViewById(R.id.app_name);
            h.pkg = (TextView) v.findViewById(R.id.app_pkg);
            h.check = (CheckBox) v.findViewById(R.id.app_check);
            v.setTag(h);
        } else {
            h = (ViewHolder) v.getTag();
        }
        final AppEntry e = shown.get(position);
        h.icon.setImageDrawable(e.icon);
        h.name.setText(e.label);
        h.pkg.setText(e.pkg);
        h.check.setChecked(e.selected);

        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                e.selected = !e.selected;
                if (e.selected) {
                    selectedPkgs.add(e.pkg);
                } else {
                    selectedPkgs.remove(e.pkg);
                }
                h.check.setChecked(e.selected);
                if (onSelectionChanged != null) {
                    onSelectionChanged.onChanged(selectedPkgs.size());
                }
            }
        });
        return v;
    }

    interface OnSelectionChanged {
        void onChanged(int count);
    }

    OnSelectionChanged onSelectionChanged;

    void setOnSelectionChanged(OnSelectionChanged cb) {
        this.onSelectionChanged = cb;
    }

    static class ViewHolder {
        ImageView icon;
        TextView name;
        TextView pkg;
        CheckBox check;
    }
}
