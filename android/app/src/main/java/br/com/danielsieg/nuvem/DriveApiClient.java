package br.com.danielsieg.nuvem;
import org.json.JSONArray; import org.json.JSONObject; import java.io.*; import java.net.HttpURLConnection;
import java.net.URL; import java.net.URLEncoder; import java.nio.charset.StandardCharsets;
final class DriveApiException extends IOException {
        final int code;
        final String reason;
        DriveApiException(int code, String reason) {
            super("Drive HTTP " + code);
            this.code = code;
            this.reason = reason == null ? "" : reason;
        }
}
final class DriveApiClient {
    private static final int HTTP_TIMEOUT_MS=60_000;

        private final String token;
        DriveApiClient(String token) { this.token = token; }

        String findOrCreateFolder() throws Exception {
            String q = "name=\u0027Nuvem - Fotos da camera\u0027 and mimeType=\u0027application/vnd.google-apps.folder\u0027 and trashed=false";
            JSONObject found = requestJson("GET", "https://www.googleapis.com/drive/v3/files?q="
                    + enc(q) + "&pageSize=1&fields=files(id)", null);
            JSONArray files = found.optJSONArray("files");
            if (files != null && files.length() > 0) return files.getJSONObject(0).getString("id");
            JSONObject metadata = new JSONObject();
            metadata.put("name", "Nuvem - Fotos da camera");
            metadata.put("mimeType", "application/vnd.google-apps.folder");
            JSONObject created = requestJson("POST", "https://www.googleapis.com/drive/v3/files?fields=id", metadata);
            return created.getString("id");
        }

        boolean exists(String name, String folderId) throws Exception {
            String q = "name=\u0027" + name + "\u0027 and \u0027" + folderId + "\u0027 in parents and trashed=false";
            JSONObject result = requestJson("GET", "https://www.googleapis.com/drive/v3/files?q="
                    + enc(q) + "&pageSize=1&fields=files(id)", null);
            JSONArray files = result.optJSONArray("files");
            return files != null && files.length() > 0;
        }

        void upload(InputStream source, long sizeBytes, String mime, String name, String folderId) throws Exception {
            if (sizeBytes <= 0) throw new IOException("Photo size is unavailable.");
            String safeMime = safeMediaMime(mime);
            JSONObject metadata = buildUploadMetadata(name, safeMime, folderId);
            String sessionUrl = startResumableUpload(metadata, safeMime, sizeBytes);

            HttpURLConnection connection = (HttpURLConnection) new URL(sessionUrl).openConnection();
            try {
                // A resumable session URL is a bearer capability; never follow redirects with photo bytes.
                connection.setInstanceFollowRedirects(false);
                connection.setRequestMethod("PUT");
                connection.setConnectTimeout(HTTP_TIMEOUT_MS);
                connection.setReadTimeout(HTTP_TIMEOUT_MS);
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(sizeBytes);
                connection.setRequestProperty("Content-Type", safeMime);
                try (OutputStream out = connection.getOutputStream()) {
                    byte[] buffer = new byte[64 * 1024];
                    long sent = 0;
                    int n;
                    while ((n = source.read(buffer)) != -1) {
                        out.write(buffer, 0, n);
                        sent += n;
                    }
                    if (sent != sizeBytes) throw new IOException("Photo size changed during upload.");
                }
                int code = connection.getResponseCode();
                if (code < 200 || code >= 300) {
                    InputStream error = connection.getErrorStream();
                    String text = error == null ? "" : readAll(error);
                    throw new DriveApiException(code, extractReason(text));
                }
                try (InputStream body = connection.getInputStream()) { drain(body); }
            } finally {
                connection.disconnect();
            }
        }

        private String startResumableUpload(JSONObject metadata, String mime, long sizeBytes) throws Exception {
            HttpURLConnection connection = (HttpURLConnection) new URL(
                    "https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id").openConnection();
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(HTTP_TIMEOUT_MS);
                connection.setReadTimeout(HTTP_TIMEOUT_MS);
                connection.setDoOutput(true);
                connection.setRequestProperty("Authorization", "Bearer " + token);
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                connection.setRequestProperty("X-Upload-Content-Type", mime);
                connection.setRequestProperty("X-Upload-Content-Length", Long.toString(sizeBytes));
                byte[] body = metadata.toString().getBytes(StandardCharsets.UTF_8);
                connection.setFixedLengthStreamingMode(body.length);
                try (OutputStream out = connection.getOutputStream()) { out.write(body); }
                int code = connection.getResponseCode();
                if (code < 200 || code >= 300) {
                    InputStream error = connection.getErrorStream();
                    String text = error == null ? "" : readAll(error);
                    throw new DriveApiException(code, extractReason(text));
                }
                String location = connection.getHeaderField("Location");
                if (location == null || location.isEmpty()) throw new IOException("Drive did not return an upload session.");
                return validateUploadSessionUrl(location);
            } finally {
                connection.disconnect();
            }
        }

        static String validateUploadSessionUrl(String location) throws IOException {
            if (location == null || location.isEmpty()) throw new IOException("Missing upload session URL.");
            URL session = new URL(location);
            if (!"https".equalsIgnoreCase(session.getProtocol())
                    || !"www.googleapis.com".equalsIgnoreCase(session.getHost())
                    || (session.getPort() != -1 && session.getPort() != 443)
                    || session.getUserInfo() != null || session.getRef() != null) {
                throw new IOException("Drive returned an unexpected upload session URL.");
            }
            return session.toExternalForm();
        }

        static JSONObject buildUploadMetadata(String name, String mime, String folderId) throws Exception {
            JSONObject metadata = new JSONObject();
            metadata.put("name", name);
            metadata.put("mimeType", safeMediaMime(mime));
            metadata.put("parents", new JSONArray().put(folderId));
            metadata.put("appProperties", new JSONObject().put("daniel_nuvem_app", "true"));
            return metadata;
        }

        private JSONObject requestJson(String method, String urlText, JSONObject body) throws Exception {
            HttpURLConnection connection = (HttpURLConnection) new URL(urlText).openConnection();
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setRequestMethod(method);
                connection.setConnectTimeout(HTTP_TIMEOUT_MS);
                connection.setReadTimeout(HTTP_TIMEOUT_MS);
                connection.setRequestProperty("Authorization", "Bearer " + token);
                connection.setRequestProperty("Accept", "application/json");
                if (body != null) {
                    connection.setDoOutput(true);
                    connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                    try (OutputStream out = connection.getOutputStream()) {
                        out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                    }
                }
                int code = connection.getResponseCode();
                InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
                String text = stream == null ? "{}" : readAll(stream);
                if (code < 200 || code >= 300) throw new DriveApiException(code, extractReason(text));
                return new JSONObject(text);
            } finally {
                connection.disconnect();
            }
        }

        private static String safeMediaMime(String mime) {
            return mime != null && mime.matches("(?:image|video)/[A-Za-z0-9.+-]{1,40}") ? mime
                : (mime != null && mime.startsWith("video/") ? "video/mp4" : "image/jpeg");
        }

        private static String extractReason(String text) {
            try {
                JSONObject error = new JSONObject(text).optJSONObject("error");
                if (error == null) return "";
                JSONArray errors = error.optJSONArray("errors");
                if (errors != null && errors.length() > 0)
                    return errors.optJSONObject(0) == null ? "" : errors.optJSONObject(0).optString("reason", "");
                return error.optString("status", "");
            } catch (Exception ignored) { return ""; }
        }

        private static String enc(String value) throws Exception {
            return URLEncoder.encode(value, "UTF-8");
        }
        private static void write(OutputStream out, String text) throws IOException {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
        private static String readAll(InputStream input) throws IOException {
            StringBuilder text = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) text.append(line);
            }
            return text.toString();
        }
        private static void drain(InputStream input) throws IOException {
            byte[] buffer = new byte[1024];
            while (input.read(buffer) != -1) { }
        }
    }
