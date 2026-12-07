package br.com.danielsieg.nuvem;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class DriveApiClientTest {
    @Test public void uploadMetadataTargetsTheChosenDriveFolder() throws Exception {
        JSONObject metadata = DriveApiClient.buildUploadMetadata(
                "nuvem_photo_1.jpg", "image/jpeg", "camera-backup-folder");

        assertEquals("nuvem_photo_1.jpg", metadata.getString("name"));
        assertEquals("image/jpeg", metadata.getString("mimeType"));
        JSONArray parents = metadata.getJSONArray("parents");
        assertEquals(1, parents.length());
        assertEquals("camera-backup-folder", parents.getString(0));
        assertEquals("true", metadata.getJSONObject("appProperties").getString("daniel_nuvem_app"));
    }

    @Test public void rejectsUnsafeMimeTypesButAllowsVideo() throws Exception {
        JSONObject metadata = DriveApiClient.buildUploadMetadata(
                "nuvem_photo_2.jpg", "image/jpeg\r\nAuthorization: Bearer leaked", "camera-backup-folder");
        assertEquals("image/jpeg", metadata.getString("mimeType"));

        JSONObject fallback = DriveApiClient.buildUploadMetadata(
                "nuvem_photo_3.jpg", "application/octet-stream", "camera-backup-folder");
        assertEquals("image/jpeg", fallback.getString("mimeType"));

        JSONObject video = DriveApiClient.buildUploadMetadata(
                "nuvem_video_4.mp4", "video/mp4", "camera-backup-folder");
        assertEquals("video/mp4", video.getString("mimeType"));
        JSONObject unsafeVideo = DriveApiClient.buildUploadMetadata(
                "nuvem_video_5.mp4", "video/mp4\r\nAuthorization: leaked", "camera-backup-folder");
        assertEquals("video/mp4", unsafeVideo.getString("mimeType"));
    }

    @Test public void acceptsOnlyGoogleHttpsSessionUrls() throws Exception {
        assertEquals("https://www.googleapis.com/upload/drive/v3/files?upload_id=abc",
                DriveApiClient.validateUploadSessionUrl(
                        "https://www.googleapis.com/upload/drive/v3/files?upload_id=abc"));
        assertRejectedSessionUrl("http://www.googleapis.com/upload/drive/v3/files?upload_id=abc");
        assertRejectedSessionUrl("https://www.googleapis.com.evil.test/upload?upload_id=abc");
        assertRejectedSessionUrl("https://user@www.googleapis.com/upload?upload_id=abc");
        assertRejectedSessionUrl("https://www.googleapis.com:444/upload?upload_id=abc");
        assertRejectedSessionUrl("https://www.googleapis.com/upload?upload_id=abc#fragment");
    }

    private static void assertRejectedSessionUrl(String url) throws Exception {
        try {
            DriveApiClient.validateUploadSessionUrl(url);
            throw new AssertionError("Unexpectedly accepted session URL: " + url);
        } catch (java.io.IOException expected) {
            // Expected: session endpoints are capability URLs and must remain on the trusted origin.
        }
    }
}
