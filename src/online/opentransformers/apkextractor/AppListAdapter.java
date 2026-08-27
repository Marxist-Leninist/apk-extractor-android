package online.opentransformers.apkextractor;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class AppListAdapter extends BaseAdapter {
    private static final int TEXT_PRIMARY = Color.rgb(24, 35, 55);
    private static final int TEXT_SECONDARY = Color.rgb(91, 105, 128);
    private static final int ACCENT = Color.rgb(39, 99, 235);

    private final Context context;
    private final PackageManager packageManager;
    private final List<AppEntry> allApps = new ArrayList<>();
    private final List<AppEntry> visibleApps = new ArrayList<>();
    private final LruCache<String, Drawable> iconCache = new LruCache<>(80);
    private String query = "";
    private boolean includeSystemApps;

    AppListAdapter(Context context, PackageManager packageManager) {
        this.context = context;
        this.packageManager = packageManager;
    }

    void setApps(List<AppEntry> apps) {
        allApps.clear();
        allApps.addAll(apps);
        applyFilter(query, includeSystemApps);
    }

    void applyFilter(String newQuery, boolean includeSystem) {
        query = FormatUtils.lower(newQuery).trim();
        includeSystemApps = includeSystem;
        visibleApps.clear();
        for (AppEntry app : allApps) {
            if (!includeSystemApps && app.systemApp) {
                continue;
            }
            if (!query.isEmpty()) {
                String label = FormatUtils.lower(app.label);
                String packageName = FormatUtils.lower(app.packageName);
                if (!label.contains(query) && !packageName.contains(query)) {
                    continue;
                }
            }
            visibleApps.add(app);
        }
        notifyDataSetChanged();
    }

    int totalCount() {
        return allApps.size();
    }

    int userAppCount() {
        int count = 0;
        for (AppEntry app : allApps) {
            if (!app.systemApp) {
                count++;
            }
        }
        return count;
    }

    @Override
    public int getCount() {
        return visibleApps.size();
    }

    @Override
    public AppEntry getItem(int position) {
        return visibleApps.get(position);
    }

    @Override
    public long getItemId(int position) {
        return getItem(position).packageName.hashCode();
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            holder = createRow();
            convertView = holder.outer;
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        AppEntry app = getItem(position);
        holder.label.setText(app.label);
        holder.packageName.setText(app.packageName);
        String type = app.systemApp ? "System" : "Installed";
        int count = app.apkFileCount();
        String files = count == 1 ? "1 APK" : count + " APKs";
        holder.details.setText(type + "  •  " + files + "  •  " + FormatUtils.fileSize(app.totalApkBytes));
        holder.version.setText("Version " + app.versionName + " (" + app.versionCode + ")  •  Tap to extract");
        holder.icon.setImageDrawable(loadIcon(app.packageName));
        holder.icon.setContentDescription(app.label + " icon");
        return convertView;
    }

    private Drawable loadIcon(String packageName) {
        Drawable cached = iconCache.get(packageName);
        if (cached != null) {
            return cached;
        }
        try {
            Drawable icon = packageManager.getApplicationIcon(packageName);
            iconCache.put(packageName, icon);
            return icon;
        } catch (PackageManager.NameNotFoundException error) {
            return context.getDrawable(android.R.drawable.sym_def_app_icon);
        }
    }

    private ViewHolder createRow() {
        FrameLayout outer = new FrameLayout(context);
        outer.setPadding(dp(4), dp(5), dp(4), dp(5));
        outer.setForeground(selectableBackground());

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.WHITE);
        background.setCornerRadius(dp(18));
        background.setStroke(dp(1), Color.rgb(225, 231, 241));
        card.setBackground(background);
        card.setElevation(dp(1));
        outer.addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        ImageView icon = new ImageView(context);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(54), dp(54));
        iconParams.setMarginEnd(dp(14));
        card.addView(icon, iconParams);

        LinearLayout textColumn = new LinearLayout(context);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        card.addView(textColumn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView label = new TextView(context);
        label.setTextColor(TEXT_PRIMARY);
        label.setTextSize(17);
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        textColumn.addView(label, matchWrap());

        TextView packageName = new TextView(context);
        packageName.setTextColor(TEXT_SECONDARY);
        packageName.setTextSize(12);
        packageName.setSingleLine(true);
        packageName.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams packageParams = matchWrap();
        packageParams.topMargin = dp(2);
        textColumn.addView(packageName, packageParams);

        TextView details = new TextView(context);
        details.setTextColor(ACCENT);
        details.setTextSize(12);
        details.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        LinearLayout.LayoutParams detailsParams = matchWrap();
        detailsParams.topMargin = dp(5);
        textColumn.addView(details, detailsParams);

        TextView version = new TextView(context);
        version.setTextColor(TEXT_SECONDARY);
        version.setTextSize(11);
        version.setSingleLine(true);
        version.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams versionParams = matchWrap();
        versionParams.topMargin = dp(2);
        textColumn.addView(version, versionParams);

        return new ViewHolder(outer, icon, label, packageName, details, version);
    }

    private Drawable selectableBackground() {
        android.util.TypedValue value = new android.util.TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        return context.getDrawable(value.resourceId);
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static final class ViewHolder {
        final FrameLayout outer;
        final ImageView icon;
        final TextView label;
        final TextView packageName;
        final TextView details;
        final TextView version;

        ViewHolder(
                FrameLayout outer,
                ImageView icon,
                TextView label,
                TextView packageName,
                TextView details,
                TextView version) {
            this.outer = outer;
            this.icon = icon;
            this.label = label;
            this.packageName = packageName;
            this.details = details;
            this.version = version;
        }
    }
}
