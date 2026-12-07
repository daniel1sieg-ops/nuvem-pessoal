package br.com.danielsieg.nuvem;

import java.util.Locale;

/** Classification for structured Google Drive API errors; never exposes server details to the UI. */
final class DriveErrorPolicy {
    private DriveErrorPolicy() {}

    static boolean isQuotaReason(String reason) {
        String normalized = normalize(reason);
        return normalized.contains("quota") || normalized.contains("storagelimit");
    }

    static boolean isRateLimitReason(String reason) {
        String normalized = normalize(reason);
        return normalized.contains("ratelimit") || normalized.contains("userratelimit")
                || normalized.contains("dailylimit") || normalized.contains("sharingratelimit");
    }

    static boolean isRetryableHttpCode(int code) {
        return code == 308 || code == 408 || code == 429 || code >= 500;
    }

    private static String normalize(String reason) {
        return reason == null ? "" : reason.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
    }
}
