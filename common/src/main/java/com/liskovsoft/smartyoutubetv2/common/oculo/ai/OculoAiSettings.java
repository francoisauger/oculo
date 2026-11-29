package com.liskovsoft.smartyoutubetv2.common.oculo.ai;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import androidx.annotation.Nullable;

import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionCategory;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.openrouter.OpenRouterProvider;
import com.liskovsoft.smartyoutubetv2.common.oculo.settings.OculoOptionItem;
import com.liskovsoft.smartyoutubetv2.common.oculo.settings.OculoSettingsNode;
import com.liskovsoft.smartyoutubetv2.common.utils.SimpleEditDialog;

import java.util.ArrayList;
import java.util.List;

/**
 * Oculo (0.15.0 in System, its own category « AI » since 0.16.0): the rows of Settings › AI.
 * <p>
 * Simple mode: « AI key » (opens the key screen of the MAIN slot; value « Gemini · …a1b2 » or « No key »). Once a key
 * is there: « Smart search » (switch), « Voice recognition » (Android or the key's service; when no key can hear, a
 * row that says so and offers a voice key instead of a dead choice), « Use a different key for voice » (switch) and,
 * when on, « Voice key » (the VOICE slot's key screen; the MAIN row is then called « Smart search key »). Advanced mode,
 * when the main key is an OpenRouter one: « OpenRouter model » (type another model id for smart search). The Settings screen rebuilds its
 * model when the key screen closes (window focus back), so the rows follow the keys at once. The category's text under
 * its title is {@code oculo_ai_tile_desc}.
 */
public final class OculoAiSettings {
    /** The key screen (smarttubetv, declared in the flavor's manifest only). */
    public static final String KEY_ACTIVITY = "com.liskovsoft.smartyoutubetv2.tv.oculo.ai.OculoAiKeyActivity";
    public static final String EXTRA_SLOT = "slot";

    private OculoAiSettings() {
    }

    /** The simple rows of the AI category. */
    public static void addRows(Context c, List<OculoSettingsNode> rows) {
        if (!OculoAi.isEnabled(c)) {
            return;
        }
        boolean split = OculoAi.isSplit(c);
        OculoAi.Binding main = OculoAi.smartBinding(c);

        String keyLabel = c.getString(split ? R.string.oculo_ai_set_key_smart : R.string.oculo_ai_set_key);
        String keySum = c.getString(main == null && !split ? R.string.oculo_ai_sum_key_none
                : split || !main.provider.hasSpeechToText() ? R.string.oculo_ai_sum_key_smart : R.string.oculo_ai_sum_key_all);
        rows.add(OculoSettingsNode.action("oculo_ai_set_key", keyLabel, keySum,
                new OculoOptionItem.Simple(keyLabel, null, false, selected -> openKeyScreen(c, OculoAiSlot.MAIN)),
                context -> keyValue(context, OculoAiSlot.MAIN)));

        if (main == null && !split) {
            return;
        }

        String smartLabel = c.getString(R.string.oculo_ai_set_smart);
        rows.add(OculoSettingsNode.toggle("oculo_ai_set_smart", smartLabel, c.getString(R.string.oculo_ai_sum_smart),
                new OculoOptionItem.Simple(smartLabel, null, OculoAi.isSmartSearchChosen(c), on -> OculoAi.setSmartSearch(c, on))
                        .setKey("oculo_ai_set_smart")));

        rows.add(voiceRow(c, split));

        String splitLabel = c.getString(R.string.oculo_ai_set_split);
        rows.add(OculoSettingsNode.toggle("oculo_ai_set_split", splitLabel, c.getString(R.string.oculo_ai_sum_split),
                new OculoOptionItem.Simple(splitLabel, null, split, on -> OculoAi.setSplit(c, on)).setKey("oculo_ai_set_split")));

        if (split) {
            String voiceKeyLabel = c.getString(R.string.oculo_ai_set_voice_key);
            rows.add(OculoSettingsNode.action("oculo_ai_set_voice_key", voiceKeyLabel, c.getString(R.string.oculo_ai_sum_voice_key),
                    new OculoOptionItem.Simple(voiceKeyLabel, null, false, selected -> openKeyScreen(c, OculoAiSlot.VOICE)),
                    context -> keyValue(context, OculoAiSlot.VOICE)));
        }
    }

    /** The advanced rows of the AI category (« OpenRouter model », when smart search's key is an OpenRouter one). */
    public static void addAdvancedRows(Context c, List<OculoSettingsNode> rows) {
        if (!OculoAi.isEnabled(c) || !usesOpenRouter(c)) {
            return;
        }
        String label = c.getString(R.string.oculo_ai_set_openrouter_model);
        OculoSettingsNode node = OculoSettingsNode.action("oculo_ai_set_openrouter_model", label,
                c.getString(R.string.oculo_ai_sum_openrouter_model, OpenRouterProvider.SMART_MODEL),
                new OculoOptionItem.Simple(label, null, false, selected -> editOpenRouterModel(c, label)),
                context -> {
                    String m = OculoAiModels.openRouterModel(context);
                    return m != null ? m : context.getString(R.string.oculo_ai_val_default);
                });
        rows.add(node.asAdvanced());
    }

    /** The model setting is for smart search, which always uses the MAIN key. */
    private static boolean usesOpenRouter(Context c) {
        OculoAiProvider p = OculoAi.slotProvider(c, OculoAiSlot.MAIN);
        return p != null && OpenRouterProvider.ID.equals(p.id()) && OculoAi.keyState(c, OculoAiSlot.MAIN) != OculoAiKeys.State.NONE;
    }

    private static void editOpenRouterModel(Context c, String title) {
        String current = OculoAiModels.openRouterModel(c);
        SimpleEditDialog.show(c, title, c.getString(R.string.oculo_ai_openrouter_model_hint), current != null ? current : "", value -> {
            String v = value == null ? "" : value.trim();
            boolean kept = OculoAiModels.setOpenRouterModel(c, v);
            if (!kept && !v.isEmpty()) {
                MessageHelpers.showMessage(c, R.string.oculo_ai_openrouter_model_bad);
            }
            return true;
        });
    }

    /**
     * « Voice recognition »: Android or the service that can hear. When no key can hear (an Anthropic key alone), the
     * row says so plainly and OK offers a voice key, instead of a choice with one dead value.
     */
    private static OculoSettingsNode voiceRow(Context c, boolean split) {
        String label = c.getString(R.string.oculo_ai_set_voice);
        OculoAi.Binding hears = OculoAi.speechCandidate(c);
        if (hears == null) {
            OculoAi.Binding main = OculoAi.smartBinding(c);
            CharSequence sum = split || main == null ? c.getString(R.string.oculo_ai_sum_voice_needs_key)
                    : c.getString(R.string.oculo_ai_sum_voice_cannot, main.provider.displayName());
            return OculoSettingsNode.action("oculo_ai_set_voice", label, sum,
                    new OculoOptionItem.Simple(label, null, false, selected -> {
                        if (!OculoAi.isSplit(c)) {
                            OculoAi.setSplit(c, true);
                        }
                        openKeyScreen(c, OculoAiSlot.VOICE);
                    }),
                    context -> context.getString(R.string.oculo_ai_val_android));
        }
        List<OptionItem> options = new ArrayList<>();
        for (String id : OculoAi.voiceChoices(c)) {
            String title = OculoAi.VOICE_AI.equals(id) ? hears.provider.displayName() : c.getString(R.string.oculo_ai_val_android);
            options.add(new OculoOptionItem.Choice(title, () -> id.equals(OculoAi.voiceChoice(c)), () -> OculoAi.setVoice(c, id))
                    .setKey("oculo_ai_set_voice"));
        }
        CharSequence sum = c.getString(hears.slot == OculoAiSlot.VOICE ? R.string.oculo_ai_sum_voice_slot : R.string.oculo_ai_sum_voice);
        return OculoSettingsNode.choice("oculo_ai_set_voice", label, sum, OptionCategory.from(-1, OptionCategory.TYPE_RADIO_LIST, label, options));
    }

    /** « Gemini · …a1b2 », « Gemini · refused », « Add it again » or « No key ». */
    public static CharSequence keyValue(Context c, OculoAiSlot slot) {
        OculoAiProvider p = OculoAi.slotProvider(c, slot);
        switch (OculoAi.keyState(c, slot)) {
            case SAVED:
                return p != null ? c.getString(R.string.oculo_ai_val_key, p.displayName(), OculoAi.keyHint(c, slot)) : c.getString(R.string.oculo_ai_val_none);
            case REFUSED:
                return c.getString(R.string.oculo_ai_val_refused, p != null ? p.displayName() : "");
            case LOST:
                return c.getString(R.string.oculo_ai_val_lost);
            default:
                return c.getString(R.string.oculo_ai_val_none);
        }
    }

    /** The category's text under its title. */
    @Nullable
    public static CharSequence description(Context c) {
        return OculoAi.isEnabled(c) ? c.getString(R.string.oculo_ai_tile_desc) : null;
    }

    public static void openKeyScreen(Context c, OculoAiSlot slot) {
        Intent i = new Intent().setClassName(c.getPackageName(), KEY_ACTIVITY).putExtra(EXTRA_SLOT, slot.id);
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
