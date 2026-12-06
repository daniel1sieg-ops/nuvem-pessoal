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
        // DATE_ADDED is MediaStore's indexing time (seconds); DATE_TAKEN is EXIF and may be stale.
        // Round the opt-in boundary down to seconds so a new row in the same second is not lost.
        return dateAddedSeconds >= enabledAtMillis / 1000L;
    }

    static boolean shouldContinueBatch(int uploadedOrEligible, int limit, boolean nextPending) {
        return uploadedOrEligible >= limit && nextPending;
    }
}
