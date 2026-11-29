package com.liskovsoft.smartyoutubetv2.common.oculo.ai;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A minimal local HTTP/1.1 server for the provider tests (never a real service): one request per connection,
 * Content-Length bodies; it records each request (method, path, headers, body) and answers with the status and body
 * set by the test.
 */
public final class StubHttp implements Closeable {
    public static final class Request {
        public final String method;
        public final String path;
        public final Map<String, String> headers;
        public final byte[] body;

        Request(String method, String path, Map<String, String> headers, byte[] body) {
            this.method = method;
            this.path = path;
            this.headers = headers;
            this.body = body;
        }

        public String text() {
            return new String(body, StandardCharsets.UTF_8);
        }

        /** Every header value and the path and body, for « the key appears nowhere else » checks. */
        public String everythingBut(String header) {
            StringBuilder sb = new StringBuilder(path).append('\n').append(text());
            for (Map.Entry<String, String> h : headers.entrySet()) {
                if (!h.getKey().equals(header)) {
                    sb.append('\n').append(h.getKey()).append(": ").append(h.getValue());
                }
            }
            return sb.toString();
        }
    }

    private final ServerSocket mServer;
    public final List<Request> requests = Collections.synchronizedList(new ArrayList<>());
    public volatile int status = 200;
    public volatile String reply = "{}";
    public volatile long delayMs;

    public StubHttp() throws Exception {
        mServer = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            while (!mServer.isClosed()) {
                try (Socket c = mServer.accept()) {
                    serve(c);
                } catch (Exception ignored) {
                    // closed, or the client hung up (deadline)
                }
            }
        }, "stub-http");
        t.setDaemon(true);
        t.start();
    }

    /** http://127.0.0.1:port + {@code path}. */
    public String url(String path) {
        return "http://127.0.0.1:" + mServer.getLocalPort() + path;
    }

    public Request last() {
        return requests.get(requests.size() - 1);
    }

    private void serve(Socket c) throws Exception {
        InputStream in = new BufferedInputStream(c.getInputStream());
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int last = 0;
        while (true) {
            int ch = in.read();
            if (ch < 0) {
                return;
            }
            head.write(ch);
            last = (last << 8) | ch;
            if (last == 0x0D0A0D0A) {
                break;
            }
        }
        String[] lines = new String(head.toByteArray(), StandardCharsets.UTF_8).split("\r\n");
        String[] first = lines[0].split(" ");
        Map<String, String> headers = new HashMap<>();
        int length = 0;
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon > 0) {
                String k = lines[i].substring(0, colon).trim().toLowerCase(Locale.ROOT);
                String v = lines[i].substring(colon + 1).trim();
                headers.put(k, v);
                if (k.equals("content-length")) {
                    length = Integer.parseInt(v);
                }
            }
        }
        byte[] body = new byte[length];
        int off = 0;
        while (off < length) {
            int n = in.read(body, off, length - off);
            if (n < 0) {
                break;
            }
            off += n;
        }
        requests.add(new Request(first[0], first[1], headers, body));
        if (delayMs > 0) {
            Thread.sleep(delayMs);
        }
        byte[] out = reply.getBytes(StandardCharsets.UTF_8);
        OutputStream os = c.getOutputStream();
        os.write(("HTTP/1.1 " + status + " X\r\nContent-Type: application/json\r\nContent-Length: " + out.length
                + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        os.write(out);
        os.flush();
    }

    @Override
    public void close() {
        try {
            mServer.close();
        } catch (Exception ignored) {
        }
    }
}
