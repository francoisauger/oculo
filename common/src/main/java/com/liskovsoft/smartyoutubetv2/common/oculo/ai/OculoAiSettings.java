package com.liskovsoft.smartyoutubetv2.common.oculo.ai;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionCategory;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem;
import com.liskovsoft.smartyoutubetv2.common.oculo.settings.OculoOptionItem;
import com.liskovsoft.smartyoutubetv2.common.oculo.settings.OculoSettingsNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Oculo (0.15.0): the three rows of Settings › System (simple mode), before « Advanced mode »: « AI key » (opens the
 * key screen, value « Gemini · …a1b2 » or « None »), then, only once a key is there, « Voice recognition » (Android or
 * a provider with speech-to-text) and « Smart search » (switch). The Settings screen rebuilds its model when the key
 * screen closes (window focus back), so the rows follow the key at once.
 */
public final class OculoAiSettings {
    /** The key screen (smarttubetv, declared in the flavor's manifest only). */
    public static final String KEY_ACTIVITY = "com.liskovsoft.smartyoutubetv2.tv.oculo.ai.OculoAiKeyActivity";
    public static final String EXTRA_PROVIDER = "provider";

    private OculoAiSettings() {
    }

    public static void addRows(Context c, List<OculoSettingsNode> rows) {
        if (!OculoAi.isEnabled(c)) {
            return;
        }
        // One provider today: the row opens its key screen. With several, it would open a short chooser first.
        OculoAiProvider provider = OculoAi.active(c);
        final OculoAiProvider target = provider != null ? provider : OculoAi.providers().get(0);

        String keyLabel = c.getString(R.string.oculo_ai_set_key);
        OculoOptionItem.Simple keyItem = new OculoOptionItem.Simple(keyLabel, null, false, selected -> openKeyScreen(c, target));
        OculoSettingsNode key = OculoSettingsNode.action("oculo_ai_set_key", keyLabel, c.getString(R.string.oculo_ai_sum_key), keyItem,
                context -> keyValue(context, target));
        rows.add(key);

        if (provider == null) {
            return;
        }

        List<String> choices = OculoAi.voiceChoices(c);
        if (choices.size() > 1) {
            String label = c.getString(R.string.oculo_ai_set_voice);
            List<OptionItem> options = new ArrayList<>();
            for (String id : choices) {
                OculoAiProvider p = OculoAi.provider(id);
                String title = p != null ? p.displayName() : c.getString(R.string.oculo_ai_val_android);
                options.add(new OculoOptionItem.Choice(title, () -> id.equals(OculoAi.voiceChoice(c)), () -> OculoAi.setVoice(c, id))
                        .setKey("oculo_ai_set_voice"));
            }
            rows.add(OculoSettingsNode.choice("oculo_ai_set_voice", label, c.getString(R.string.oculo_ai_sum_voice),
                    OptionCategory.from(-1, OptionCategory.TYPE_RADIO_LIST, label, options)));
        }

        String smartLabel = c.getString(R.string.oculo_ai_set_smart);
        rows.add(OculoSettingsNode.toggle("oculo_ai_set_smart", smartLabel, c.getString(R.string.oculo_ai_sum_smart),
                new OculoOptionItem.Simple(smartLabel, null, OculoAi.isSmartSearchChosen(c), on -> OculoAi.setSmartSearch(c, on))
                        .setKey("oculo_ai_set_smart")));
    }

    /** « Gemini · …a1b2 », « Gemini · refused », « Add it again » or « None ». */
    static CharSequence keyValue(Context c, OculoAiProvider p) {
        switch (OculoAiKeys.state(c, p.id())) {
            case SAVED:
                return c.getString(R.string.oculo_ai_val_key, p.displayName(), OculoAiKeys.hint(c, p.id()));
            case REFUSED:
                return c.getString(R.string.oculo_ai_val_refused, p.displayName());
            case LOST:
                return c.getString(R.string.oculo_ai_val_lost);
            default:
                return c.getString(R.string.oculo_ai_val_none);
        }
    }

    public static void openKeyScreen(Context c, OculoAiProvider p) {
        Intent i = new Intent().setClassName(c.getPackageName(), KEY_ACTIVITY).putExtra(EXTRA_PROVIDER, p.id());
        if (!(c instanceof Activity)) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            c.startActivity(i);
        } catch (Exception e) {
            OculoAi.log("settings: key screen not available (%s)", e.getClass().getSimpleName());
        }
    }
}
