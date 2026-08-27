package online.opentransformers.apkextractor;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class AppEntry {
    final String label;
    final String packageName;
    final String versionName;
    final long versionCode;
    final boolean systemApp;
    final String sourceDir;
    final String[] splitSourceDirs;
    final long totalApkBytes;

    AppEntry(
            String label,
            String packageName,
            String versionName,
            long versionCode,
            boolean systemApp,
            String sourceDir,
            String[] splitSourceDirs) {
        this.label = label;
        this.packageName = packageName;
        this.versionName = versionName;
        this.versionCode = versionCode;
        this.systemApp = systemApp;
        this.sourceDir = sourceDir;
        this.splitSourceDirs = splitSourceDirs == null ? new String[0] : splitSourceDirs.clone();
        this.totalApkBytes = calculateTotalBytes();
    }

    int apkFileCount() {
        return sourceDir == null ? splitSourceDirs.length : 1 + splitSourceDirs.length;
    }

    List<String> apkPaths() {
        List<String> paths = new ArrayList<>();
        if (sourceDir != null && !sourceDir.trim().isEmpty()) {
            paths.add(sourceDir);
        }
        Collections.addAll(paths, splitSourceDirs);
        return paths;
    }

    private long calculateTotalBytes() {
        long total = 0L;
        for (String path : apkPaths()) {
            if (path != null) {
                File file = new File(path);
                if (file.isFile()) {
                    total += file.length();
                }
            }
        }
        return total;
    }
}
