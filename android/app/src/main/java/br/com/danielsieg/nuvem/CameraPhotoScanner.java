package br.com.danielsieg.nuvem;
import android.content.ContentResolver; import android.content.ContentUris; import android.content.Context;
import android.database.Cursor; import android.net.Uri; import android.os.Build; import android.provider.MediaStore;
import java.io.IOException; import java.nio.charset.StandardCharsets; import java.security.MessageDigest; import java.util.*;
public final class CameraPhotoScanner {
    public static List<Photo> findNewCameraPhotos(Context context, long enabledAt) throws IOException {
        List<Photo> result = new ArrayList<>();
        ContentResolver resolver = context.getContentResolver();
        Uri collection = Build.VERSION.SDK_INT >= 29
                ? MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        List<String> columns = new ArrayList<>();
        Collections.addAll(columns, MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.MIME_TYPE, MediaStore.Images.Media.SIZE,
                MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media.DATE_TAKEN);
        if (Build.VERSION.SDK_INT >= 29) columns.add(MediaStore.Images.Media.RELATIVE_PATH);
        else columns.add(MediaStore.Images.Media.DATA);
        String pathColumn = Build.VERSION.SDK_INT >= 29
                ? MediaStore.Images.Media.RELATIVE_PATH : MediaStore.Images.Media.DATA;
        String pathFilter = Build.VERSION.SDK_INT >= 29
                ? pathColumn + " LIKE ?" : pathColumn + " LIKE ?";
        String selection = MediaStore.Images.Media.DATE_ADDED + " >= ? AND " + pathFilter;
        String[] selectionArgs = new String[]{String.valueOf(enabledAt / 1000L),
                Build.VERSION.SDK_INT >= 29 ? "DCIM/Camera/%" : "%/DCIM/Camera/%"};
        try (Cursor cursor = resolver.query(collection, columns.toArray(new String[0]), selection,
                selectionArgs, MediaStore.Images.Media.DATE_ADDED + " ASC")) {
            if (cursor == null) throw new IOException("MediaStore returned no photo cursor.");
            int idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID);
            int nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME);
            int mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE);
            int sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE);
            int addedCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED);
            int takenCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN);
            int pathCol = cursor.getColumnIndexOrThrow(pathColumn);
            while (cursor.moveToNext()) {
                long dateAdded = cursor.getLong(addedCol);
                long dateTaken = cursor.getLong(takenCol);
                String path = cursor.getString(pathCol);
                if (!MediaCandidatePolicy.isCameraPath(path)
                        || !MediaCandidatePolicy.isNewCapture(dateAdded, dateTaken, enabledAt)) continue;
                long id = cursor.getLong(idCol);
                long size = cursor.getLong(sizeCol);
                if (size <= 0) continue; // Ignore incomplete/invalid rows until MediaStore reports a readable file.
                String name = cursor.getString(nameCol);
                String mime = cursor.getString(mimeCol);
                if (name == null || name.trim().isEmpty()) name = "camera-photo.jpg";
                if (mime == null || !mime.startsWith("image/")) mime = "image/jpeg";
                String key = sha256(path + "|" + id + "|" + size + "|" + dateAdded);
                result.add(new Photo(ContentUris.withAppendedId(collection, id), key, name, mime, size));
            }
        } catch (SecurityException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IOException("MediaStore query failed", e);
        }
        return result;
    }

    private static String sha256(String value) throws IOException {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (byte b : digest) out.append(String.format(Locale.ROOT, "%02x", b));
            return out.toString();
        } catch (Exception e) { throw new IOException("Unable to fingerprint media row", e); }
    }

    public static String safeName(String value) {
        String sanitized = value.replaceAll("[^A-Za-z0-9._-]", "_");
        return sanitized.length() > 100 ? sanitized.substring(sanitized.length() - 100) : sanitized;
    }

    public static final class Photo {
        public final Uri uri; public final String key; public final String name; public final String mimeType;
        public final long sizeBytes;
        public Photo(Uri uri, String key, String name, String mimeType, long sizeBytes) {
            this.uri = uri; this.key = key; this.name = name; this.mimeType = mimeType;
            this.sizeBytes = sizeBytes;
        }
    }

}
