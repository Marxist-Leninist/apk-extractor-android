package online.opentransformers.apkextractor;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

final class ApkExporter {
    private static final String APK_MIME = "application/vnd.android.package-archive";
    private static final int BUFFER_SIZE = 128 * 1024;

    interface ProgressListener {
        void onFileProgress(int completedFiles, int totalFiles, String currentFile);
    }

    static final class Result {
        final int fileCount;
        final long bytesCopied;
        final String outputName;

        Result(int fileCount, long bytesCopied, String outputName) {
            this.fileCount = fileCount;
            this.bytesCopied = bytesCopied;
            this.outputName = outputName;
        }
    }

    private ApkExporter() {}

    static Result export(
            Context context,
            AppEntry app,
            Uri treeUri,
            ProgressListener progressListener) throws IOException {
        if (treeUri == null || !DocumentsContract.isTreeUri(treeUri)) {
            throw new IOException("The selected export location is no longer valid. Choose the folder again.");
        }

        List<File> apkFiles = collectApkFiles(app);
        if (apkFiles.isEmpty()) {
            throw new FileNotFoundException("No readable APK files were found for " + app.label + ".");
        }

        ContentResolver resolver = context.getContentResolver();
        Uri rootDocument = DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri));

        String appName = FormatUtils.safeName(app.label, "app");
        String version = FormatUtils.safeName(app.versionName, String.valueOf(app.versionCode));
        String packageName = FormatUtils.safeName(app.packageName, "package");
        String stem = appName + "_" + version + "_" + packageName;

        if (apkFiles.size() == 1) {
            String outputName = stem + ".apk";
            Uri output = createDocument(resolver, rootDocument, APK_MIME, outputName);
            try {
                long copied = copyFile(resolver, apkFiles.get(0), output);
                notifyProgress(progressListener, 1, 1, outputName);
                return new Result(1, copied, outputName);
            } catch (IOException | RuntimeException error) {
                deleteQuietly(resolver, output);
                throw error;
            }
        }

        Uri outputDirectory = createDocument(
                resolver,
                rootDocument,
                DocumentsContract.Document.MIME_TYPE_DIR,
                stem);
        long totalCopied = 0L;
        try {
            for (int index = 0; index < apkFiles.size(); index++) {
                File source = apkFiles.get(index);
                String outputName = index == 0
                        ? "base.apk"
                        : FormatUtils.safeName(source.getName(), "split_" + index + ".apk");
                if (!outputName.toLowerCase(java.util.Locale.ROOT).endsWith(".apk")) {
                    outputName += ".apk";
                }
                Uri output = createDocument(resolver, outputDirectory, APK_MIME, outputName);
                try {
                    totalCopied += copyFile(resolver, source, output);
                } catch (IOException | RuntimeException error) {
                    deleteQuietly(resolver, output);
                    throw error;
                }
                notifyProgress(progressListener, index + 1, apkFiles.size(), outputName);
            }
            return new Result(apkFiles.size(), totalCopied, stem);
        } catch (IOException | RuntimeException error) {
            deleteQuietly(resolver, outputDirectory);
            throw error;
        }
    }

    private static List<File> collectApkFiles(AppEntry app) throws IOException {
        List<File> files = new ArrayList<>();
        if (app.sourceDir != null) {
            File base = new File(app.sourceDir);
            ensureReadable(base);
            files.add(base);
        }

        List<File> splits = new ArrayList<>();
        for (String path : app.splitSourceDirs) {
            if (path == null || path.trim().isEmpty()) {
                continue;
            }
            File split = new File(path);
            ensureReadable(split);
            splits.add(split);
        }
        Collections.sort(splits, new Comparator<File>() {
            @Override
            public int compare(File first, File second) {
                return String.CASE_INSENSITIVE_ORDER.compare(first.getName(), second.getName());
            }
        });
        files.addAll(splits);
        return files;
    }

    private static void ensureReadable(File file) throws IOException {
        if (!file.isFile()) {
            throw new FileNotFoundException("APK file is missing: " + file.getName());
        }
        if (!file.canRead()) {
            throw new IOException("Android did not allow this APK to be read: " + file.getName());
        }
    }

    private static Uri createDocument(
            ContentResolver resolver,
            Uri parent,
            String mimeType,
            String displayName) throws IOException {
        try {
            Uri created = DocumentsContract.createDocument(resolver, parent, mimeType, displayName);
            if (created == null) {
                throw new IOException("The storage provider could not create " + displayName + ".");
            }
            return created;
        } catch (FileNotFoundException | SecurityException error) {
            throw new IOException(
                    "Cannot write to the selected folder. Choose a local Downloads or Documents folder.",
                    error);
        }
    }

    private static long copyFile(ContentResolver resolver, File source, Uri destination) throws IOException {
        long copied = 0L;
        try (InputStream input = new BufferedInputStream(new FileInputStream(source), BUFFER_SIZE);
             OutputStream rawOutput = resolver.openOutputStream(destination, "w")) {
            if (rawOutput == null) {
                throw new IOException("The storage provider refused to open the destination file.");
            }
            try (OutputStream output = new BufferedOutputStream(rawOutput, BUFFER_SIZE)) {
                byte[] buffer = new byte[BUFFER_SIZE];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new InterruptedIOException("Extraction was cancelled.");
                    }
                    output.write(buffer, 0, count);
                    copied += count;
                }
                output.flush();
            }
        }
        if (source.length() > 0L && copied != source.length()) {
            throw new IOException("The APK copy was incomplete: " + source.getName());
        }
        return copied;
    }

    private static void notifyProgress(
            ProgressListener listener,
            int completed,
            int total,
            String currentFile) {
        if (listener != null) {
            listener.onFileProgress(completed, total, currentFile);
        }
    }

    private static void deleteQuietly(ContentResolver resolver, Uri uri) {
        if (uri == null) {
            return;
        }
        try {
            DocumentsContract.deleteDocument(resolver, uri);
        } catch (Exception ignored) {
            // Best-effort cleanup for providers that support deletion.
        }
    }
}
