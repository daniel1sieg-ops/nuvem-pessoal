package br.com.danielsieg.nuvem;

import org.junit.Test;
import static org.junit.Assert.*;

public class DriveErrorPolicyTest {
    @Test public void distinguishesQuotaFromAuthorizationDenial() {
        assertTrue(DriveErrorPolicy.isQuotaReason("storageQuotaExceeded"));
        assertFalse(DriveErrorPolicy.isQuotaReason("insufficientFilePermissions"));
        assertFalse(DriveErrorPolicy.isQuotaReason(null));
    }

    @Test public void retriesRateLimitsButNotStorageQuota() {
        assertTrue(DriveErrorPolicy.isRateLimitReason("userRateLimitExceeded"));
        assertTrue(DriveErrorPolicy.isRateLimitReason("dailyLimitExceeded"));
        assertFalse(DriveErrorPolicy.isRateLimitReason("storageQuotaExceeded"));
        assertFalse(DriveErrorPolicy.isRateLimitReason("insufficientFilePermissions"));
    }

    @Test public void retriesTransientHttpStatusesOnly() {
        assertTrue(DriveErrorPolicy.isRetryableHttpCode(308));
        assertTrue(DriveErrorPolicy.isRetryableHttpCode(408));
        assertTrue(DriveErrorPolicy.isRetryableHttpCode(429));
        assertTrue(DriveErrorPolicy.isRetryableHttpCode(500));
        assertTrue(DriveErrorPolicy.isRetryableHttpCode(503));
        assertFalse(DriveErrorPolicy.isRetryableHttpCode(400));
        assertFalse(DriveErrorPolicy.isRetryableHttpCode(403));
        assertFalse(DriveErrorPolicy.isRetryableHttpCode(404));
    }
}
