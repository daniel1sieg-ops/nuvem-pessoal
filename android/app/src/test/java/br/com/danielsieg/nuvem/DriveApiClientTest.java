package br.com.danielsieg.nuvem;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class DriveApiClientTest {
    @Test public void uploadMetadataMarksPhotosForTheWebGallery() throws Exception {
        JSONObject metadata = DriveApiClient.buildUploadMetadata(
                "nuvem_photo_1.jpg", "image/jpeg", "camera-backup-folder");

        assertEquals("nuvem_photo_1.jpg", metadata.getString("name"));
        assertEquals("image/jpeg", metadata.getString("mimeType"));
        JSONArray parents = metadata.getJSONArray("parents");
        assertEquals(1, parents.length());
        assertEquals("camera-backup-folder", parents.getString(0));
        assertEquals("true", metadata.getJSONObject("appProperties").getString("daniel_nuvem_app"));
    }
}
