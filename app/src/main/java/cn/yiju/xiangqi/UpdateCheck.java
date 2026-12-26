package cn.yiju.xiangqi;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Anonymous release lookup. The installed version stays on the device. */
final class UpdateCheck {
    static final String REPO = "JasonBourne0214/Yijian";
    static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final String RELEASES = "https://github.com/" + REPO + "/releases/";
    private static final Pattern VERSION =
            Pattern.compile("(?:0|[1-9][0-9]{0,8})(?:\\.(?:0|[1-9][0-9]{0,8})){2}");
    private static final int LIMIT = 512 * 1024;
    final String version, filename, download;

    private UpdateCheck(String version) {
        this.version = version;
        filename = "Yijian-" + version + ".apk";
        download = RELEASES + "download/v" + version + "/" + filename;
    }

    static boolean due(boolean enabled, long last, long now) {
        return enabled && (last <= 0 || now < last || now - last >= 86_400_000L);
    }

    static final class InvalidRelease extends IOException {}

    static final class Asset {
        final String name, state, url;
        final long size;
        Asset(String name, String state, String url, long size) {
            this.name = name;
            this.state = state;
            this.url = url;
            this.size = size;
        }
    }

    // Return null only for a valid stable tag at or below the installed version.
    // The browser always receives a locally constructed URL, never a remote string.
    static UpdateCheck select(String installed, String tag, String page, Object draft,
                              Object preview, Asset... assets) throws InvalidRelease {
        if (installed == null || !VERSION.matcher(installed).matches() ||
                tag == null || !tag.startsWith("v") || !VERSION.matcher(tag.substring(1)).matches() ||
                !(RELEASES + "tag/" + tag).equals(page) ||
                !Boolean.FALSE.equals(draft) || !Boolean.FALSE.equals(preview)) throw new InvalidRelease();
        String version = tag.substring(1);
        String[] local = installed.split("\\."), remote = version.split("\\.");
        for (int i = 0; i < 3; i++) {
            int diff = Integer.compare(Integer.parseInt(remote[i]), Integer.parseInt(local[i]));
            if (diff < 0) return null;
            if (diff == 0) continue;
            UpdateCheck candidate = new UpdateCheck(version);
            boolean found = false;
            for (Asset asset : assets) {
                if (!candidate.filename.equals(asset.name)) continue;
                if (found || !"uploaded".equals(asset.state) || asset.size <= 0 ||
                        !candidate.download.equals(asset.url)) throw new InvalidRelease();
                found = true;
            }
            if (!found) throw new InvalidRelease();
            return candidate;
        }
        return null;
    }

    static String fetch(HttpsURLConnection connection) throws IOException {
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(6000);
            connection.setRequestProperty("User-Agent", "Yijian-UpdateCheck");
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("X-GitHub-Api-Version", "2026-03-10");
            if (connection.getResponseCode() != 200) throw new IOException();
            if (connection.getContentLengthLong() > LIMIT) throw new InvalidRelease();
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int n;
                while ((n = in.read(chunk)) != -1) {
                    if (body.size() + n > LIMIT) throw new InvalidRelease();
                    body.write(chunk, 0, n);
                }
                return body.toString("UTF-8");
            }
        } finally {
            connection.disconnect();
        }
    }

    static UpdateCheck latest(String installed) throws IOException {
        String json = fetch((HttpsURLConnection) new URL(API).openConnection());
        try {
            JSONObject release = new JSONObject(json);
            JSONArray files = release.getJSONArray("assets");
            Asset[] assets = new Asset[files.length()];
            for (int i = 0; i < files.length(); i++) {
                JSONObject item = files.getJSONObject(i);
                assets[i] = new Asset(item.getString("name"), item.getString("state"),
                        item.getString("browser_download_url"), item.getLong("size"));
            }
            return select(installed, release.getString("tag_name"), release.getString("html_url"),
                    release.opt("draft"), release.opt("prerelease"), assets);
        } catch (JSONException e) {
            throw new InvalidRelease();
        }
    }
}
