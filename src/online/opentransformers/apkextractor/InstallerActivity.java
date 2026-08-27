package online.opentransformers.apkextractor;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class InstallerActivity extends Activity {
    private static final int REQUEST_PICK_PACKAGE = 5101;
    private static final int REQUEST_UNKNOWN_SOURCES = 5102;
    private static final String ACTION_INSTALL_STATUS = "online.opentransformers.apkextractor.INSTALL_STATUS";

    private static final int BACKGROUND = Color.rgb(245, 248, 253);
    private static final int SURFACE = Color.WHITE;
    private static final int TEXT_PRIMARY = Color.rgb(24, 35, 55);
    private static final int TEXT_SECONDARY = Color.rgb(91, 105, 128);
    private static final int ACCENT = Color.rgb(39, 99, 235);

    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private Uri selectedUri;
    private String selectedName;
    private Button chooseButton;
    private Button installButton;
    private TextView selectedText;
    private TextView statusText;
    private ProgressBar progressBar;
    private volatile boolean installRunning;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureWindow();
        setContentView(buildInterface());
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQUEST_PICK_PACKAGE) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) {
                setStatus("File selection cancelled.");
                return;
            }
            Uri uri = data.getData();
            persistReadPermission(uri, data.getFlags());
            selectUri(uri);
            return;
        }

        if (requestCode == REQUEST_UNKNOWN_SOURCES) {
            if (Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls()) {
                startInstall();
            } else {
                setStatus("Android still has 'Allow from this source' turned off.");
            }
        }
    }

    private View buildInterface() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BACKGROUND);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        applySystemBarInsets(root);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(20), dp(20), dp(20), dp(20));
        hero.setBackground(roundedBackground(Color.rgb(231, 240, 255), Color.rgb(202, 219, 250), 22));
        root.addView(hero, matchWrap());

        TextView title = text("APK Installer", 29, TEXT_PRIMARY, true);
        hero.addView(title, matchWrap());

        TextView subtitle = text(
                "Install APK files and split bundles (.apks, .apkm, .xapk). No root needed.",
                14,
                TEXT_SECONDARY,
                false);
        LinearLayout.LayoutParams subtitleParams = matchWrap();
        subtitleParams.topMargin = dp(5);
        hero.addView(subtitle, subtitleParams);

        TextView note = text(
                "Android still shows its own install confirmation. This app handles the file and split-package work for you.",
                12,
                TEXT_SECONDARY,
                false);
        LinearLayout.LayoutParams noteParams = matchWrap();
        noteParams.topMargin = dp(10);
        hero.addView(note, noteParams);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(18), dp(18), dp(18));
        card.setBackground(roundedBackground(SURFACE, Color.rgb(220, 228, 240), 18));
        LinearLayout.LayoutParams cardParams = matchWrap();
        cardParams.topMargin = dp(14);
        root.addView(card, cardParams);

        chooseButton = button("Choose APK / APKS", ACCENT, Color.WHITE);
        chooseButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                choosePackage();
            }
        });
        card.addView(chooseButton, matchWrap());

        selectedText = text("No package selected", 14, TEXT_SECONDARY, false);
        selectedText.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        selectedText.setMaxLines(2);
        LinearLayout.LayoutParams selectedParams = matchWrap();
        selectedParams.topMargin = dp(12);
        card.addView(selectedText, selectedParams);

        installButton = button("Install", ACCENT, Color.WHITE);
        installButton.setEnabled(false);
        installButton.setAlpha(0.5f);
        installButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                requestInstall();
            }
        });
        LinearLayout.LayoutParams installParams = matchWrap();
        installParams.topMargin = dp(15);
        card.addView(installButton, installParams);

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams statusRowParams = matchWrap();
        statusRowParams.topMargin = dp(14);
        root.addView(statusRow, statusRowParams);

        progressBar = new ProgressBar(this);
        progressBar.setIndeterminate(true);
        progressBar.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
        progressBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(dp(24), dp(24));
        progressParams.setMarginEnd(dp(10));
        statusRow.addView(progressBar, progressParams);

        statusText = text("Choose an APK or split bundle to install.", 13, TEXT_SECONDARY, false);
        statusRow.addView(statusText, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f));

        Button extractorButton = button("Open APK Extractor", Color.rgb(230, 236, 246), TEXT_PRIMARY);
        extractorButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                startActivity(new Intent(InstallerActivity.this, MainActivity.class));
            }
        });
        LinearLayout.LayoutParams extractorParams = matchWrap();
        extractorParams.topMargin = dp(18);
        root.addView(extractorButton, extractorParams);

        return scroll;
    }

    private void choosePackage() {
        if (installRunning) {
            toast("Finish the current install first.");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/vnd.android.package-archive",
                "application/zip",
                "application/octet-stream"
        });
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, REQUEST_PICK_PACKAGE);
    }

    private void handleIntent(Intent intent) {
        if (intent == null) {
            return;
        }

        if (ACTION_INSTALL_STATUS.equals(intent.getAction())) {
            handleInstallStatus(intent);
            return;
        }

        Uri incoming = null;
        if (Intent.ACTION_VIEW.equals(intent.getAction())) {
            incoming = intent.getData();
        } else if (Intent.ACTION_SEND.equals(intent.getAction())) {
            incoming = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        }

        if (incoming != null) {
            selectUri(incoming);
        }
    }

    private void selectUri(Uri uri) {
        selectedUri = uri;
        selectedName = displayName(uri);
        if (TextUtils.isEmpty(selectedName)) {
            selectedName = "Selected package";
        }
        selectedText.setText(selectedName);
        installButton.setEnabled(true);
        installButton.setAlpha(1f);
        setStatus("Ready to install.");
    }

    private void persistReadPermission(Uri uri, int flags) {
        int persistFlags = flags & Intent.FLAG_GRANT_READ_URI_PERMISSION;
        if (persistFlags == 0) {
            return;
        }
        try {
            getContentResolver().takePersistableUriPermission(uri, persistFlags);
        } catch (SecurityException ignored) {
            // Some document providers only grant access for the current session.
        }
    }

    private void requestInstall() {
        if (selectedUri == null || installRunning) {
            return;
        }

        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            Intent settings = new Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName()));
            setStatus("Enable 'Allow from this source', then come back here.");
            startActivityForResult(settings, REQUEST_UNKNOWN_SOURCES);
            return;
        }

        startInstall();
    }

    private void startInstall() {
        if (selectedUri == null || installRunning) {
            return;
        }

        final Uri uri = selectedUri;
        final String name = selectedName == null ? "package.apk" : selectedName;
        installRunning = true;
        setBusy(true);
        setStatus("Preparing " + name + "…");

        worker.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    installPackage(uri, name);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            setStatus("Package prepared. Waiting for Android's install confirmation…");
                        }
                    });
                } catch (final Exception error) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            installRunning = false;
                            setBusy(false);
                            setStatus("Install failed: " + safeMessage(error));
                        }
                    });
                }
            }
        });
    }

    private void installPackage(Uri uri, String name) throws Exception {
        PackageInstaller installer = getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        if (Build.VERSION.SDK_INT >= 26) {
            params.setInstallReason(PackageManager.INSTALL_REASON_USER);
        }
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
        }

        int sessionId = installer.createSession(params);
        PackageInstaller.Session session = null;
        boolean committed = false;
        try {
            session = installer.openSession(sessionId);
            if (isBundle(uri, name)) {
                writeBundle(session, uri);
            } else {
                writeSingleApk(session, uri);
            }

            Intent callback = new Intent(this, InstallerActivity.class);
            callback.setAction(ACTION_INSTALL_STATUS);
            callback.setData(Uri.parse("apk-installer://session/" + sessionId));
            callback.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);

            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) {
                flags |= PendingIntent.FLAG_MUTABLE;
            }
            PendingIntent pendingIntent = PendingIntent.getActivity(this, sessionId, callback, flags);
            session.commit(pendingIntent.getIntentSender());
            committed = true;
        } finally {
            if (session != null) {
                if (!committed) {
                    try {
                        session.abandon();
                    } catch (Exception ignored) {
                    }
                }
                session.close();
            }
        }
    }

    private void writeSingleApk(PackageInstaller.Session session, Uri uri) throws IOException {
        InputStream input = null;
        OutputStream output = null;
        try {
            input = getContentResolver().openInputStream(uri);
            if (input == null) {
                throw new IOException("Cannot open the selected file");
            }
            output = session.openWrite("base.apk", 0, -1);
            copy(input, output);
            session.fsync(output);
        } finally {
            closeQuietly(output);
            closeQuietly(input);
        }
    }

    private void writeBundle(PackageInstaller.Session session, Uri uri) throws IOException {
        InputStream raw = null;
        ZipInputStream zip = null;
        int apkCount = 0;
        try {
            raw = getContentResolver().openInputStream(uri);
            if (raw == null) {
                throw new IOException("Cannot open the selected bundle");
            }
            zip = new ZipInputStream(new BufferedInputStream(raw));
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory() || !entry.getName().toLowerCase(Locale.ROOT).endsWith(".apk")) {
                    zip.closeEntry();
                    continue;
                }

                String sessionName = String.format(Locale.ROOT, "part-%03d.apk", apkCount);
                OutputStream output = null;
                try {
                    output = session.openWrite(sessionName, 0, -1);
                    copy(zip, output);
                    session.fsync(output);
                    apkCount++;
                } finally {
                    closeQuietly(output);
                    zip.closeEntry();
                }
            }
        } finally {
            closeQuietly(zip);
            if (zip == null) {
                closeQuietly(raw);
            }
        }

        if (apkCount == 0) {
            throw new IOException("This bundle contains no APK files");
        }
    }

    private boolean isBundle(Uri uri, String name) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".apks") || lower.endsWith(".apkm") || lower.endsWith(".xapk") || lower.endsWith(".zip")) {
            return true;
        }
        String type = getContentResolver().getType(uri);
        return "application/zip".equals(type);
    }

    private void handleInstallStatus(Intent intent) {
        int status = intent.getIntExtra(
                PackageInstaller.EXTRA_STATUS,
                PackageInstaller.STATUS_FAILURE);
        String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirmation = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirmation != null) {
                setStatus("Confirm the install in Android's system installer.");
                try {
                    startActivity(confirmation);
                } catch (Exception error) {
                    installRunning = false;
                    setBusy(false);
                    setStatus("Could not open Android's install confirmation: " + safeMessage(error));
                }
            }
            return;
        }

        installRunning = false;
        setBusy(false);
        if (status == PackageInstaller.STATUS_SUCCESS) {
            setStatus("Installed successfully.");
            toast("App installed");
        } else if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
            setStatus("Install cancelled.");
        } else {
            if (TextUtils.isEmpty(message)) {
                message = "Android returned status " + status;
            }
            setStatus("Install failed: " + message);
        }
    }

    private String displayName(Uri uri) {
        if (uri == null) {
            return null;
        }
        if (ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            Cursor cursor = null;
            try {
                cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
                if (cursor != null && cursor.moveToFirst()) {
                    int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (index >= 0) {
                        return cursor.getString(index);
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (cursor != null) {
                    cursor.close();
                }
            }
        }
        return uri.getLastPathSegment();
    }

    private static void copy(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[128 * 1024];
        int read;
        while ((read = input.read(buffer)) != -1) {
            output.write(buffer, 0, read);
        }
        output.flush();
    }

    private void setBusy(boolean busy) {
        progressBar.setVisibility(busy ? View.VISIBLE : View.GONE);
        chooseButton.setEnabled(!busy);
        installButton.setEnabled(!busy && selectedUri != null);
        chooseButton.setAlpha(busy ? 0.55f : 1f);
        installButton.setAlpha((!busy && selectedUri != null) ? 1f : 0.5f);
    }

    private void setStatus(String status) {
        statusText.setText(status);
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
        final int horizontal = dp(14);
        final int top = dp(12);
        final int bottom = dp(12);
        root.setPadding(horizontal, top, horizontal, bottom);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                int leftInset = insets.getSystemWindowInsetLeft();
                int topInset = insets.getSystemWindowInsetTop();
                int rightInset = insets.getSystemWindowInsetRight();
                int bottomInset = insets.getSystemWindowInsetBottom();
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

    private Button button(String label, int background, int foreground) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(16);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setTextColor(foreground);
        button.setBackgroundTintList(ColorStateList.valueOf(background));
        button.setMinHeight(dp(52));
        return button;
    }

    private TextView text(String value, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        return view;
    }

    private GradientDrawable roundedBackground(int fillColor, int strokeColor, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fillColor);
        drawable.setCornerRadius(dp(radiusDp));
        drawable.setStroke(dp(1), strokeColor);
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

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (IOException ignored) {
        }
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        return TextUtils.isEmpty(message) ? error.getClass().getSimpleName() : message;
    }
}
