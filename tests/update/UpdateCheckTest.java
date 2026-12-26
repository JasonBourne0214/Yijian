package cn.yiju.xiangqi;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.security.cert.Certificate;
import javax.net.ssl.HttpsURLConnection;
import cn.yiju.xiangqi.UpdateCheck.Asset;

/** Offline tests of the release policy and anonymous HTTP transport. No live GitHub requests. */
public final class UpdateCheckTest {
    private static final String ROOT = "https://github.com/JasonBourne0214/Yijian/releases/";
    private static final String TAG = "v0.7.0", PAGE = ROOT + "tag/" + TAG;
    private static final String FILE = "Yijian-0.7.0.apk", URL = ROOT + "download/" + TAG + "/" + FILE;
    private static final Asset GOOD = new Asset(FILE, "uploaded", URL, 123456);
    private static int checks;

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Check " + (checks + 1));
        checks++;
    }

    private interface Attempt { void run() throws IOException; }
    private static void reject(Attempt attempt) {
        try {
            attempt.run();
            throw new AssertionError("Expected rejection " + (checks + 1));
        } catch (IOException expected) { checks++; }
    }

    private static UpdateCheck offer(String installed, String version, Asset... assets) throws IOException {
        return UpdateCheck.select(installed, "v" + version, ROOT + "tag/v" + version, false, false, assets);
    }

    private static void versions() throws IOException {
        Asset source = new Asset("Source.zip", "uploaded", "ignored", 1);
        UpdateCheck update = offer("0.6.0", "0.7.0", source, GOOD);
        check(update.version.equals("0.7.0") && update.filename.equals(FILE) && update.download.equals(URL));
        check(offer("0.7.0", "0.7.0", GOOD) == null);
        check(offer("1.0.0", "0.7.0", GOOD) == null);
        check(offer("0.10.0", "0.7.0", GOOD) == null);
        check(offer("0.7.1", "0.7.0", GOOD) == null);
        for (String version : new String[]{"0.7.10", "0.10.0", "1.0.0"}) {
            String name = "Yijian-" + version + ".apk";
            String link = ROOT + "download/v" + version + "/" + name;
            check(offer("0.7.9", version, new Asset(name, "uploaded", link, 99)).download.equals(link));
        }
        for (String malformed : new String[]{"0.7", "0.7.0-beta", "0.7.0+1", "0.7.0/..", "0.7.0\n",
                "０.７.０", "0.07.0", "-1.0.0", "99999999999.0.0", "0.7.0.0", ""}) {
            reject(() -> offer("0.6.0", malformed, GOOD));
            reject(() -> offer(malformed, "0.7.0", GOOD));
        }
        reject(() -> UpdateCheck.select("0.6.0", "0.7.0", PAGE, false, false, GOOD));
        reject(() -> UpdateCheck.select("0.6.0", TAG, PAGE, true, false, GOOD));
        reject(() -> UpdateCheck.select("0.6.0", TAG, PAGE, false, true, GOOD));
        reject(() -> UpdateCheck.select("0.6.0", TAG, PAGE, null, false, GOOD));
        reject(() -> UpdateCheck.select("0.6.0", TAG, PAGE, false, "false", GOOD));
        reject(() -> UpdateCheck.select("0.6.0", TAG, PAGE.replace("Yijian", "Other"), false, false, GOOD));
        reject(() -> UpdateCheck.select("0.6.0", TAG, PAGE.replace("v0.7.0", "v0.8.0"), false, false, GOOD));
        reject(() -> offer("0.6.0", "0.7.0"));
        reject(() -> offer("0.6.0", "0.7.0", source));
        reject(() -> offer("0.6.0", "0.7.0", GOOD, GOOD));
        reject(() -> offer("0.6.0", "0.7.0", new Asset(FILE, "starter", URL, 99)));
        reject(() -> offer("0.6.0", "0.7.0", new Asset(FILE, "uploaded", URL, 0)));
        for (String url : new String[]{URL.replace("https:", "http:"), URL.replace("github.com", "github.com.evil"),
                URL.replace("github.com", "github.com@evil"), URL.replace("JasonBourne0214", "Other"),
                URL.replace("Yijian/", "Other/"), URL.replace(TAG, "v0.6.0"), URL + "?redirect=evil",
                URL + "#fragment", URL + ".exe", URL.replace(FILE, "../" + FILE), "file:///tmp/" + FILE}) {
            reject(() -> offer("0.6.0", "0.7.0", new Asset(FILE, "uploaded", url, 99)));
        }
    }

    private static void schedule() {
        long now = 1_800_000_000_000L;
        check(!UpdateCheck.due(false, 0, now));
        check(UpdateCheck.due(true, 0, now));
        check(!UpdateCheck.due(true, now, now));
        check(!UpdateCheck.due(true, now, now + 86_399_999L));
        check(UpdateCheck.due(true, now, now + 86_400_000L));
        check(!UpdateCheck.due(false, now, now + 86_400_000L));
    }

    private static final class Fake extends HttpsURLConnection {
        int status = 200;
        byte[] body = "{}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        long length = -1;
        boolean disconnected, read;
        Fake() throws Exception { super(new URL(UpdateCheck.API)); }
        @Override public int getResponseCode() throws IOException {
            if (status == -1) throw new IOException("Simulated offline");
            return status;
        }
        @Override public long getContentLengthLong() { return length; }
        @Override public InputStream getInputStream() { read = true; return new ByteArrayInputStream(body); }
        @Override public void disconnect() { disconnected = true; }
        @Override public void connect() { throw new AssertionError("No network in tests"); }
        @Override public boolean usingProxy() { return false; }
        @Override public String getCipherSuite() { return null; }
        @Override public Certificate[] getLocalCertificates() { return null; }
        @Override public Certificate[] getServerCertificates() { return null; }
    }

    private static void transport() throws Exception {
        Fake ok = new Fake();
        check(UpdateCheck.fetch(ok).equals("{}") && ok.read && ok.disconnected);
        check(ok.getURL().toString().equals("https://api.github.com/repos/JasonBourne0214/Yijian/releases/latest"));
        check(!ok.getInstanceFollowRedirects() && !ok.getUseCaches() && !ok.getDoOutput());
        check(ok.getRequestMethod().equals("GET") && ok.getRequestProperty("Authorization") == null);
        check(ok.getRequestProperty("User-Agent").equals("Yijian-UpdateCheck"));
        check(ok.getConnectTimeout() > 0 && ok.getReadTimeout() > 0);
        for (int status : new int[]{-1, 204, 301, 302, 307, 308, 403, 404, 429, 500}) {
            Fake fail = new Fake();
            fail.status = status;
            reject(() -> UpdateCheck.fetch(fail));
            check(fail.disconnected && !fail.read);
        }
        Fake large = new Fake();
        large.length = 999999;
        reject(() -> UpdateCheck.fetch(large));
        check(large.disconnected && !large.read);
        Fake chunked = new Fake();
        chunked.body = new byte[999999];
        reject(() -> UpdateCheck.fetch(chunked));
        check(chunked.disconnected && chunked.read);
    }

    public static void main(String[] args) throws Exception {
        versions();
        schedule();
        transport();
        System.out.println("UpdateCheck offline checks passed: " + checks);
    }
}
