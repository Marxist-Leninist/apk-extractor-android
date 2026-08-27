package online.opentransformers.apkextractor;

import android.net.Uri;

import java.text.DecimalFormat;
import java.util.Locale;

final class FormatUtils {
    private FormatUtils() {}

    static String fileSize(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }
        final String[] units = {"KB", "MB", "GB", "TB"};
        double value = bytes;
        int unit = -1;
        do {
            value /= 1024.0;
            unit++;
        } while (value >= 1024.0 && unit < units.length - 1);
        DecimalFormat format = value >= 100 ? new DecimalFormat("0")
                : value >= 10 ? new DecimalFormat("0.0")
                : new DecimalFormat("0.00");
        return format.format(value) + " " + units[unit];
    }

    static String safeName(String value, String fallback) {
        String source = value == null ? "" : value.trim();
        String cleaned = source.replaceAll("[^A-Za-z0-9._-]+", "_")
                .replaceAll("_+", "_")
                .replaceAll("^[._-]+|[._-]+$", "");
        if (cleaned.isEmpty()) {
            cleaned = fallback;
        }
        if (cleaned.length() > 96) {
            cleaned = cleaned.substring(0, 96);
        }
        return cleaned;
    }

    static String treeLabel(Uri uri) {
        if (uri == null) {
            return "No export folder selected";
        }
        String last = uri.getLastPathSegment();
        if (last == null || last.trim().isEmpty()) {
            return uri.toString();
        }
        String decoded = Uri.decode(last);
        int colon = decoded.indexOf(':');
        if (colon >= 0 && colon + 1 < decoded.length()) {
            decoded = decoded.substring(colon + 1);
        }
        decoded = decoded.replace("/", " › ");
        if (decoded.trim().isEmpty()) {
            return "Selected storage folder";
        }
        return decoded;
    }

    static String lower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }
}
