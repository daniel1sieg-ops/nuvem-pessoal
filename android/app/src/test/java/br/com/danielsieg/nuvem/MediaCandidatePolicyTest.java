package br.com.danielsieg.nuvem;

import org.junit.Test;
import static org.junit.Assert.*;

public class MediaCandidatePolicyTest {
    @Test public void includesOnlyCameraDirectory() {
        assertTrue(MediaCandidatePolicy.isCameraPath("DCIM/Camera/"));
        assertTrue(MediaCandidatePolicy.isCameraPath("DCIM/Camera/2026/"));
        assertTrue(MediaCandidatePolicy.isCameraPath("/storage/emulated/0/DCIM/Camera/"));
        assertFalse(MediaCandidatePolicy.isCameraPath("Pictures/Screenshots/"));
        assertFalse(MediaCandidatePolicy.isCameraPath("DCIM/CameraBackup/"));
        assertFalse(MediaCandidatePolicy.isCameraPath(null));
    }

    @Test public void excludesMediaAddedBeforeOptIn() {
        long enabled = 1_700_000_000_000L;
        assertFalse(MediaCandidatePolicy.isNewCapture(enabled / 1000L - 1, enabled, enabled));
        assertTrue(MediaCandidatePolicy.isNewCapture(enabled / 1000L, enabled, enabled));
    }

    @Test public void staleExifDoesNotRejectNewlyIndexedPhoto() {
        long enabled = 1_700_000_000_000L;
        assertTrue(MediaCandidatePolicy.isNewCapture(enabled / 1000L + 2, enabled - 86_400_000L, enabled));
        assertTrue(MediaCandidatePolicy.isNewCapture(enabled / 1000L + 2, 0, enabled));
        assertFalse(MediaCandidatePolicy.isNewCapture(enabled / 1000L - 1, enabled + 60_000L, enabled));
    }

    @Test public void includesMediaAddedWithinOptInSecond() {
        long enabled = 1_700_000_000_999L;
        assertTrue(MediaCandidatePolicy.isNewCapture(enabled / 1000L, 0, enabled));
    }

    @Test public void detectsMoreWorkAfterBatchLimit() {
        assertTrue(MediaCandidatePolicy.shouldContinueBatch(20, 20, true));
        assertFalse(MediaCandidatePolicy.shouldContinueBatch(20, 20, false));
        assertFalse(MediaCandidatePolicy.shouldContinueBatch(19, 20, true));
    }
}
