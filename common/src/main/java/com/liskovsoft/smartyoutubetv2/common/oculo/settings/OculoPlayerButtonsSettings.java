package com.liskovsoft.smartyoutubetv2.common.oculo.settings;

import android.content.Context;

import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.oculo.OculoPlayerBarData;
import com.liskovsoft.smartyoutubetv2.common.oculo.OculoPlayerButtons;

import java.util.ArrayList;
import java.util.List;

/**
 * Oculo (0.17.0): Settings › Playback › « Player buttons », in simple mode. One switch per button, « on the bar » or
 * not, by logical group (Channel &amp; info, Playback, Actions, More…), the gear always on, a cap of
 * {@link OculoPlayerButtons#MAX_ON_BAR} (a switch that would go past it stays off and says why), « Reset to default ».
 * Show / hide only: the order is the bar's own. What is off stays in the gear panel ({@code OculoPlayerPanel}).
 *
 * Writes upstream's own preference (PlayerTweaksData's player buttons) through {@link OculoPlayerBarData}; upstream's
 * « Player buttons » checklist (Playback › Advanced › Player screen) is merged into this row (OculoSettingsMap, M).
 */
final class OculoPlayerButtonsSettings {
    static final int[] GROUP_TITLES = {
            R.string.oculo_pb_group_channel, R.string.oculo_pb_group_playback, R.string.oculo_pb_group_actions,
            R.string.oculo_pb_group_more
    };
    static final String KEY = "oculo_pb_setting";

    private OculoPlayerButtonsSettings() {
    }

    static boolean isEnabled(Context context) {
        return OculoPlayerBarData.isEnabled(context);
    }

    /** The « Player buttons » row (a page). */
    static OculoSettingsNode create(Context context) {
        int mask = OculoPlayerBarData.read(context);
        int onBar = OculoPlayerButtons.count(mask);
        int max = OculoPlayerButtons.MAX_ON_BAR;
        List<OculoSettingsNode> children = new ArrayList<>();

        for (int group = 0; group < OculoPlayerButtons.GROUP_COUNT; group++) {
            String heading = context.getString(GROUP_TITLES[group]);
            children.add(OculoSettingsNode.heading(KEY + "/group" + group, heading));

            for (int button : OculoPlayerButtons.inGroup(group)) {
                String title = context.getString(OculoPlayerBarData.labelRes(button));
                String key = KEY + "/" + Integer.toBinaryString(button);

                if (button == OculoPlayerButtons.GEAR) {
                    title = context.getString(R.string.oculo_pb_gear_setting);
                    OculoOptionItem gear = new OculoOptionItem.Simple(title, null, true, null) {
                        @Override
                        public boolean isSelected() {
                            return true;
                        }

                        @Override
                        public void onSelect(boolean isSelected) {
                            // Always on the bar
                        }
                    };
                    children.add(OculoSettingsNode.toggle(key, title, context.getString(R.string.oculo_pb_always_on) + ". "
                            + context.getString(R.string.oculo_pb_in_gear), gear));
                    continue;
                }

                children.add(OculoSettingsNode.toggle(key, title, null, new ButtonItem(context, button, title).setKey(key)));
            }
        }

        OculoOptionItem.Simple reset = new OculoOptionItem.Simple(context.getString(R.string.oculo_pb_reset), null, false, selected -> {
            OculoPlayerBarData.write(context, OculoPlayerButtons.DEFAULT);
            MessageHelpers.showMessage(context, R.string.oculo_pb_reset_done);
            OculoSettingsTiles.onAdvancedModeChanged(context); // rebuilds the open Settings screen
        });
        children.add(OculoSettingsNode.action(KEY + "/reset", context.getString(R.string.oculo_pb_reset),
                context.getString(R.string.oculo_pb_reset_sum), reset, null));

        String summary = onBar >= max ? context.getString(R.string.oculo_pb_page_full, onBar, max)
                : context.getString(R.string.oculo_pb_page_sum, max, onBar);
        OculoSettingsNode page = new OculoSettingsNode(OculoSettingsNode.PAGE, KEY, context.getString(R.string.oculo_pb_setting),
                summary, null, null, children, false);
        page.valueText = c -> c.getString(R.string.oculo_pb_value, OculoPlayerButtons.count(OculoPlayerBarData.read(c)), max);
        return page;
    }

    /** One button: on the bar or not. Its state is read live, so the bar's rules always win. */
    private static final class ButtonItem extends OculoOptionItem {
        private final Context mContext;
        private final int mButton;

        ButtonItem(Context context, int button, CharSequence title) {
            super(null, title, null, false);
            mContext = context;
            mButton = button;
        }

        @Override
        public boolean isSelected() {
            return OculoPlayerButtons.isOnBar(OculoPlayerBarData.read(mContext), mButton);
        }

        @Override
        public void onSelect(boolean isSelected) {
            int mask = OculoPlayerBarData.read(mContext);

            if (isSelected && !OculoPlayerButtons.canTurnOn(mask, mButton)) {
                MessageHelpers.showMessage(mContext, mContext.getString(R.string.oculo_pb_full_toast,
                        OculoPlayerButtons.count(mask), OculoPlayerButtons.MAX_ON_BAR));
                return;
            }

            OculoPlayerBarData.write(mContext, OculoPlayerButtons.toggle(mask, mButton, isSelected));
            notifyChanged();
        }
    }
}
