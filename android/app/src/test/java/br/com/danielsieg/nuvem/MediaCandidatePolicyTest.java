package br.com.danielsieg.nuvem;

import org.junit.Test;
import static org.junit.Assert.*;

public class MediaCandidatePolicyTest {
    @Test public void keysetOrderingBreaksTiesWithMediaStoreId() {
        assertTrue(MediaCandidatePolicy.comesAfter(42, 2, 42, 1));
        assertTrue(MediaCandidatePolicy.comesAfter(43, 1, 42, 99));
        assertFalse(MediaCandidatePolicy.comesAfter(42, 1, 42, 1));
        assertFalse(MediaCandidatePolicy.comesAfter(41, 99, 42, 1));
    }

    @Test public void fullPageTriggersAnotherPassButShortPageDoesNot() {
        assertTrue(MediaCandidatePolicy.pageMayHaveMore(100, 100));
        assertFalse(MediaCandidatePolicy.pageMayHaveMore(99, 100));
    }

    @Test public void requiresBothMediaPermissionsAndRejectsPartialAccess() {
        assertTrue(MediaCandidatePolicy.hasFullMediaAccess(true, true));
        assertFalse(MediaCandidatePolicy.hasFullMediaAccess(true, false));
        assertFalse(MediaCandidatePolicy.hasFullMediaAccess(false, true));
        assertFalse(MediaCandidatePolicy.hasFullMediaAccess(false, false));
    }

    @Test public void batchPolicyContinuesOnlyWhenThereIsMoreWork() {
        assertTrue(MediaCandidatePolicy.shouldContinueBatch(2, 2, true));
        assertFalse(MediaCandidatePolicy.shouldContinueBatch(2, 2, false));
        assertFalse(MediaCandidatePolicy.shouldContinueBatch(1, 2, true));
    }

    @Test public void givesVideosAndImagesIndependentProgressSlots() {
        assertEquals(1, MediaCandidatePolicy.perTypeUploadBudget(2, 2));
        assertEquals(0, MediaCandidatePolicy.perTypeUploadBudget(0, 2));
        assertEquals(0, MediaCandidatePolicy.perTypeUploadBudget(2, 0));
    }

    @Test public void newOlderDatedRowsWaitForTheNextCursorPass() {
        // Backdated imports / clock changes sort behind the current cursor and are caught on a reset pass.
        assertFalse(MediaCandidatePolicy.comesAfter(40, 500, 42, 100));
        assertTrue(MediaCandidatePolicy.comesAfter(40, 500, -1, -1));
    }

    @Test public void editRevisionProducesANewBackupIdentityWithoutChangingDateAdded() {
        String original = MediaCandidatePolicy.sourceIdentity("image", "external", 17, 2048, 42, 9);
        String edited = MediaCandidatePolicy.sourceIdentity("image", "external", 17, 2048, 42, 10);
        assertNotEquals(original, edited);
    }
}
