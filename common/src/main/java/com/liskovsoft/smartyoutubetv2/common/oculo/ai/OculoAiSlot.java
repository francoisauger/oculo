package com.liskovsoft.smartyoutubetv2.common.oculo.ai;

import androidx.annotation.Nullable;

/**
 * Oculo (0.16.0): the two places a key can live. MAIN serves smart search, and the voice too unless the user chose
 * « Use a different key for voice »; then VOICE hears the mic. Each slot is one encrypted entry of {@link OculoAiKeys}
 * (its {@link #id} is the entry's name, also the AES-GCM additional data and the pairing's key name).
 */
public enum OculoAiSlot {
    MAIN("main"),
    VOICE("voice");

    public final String id;

    OculoAiSlot(String id) {
        this.id = id;
    }

    @Nullable
    public static OculoAiSlot of(@Nullable String id) {
        for (OculoAiSlot s : values()) {
            if (s.id.equals(id)) {
                return s;
            }
        }
        return null;
    }
}
