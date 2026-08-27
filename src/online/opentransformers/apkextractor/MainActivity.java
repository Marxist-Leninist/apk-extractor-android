package online.opentransformers.apkextractor;

import android.annotation.TargetApi;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MainActivity extends Activity {
    private static final int REQUEST_EXPORT_TREE = 4701;
    private static final String PREFS = "apk_extractor_preferences";
    private static final String PREF_TREE_URI = "export_tree_uri";

    private static final int BACKGROUND = Color.rgb(245, 248, 253);
    private static final int SURFACE = Color.WHITE;
    private static final int TEXT_PRIMARY = Color.rgb(24, 35, 55);
    private static final int TEXT_SECONDARY = Color.rgb(91, 105, 128);
    private static final int ACCENT = Color.rgb(39, 99, 235);
    private static final int ACCENT_DARK = Color.rgb(29, 78, 216);

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicBoolean exportRunning = new AtomicBoolean(false);

    private PackageManager packageManager;
    private AppListAdapter adapter;
    private Uri exportTreeUri;
    private AppEntry pendingExport;
    private volatile boolean destroyed;

    private Button folderButton;
    private TextView folderText;
    private EditText searchInput;
    private CheckBox systemAppsCheck;
    private TextView countText;
    private TextView statusText;
    private ProgressBar progressBar;
    private ListView appList;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureWindow();
        packageManager = getPackageManager();
        adapter = new AppListAdapter(this, packageManager);
        setContentView(buildInterface());
        restoreExportFolder();
        loadApplications();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        worker.shutdownNow();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_EXPORT_TREE) {
            return;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            pendingExport = null;
            setStatus("Folder selection cancelled.", false);
            return;
        }

        Uri selected = data.getData();
        int returnedFlags = data.getFlags();
        if ((returnedFlags & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == 0) {
            pendingExport = null;
            toast("That folder provider did not grant write access.");
            setStatus("Choose a writable Downloads or Documents folder.", false);
            return;
        }

        int persistFlags = returnedFlags
                & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        boolean persisted = false;
        try {
            getContentResolver().takePersistableUriPermission(selected, persistFlags);
            persisted = true;
        } catch (SecurityException ignored) {
            // A few document providers grant access only for the current app session.
        }

        exportTreeUri = selected;
        if (persisted) {
            getSharedPreferences(PREFS, MODE_PRIVATE)
                    .edit()
                    .putString(PREF_TREE_URI, selected.toString())
                    .apply();
        } else {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove(PREF_TREE_URI).apply();
        }
        updateFolderUi();

        AppEntry queued = pendingExport;
        pendingExport = null;
        if (queued != null) {
            startExport(queued);
        } else {
            setStatus("Export folder ready. Tap an app to extract it.", false);
        }
    }

    private View buildInterface() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BACKGROUND);
        applySystemBarInsets(root);

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(18), dp(17), dp(18), dp(17));
        GradientDrawable heroBackground = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(231, 240, 255), Color.rgb(239, 246, 255)});
        heroBackground.setCornerRadius(dp(22));
        heroBackground.setStroke(dp(1), Color.rgb(202, 219, 250));
        hero.setBackground(heroBackground);
        root.addView(hero, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        hero.addView(titleRow, matchWrap());

        ImageView logo = new ImageView(this);
        logo.setImageResource(online.opentransformers.apkextractor.R.drawable.ic_launcher);
        logo.setContentDescription("APK Extractor");
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams(dp(54), dp(54));
        logoParams.setMarginEnd(dp(13));
        titleRow.addView(logo, logoParams);

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        titleRow.addView(heading, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = text("APK Extractor", 27, TEXT_PRIMARY, true);
        heading.addView(title, matchWrap());

        TextView subtitle = text(
                "Back up installed apps, including split APKs. No root needed.",
                13,
                TEXT_SECONDARY,
                false);
        LinearLayout.LayoutParams subtitleParams = matchWrap();
        subtitleParams.topMargin = dp(2);
        heading.addView(subtitle, subtitleParams);

        folderButton = new Button(this);
        folderButton.setText("Choose export folder");
        folderButton.setAllCaps(false);
        folderButton.setTextSize(15);
        folderButton.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        folderButton.setTextColor(Color.WHITE);
        folderButton.setBackgroundTintList(ColorStateList.valueOf(ACCENT));
        folderButton.setMinHeight(dp(50));
        folderButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                chooseExportFolder();
            }
        });
        LinearLayout.LayoutParams buttonParams = matchWrap();
        buttonParams.topMargin = dp(15);
        hero.addView(folderButton, buttonParams);

        folderText = text("No export folder selected", 12, TEXT_SECONDARY, false);
        folderText.setGravity(Gravity.CENTER_HORIZONTAL);
        folderText.setSingleLine(true);
        folderText.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams folderParams = matchWrap();
        folderParams.topMargin = dp(5);
        hero.addView(folderText, folderParams);

        searchInput = new EditText(this);
        searchInput.setHint("Search apps or package names");
        searchInput.setSingleLine(true);
        searchInput.setTextSize(16);
        searchInput.setTextColor(TEXT_PRIMARY);
        searchInput.setHintTextColor(Color.rgb(123, 137, 159));
        searchInput.setCompoundDrawablesWithIntrinsicBounds(
                android.R.drawable.ic_menu_search,
                0,
                0,
                0);
        searchInput.setCompoundDrawablePadding(dp(9));
        searchInput.setPadding(dp(12), dp(8), dp(12), dp(8));
        searchInput.setBackground(roundedBackground(SURFACE, Color.rgb(220, 228, 240), 16));
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                applyCurrentFilter();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        LinearLayout.LayoutParams searchParams = matchWrap();
        searchParams.topMargin = dp(13);
        root.addView(searchInput, searchParams);

        LinearLayout filterRow = new LinearLayout(this);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        filterRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams filterParams = matchWrap();
        filterParams.topMargin = dp(4);
        root.addView(filterRow, filterParams);

        systemAppsCheck = new CheckBox(this);
        systemAppsCheck.setText("Include system apps");
        systemAppsCheck.setTextColor(TEXT_SECONDARY);
        systemAppsCheck.setTextSize(13);
        systemAppsCheck.setButtonTintList(new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[]{}
                },
                new int[]{ACCENT, Color.rgb(135, 148, 168)}));
        systemAppsCheck.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                applyCurrentFilter();
            }
        });
        filterRow.addView(systemAppsCheck, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f));

        countText = text("Scanning…", 12, TEXT_SECONDARY, true);
        countText.setGravity(Gravity.END);
        filterRow.addView(countText, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f));

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setPadding(dp(5), dp(5), dp(5), dp(5));
        LinearLayout.LayoutParams statusParams = matchWrap();
        statusParams.topMargin = dp(1);
        root.addView(statusRow, statusParams);

        progressBar = new ProgressBar(this);
        progressBar.setIndeterminate(true);
        progressBar.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(dp(22), dp(22));
        progressParams.setMarginEnd(dp(9));
        statusRow.addView(progressBar, progressParams);

        statusText = text("Scanning installed applications…", 13, TEXT_SECONDARY, false);
        statusRow.addView(statusText, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f));

        FrameLayout listContainer = new FrameLayout(this);
        LinearLayout.LayoutParams listContainerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f);
        root.addView(listContainer, listContainerParams);

        appList = new ListView(this);
        appList.setAdapter(adapter);
        appList.setDivider(null);
        appList.setDividerHeight(0);
        appList.setClipToPadding(false);
        appList.setPadding(0, dp(2), 0, dp(8));
        appList.setSelector(android.R.color.transparent);
        appList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                requestExport(adapter.getItem(position));
            }
        });
        appList.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                AppEntry app = adapter.getItem(position);
                ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(ClipData.newPlainText("Package name", app.packageName));
                toast("Copied " + app.packageName);
                return true;
            }
        });
        listContainer.addView(appList, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        TextView empty = text("No apps match this search.", 15, TEXT_SECONDARY, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(20), dp(40), dp(20), dp(40));
        listContainer.addView(empty, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        appList.setEmptyView(empty);

        return root;
    }

    private void configureWindow() {
        getWindow().setStatusBarColor(BACKGROUND);
        getWindow().setNavigationBarColor(BACKGROUND);
        int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= 26) {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        getWindow().getDecorView().setSystemUiVisibility(flags);
        if (Build.VERSION.SDK_INT >= 29) {
            getWindow().setNavigationBarContrastEnforced(false);
        }
    }

    private void applySystemBarInsets(final View root) {
        final int horizontal = dp(13);
        final int top = dp(11);
        final int bottom = dp(7);
        root.setPadding(horizontal, top, horizontal, bottom);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                int leftInset;
                int topInset;
                int rightInset;
                int bottomInset;
                if (Build.VERSION.SDK_INT >= 30) {
                    int[] values = Api30.systemBarInsets(insets);
                    leftInset = values[0];
                    topInset = values[1];
                    rightInset = values[2];
                    bottomInset = values[3];
                } else {
                    leftInset = insets.getSystemWindowInsetLeft();
                    topInset = insets.getSystemWindowInsetTop();
                    rightInset = insets.getSystemWindowInsetRight();
                    bottomInset = insets.getSystemWindowInsetBottom();
                }
                view.setPadding(
                        horizontal + leftInset,
                        top + topInset,
                        horizontal + rightInset,
                        bottom + bottomInset);
                return insets;
            }
        });
        root.requestApplyInsets();
    }

    private void restoreExportFolder() {
        SharedPreferences preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        String stored = preferences.getString(PREF_TREE_URI, null);
        if (stored != null) {
            Uri candidate = Uri.parse(stored);
            if (hasPersistedWritePermission(candidate)) {
                exportTreeUri = candidate;
            } else {
                preferences.edit().remove(PREF_TREE_URI).apply();
            }
        }
        updateFolderUi();
    }

    private boolean hasPersistedWritePermission(Uri uri) {
        for (android.content.UriPermission permission : getContentResolver().getPersistedUriPermissions()) {
            if (permission.isWritePermission() && uri.equals(permission.getUri())) {
                return true;
            }
        }
        return false;
    }

    private void updateFolderUi() {
        if (exportTreeUri == null) {
            folderButton.setText("Choose export folder");
            folderText.setText("No export folder selected");
        } else {
            folderButton.setText("Change export folder");
            folderText.setText("Saving to: " + FormatUtils.treeLabel(exportTreeUri));
        }
    }

    private void chooseExportFolder() {
        if (exportRunning.get()) {
            toast("Finish the current extraction first.");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        if (Build.VERSION.SDK_INT >= 26 && exportTreeUri != null) {
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, exportTreeUri);
        }
        startActivityForResult(intent, REQUEST_EXPORT_TREE);
    }

    private void loadApplications() {
        setStatus("Scanning installed applications…", true);
        worker.execute(new Runnable() {
            @Override
            public void run() {
                final List<AppEntry> entries = new ArrayList<>();
                try {
                    List<ApplicationInfo> applications = getVisibleApplications(packageManager);
                    for (ApplicationInfo info : applications) {
                        if (Thread.currentThread().isInterrupted()) {
                            return;
                        }
                        String packageName = info.packageName;
                        CharSequence loadedLabel = info.loadLabel(packageManager);
                        String label = loadedLabel == null || loadedLabel.toString().trim().isEmpty()
                                ? packageName
                                : loadedLabel.toString().trim();
                        String versionName = "unknown";
                        long versionCode = 0L;
                        try {
                            PackageInfo packageInfo = getPackageInfo(packageManager, packageName);
                            if (packageInfo.versionName != null && !packageInfo.versionName.trim().isEmpty()) {
                                versionName = packageInfo.versionName.trim();
                            }
                            versionCode = Build.VERSION.SDK_INT >= 28
                                    ? Api28.longVersionCode(packageInfo)
                                    : packageInfo.versionCode;
                        } catch (PackageManager.NameNotFoundException ignored) {
                            // The package can disappear while the list is being scanned.
                        }
                        boolean system = (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                        entries.add(new AppEntry(
                                label,
                                packageName,
                                versionName,
                                versionCode,
                                system,
                                info.sourceDir,
                                info.splitSourceDirs));
                    }

                    final Collator collator = Collator.getInstance(Locale.getDefault());
                    Collections.sort(entries, new Comparator<AppEntry>() {
                        @Override
                        public int compare(AppEntry first, AppEntry second) {
                            int labelOrder = collator.compare(first.label, second.label);
                            if (labelOrder != 0) {
                                return labelOrder;
                            }
                            return first.packageName.compareToIgnoreCase(second.packageName);
                        }
                    });
                    postToUi(new Runnable() {
                        @Override
                        public void run() {
                            adapter.setApps(entries);
                            applyCurrentFilter();
                            setStatus("Tap an app to extract its APK files.", false);
                        }
                    });
                } catch (final RuntimeException error) {
                    postToUi(new Runnable() {
                        @Override
                        public void run() {
                            setStatus("Could not read the installed-app list: " + readableError(error), false);
                        }
                    });
                }
            }
        });
    }

    private void applyCurrentFilter() {
        if (adapter == null || searchInput == null || systemAppsCheck == null) {
            return;
        }
        adapter.applyFilter(searchInput.getText().toString(), systemAppsCheck.isChecked());
        if (adapter.totalCount() == 0) {
            countText.setText("Scanning…");
            return;
        }
        int shown = adapter.getCount();
        int available = systemAppsCheck.isChecked() ? adapter.totalCount() : adapter.userAppCount();
        countText.setText(shown == available
                ? shown + (shown == 1 ? " app" : " apps")
                : shown + " of " + available);
    }

    private void requestExport(AppEntry app) {
        if (exportRunning.get()) {
            toast("One extraction is already running.");
            return;
        }
        if (exportTreeUri == null) {
            pendingExport = app;
            setStatus("Choose an export folder for " + app.label + ".", false);
            chooseExportFolder();
            return;
        }
        startExport(app);
    }

    private void startExport(final AppEntry app) {
        if (!exportRunning.compareAndSet(false, true)) {
            toast("One extraction is already running.");
            return;
        }
        setControlsEnabled(false);
        setStatus("Extracting " + app.label + "…", true);
        worker.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final ApkExporter.Result result = ApkExporter.export(
                            MainActivity.this,
                            app,
                            exportTreeUri,
                            new ApkExporter.ProgressListener() {
                                @Override
                                public void onFileProgress(
                                        final int completedFiles,
                                        final int totalFiles,
                                        final String currentFile) {
                                    postToUi(new Runnable() {
                                        @Override
                                        public void run() {
                                            setStatus(
                                                    "Extracting " + app.label + ": "
                                                            + completedFiles + "/" + totalFiles
                                                            + "  " + currentFile,
                                                    true);
                                        }
                                    });
                                }
                            });
                    postToUi(new Runnable() {
                        @Override
                        public void run() {
                            exportRunning.set(false);
                            setControlsEnabled(true);
                            String files = result.fileCount == 1
                                    ? "1 APK"
                                    : result.fileCount + " APKs";
                            setStatus(
                                    "Extracted " + files + " (" + FormatUtils.fileSize(result.bytesCopied)
                                            + ") to " + result.outputName + ".",
                                    false);
                            toast(app.label + " extracted successfully");
                        }
                    });
                } catch (final Exception error) {
                    postToUi(new Runnable() {
                        @Override
                        public void run() {
                            exportRunning.set(false);
                            setControlsEnabled(true);
                            setStatus("Extraction failed: " + readableError(error), false);
                            toast("Could not extract " + app.label);
                        }
                    });
                }
            }
        });
    }

    private void setControlsEnabled(boolean enabled) {
        folderButton.setEnabled(enabled);
        searchInput.setEnabled(enabled);
        systemAppsCheck.setEnabled(enabled);
        appList.setEnabled(enabled);
    }

    private void setStatus(String message, boolean busy) {
        statusText.setText(message);
        progressBar.setVisibility(busy ? View.VISIBLE : View.GONE);
    }

    private void postToUi(final Runnable action) {
        if (destroyed) {
            return;
        }
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!destroyed && !isFinishing()) {
                    action.run();
                }
            }
        });
    }

    private String readableError(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return error.getClass().getSimpleName();
        }
        return message.trim();
    }

    private TextView text(String value, int sizeSp, int colour, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(colour);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        return view;
    }

    private GradientDrawable roundedBackground(int fill, int stroke, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radiusDp));
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @SuppressWarnings("deprecation")
    private static List<ApplicationInfo> getVisibleApplications(PackageManager manager) {
        if (Build.VERSION.SDK_INT >= 33) {
            return Api33.installedApplications(manager);
        }
        return manager.getInstalledApplications(0);
    }

    @SuppressWarnings("deprecation")
    private static PackageInfo getPackageInfo(PackageManager manager, String packageName)
            throws PackageManager.NameNotFoundException {
        if (Build.VERSION.SDK_INT >= 33) {
            return Api33.packageInfo(manager, packageName);
        }
        return manager.getPackageInfo(packageName, 0);
    }

    @TargetApi(28)
    private static final class Api28 {
        static long longVersionCode(PackageInfo packageInfo) {
            return packageInfo.getLongVersionCode();
        }
    }

    @TargetApi(30)
    private static final class Api30 {
        static int[] systemBarInsets(WindowInsets insets) {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            return new int[]{bars.left, bars.top, bars.right, bars.bottom};
        }
    }

    @TargetApi(33)
    private static final class Api33 {
        static List<ApplicationInfo> installedApplications(PackageManager manager) {
            return manager.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0));
        }

        static PackageInfo packageInfo(PackageManager manager, String packageName)
                throws PackageManager.NameNotFoundException {
            return manager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0));
        }
    }
}
