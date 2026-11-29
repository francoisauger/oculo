package com.liskovsoft.smartyoutubetv2.tv.oculo;

import android.content.Context;
import android.text.TextUtils;

import androidx.core.content.ContextCompat;
import androidx.leanback.widget.Action;
import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.leanback.widget.PlaybackControlsRow;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.oculo.OculoPlayerBarData;
import com.liskovsoft.smartyoutubetv2.common.oculo.OculoPlayerButtons;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.Map;

/**
 * Oculo (0.17.0): fills the player's single row (docs/mockups/player-bar.html, option A « Three groups »). Every button
 * on the bar goes into the glue's primary actions, in {@link OculoPlayerButtons#ORDER}; the secondary row stays empty
 * (and hidden by the flavor's lb_playback_transport_controls_row.xml, which puts the row under the progress bar).
 * The row's layout in three groups and its pills are {@code OculoControlBar}'s.
 *
 * <p>The actions are upstream's own objects (VideoPlayerGlue's), so clicks, long presses, two-state icons, tooltips and
 * the remote's media keys (found in the adapters by key code) behave as before. Changed here: the HQ action becomes the
 * gear (icon and « More »), Description and Subscribe become text pills (their tooltip is left out, their name stays
 * for accessibility), the like button's tooltip shows the like count and the channel avatar's the channel name.</p>
 *
 * Flag {@code R.bool.oculo_player_bar} (false upstream: upstream's two rows).
 */
public final class OculoPlayerBar {
    /** Creates the glue's play / pause action (upstream's super.onCreatePrimaryActions()). */
    public interface PlayPauseFactory {
        Action create();
    }

    public interface Invalidator {
        void invalidate(Action action);
    }

    private OculoPlayerBar() {
    }

    public static boolean isEnabled(Context context) {
        return OculoPlayerBarData.isEnabled(context);
    }

    /** VideoPlayerGlue.onCreatePrimaryActions(): the whole row. */
    public static void fillRow(Context context, ArrayObjectAdapter adapter, Map<Integer, Action> actions,
                               Action previous, Action next, PlayPauseFactory playPause) {
        int mask = OculoPlayerBarData.read(context);
        prepare(context, actions);

        for (int button : OculoPlayerButtons.ORDER) {
            if ((mask & button) == 0) {
                continue;
            }

            Action action;
            if (button == PlayerTweaksData.PLAYER_BUTTON_PLAY_PAUSE) {
                action = playPause.create();
            } else if (button == PlayerTweaksData.PLAYER_BUTTON_PREVIOUS) {
                action = previous;
            } else if (button == PlayerTweaksData.PLAYER_BUTTON_NEXT) {
                action = next;
            } else {
                action = actions.get(OculoPlayerBarData.actionId(button));
            }

            if (action != null) {
                adapter.add(action);
            }
        }
    }

    private static void prepare(Context context, Map<Integer, Action> actions) {
        Action gear = actions.get(R.id.lb_control_high_quality);
        if (gear != null) {
            gear.setIcon(ContextCompat.getDrawable(context, R.drawable.oculo_player_gear));
            gear.setLabel1(context.getString(R.string.oculo_pb_gear));
            gear.setLabel2(context.getString(R.string.oculo_pb_panel_title));
        }

        Action save = actions.get(R.id.action_playlist_add); // « Save » as on the board (upstream: « Add to playlist »)
        if (save instanceof PlaybackControlsRow.MultiAction) {
            String name = context.getString(R.string.oculo_pb_save);
            ((PlaybackControlsRow.MultiAction) save).setLabels(new String[] {name, name});
            save.setLabel1(name);
        }

        textPill(actions.get(R.id.action_info), context.getString(R.string.oculo_pb_description));
        textPill(actions.get(R.id.action_subscribe), context.getString(R.string.oculo_pb_subscribe));
    }

    /** A text pill shows its name: no tooltip under it (empty label 1), the name kept as label 2 (accessibility). */
    private static void textPill(Action action, String name) {
        if (action == null) {
            return;
        }
        if (action instanceof PlaybackControlsRow.MultiAction) {
            ((PlaybackControlsRow.MultiAction) action).setLabels(new String[] {"", ""});
        }
        action.setLabel1("");
        action.setLabel2(name);
    }

    /** VideoPlayerGlue.setVideo() (after each metadata or dislike sync): the like count, the channel's name. */
    public static void onVideo(Context context, Map<Integer, Action> actions, Video video, Invalidator invalidator) {
        if (video == null) {
            return;
        }

        Action like = actions.get(R.id.action_thumbs_up);
        if (like instanceof PlaybackControlsRow.MultiAction) {
            String count = video.likeCount;
            String label = !TextUtils.isEmpty(count) ? count : context.getString(R.string.oculo_pb_like);
            if (!TextUtils.equals(label, like.getLabel1())) {
                ((PlaybackControlsRow.MultiAction) like).setLabels(new String[] {label, label});
                like.setLabel1(label); // no label 2: the tooltip follows the content description (ControlButtonPresenter)
                invalidator.invalidate(like);
            }
        }

        Action channel = actions.get(R.id.action_channel);
        String author = video.getAuthor();
        if (channel != null && !TextUtils.isEmpty(author) && !TextUtils.equals(author, channel.getLabel1())) {
            channel.setLabel1(author);
            invalidator.invalidate(channel);
        }
    }

    /** The bar button of an action, 0 if none. */
    public static int buttonOf(Action action) {
        if (action instanceof PlaybackControlsRow.PlayPauseAction) {
            return PlayerTweaksData.PLAYER_BUTTON_PLAY_PAUSE;
        }
        if (action instanceof PlaybackControlsRow.SkipPreviousAction) {
            return PlayerTweaksData.PLAYER_BUTTON_PREVIOUS;
        }
        if (action instanceof PlaybackControlsRow.SkipNextAction) {
            return PlayerTweaksData.PLAYER_BUTTON_NEXT;
        }
        return action != null ? OculoPlayerBarData.buttonOf((int) action.getId()) : 0;
    }
}
