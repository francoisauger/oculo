package com.liskovsoft.smartyoutubetv2.common.oculo;

import android.content.Context;

import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData;

import static com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData.*;

/**
 * Oculo (0.17.0): the player bar's buttons as stored by upstream ({@link PlayerTweaksData}'s player buttons), read and
 * written through {@link OculoPlayerButtons}' rules, plus each button's name and upstream action id.
 *
 * Flag {@code R.bool.oculo_player_bar} (false upstream: two rows, upstream's buttons, nothing rewritten).
 */
public final class OculoPlayerBarData {
    private OculoPlayerBarData() {
    }

    public static boolean isEnabled(Context context) {
        return context != null && context.getResources().getBoolean(R.bool.oculo_player_bar);
    }

    /** Upstream's stored value, bit by bit (PlayerTweaksData has no getter for the whole value). */
    public static int stored(Context context) {
        PlayerTweaksData data = PlayerTweaksData.instance(context);
        int mask = 0;
        for (int bit = 0; bit < 31; bit++) {
            if (data.isPlayerButtonEnabled(1 << bit)) {
                mask |= 1 << bit;
            }
        }
        return mask;
    }

    /**
     * What the bar shows. Rewrites the stored value when it is upstream's default (fresh install, before 0.17.0, child
     * mode turned off) or breaks a rule, so Settings and the bar agree.
     */
    public static int read(Context context) {
        int stored = stored(context);
        int effective = OculoPlayerButtons.effective(stored);
        if (OculoPlayerButtons.needsRewrite(stored)) {
            write(context, effective);
        }
        return effective;
    }

    public static void write(Context context, int mask) {
        PlayerTweaksData data = PlayerTweaksData.instance(context);
        data.setPlayerButtonDisabled(Integer.MAX_VALUE);
        data.setPlayerButtonEnabled(mask);
    }

    /** Name of a button in Settings and in the gear panel. */
    public static int labelRes(int button) {
        if (button == PLAYER_BUTTON_OPEN_CHANNEL) return R.string.oculo_pb_channel;
        if (button == PLAYER_BUTTON_VIDEO_INFO) return R.string.oculo_pb_description;
        if (button == PLAYER_BUTTON_SUBSCRIBE) return R.string.oculo_pb_subscribe;
        if (button == PLAYER_BUTTON_PREVIOUS) return R.string.oculo_pb_previous;
        if (button == PLAYER_BUTTON_PLAY_PAUSE) return R.string.oculo_pb_play_pause;
        if (button == PLAYER_BUTTON_NEXT) return R.string.oculo_pb_next;
        if (button == PLAYER_BUTTON_REPEAT_MODE) return R.string.oculo_pb_playback_mode;
        if (button == PLAYER_BUTTON_VIDEO_SPEED) return R.string.oculo_pb_speed;
        if (button == PLAYER_BUTTON_SEEK_INTERVAL) return R.string.oculo_pb_skip_step;
        if (button == PLAYER_BUTTON_LIKE) return R.string.oculo_pb_like;
        if (button == PLAYER_BUTTON_DISLIKE) return R.string.oculo_pb_dislike;
        if (button == PLAYER_BUTTON_CHAT) return R.string.oculo_pb_comments;
        if (button == PLAYER_BUTTON_ADD_TO_PLAYLIST) return R.string.oculo_pb_save;
        if (button == PLAYER_BUTTON_SHARE) return R.string.oculo_pb_share;
        if (button == PLAYER_BUTTON_PLAYBACK_QUEUE) return R.string.oculo_pb_queue;
        if (button == PLAYER_BUTTON_SUBTITLES) return R.string.oculo_pb_subtitles;
        if (button == PLAYER_BUTTON_PIP) return R.string.oculo_pb_background;
        if (button == PLAYER_BUTTON_SCREEN_DIMMING) return R.string.oculo_pb_screen_off;
        if (button == PLAYER_BUTTON_SEARCH) return R.string.oculo_pb_search;
        if (button == PLAYER_BUTTON_VIDEO_ZOOM) return R.string.oculo_pb_zoom;
        if (button == PLAYER_BUTTON_VIDEO_ROTATE) return R.string.oculo_pb_rotate;
        if (button == PLAYER_BUTTON_VIDEO_FLIP) return R.string.oculo_pb_flip;
        if (button == PLAYER_BUTTON_SOUND_OFF) return R.string.oculo_pb_sound_off;
        if (button == PLAYER_BUTTON_AFR) return R.string.oculo_pb_afr;
        if (button == PLAYER_BUTTON_CONTENT_BLOCK) return R.string.oculo_pb_sponsorblock;
        if (button == PLAYER_BUTTON_VIDEO_STATS) return R.string.oculo_pb_stats;
        return R.string.oculo_pb_gear;
    }

    /**
     * Upstream's action id of a button (VideoPlayerGlue's actions, PlayerUIController's onButtonClicked), or 0 for
     * play / pause, previous and next, which the glue handles itself.
     */
    public static int actionId(int button) {
        if (button == PLAYER_BUTTON_OPEN_CHANNEL) return R.id.action_channel;
        if (button == PLAYER_BUTTON_VIDEO_INFO) return R.id.action_info;
        if (button == PLAYER_BUTTON_SUBSCRIBE) return R.id.action_subscribe;
        if (button == PLAYER_BUTTON_REPEAT_MODE) return R.id.action_repeat;
        if (button == PLAYER_BUTTON_VIDEO_SPEED) return R.id.action_video_speed;
        if (button == PLAYER_BUTTON_SEEK_INTERVAL) return R.id.action_seek_interval;
        if (button == PLAYER_BUTTON_LIKE) return R.id.action_thumbs_up;
        if (button == PLAYER_BUTTON_DISLIKE) return R.id.action_thumbs_down;
        if (button == PLAYER_BUTTON_CHAT) return R.id.action_chat;
        if (button == PLAYER_BUTTON_ADD_TO_PLAYLIST) return R.id.action_playlist_add;
        if (button == PLAYER_BUTTON_SHARE) return R.id.action_share;
        if (button == PLAYER_BUTTON_PLAYBACK_QUEUE) return R.id.action_playback_queue;
        if (button == PLAYER_BUTTON_SUBTITLES) return R.id.lb_control_closed_captioning;
        if (button == PLAYER_BUTTON_PIP) return R.id.action_pip;
        if (button == PLAYER_BUTTON_SCREEN_DIMMING) return R.id.action_screen_dimming;
        if (button == PLAYER_BUTTON_SEARCH) return R.id.action_search;
        if (button == PLAYER_BUTTON_VIDEO_ZOOM) return R.id.action_video_zoom;
        if (button == PLAYER_BUTTON_VIDEO_ROTATE) return R.id.action_rotate;
        if (button == PLAYER_BUTTON_VIDEO_FLIP) return R.id.action_flip;
        if (button == PLAYER_BUTTON_SOUND_OFF) return R.id.action_sound_off;
        if (button == PLAYER_BUTTON_AFR) return R.id.action_afr;
        if (button == PLAYER_BUTTON_CONTENT_BLOCK) return R.id.action_content_block;
        if (button == PLAYER_BUTTON_VIDEO_STATS) return R.id.action_video_stats;
        if (button == PLAYER_BUTTON_HIGH_QUALITY) return R.id.lb_control_high_quality;
        return 0;
    }

    /** The button of an upstream action id, 0 if none. */
    public static int buttonOf(int actionId) {
        for (int button : OculoPlayerButtons.ORDER) {
            if (actionId(button) == actionId && actionId != 0) {
                return button;
            }
        }
        return actionId != 0 && actionId == R.id.action_video_stats ? PLAYER_BUTTON_VIDEO_STATS : 0;
    }
}
