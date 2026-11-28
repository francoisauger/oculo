package com.liskovsoft.smartyoutubetv2.common.oculo.ai;

import java.util.Locale;

/**
 * Oculo (0.15.0): why a call to an AI provider failed, in a few kinds the UI can explain. The message never holds the
 * key (providers send it in a header and never echo it).
 */
public final class OculoAiFailure extends Exception {
    public enum Kind { NO_KEY, OFFLINE, TIMEOUT, QUOTA, AUTH, BLOCKED, HTTP, BAD_REPLY, UNSUPPORTED }

    public final Kind kind;
    public final int status;

    public OculoAiFailure(Kind kind, int status, String message) {
        super(message);
        this.kind = kind;
        this.status = status;
    }

    /** Short, for logs: « timeout », « quota (429) »… */
    public String shortReason() {
        return kind.name().toLowerCase(Locale.ROOT) + (status > 0 ? " (" + status + ")" : "");
    }

    /** The key itself is the problem (refused, missing, or its quota is used up). */
    public boolean isKeyProblem() {
        return kind == Kind.AUTH || kind == Kind.QUOTA || kind == Kind.NO_KEY;
    }
}
