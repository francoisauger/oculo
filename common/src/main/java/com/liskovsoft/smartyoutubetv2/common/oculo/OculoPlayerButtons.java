package com.liskovsoft.smartyoutubetv2.common.oculo;

import static com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData.*;

/**
 * Oculo (0.17.0): which player buttons sit on the single row of the player bar, in which group and in which order
 * (docs/mockups/player-bar.html, option A « Three groups »). Pure rules, no Android: the bar
 * ({@code OculoPlayerBar}), the gear panel ({@link OculoPlayerPanel}) and Settings › Playback › « Player buttons »
 * ({@code OculoPlayerButtonsSettings}) all read them.
 *
 * <p>The buttons are upstream's {@code PlayerTweaksData.PLAYER_BUTTON_*} bits, stored in upstream's own preference (show
 * / hide only, no order). Upstream's default (18 buttons on two rows) is read as Oculo's default (12 on one row), so a
 * fresh install, the owner's TV and upstream's « child mode off » reset all land on the approved bar.</p>
 *
 * <ul>
 *     <li>Left, « Channel &amp; info »: channel avatar, Description, Subscribe.</li>
 *     <li>Center, « Playback »: previous, play / pause, next (and playback mode, speed, skip step when turned on).</li>
 *     <li>Right pill, « Actions »: like, dislike, comments, save (and share, queue).</li>
 *     <li>Right pill, « More »: subtitles, the rarer buttons when turned on, then the gear, always last and always on.</li>
 * </ul>
 * Video stats is never on the bar: it is always a row of the gear panel.
 */
public final class OculoPlayerButtons {
    public static final int GROUP_CHANNEL = 0;
    public static final int GROUP_PLAYBACK = 1;
    public static final int GROUP_ACTIONS = 2;
    public static final int GROUP_MORE = 3;
    public static final int GROUP_COUNT = 4;

    /** Buttons on the bar at most, the gear included (ControlBarPresenter.MAX_CONTROLS, one row). */
    public static final int MAX_ON_BAR = 12;

    /** The gear (upstream's « Advanced playback settings », HQ): always on the bar, always last. */
    public static final int GEAR = PLAYER_BUTTON_HIGH_QUALITY;

    /** Never on the bar: always a row of the gear panel. */
    public static final int NEVER_ON_BAR = PLAYER_BUTTON_VIDEO_STATS;

    /** Every button the bar can hold, in bar order (group by group). */
    public static final int[] ORDER = {
            // Channel & info (left)
            PLAYER_BUTTON_OPEN_CHANNEL, PLAYER_BUTTON_VIDEO_INFO, PLAYER_BUTTON_SUBSCRIBE,
            // Playback (center)
            PLAYER_BUTTON_PREVIOUS, PLAYER_BUTTON_PLAY_PAUSE, PLAYER_BUTTON_NEXT,
            PLAYER_BUTTON_REPEAT_MODE, PLAYER_BUTTON_VIDEO_SPEED, PLAYER_BUTTON_SEEK_INTERVAL,
            // Actions (first right pill)
            PLAYER_BUTTON_LIKE, PLAYER_BUTTON_DISLIKE, PLAYER_BUTTON_CHAT, PLAYER_BUTTON_ADD_TO_PLAYLIST,
            PLAYER_BUTTON_SHARE, PLAYER_BUTTON_PLAYBACK_QUEUE,
            // More (second right pill), the gear last
            PLAYER_BUTTON_SUBTITLES, PLAYER_BUTTON_PIP, PLAYER_BUTTON_SCREEN_DIMMING, PLAYER_BUTTON_SEARCH,
            PLAYER_BUTTON_VIDEO_ZOOM, PLAYER_BUTTON_VIDEO_ROTATE, PLAYER_BUTTON_VIDEO_FLIP, PLAYER_BUTTON_SOUND_OFF,
            PLAYER_BUTTON_AFR, PLAYER_BUTTON_CONTENT_BLOCK, GEAR
    };

    /** The approved bar: 12 buttons. */
    public static final int DEFAULT = PLAYER_BUTTON_OPEN_CHANNEL | PLAYER_BUTTON_VIDEO_INFO | PLAYER_BUTTON_SUBSCRIBE
            | PLAYER_BUTTON_PREVIOUS | PLAYER_BUTTON_PLAY_PAUSE | PLAYER_BUTTON_NEXT
            | PLAYER_BUTTON_LIKE | PLAYER_BUTTON_DISLIKE | PLAYER_BUTTON_CHAT | PLAYER_BUTTON_ADD_TO_PLAYLIST
            | PLAYER_BUTTON_SUBTITLES | GEAR;

    /**
     * Buttons the gear panel lists first when they are off the bar, in the board's order (Quality and Sleep timer are
     * the panel's own rows, Video stats is always there), then the other buttons off the bar in {@link #ORDER}.
     */
    public static final int[] PANEL_FIRST = {
            PLAYER_BUTTON_VIDEO_SPEED, PLAYER_BUTTON_REPEAT_MODE, PLAYER_BUTTON_PIP, PLAYER_BUTTON_SCREEN_DIMMING,
            PLAYER_BUTTON_SEARCH
    };

    private OculoPlayerButtons() {
    }

    public static int groupOf(int button) {
        if (button == PLAYER_BUTTON_OPEN_CHANNEL || button == PLAYER_BUTTON_VIDEO_INFO || button == PLAYER_BUTTON_SUBSCRIBE) {
            return GROUP_CHANNEL;
        }
        if (button == PLAYER_BUTTON_PREVIOUS || button == PLAYER_BUTTON_PLAY_PAUSE || button == PLAYER_BUTTON_NEXT
                || button == PLAYER_BUTTON_REPEAT_MODE || button == PLAYER_BUTTON_VIDEO_SPEED
                || button == PLAYER_BUTTON_SEEK_INTERVAL) {
            return GROUP_PLAYBACK;
        }
        if (button == PLAYER_BUTTON_LIKE || button == PLAYER_BUTTON_DISLIKE || button == PLAYER_BUTTON_CHAT
                || button == PLAYER_BUTTON_ADD_TO_PLAYLIST || button == PLAYER_BUTTON_SHARE
                || button == PLAYER_BUTTON_PLAYBACK_QUEUE) {
            return GROUP_ACTIONS;
        }
        return GROUP_MORE;
    }

    /** True for the buttons a user can show or hide (every bar button but the gear). */
    public static boolean isConfigurable(int button) {
        return button != GEAR && button != NEVER_ON_BAR && indexOf(button) >= 0;
    }

    /** Buttons of one group, in bar order. */
    public static int[] inGroup(int group) {
        int count = 0;
        for (int button : ORDER) {
            if (groupOf(button) == group) {
                count++;
            }
        }
        int[] result = new int[count];
        int i = 0;
        for (int button : ORDER) {
            if (groupOf(button) == group) {
                result[i++] = button;
            }
        }
        return result;
    }

    /**
     * What the bar shows for a stored value: upstream's default means Oculo's; the gear is added, Video stats removed,
     * and beyond {@link #MAX_ON_BAR} the last ones in bar order are dropped (the gear always stays).
     */
    public static int effective(int stored) {
        int mask = stored == PLAYER_BUTTON_DEFAULT ? DEFAULT : stored;
        mask = (mask | GEAR) & ~NEVER_ON_BAR;

        int result = GEAR;
        int count = 1;
        for (int button : ORDER) {
            if (button == GEAR || (mask & button) == 0) {
                continue;
            }
            if (count >= MAX_ON_BAR) {
                break;
            }
            result |= button;
            count++;
        }
        return result;
    }

    /** True when the stored value must be rewritten to what the bar shows (upstream default, over the cap…). */
    public static boolean needsRewrite(int stored) {
        return effective(stored) != (stored & allBits());
    }

    public static int count(int mask) {
        int count = 0;
        for (int button : ORDER) {
            if ((mask & button) != 0) {
                count++;
            }
        }
        return count;
    }

    public static boolean isOnBar(int mask, int button) {
        return (effective(mask) & button) != 0;
    }

    /** False when turning this button on would go past {@link #MAX_ON_BAR}. */
    public static boolean canTurnOn(int mask, int button) {
        int effective = effective(mask);
        return (effective & button) != 0 || count(effective) < MAX_ON_BAR;
    }

    /** The value after turning a button on (unchanged when the bar is full) or off (never the gear). */
    public static int toggle(int mask, int button, boolean on) {
        int effective = effective(mask);
        if (!isConfigurable(button)) {
            return effective;
        }
        if (on) {
            return canTurnOn(effective, button) ? effective | button : effective;
        }
        return effective & ~button;
    }

    /** Buttons off the bar in the gear panel's order: {@link #PANEL_FIRST}, then the others in bar order. */
    public static int[] offBar(int mask) {
        int effective = effective(mask);
        int[] buffer = new int[ORDER.length];
        int n = 0;
        for (int button : PANEL_FIRST) {
            if ((effective & button) == 0) {
                buffer[n++] = button;
            }
        }
        for (int button : ORDER) {
            if (button == GEAR || (effective & button) != 0 || contains(PANEL_FIRST, button)) {
                continue;
            }
            buffer[n++] = button;
        }
        int[] result = new int[n];
        System.arraycopy(buffer, 0, result, 0, n);
        return result;
    }

    /** Index of a button in {@link #ORDER}, -1 if it is not a bar button. */
    public static int indexOf(int button) {
        for (int i = 0; i < ORDER.length; i++) {
            if (ORDER[i] == button) {
                return i;
            }
        }
        return -1;
    }

    private static int allBits() {
        int all = NEVER_ON_BAR;
        for (int button : ORDER) {
            all |= button;
        }
        return all;
    }

    private static boolean contains(int[] values, int value) {
        for (int v : values) {
            if (v == value) {
                return true;
            }
        }
        return false;
    }
}
