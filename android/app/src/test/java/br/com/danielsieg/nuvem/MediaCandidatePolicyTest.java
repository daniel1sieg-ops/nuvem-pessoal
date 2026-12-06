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

    @Test public void excludesOldCaptureCopiedAfterOptIn() {
        long enabled = 1_700_000_000_000L;
        assertFalse(MediaCandidatePolicy.isNewCapture(enabled / 1000L + 2, enabled - 1, enabled));
        assertTrue(MediaCandidatePolicy.isNewCapture(enabled / 1000L + 2, enabled + 1, enabled));
        assertTrue(MediaCandidatePolicy.isNewCapture(enabled / 1000L + 2, 0, enabled));
    }
}
