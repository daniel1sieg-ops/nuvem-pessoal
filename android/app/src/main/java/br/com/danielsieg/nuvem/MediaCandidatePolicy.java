package br.com.danielsieg.nuvem;

import java.util.Locale;

/** Pure policy shared by the MediaStore scanner and unit tests. */
final class MediaCandidatePolicy {
    private MediaCandidatePolicy() {}

    static boolean isCameraPath(String path) {
        if (path == null) return false;
        String normalized = path.replace('\\', '/').toLowerCase(Locale.ROOT);
        return normalized.equals("dcim/camera/")
                || normalized.startsWith("dcim/camera/")
                || normalized.endsWith("/dcim/camera/")
                || normalized.contains("/dcim/camera/");
    }

    static boolean isNewCapture(long dateAddedSeconds, long dateTakenMillis, long enabledAtMillis) {
        if (dateAddedSeconds * 1000L < enabledAtMillis) return false;
        return dateTakenMillis <= 0L || dateTakenMillis >= enabledAtMillis;
    }
}
