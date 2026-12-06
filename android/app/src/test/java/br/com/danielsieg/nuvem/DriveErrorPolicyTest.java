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
}
