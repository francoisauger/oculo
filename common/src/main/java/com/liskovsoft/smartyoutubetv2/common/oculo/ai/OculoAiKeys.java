package com.liskovsoft.smartyoutubetv2.common.oculo.ai;

import android.annotation.TargetApi;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyInfo;
import android.security.keystore.KeyProperties;

import com.liskovsoft.smartyoutubetv2.common.oculo.ai.keys.KeyBox;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.KeyStore;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;

/**
 * API keys the user brings (Settings › System › « AI key »), kept encrypted on the TV; none ships in the APK.
 * <p>
 * Each value is encrypted with AES-256-GCM by a key that lives in the Android Keystore (alias {@code oculo.aikeys.v1},
 * not exportable, StrongBox when the device has it, else the TEE, else whatever the device's Keystore is: logged once),
 * and only the ciphertext is written, in the app's {@code no_backup} directory ({@code files} of
 * {@link Context#getNoBackupFilesDir()}: never in a cloud backup nor a device-to-device transfer; and a copied file is
 * useless without the Keystore key, which never leaves the device). Format: {@link KeyBox}.
 * <p>
 * Nothing here logs, returns in an Intent, or shows a value: {@link #get} is for the code that calls the API, and
 * {@link #hint} (« …a1b2 ») is what screens show. When the Keystore key is gone or the file does not open (Keystore
 * reset, restored data, damage), the value is dropped, {@link #state} says {@link State#LOST} until a new one is put,
 * and {@link #get} returns null: the caller treats it as "no key".
 * <p>
 * Names: lower-case file names ({@link KeyBox#validName}); one per provider id ({@code "gemini"} today).
 */
public final class OculoAiKeys {
    public enum State {
        NONE,
        SAVED,
        /** Saved, but the last call to the service said it is not valid (see {@link #markRefused}). */
        REFUSED,
        /** A key was saved but can no longer be read: ask for it again. */
        LOST
    }

    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String ALIAS = "oculo.aikeys.v1";
    private static final String DIR = "oculo_ai_keys";
    /** Non-secret markers only (lost / refused); the values are never in preferences. */
    private static final String PREFS = "oculo_ai_keys";

    private OculoAiKeys() {
    }

    /** The value, or null (none, unreadable, or a device below Android 6). Not on a hot path: one Keystore operation. */
    public static synchronized String get(Context c, String name) {
        if (!KeyBox.validName(name) || Build.VERSION.SDK_INT < 23) {
            return null;
        }
        File f = file(c, name);
        if (!f.exists()) {
            return null;
        }
        try {
            SecretKey k = existingKey();
            if (k == null) {
                throw new java.security.GeneralSecurityException("Keystore key missing");
            }
            return KeyBox.open(k, name, read(f));
        } catch (Exception e) {
            // Keystore reset, a restored or damaged file: the value is gone for good. Say so once, cleanly.
            OculoAi.log("keys: %s cannot be read any more (%s): dropped, to be added again", name, e.getClass().getSimpleName());
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            prefs(c).edit().putBoolean("lost." + name, true).remove("refused." + name).commit();
            return null;
        }
    }

    public static boolean has(Context c, String name) {
        return get(c, name) != null;
    }

    /** Encrypts and stores {@code value} (replacing any previous one). False when the Keystore refuses. */
    public static synchronized boolean put(Context c, String name, String value) {
        if (!KeyBox.validName(name) || value == null || value.isEmpty() || Build.VERSION.SDK_INT < 23) {
            return false;
        }
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                byte[] blob = KeyBox.seal(key(c), name, value);
                write(file(c, name), blob);
                prefs(c).edit().remove("lost." + name).remove("refused." + name).commit();
                OculoAi.log("keys: %s saved", name);
                return true;
            } catch (Exception e) {
                OculoAi.log("keys: saving %s failed (%s)%s", name, e.getClass().getSimpleName(), attempt == 0 ? ": new Keystore key, once" : "");
                if (attempt == 0) {
                    deleteKeystoreKey(); // a broken Keystore entry: start over with a fresh one
                }
            }
        }
        return false;
    }

    /** Forgets the value (the Keystore key stays: other names may use it). */
    public static synchronized void remove(Context c, String name) {
        if (!KeyBox.validName(name)) {
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        file(c, name).delete();
        prefs(c).edit().remove("lost." + name).remove("refused." + name).commit();
        OculoAi.log("keys: %s removed", name);
    }

    /** « …a1b2 », or null when there is no readable value. */
    public static String hint(Context c, String name) {
        String v = get(c, name);
        return v != null ? KeyBox.hint(v) : null;
    }

    public static State state(Context c, String name) {
        if (get(c, name) != null) {
            return prefs(c).getBoolean("refused." + name, false) ? State.REFUSED : State.SAVED;
        }
        return prefs(c).getBoolean("lost." + name, false) ? State.LOST : State.NONE;
    }

    /**
     * The service said the saved key is not valid (HTTP 400 API_KEY_INVALID / 401 / 403), or, with false, that it
     * works again. Shown in Settings. For the Gemini caller at the merge.
     */
    public static void markRefused(Context c, String name, boolean refused) {
        if (KeyBox.validName(name)) {
            prefs(c).edit().putBoolean("refused." + name, refused).apply();
        }
    }

    /**
     * Test of a Keystore reset on the emulator only (ro.hardware ranchu / goldfish; a no-op on a TV): deletes the
     * Keystore key, as a reset would, so the next read finds the value unreadable. Destroys, never reads.
     */
    public static synchronized void emulatorKeystoreReset() {
        if (!"ranchu".equals(Build.HARDWARE) && !"goldfish".equals(Build.HARDWARE)) {
            OculoAi.log("keys: emu-reset-keystore ignored (not an emulator)");
            return;
        }
        deleteKeystoreKey();
        OculoAi.log("keys: emulator: Keystore key deleted (simulated reset)");
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static File file(Context c, String name) {
        File dir = new File(Build.VERSION.SDK_INT >= 21 ? c.getNoBackupFilesDir() : c.getFilesDir(), DIR);
        return new File(dir, name + ".key");
    }

    @TargetApi(23)
    private static SecretKey existingKey() throws Exception {
        KeyStore ks = KeyStore.getInstance(KEYSTORE);
        ks.load(null);
        KeyStore.Entry e = ks.getEntry(ALIAS, null);
        return e instanceof KeyStore.SecretKeyEntry ? ((KeyStore.SecretKeyEntry) e).getSecretKey() : null;
    }

    @TargetApi(23)
    private static SecretKey key(Context c) throws Exception {
        SecretKey k = existingKey();
        if (k != null) {
            return k;
        }
        boolean strongBox = Build.VERSION.SDK_INT >= 28 && c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE);
        if (strongBox) {
            try {
                k = generate(true);
            } catch (Exception e) {
                OculoAi.log("keys: StrongBox refused the key (%s), using the TEE", e.getClass().getSimpleName());
                k = null;
            }
        }
        if (k == null) {
            k = generate(false);
        }
        OculoAi.log("keys: Keystore key created (%s)", securityLevel(k));
        return k;
    }

    @TargetApi(23)
    private static SecretKey generate(boolean strongBox) throws Exception {
        KeyGenParameterSpec.Builder b = new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true);
        if (strongBox && Build.VERSION.SDK_INT >= 28) {
            b.setIsStrongBoxBacked(true);
        }
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
        g.init(b.build());
        return g.generateKey();
    }

    @TargetApi(23)
    private static String securityLevel(SecretKey k) {
        try {
            KeyInfo info = (KeyInfo) SecretKeyFactory.getInstance(k.getAlgorithm(), KEYSTORE).getKeySpec(k, KeyInfo.class);
            if (Build.VERSION.SDK_INT >= 31) {
                switch (info.getSecurityLevel()) {
                    case KeyProperties.SECURITY_LEVEL_STRONGBOX:
                        return "StrongBox";
                    case KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT:
                        return "TEE";
                    case KeyProperties.SECURITY_LEVEL_SOFTWARE:
                        return "software";
                    default:
                        return "level " + info.getSecurityLevel();
                }
            }
            //noinspection deprecation
            return info.isInsideSecureHardware() ? "secure hardware" : "software";
        } catch (Exception e) {
            return "level unknown";
        }
    }

    private static void deleteKeystoreKey() {
        if (Build.VERSION.SDK_INT < 23) {
            return;
        }
        try {
            KeyStore ks = KeyStore.getInstance(KEYSTORE);
            ks.load(null);
            ks.deleteEntry(ALIAS);
        } catch (Exception ignored) {
        }
    }

    private static byte[] read(File f) throws IOException {
        if (f.length() > 64 * 1024) {
            throw new IOException("key file too large");
        }
        byte[] b = new byte[(int) f.length()];
        try (FileInputStream in = new FileInputStream(f)) {
            int off = 0;
            while (off < b.length) {
                int n = in.read(b, off, b.length - off);
                if (n < 0) {
                    throw new IOException("short read");
                }
                off += n;
            }
        }
        return b;
    }

    /** Atomic: a temporary file in the same directory, synced, then renamed over the old one. */
    private static void write(File f, byte[] blob) throws IOException {
        File dir = f.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("cannot create " + DIR);
        }
        File tmp = new File(dir, f.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(blob);
            out.getFD().sync();
        }
        if (!tmp.renameTo(f)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw new IOException("rename failed");
        }
    }
}
