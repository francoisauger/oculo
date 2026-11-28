package com.liskovsoft.smartyoutubetv2.common.oculo.ai.keys;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The pairing server over loopback: what it serves, what it refuses, and that it stops once the key is in. */
public class PairingServerTest {
    private KeyPairing mPairing;
    private PairingServer mServer;
    private final List<String> mEvents = Collections.synchronizedList(new ArrayList<>());
    private final List<String> mStored = Collections.synchronizedList(new ArrayList<>());
    private String mSinkAnswer;

    @Before
    public void setUp() throws Exception {
        PairingServer.sWrongDelayMs = 0;
        mPairing = KeyPairing.create("gemini", new SecureRandom(), System.currentTimeMillis());
        byte[] page = "<!doctype html><title>pair</title>".getBytes("UTF-8");
        mServer = PairingServer.start(InetAddress.getByName("127.0.0.1"), mPairing, page, (name, key) -> {
            mStored.add(name + "=" + key);
            return mSinkAnswer;
        }, new PairingServer.Events() {
            @Override
            public void onPage() {
                mEvents.add("page");
            }

            @Override
            public void onChecking() {
                mEvents.add("checking");
            }

            @Override
            public void onWrongCode(int left) {
                mEvents.add("wrong " + left);
            }

            @Override
            public void onRejected(String why) {
                mEvents.add("rejected " + why);
            }

            @Override
            public void onSaved(String hint) {
                mEvents.add("saved " + hint);
            }

            @Override
            public void onClosed(String why) {
                mEvents.add("closed " + why);
            }

            @Override
            public void log(String line) {
                // the logs must never hold the key
                assertFalse(line.contains(KeyPairingTest.FAKE));
            }
        });
    }

    @After
    public void tearDown() {
        mServer.stop();
    }

    private String[] request(String raw) throws Exception {
        try (Socket s = new Socket("127.0.0.1", mServer.port())) {
            OutputStream out = s.getOutputStream();
            out.write(raw.getBytes("UTF-8"));
            out.flush();
            InputStream in = s.getInputStream();
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                b.write(buf, 0, n);
            }
            String all = new String(b.toByteArray(), "UTF-8");
            int split = all.indexOf("\r\n\r\n");
            return new String[]{all.substring(0, split), all.substring(split + 4)};
        }
    }

    private String host() {
        return "127.0.0.1:" + mServer.port();
    }

    private String[] post(JSONObject body) throws Exception {
        String b = body.toString();
        return request("POST /k HTTP/1.1\r\nHost: " + host() + "\r\nContent-Type: application/json\r\nContent-Length: "
                + b.getBytes("UTF-8").length + "\r\n\r\n" + b);
    }

    @Test
    public void servesThePageWithStrictHeaders() throws Exception {
        String[] r = request("GET / HTTP/1.1\r\nHost: " + host() + "\r\n\r\n");
        assertTrue(r[0].startsWith("HTTP/1.1 200"));
        assertTrue(r[0].contains("Cache-Control: no-store"));
        assertTrue(r[0].contains("Content-Security-Policy: default-src 'none'"));
        assertEquals("<!doctype html><title>pair</title>", r[1]);
        assertTrue(mServer.url().startsWith("http://127.0.0.1:"));
        Thread.sleep(50);
        assertTrue(mEvents.contains("page"));
    }

    @Test
    public void servesNothingElse() throws Exception {
        assertTrue(request("GET /k HTTP/1.1\r\nHost: " + host() + "\r\n\r\n")[0].startsWith("HTTP/1.1 404"));
        assertTrue(request("GET /favicon.ico HTTP/1.1\r\nHost: " + host() + "\r\n\r\n")[0].startsWith("HTTP/1.1 404"));
        assertTrue(request("GET /../etc HTTP/1.1\r\nHost: " + host() + "\r\n\r\n")[0].startsWith("HTTP/1.1 404"));
        // DNS rebinding: a web site's own name as Host
        assertTrue(request("GET / HTTP/1.1\r\nHost: evil.example:" + mServer.port() + "\r\n\r\n")[0].startsWith("HTTP/1.1 403"));
        assertTrue(request("GET / HTTP/1.1\r\n\r\n")[0].startsWith("HTTP/1.1 403"));
        assertTrue(request("POST /k HTTP/1.1\r\nHost: " + host() + "\r\nContent-Length: 99999\r\n\r\n")[0].startsWith("HTTP/1.1 413"));
        assertTrue(mServer.isRunning());
    }

    @Test
    public void wrongCodeThenRightCodeSavesAndStops() throws Exception {
        String wrong = mPairing.code().charAt(0) == 'A' ? "BBBBBBBB" : "AAAAAAAA";
        String[] r = post(KeyPairingTest.seal(mPairing.publicKey(), mPairing.session(), KeyPairingTest.inner(wrong, KeyPairingTest.FAKE)));
        JSONObject j = new JSONObject(r[1]);
        assertEquals("code", j.getString("error"));
        assertEquals(KeyPairing.MAX_WRONG - 1, j.getInt("left"));
        assertTrue(mStored.isEmpty());

        mSinkAnswer = "refused"; // Google says no: nothing stored, the session stays open
        r = post(KeyPairingTest.seal(mPairing.publicKey(), mPairing.session(), KeyPairingTest.inner(mPairing.code(), KeyPairingTest.FAKE)));
        assertEquals("refused", new JSONObject(r[1]).getString("error"));
        assertTrue(mServer.isRunning());

        mSinkAnswer = null; // accepted and stored
        r = post(KeyPairingTest.seal(mPairing.publicKey(), mPairing.session(), KeyPairingTest.inner(mPairing.code(), KeyPairingTest.FAKE)));
        j = new JSONObject(r[1]);
        assertTrue(j.getBoolean("ok"));
        assertEquals("…cdef", j.getString("hint"));
        assertFalse(r[1].contains(KeyPairingTest.FAKE)); // the answer never carries the key
        assertEquals("gemini=" + KeyPairingTest.FAKE, mStored.get(mStored.size() - 1));
        Thread.sleep(100);
        assertFalse(mServer.isRunning());
        assertTrue(mEvents.contains("saved …cdef"));
        try (Socket s = new Socket("127.0.0.1", mServer.port())) {
            throw new AssertionError("still listening");
        } catch (java.io.IOException expected) {
            // ok: closed
        }
    }

    @Test
    public void stopsByItselfWhenTheCodeExpires() throws Exception {
        mServer.stop();
        JSONObject v = KeyPairingTest.vector();
        KeyPairing p = KeyPairing.forTest(new java.math.BigInteger(v.getString("tvSecretHex"), 16), v.getString("tvPub"),
                v.getString("session"), "ABCDEFGH", "gemini", System.currentTimeMillis() + 1200);
        final List<String> closed = Collections.synchronizedList(new ArrayList<>());
        PairingServer s = PairingServer.start(InetAddress.getByName("127.0.0.1"), p, new byte[0], (n, k) -> null, new PairingServer.Events() {
            public void onPage() { }
            public void onChecking() { }
            public void onWrongCode(int left) { }
            public void onRejected(String why) { }
            public void onSaved(String hint) { }
            public void onClosed(String why) { closed.add(why); }
            public void log(String line) { }
        });
        assertTrue(s.isRunning());
        Thread.sleep(3500);
        assertFalse(s.isRunning());
        assertEquals("expired", closed.get(0));
    }

    @Test
    public void lockAfterTooManyWrongCodes() throws Exception {
        String wrong = mPairing.code().charAt(0) == 'A' ? "BBBBBBBB" : "AAAAAAAA";
        String last = null;
        for (int i = 0; i < KeyPairing.MAX_WRONG; i++) {
            last = post(KeyPairingTest.seal(mPairing.publicKey(), mPairing.session(), KeyPairingTest.inner(wrong, KeyPairingTest.FAKE)))[1];
        }
        assertEquals("locked", new JSONObject(last).getString("error"));
        Thread.sleep(100);
        assertFalse(mServer.isRunning());
        assertTrue(mEvents.contains("closed locked"));
        assertTrue(mStored.isEmpty());
    }
}
