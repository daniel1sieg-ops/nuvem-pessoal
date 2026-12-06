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
    private static final int HTTP_TIMEOUT_MS=30_000;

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

        void upload(InputStream source, String mime, String name, String folderId) throws Exception {
            String boundary = "nuvem-" + Long.toHexString(System.nanoTime());
            URL url = new URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id");
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(HTTP_TIMEOUT_MS);
            connection.setReadTimeout(HTTP_TIMEOUT_MS);
            connection.setDoOutput(true);
            connection.setChunkedStreamingMode(64 * 1024);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Content-Type", "multipart/related; boundary=" + boundary);
            JSONObject metadata = buildUploadMetadata(name, mime, folderId);
            try (OutputStream out = connection.getOutputStream()) {
                write(out, "--" + boundary + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n");
                out.write(metadata.toString().getBytes(StandardCharsets.UTF_8));
                write(out, "\r\n--" + boundary + "\r\nContent-Type: " + mime + "\r\n\r\n");
                byte[] buffer = new byte[64 * 1024];
                int n;
                while ((n = source.read(buffer)) != -1) out.write(buffer, 0, n);
                write(out, "\r\n--" + boundary + "--");
            }
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) {
                InputStream error = connection.getErrorStream();
                String text;
                try { text = error == null ? "" : readAll(error); }
                finally { connection.disconnect(); }
                throw new DriveApiException(code, extractReason(text));
            }
            try (InputStream body = connection.getInputStream()) { drain(body); }
            finally { connection.disconnect(); }
        }

        static JSONObject buildUploadMetadata(String name, String mime, String folderId) throws Exception {
            JSONObject metadata = new JSONObject();
            metadata.put("name", name);
            metadata.put("mimeType", mime);
            metadata.put("parents", new JSONArray().put(folderId));
            metadata.put("appProperties", new JSONObject().put("daniel_nuvem_app", "true"));
            return metadata;
        }

        private JSONObject requestJson(String method, String urlText, JSONObject body) throws Exception {
            HttpURLConnection connection = (HttpURLConnection) new URL(urlText).openConnection();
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
            connection.disconnect();
            if (code < 200 || code >= 300) throw new DriveApiException(code, extractReason(text));
            return new JSONObject(text);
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
