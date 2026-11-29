package com.liskovsoft.smartyoutubetv2.common.oculo;

import android.content.Context;

import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.listener.PlayerEventListener;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerUI;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionCategory;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData;

import java.lang.ref.WeakReference;
import java.util.Map;

import static com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData.*;

/**
 * Oculo (0.17.0): the top of the gear's panel (upstream's « Advanced playback settings », HQDialogController). The gear
 * replaces the HQ button and opens the same rounded panel, which now starts with what is not on the bar:
 * Quality (upstream's video formats list), then one row per button off the bar (Speed, Playback mode, Background
 * playback, Screen off, Search first, as on the design board), Sleep timer, Video stats (always here, never on the
 * bar), the other buttons off the bar; upstream's categories follow unchanged.
 *
 * <p>A row runs exactly what its button runs: {@code onButtonClicked()} (or the long press for the buttons whose long
 * press opens their choices: playback mode, subtitles, auto frame rate) through the player's main controller, with the
 * button's current state. Rows that open their own list keep the panel underneath (Back comes back to it); rows that
 * act on the video close the panel first.</p>
 */
public final class OculoPlayerPanel {
    private OculoPlayerPanel() {
    }

    public static boolean isEnabled(Context context) {
        return OculoPlayerBarData.isEnabled(context);
    }

    /** The panel's title: « Settings &amp; more » with the bar on, upstream's otherwise. */
    public static String title(Context context, String upstream) {
        return isEnabled(context) ? context.getString(R.string.oculo_pb_panel_title) : upstream;
    }

    /**
     * Appends the top rows. Takes the video formats and the sleep timer out of {@code categories} (upstream appends the
     * rest after this call).
     */
    public static void appendTop(Context context, PlaybackView player, PlayerEventListener main, AppDialogPresenter presenter,
                                 Map<Integer, OptionCategory> categories, int videoFormatsId, int sleepTimerId) {
        if (!isEnabled(context) || player == null || main == null || presenter == null) {
            return;
        }

        int mask = OculoPlayerBarData.read(context);

        OptionCategory quality = categories.remove(videoFormatsId);
        if (quality != null) {
            presenter.appendCategory(OptionCategory.from(quality.id, quality.type,
                    context.getString(R.string.oculo_pb_quality), quality.options));
        }

        int[] off = OculoPlayerButtons.offBar(mask);
        int firstCount = 0;
        for (int button : off) {
            if (contains(OculoPlayerButtons.PANEL_FIRST, button)) {
                appendRow(context, player, main, presenter, button);
                firstCount++;
            }
        }

        OptionCategory sleep = categories.remove(sleepTimerId);
        if (sleep != null) {
            presenter.appendCategory(sleep);
        }

        appendRow(context, player, main, presenter, PLAYER_BUTTON_VIDEO_STATS);

        for (int i = firstCount; i < off.length; i++) {
            appendRow(context, player, main, presenter, off[i]);
        }
    }

    private static void appendRow(Context context, PlaybackView player, PlayerEventListener main, AppDialogPresenter presenter,
                                  int button) {
        CharSequence title = context.getString(OculoPlayerBarData.labelRes(button));
        if (value(context, player, button) != null) { // shown at the right of the row (OculoPanel.decorate)
            WeakReference<Context> contextRef = new WeakReference<>(context); // the activity and the player: not kept
            WeakReference<PlaybackView> playerRef = new WeakReference<>(player);
            OculoPanelInfo.putRowValue(title, () -> {
                Context c = contextRef.get();
                PlaybackView p = playerRef.get();
                return c != null && p != null ? value(c, p, button) : null;
            });
        }
        presenter.appendSingleButton(UiOptionItem.from(title, option -> run(player, main, presenter, button)));
    }

    /** The value at the right of a row, or null. */
    private static CharSequence value(Context context, PlaybackView player, int button) {
        if (button == PLAYER_BUTTON_VIDEO_SPEED) {
            float speed = PlayerData.instance(context).getSpeed();
            return (speed == (long) speed ? String.format("%.1f", speed) : String.valueOf(speed)) + "x";
        }
        if (button == PLAYER_BUTTON_REPEAT_MODE) {
            int res = playbackModeRes(PlayerData.instance(context).getPlaybackMode());
            return res != 0 ? context.getString(res) : null;
        }
        if (button == PLAYER_BUTTON_VIDEO_STATS || button == PLAYER_BUTTON_SUBTITLES || button == PLAYER_BUTTON_SOUND_OFF
                || button == PLAYER_BUTTON_AFR) {
            int id = OculoPlayerBarData.actionId(button);
            return context.getString(player.getButtonState(id) == PlayerUI.BUTTON_ON ? R.string.oculo_pb_on : R.string.oculo_pb_off);
        }
        return null;
    }

    static int playbackModeRes(int mode) {
        switch (mode) {
            case PlayerConstants.PLAYBACK_MODE_ALL: return R.string.oculo_val_play_next;
            case PlayerConstants.PLAYBACK_MODE_ONE: return R.string.oculo_val_repeat_it;
            case PlayerConstants.PLAYBACK_MODE_SHUFFLE: return R.string.oculo_val_shuffle;
            case PlayerConstants.PLAYBACK_MODE_LIST: return R.string.oculo_val_playlist_only;
            case PlayerConstants.PLAYBACK_MODE_REVERSE_LIST: return R.string.oculo_val_playlist_reverse;
            case PlayerConstants.PLAYBACK_MODE_PAUSE: return R.string.oculo_val_pause;
            case PlayerConstants.PLAYBACK_MODE_CLOSE: return R.string.oculo_val_stop;
        }
        return 0;
    }

    /** True for rows whose button opens its own list or panel: the gear panel stays underneath. */
    static boolean opensList(int button) {
        return button == PLAYER_BUTTON_VIDEO_SPEED || button == PLAYER_BUTTON_REPEAT_MODE || button == PLAYER_BUTTON_SUBTITLES
                || button == PLAYER_BUTTON_ADD_TO_PLAYLIST || button == PLAYER_BUTTON_CHAT || button == PLAYER_BUTTON_VIDEO_INFO
                || button == PLAYER_BUTTON_PLAYBACK_QUEUE || button == PLAYER_BUTTON_SEEK_INTERVAL
                || button == PLAYER_BUTTON_VIDEO_ZOOM || button == PLAYER_BUTTON_AFR || button == PLAYER_BUTTON_CONTENT_BLOCK
                || button == PLAYER_BUTTON_SHARE;
    }

    /** True for rows that run the button's long press (its list of choices) rather than its short press. */
    static boolean usesLongPress(int button) {
        return button == PLAYER_BUTTON_REPEAT_MODE || button == PLAYER_BUTTON_SUBTITLES || button == PLAYER_BUTTON_AFR;
    }

    private static void run(PlaybackView player, PlayerEventListener main, AppDialogPresenter presenter, int button) {
        if (!opensList(button)) {
            presenter.closeDialog();
        }

        if (button == PLAYER_BUTTON_PLAY_PAUSE) {
            player.setPlayWhenReady(!player.getPlayWhenReady());
            return;
        }
        if (button == PLAYER_BUTTON_PREVIOUS) {
            main.onPreviousClicked();
            return;
        }
        if (button == PLAYER_BUTTON_NEXT) {
            main.onNextClicked();
            return;
        }

        int id = OculoPlayerBarData.actionId(button);
        if (id == 0) {
            return;
        }
        int state = player.getButtonState(id);
        if (usesLongPress(button)) {
            main.onButtonLongClicked(id, state);
        } else {
            main.onButtonClicked(id, state);
        }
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
