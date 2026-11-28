package com.liskovsoft.smartyoutubetv2.common.oculo.ai.keys;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Collections;
import java.util.Locale;

/**
 * The key screen's tiny web server (pure Java: unit-tested on the JVM over loopback). It exists only while the screen
 * shows the QR code: bound to the TV's own local-network address (not 0.0.0.0), one connection at a time, closed when
 * the key is saved, the session is locked or expires ({@link KeyPairing#TTL_MS}), or the screen goes away.
 * <p>
 * It answers exactly two requests: {@code GET /} (the page, built by the caller with the session's public key in it)
 * and {@code POST /k} (the sealed key). Everything else is a 404. Requests over 8 KB, slow clients (5 s) and a Host
 * header that is not the TV's address (DNS rebinding) are refused. A wrong code waits 1.5 s before its answer, and
 * {@link KeyPairing#MAX_WRONG} of them lock the session.
 */
public final class PairingServer {
    /** The UI side; called on the server thread. */
    public interface Events {
        /** The page was opened by a browser. */
        void onPage();

        /** A box opened with the right code: the key is being checked with Google. */
        void onChecking();

        void onWrongCode(int left);

        /** The key is not saved: "refused", "network", "format", "store". The session stays open. */
        void onRejected(String why);

        /** Saved; the server stops right after the answer. */
        void onSaved(String hint);

        /** "locked", "expired" or "error": the server has stopped. */
        void onClosed(String why);

        void log(String line);
    }

    /** Checks then stores the key (the key screen: the provider's key check, then OculoAiKeys.put); called on the server thread. */
    public interface Sink {
        /** Returns null when saved, else "refused", "network" or "store". */
        String accept(String name, String key);
    }

    public static final int PREFERRED_PORT = 8737;
    private static final int MAX_HEAD = 8192;
    private static final int MAX_BODY = 8192;
    static long sWrongDelayMs = 1500;

    private final KeyPairing mPairing;
    private final byte[] mPage;
    private final Sink mSink;
    private final Events mEvents;
    private final ServerSocket mSocket;
    private final String mHost;
    private final Thread mThread;
    private volatile boolean mStopped;

    private PairingServer(ServerSocket s, KeyPairing pairing, byte[] page, Sink sink, Events events) {
        mSocket = s;
        mPairing = pairing;
        mPage = page;
        mSink = sink;
        mEvents = events;
        mHost = hostOf(s.getInetAddress()) + ":" + s.getLocalPort();
        mThread = new Thread(this::loop, "oculo-pairing");
        mThread.setDaemon(true);
    }

    /** Binds to {@code address} (the preferred port, else any free one) and starts serving. */
    public static PairingServer start(InetAddress address, KeyPairing pairing, byte[] page, Sink sink, Events events) throws IOException {
        ServerSocket s = new ServerSocket();
        s.setReuseAddress(true);
        try {
            s.bind(new InetSocketAddress(address, PREFERRED_PORT), 4);
        } catch (IOException busy) {
            s.close();
            s = new ServerSocket();
            s.bind(new InetSocketAddress(address, 0), 4);
        }
        s.setSoTimeout(1000);
        PairingServer server = new PairingServer(s, pairing, page, sink, events);
        server.mThread.start();
        return server;
    }

    /** « http://192.168.2.32:8737/ »: what the TV shows and the QR code carries (with the code as #fragment). */
    public String url() {
        return "http://" + mHost + "/";
    }

    public int port() {
        return mSocket.getLocalPort();
    }

    public boolean isRunning() {
        return !mStopped;
    }

    public void stop() {
        mStopped = true;
        mPairing.close();
        try {
            mSocket.close();
        } catch (IOException ignored) {
        }
    }

    private void loop() {
        mEvents.log("keys: pairing server on " + mHost);
        try {
            while (!mStopped) {
                if (System.currentTimeMillis() > mPairing.expiresAt()) {
                    stop();
                    mEvents.onClosed("expired");
                    break;
                }
                Socket c;
                try {
                    c = mSocket.accept();
                } catch (SocketTimeoutException tick) {
                    continue;
                }
                try {
                    serve(c);
                } catch (IOException | RuntimeException e) {
                    mEvents.log("keys: request dropped (" + e.getClass().getSimpleName() + ")");
                } finally {
                    try {
                        c.close();
                    } catch (IOException ignored) {
                    }
                }
            }
        } catch (IOException e) {
            if (!mStopped) {
                stop();
                mEvents.onClosed("error");
            }
        }
        mEvents.log("keys: pairing server stopped");
    }

    private void serve(Socket c) throws IOException {
        c.setSoTimeout(5000);
        InputStream in = new java.io.BufferedInputStream(c.getInputStream(), 2048);
        OutputStream out = c.getOutputStream();
        String head = readHead(in);
        if (head == null) {
            reply(out, 431, "text/plain", "Too large".getBytes(KeyBox.UTF_8));
            return;
        }
        String[] lines = head.split("\r\n");
        String[] req = lines[0].split(" ");
        if (req.length != 3 || !req[2].startsWith("HTTP/1.")) {
            reply(out, 400, "text/plain", "Bad request".getBytes(KeyBox.UTF_8));
            return;
        }
        String host = null;
        int length = 0;
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String k = lines[i].substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String v = lines[i].substring(colon + 1).trim();
            if ("host".equals(k)) {
                host = v;
            } else if ("content-length".equals(k)) {
                try {
                    length = Integer.parseInt(v);
                } catch (NumberFormatException e) {
                    length = -1;
                }
            }
        }
        if (!hostAllowed(host)) {
            reply(out, 403, "text/plain", "Forbidden".getBytes(KeyBox.UTF_8));
            return;
        }
        String method = req[0];
        String path = req[1];
        int q = path.indexOf('?');
        if (q >= 0) {
            path = path.substring(0, q);
        }
        if ("GET".equals(method) && "/".equals(path)) {
            reply(out, 200, "text/html; charset=utf-8", mPage);
            mEvents.onPage();
            return;
        }
        if ("POST".equals(method) && "/k".equals(path)) {
            if (length <= 0 || length > MAX_BODY) {
                reply(out, 413, "text/plain", "Too large".getBytes(KeyBox.UTF_8));
                return;
            }
            byte[] body = readBody(in, length);
            postKey(out, new String(body, KeyBox.UTF_8));
            return;
        }
        reply(out, 404, "text/plain", "Not found".getBytes(KeyBox.UTF_8));
    }

    private void postKey(OutputStream out, String body) throws IOException {
        JSONObject req;
        try {
            req = new JSONObject(body);
        } catch (Exception e) {
            req = new JSONObject();
        }
        KeyPairing.Verdict v = mPairing.submit(req, System.currentTimeMillis());
        mEvents.log("keys: submission " + v);
        JSONObject res = new JSONObject();
        try {
            switch (v.status) {
                case OK: {
                    mEvents.onChecking();
                    String why = mSink.accept(mPairing.name(), v.key);
                    if (why == null) {
                        String hint = KeyBox.hint(v.key);
                        res.put("ok", true).put("hint", hint);
                        reply(out, 200, "application/json", res.toString().getBytes(KeyBox.UTF_8));
                        stop();
                        mEvents.onSaved(hint);
                    } else {
                        res.put("error", why);
                        reply(out, 200, "application/json", res.toString().getBytes(KeyBox.UTF_8));
                        mEvents.onRejected(why);
                    }
                    return;
                }
                case FORMAT:
                    res.put("error", "format");
                    reply(out, 200, "application/json", res.toString().getBytes(KeyBox.UTF_8));
                    mEvents.onRejected("format");
                    return;
                case WRONG_CODE:
                    pause();
                    res.put("error", "code").put("left", v.left);
                    reply(out, 200, "application/json", res.toString().getBytes(KeyBox.UTF_8));
                    mEvents.onWrongCode(v.left);
                    return;
                case EXPIRED:
                    res.put("error", "expired");
                    reply(out, 200, "application/json", res.toString().getBytes(KeyBox.UTF_8));
                    stop();
                    mEvents.onClosed("expired");
                    return;
                case LOCKED:
                default:
                    pause();
                    res.put("error", "locked");
                    reply(out, 200, "application/json", res.toString().getBytes(KeyBox.UTF_8));
                    stop();
                    mEvents.onClosed("locked");
            }
        } catch (org.json.JSONException e) {
            throw new IOException(e);
        }
    }

    private static void pause() {
        try {
            Thread.sleep(sWrongDelayMs);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean hostAllowed(String host) {
        if (host == null) {
            return false;
        }
        String h = host.toLowerCase(Locale.ROOT);
        // the TV's own address; loopback names (adb / emulator port redirection) cannot be rebound by a web site
        return h.equals(mHost) || h.startsWith("127.0.0.1:") || h.startsWith("localhost:");
    }

    private static String readHead(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(512);
        int last = 0; // the last four bytes read
        while (b.size() < MAX_HEAD) {
            int ch = in.read();
            if (ch < 0) {
                throw new IOException("closed");
            }
            b.write(ch);
            last = (last << 8) | ch;
            if (last == 0x0D0A0D0A) { // \r\n\r\n
                return new String(b.toByteArray(), 0, b.size() - 4, KeyBox.UTF_8);
            }
        }
        return null;
    }

    private static byte[] readBody(InputStream in, int length) throws IOException {
        byte[] body = new byte[length];
        int off = 0;
        while (off < length) {
            int n = in.read(body, off, length - off);
            if (n < 0) {
                throw new IOException("short body");
            }
            off += n;
        }
        return body;
    }

    private static void reply(OutputStream out, int status, String type, byte[] body) throws IOException {
        String reason = status == 200 ? "OK" : status == 404 ? "Not Found" : status == 403 ? "Forbidden" : status == 413 ? "Payload Too Large"
                : status == 431 ? "Request Header Fields Too Large" : "Bad Request";
        String head = "HTTP/1.1 " + status + " " + reason + "\r\n"
                + "Content-Type: " + type + "\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Referrer-Policy: no-referrer\r\n"
                + "X-Content-Type-Options: nosniff\r\n"
                + "X-Frame-Options: DENY\r\n"
                + "Content-Security-Policy: default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; "
                + "img-src data:; font-src data:; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes(KeyBox.UTF_8));
        out.write(body);
        out.flush();
    }

    private static String hostOf(InetAddress a) {
        return a.getHostAddress();
    }

    /**
     * The TV's address on the home network: the first IPv4 address of an interface that is up, not loopback and not a
     * tunnel / cellular one, Ethernet and Wi-Fi first, private ranges first. Null when there is none (no network).
     */
    public static InetAddress lanAddress() {
        InetAddress best = null;
        int bestScore = -1;
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual() || ni.isPointToPoint()) {
                    continue;
                }
                String n = ni.getName().toLowerCase(Locale.ROOT);
                if (n.startsWith("tun") || n.startsWith("rmnet") || n.startsWith("dummy") || n.startsWith("p2p") || n.startsWith("ccmni") || n.startsWith("ppp")) {
                    continue;
                }
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || a.isLoopbackAddress() || a.isLinkLocalAddress()) {
                        continue;
                    }
                    int score = (a.isSiteLocalAddress() ? 2 : 0) + (n.startsWith("eth") || n.startsWith("wlan") ? 1 : 0);
                    if (score > bestScore) {
                        best = a;
                        bestScore = score;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return best;
    }
}
