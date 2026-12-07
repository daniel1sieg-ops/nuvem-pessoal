package br.com.danielsieg.nuvem;

/** Pure ordering and bounded-work policy, shared with unit tests. */
final class MediaCandidatePolicy {
    private MediaCandidatePolicy() {}

    static boolean comesAfter(long dateAdded, long id, long cursorDate, long cursorId) {
        return dateAdded > cursorDate || (dateAdded == cursorDate && id > cursorId);
    }

    static boolean pageMayHaveMore(int count, int pageSize) { return count == pageSize; }

    static boolean hasFullMediaAccess(boolean images, boolean videos) { return images && videos; }

    static boolean shouldContinueBatch(int uploads, int limit, boolean moreRows) {
        return uploads >= limit && moreRows;
    }

    /** Divides a bounded batch fairly so each media collection gets a chance to progress. */
    static int perTypeUploadBudget(int totalBudget, int typeCount) {
        if (totalBudget <= 0 || typeCount <= 0) return 0;
        return totalBudget / typeCount;
    }

    static String sourceIdentity(String mediaType, String collection, long id, long size,
                                 long dateAdded, long revision) {
        return mediaType + "|" + collection + "|" + id + "|" + size + "|" + dateAdded + "|" + revision;
    }
}
