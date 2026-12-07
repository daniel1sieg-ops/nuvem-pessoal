package br.com.danielsieg.nuvem;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Keyset-paged MediaStore scanner; each table has an independent (DATE_ADDED, _ID) cursor. */
public final class CameraPhotoScanner {
    public static final int PAGE_SIZE = 100;

    private CameraPhotoScanner() {}

    public static MediaPage findPage(Context context, boolean video, long afterDateAdded, long afterId) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        Uri collection;
        String id = MediaStore.MediaColumns._ID;
        String name = MediaStore.MediaColumns.DISPLAY_NAME;
        String mime = MediaStore.MediaColumns.MIME_TYPE;
        String size = MediaStore.MediaColumns.SIZE;
        String added = MediaStore.MediaColumns.DATE_ADDED;
        String modified = MediaStore.MediaColumns.DATE_MODIFIED;
        // Generation is monotonic and detects edits reliably on Android 11+; older releases only expose mtime.
        String revision = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                ? MediaStore.MediaColumns.GENERATION_MODIFIED : modified;
        String path = Build.VERSION.SDK_INT >= 29 ? MediaStore.MediaColumns.RELATIVE_PATH : MediaStore.MediaColumns.DATA;
        if (video) {
            collection = Build.VERSION.SDK_INT >= 29
                    ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                    : MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        } else {
            collection = Build.VERSION.SDK_INT >= 29
                    ? MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                    : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        }
        String[] projection = new String[]{id, name, mime, size, added, revision, path};
        String selection = afterDateAdded < 0 ? null : "(" + added + " > ? OR (" + added + " = ? AND " + id + " > ?))";
        String[] args = afterDateAdded < 0 ? null : new String[]{String.valueOf(afterDateAdded), String.valueOf(afterDateAdded), String.valueOf(afterId)};
        String order = added + " ASC, " + id + " ASC LIMIT " + PAGE_SIZE;
        List<MediaItem> items = new ArrayList<>();
        try (Cursor cursor = resolver.query(collection, projection, selection, args, order)) {
            if (cursor == null) throw new IOException("MediaStore returned no cursor.");
            int idCol = cursor.getColumnIndexOrThrow(id), nameCol = cursor.getColumnIndexOrThrow(name);
            int mimeCol = cursor.getColumnIndexOrThrow(mime), sizeCol = cursor.getColumnIndexOrThrow(size);
            int addedCol = cursor.getColumnIndexOrThrow(added), revisionCol = cursor.getColumnIndexOrThrow(revision);
            int pathCol = cursor.getColumnIndexOrThrow(path);
            // Enforce the bound even if a MediaStore implementation ignores the SQL LIMIT suffix.
            while (items.size() < PAGE_SIZE && cursor.moveToNext()) {
                long rowId = cursor.getLong(idCol), bytes = cursor.getLong(sizeCol), addedSeconds = cursor.getLong(addedCol);
                String displayName = cursor.getString(nameCol), contentType = cursor.getString(mimeCol);
                String relativePath = cursor.getString(pathCol);
                String mediaType = video ? "video" : "image";
                if (displayName == null || displayName.trim().isEmpty()) displayName = video ? "video" : "image";
                if (contentType == null || !contentType.startsWith(mediaType + "/")) contentType = video ? "video/mp4" : "image/jpeg";
                long revisionValue = cursor.getLong(revisionCol);
                String key = fingerprint(MediaCandidatePolicy.sourceIdentity(
                        mediaType, collection.toString(), rowId, bytes, addedSeconds, revisionValue));
                // Preserve the former camera-only filename key during migration to avoid re-uploading prior backups.
                String legacyKey = video ? null : fingerprint(relativePath + "|" + rowId + "|" + bytes + "|" + addedSeconds);
                items.add(new MediaItem(ContentUris.withAppendedId(collection, rowId), key, legacyKey, displayName, contentType, bytes, addedSeconds, rowId));
            }
        } catch (SecurityException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IOException("MediaStore query failed", e);
        }
        return new MediaPage(items, MediaCandidatePolicy.pageMayHaveMore(items.size(), PAGE_SIZE));
    }

    private static String fingerprint(String sourceIdentity) throws IOException {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(sourceIdentity.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(64);
            for (byte b : digest) out.append(String.format(Locale.ROOT, "%02x", b & 0xff));
            return out.toString();
        } catch (Exception e) { throw new IOException("Unable to fingerprint MediaStore row", e); }
    }

    public static String safeName(String value) {
        String sanitized = value.replaceAll("[^A-Za-z0-9._-]", "_");
        return sanitized.length() > 100 ? sanitized.substring(sanitized.length() - 100) : sanitized;
    }

    public static final class MediaPage {
        public final List<MediaItem> items;
        public final boolean mayHaveMore;
        MediaPage(List<MediaItem> items, boolean mayHaveMore) { this.items = items; this.mayHaveMore = mayHaveMore; }
    }

    public static final class MediaItem {
        public final Uri uri;
        public final String key, legacyKey, name, mimeType;
        public final long sizeBytes, dateAddedSeconds, id;
        MediaItem(Uri uri, String key, String legacyKey, String name, String mimeType, long sizeBytes, long dateAddedSeconds, long id) {
            this.uri=uri; this.key=key; this.legacyKey=legacyKey; this.name=name; this.mimeType=mimeType;
            this.sizeBytes=sizeBytes; this.dateAddedSeconds=dateAddedSeconds; this.id=id;
        }
    }
}
