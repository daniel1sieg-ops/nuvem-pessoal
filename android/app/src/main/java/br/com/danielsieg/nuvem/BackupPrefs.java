package br.com.danielsieg.nuvem;

import android.content.Context;
import android.content.SharedPreferences;

final class BackupPrefs {
    static final String FILE = "photo_backup_state";
    static final String ENABLED = "enabled";
    static final String WIFI_ONLY = "wifi_only";
    static final String STARTED_AT = "started_at_ms";
    static final String FOLDER_ID = "drive_folder_id";
    static final String UPLOADED = "uploaded_media_keys";
    static final String STATUS = "status";
    static final String LAST_RUN = "last_run_ms";
    static final String LAST_COUNT = "last_count";
    static final String IMAGE_CURSOR_DATE = "image_cursor_date_added";
    static final String IMAGE_CURSOR_ID = "image_cursor_id";
    static final String VIDEO_CURSOR_DATE = "video_cursor_date_added";
    static final String VIDEO_CURSOR_ID = "video_cursor_id";

    private BackupPrefs() {}

    static SharedPreferences get(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
