package com.liskovsoft.smartyoutubetv2.tv.oculo.ai;

import com.liskovsoft.smartyoutubetv2.common.misc.MotherActivity;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.liskovsoft.smartyoutubetv2.common.oculo.OculoQr;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAi;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiKeys;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiProvider;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiSettings;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiSlot;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.keys.KeyBox;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.keys.KeyPairing;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.keys.PairPage;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.keys.PairingServer;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

/**
 * Oculo (0.15.0): Settings › System › « AI key »: add, replace, check or remove the user's own key without typing it on
 * the TV (OCULO.md « AI key, voice and smart search »; ported from Frank's Bar's key screen, in the sign-in screen's
 * look). The key slot comes from the intent ({@link OculoAiSettings#EXTRA_SLOT}: the main key, or the voice key);
 * the service is chosen here, on the TV, before the QR code (« choose »: one pill per provider, the focused one
 * explained below; the voice key offers only the providers that can hear), so the pairing itself is 0.15.0's, unchanged.
 * <p>
 * States: home (none / saved / refused / lost), choose (the service), pairing (the TV serves a one-time page: QR code +
 * address + code), done, expired, locked, nonet, error, confirm (remove), verifying. Back: from any state to home (stopping the
 * server), from home out. The server never outlives the pairing state: stopped on Back, when the activity stops (the
 * app goes to the background, another screen comes over it), after the key is saved, and by itself after 10 minutes.
 * Not exported: only Oculo's Settings open it.
 */
public final class OculoAiKeyActivity extends MotherActivity {
    /** What {@code adb shell dumpsys activity <this activity> oculo-pairing} prints (the DUMP permission only). */
    private static volatile String sPairingInfo;

    private final Handler mMain = new Handler(Looper.getMainLooper());
    private OculoAiSlot mSlot;
    /** The slot's provider, or the one chosen for the pairing; null before a choice when the slot is empty. */
    private OculoAiProvider mProvider;
    private TextView mTitle;
    private TextView mChip;
    private TextView mWhy;
    private View mPairBox;
    private TextView mAddress;
    private TextView mCode;
    private View mWaitRow;
    private View mWaitSpinner;
    private TextView mWaitText;
    private TextView mStatus;
    private TextView mWifi;
    private ImageView mQr;
    private View mBusy;
    private TextView mBusyText;
    private TextView mMsg;
    private TextView mWhere;
    private LinearLayout mActs;
    private Bitmap mQrBitmap;
    private String mState = "home";
    private String mNote;
    private PairingServer mServer;
    /** Bumped at every pairing start / stop: late events of an old server are ignored. */
    private int mGen;
    private String mSavedHint;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mSlot = OculoAiSlot.of(getIntent().getStringExtra(OculoAiSettings.EXTRA_SLOT));
        if (mSlot == null) {
            mSlot = OculoAiSlot.MAIN;
        }
        setContentView(R.layout.oculo_ai_key);
        mTitle = findViewById(R.id.oculo_ai_title);
        mChip = findViewById(R.id.oculo_ai_provider);
        mWhy = findViewById(R.id.oculo_ai_why);
        mPairBox = findViewById(R.id.oculo_ai_pair);
        mAddress = findViewById(R.id.oculo_ai_address);
        mCode = findViewById(R.id.oculo_ai_code);
        mWaitRow = findViewById(R.id.oculo_ai_wait);
        mWaitSpinner = findViewById(R.id.oculo_ai_wait_spinner);
        mWaitText = findViewById(R.id.oculo_ai_wait_text);
        mStatus = findViewById(R.id.oculo_ai_status);
        mWifi = findViewById(R.id.oculo_ai_wifi);
        mQr = findViewById(R.id.oculo_ai_qr);
        mBusy = findViewById(R.id.oculo_ai_busy);
        mBusyText = findViewById(R.id.oculo_ai_busy_text);
        mMsg = findViewById(R.id.oculo_ai_msg);
        mWhere = findViewById(R.id.oculo_ai_where);
        mActs = findViewById(R.id.oculo_ai_actions);
        mTitle.setText(mSlot == OculoAiSlot.VOICE ? R.string.oculo_ai_key_title_voice
                : OculoAi.isSplit(this) ? R.string.oculo_ai_set_key_smart : R.string.oculo_ai_key_title);
        render("home");
    }

    // ------------------------------------------------------------------ states

    private void render(String state) {
        mState = state;
        boolean pairing = "pairing".equals(state);
        if (!pairing) {
            stopPairing();
        }
        mMain.removeCallbacks(mLateHint);
        mWhy.setVisibility(pairing ? View.GONE : View.VISIBLE);
        mPairBox.setVisibility(pairing ? View.VISIBLE : View.GONE);
        mWhere.setVisibility(View.GONE);
        if ("home".equals(state)) {
            mProvider = OculoAi.slotProvider(this, mSlot); // the saved key's service (null when none)
        }
        showProvider();
        mBusy.setVisibility("verifying".equals(state) ? View.VISIBLE : View.GONE);
        mBusyText.setText(mProvider != null ? getString(R.string.oculo_ai_key_verifying, mProvider.displayName()) : "");
        CharSequence msg = "";
        mActs.removeAllViews();
        String p = mProvider != null ? mProvider.displayName() : "";
        switch (state) {
            case "home": {
                if (Build.VERSION.SDK_INT < 23) {
                    msg = getString(R.string.oculo_ai_key_unsupported);
                    act("back", R.string.oculo_ai_act_back);
                    break;
                }
                OculoAiKeys.State st = OculoAi.keyState(this, mSlot);
                if (mProvider == null && (st == OculoAiKeys.State.SAVED || st == OculoAiKeys.State.REFUSED)) {
                    st = OculoAiKeys.State.LOST; // a key without its service: ask for it again
                }
                String hint = st == OculoAiKeys.State.SAVED || st == OculoAiKeys.State.REFUSED ? OculoAi.keyHint(this, mSlot) : null;
                switch (st) {
                    case SAVED:
                        msg = msg(getString(R.string.oculo_ai_key_saved, p, hint), mNote != null ? mNote : savedWhy());
                        act("choose", R.string.oculo_ai_act_replace);
                        act("check", R.string.oculo_ai_act_check);
                        act("remove", R.string.oculo_ai_act_remove);
                        act("back", R.string.oculo_ai_act_back);
                        break;
                    case REFUSED:
                        msg = msg(getString(R.string.oculo_ai_key_refused, p, hint), mNote != null ? mNote : getString(R.string.oculo_ai_key_refused_why));
                        act("choose", R.string.oculo_ai_act_replace);
                        act("check", R.string.oculo_ai_act_check);
                        act("remove", R.string.oculo_ai_act_remove);
                        act("back", R.string.oculo_ai_act_back);
                        break;
                    case LOST:
                        msg = msg(getString(R.string.oculo_ai_key_lost), getString(R.string.oculo_ai_key_lost_why));
                        act("choose", R.string.oculo_ai_act_add);
                        act("back", R.string.oculo_ai_act_back);
                        break;
                    default:
                        msg = mNote != null ? mNote : getString(R.string.oculo_ai_key_none); // « Key removed. » after a removal
                        act("choose", R.string.oculo_ai_act_add);
                        act("back", R.string.oculo_ai_act_back);
                        break;
                }
                mNote = null;
                break;
            }
            case "choose": {
                // One pill per service (the voice key: only those that can hear), the focused one explained below.
                // Replacing a key: its service first, so OK keeps it.
                msg = getString(mSlot == OculoAiSlot.VOICE ? R.string.oculo_ai_key_choose_voice : R.string.oculo_ai_key_choose);
                List<OculoAiProvider> list = new ArrayList<>(mSlot == OculoAiSlot.VOICE ? OculoAi.speechProviders() : OculoAi.providers());
                OculoAiProvider current = OculoAi.slotProvider(this, mSlot);
                if (current != null && list.remove(current)) {
                    list.add(0, current);
                }
                for (OculoAiProvider one : list) {
                    Button b = act("pair:" + one.id(), one.displayName());
                    b.setOnFocusChangeListener((v, has) -> {
                        if (has) {
                            mWhere.setText(about(one));
                        }
                    });
                }
                act("home", R.string.oculo_ai_act_back);
                mWhere.setText(about(list.get(0)));
                mWhere.setVisibility(View.VISIBLE);
                break;
            }
            case "pairing":
                act("back", R.string.oculo_ai_act_back);
                break;
            case "done":
                msg = msg(getString(R.string.oculo_ai_key_done), doneWhy(p));
                act("close", R.string.oculo_ai_act_done);
                break;
            case "expired":
                msg = msg(getString(R.string.oculo_ai_key_expired), getString(R.string.oculo_ai_key_expired_why));
                act("pair:" + pid(), R.string.oculo_ai_act_new_code);
                act("home", R.string.oculo_ai_act_back);
                break;
            case "locked":
                msg = msg(getString(R.string.oculo_ai_key_locked), getString(R.string.oculo_ai_key_locked_why));
                act("pair:" + pid(), R.string.oculo_ai_act_new_code);
                act("home", R.string.oculo_ai_act_back);
                break;
            case "nonet":
                msg = msg(getString(R.string.oculo_ai_key_no_network), getString(R.string.oculo_ai_key_no_network_why));
                act("pair:" + pid(), R.string.oculo_ai_act_retry);
                act("home", R.string.oculo_ai_act_back);
                break;
            case "error":
                msg = msg(getString(R.string.oculo_ai_key_error), getString(R.string.oculo_ai_key_error_why));
                act("pair:" + pid(), R.string.oculo_ai_act_retry);
                act("home", R.string.oculo_ai_act_back);
                break;
            case "confirm":
                // « Keep it » first and focused: Remove is never the default
                msg = msg(getString(R.string.oculo_ai_key_confirm), getString(mSlot == OculoAiSlot.VOICE
                        ? R.string.oculo_ai_key_confirm_why_voice : R.string.oculo_ai_key_confirm_why));
                act("home", R.string.oculo_ai_act_keep);
                act("remove!", R.string.oculo_ai_act_remove_yes);
                break;
            case "verifying":
                act("home", R.string.oculo_ai_act_back);
                break;
            default:
                break;
        }
        mMsg.setText(msg);
        mMsg.setVisibility(msg.length() > 0 ? View.VISIBLE : View.GONE);
        focusFirst();
        OculoAi.log("key screen: %s %s", mSlot.id, state);
    }

    /**
     * The primary action takes the focus (« Add a key » with no key, never « Back »), now and once laid out: on the
     * first frame the window may not have handed focus to the content yet.
     */
    private void focusFirst() {
        if (mActs.getChildCount() == 0) {
            return;
        }
        final View first = mActs.getChildAt(0);
        first.requestFocus();
        mActs.post(() -> {
            if (first.getParent() == mActs && mActs.indexOfChild(first) == 0 && !first.isFocused()) {
                first.requestFocus();
            }
        });
    }

    private String pid() {
        return mProvider != null ? mProvider.id() : "";
    }

    /** The chip next to the title: the service, once known. */
    private void showProvider() {
        mChip.setText(mProvider != null ? mProvider.displayName() : "");
        mChip.setVisibility(mProvider != null ? View.VISIBLE : View.GONE);
        CharSequence why = getString(mSlot == OculoAiSlot.VOICE ? R.string.oculo_ai_key_why_voice : R.string.oculo_ai_key_why_all);
        why = why + " " + (mProvider != null ? getString(mProvider.hasFreeTier() ? R.string.oculo_ai_key_billed_free
                : R.string.oculo_ai_key_billed, mProvider.accountName()) : getString(R.string.oculo_ai_key_billed_any));
        mWhy.setText(why);
    }

    /** What a service does in Oculo, and where its key is made (under the pills of « choose »). */
    private CharSequence about(OculoAiProvider p) {
        int res;
        switch (p.id()) {
            case "openai":
                res = R.string.oculo_ai_about_openai;
                break;
            case "anthropic":
                res = R.string.oculo_ai_about_anthropic;
                break;
            case "openrouter":
                res = R.string.oculo_ai_about_openrouter;
                break;
            default:
                res = R.string.oculo_ai_about_gemini;
                break;
        }
        String text = getString(res);
        return mSlot == OculoAiSlot.VOICE ? text + "\n" + getString(R.string.oculo_ai_key_choose_voice_note) : text;
    }

    /** Under « Key saved »: kept encrypted; and, when this service cannot hear and nothing else does, that the voice stays on Android. */
    private String savedWhy() {
        String base = getString(R.string.oculo_ai_key_saved_why);
        if (mProvider != null && !mProvider.hasSpeechToText() && mSlot == OculoAiSlot.MAIN && OculoAi.speechCandidate(this) == null) {
            return base + " " + getString(R.string.oculo_ai_key_no_voice, mProvider.displayName());
        }
        return base;
    }

    private String doneWhy(String p) {
        String hint = mSavedHint != null ? mSavedHint : "…";
        if (mSlot == OculoAiSlot.VOICE) {
            return getString(R.string.oculo_ai_key_done_why_voice, p, hint);
        }
        if (mProvider != null && !mProvider.hasSpeechToText() && OculoAi.speechCandidate(this) == null) {
            return getString(R.string.oculo_ai_key_done_why_smart, p, hint);
        }
        return getString(R.string.oculo_ai_key_done_why, p, hint);
    }

    private void onAct(String k) {
        if (k.startsWith("pair:")) {
            OculoAiProvider chosen = OculoAi.provider(k.substring(5));
            if (chosen == null) {
                render("choose");
                return;
            }
            mProvider = chosen;
            startPairing();
            return;
        }
        switch (k) {
            case "choose":
                render("choose");
                break;
            case "check":
                verify();
                break;
            case "remove":
                render("confirm");
                break;
            case "remove!":
                OculoAi.removeKey(this, mSlot);
                mNote = getString(R.string.oculo_ai_key_removed);
                render("home");
                break;
            case "home":
                render("home");
                break;
            case "close":
            case "back":
            default:
                finish();
                break;
        }
    }

    @Override
    public void onBackPressed() {
        if ("home".equals(mState) || "done".equals(mState)) {
            super.onBackPressed();
        } else if ("pairing".equals(mState)) {
            render("choose"); // back to the services, the QR code was for this one
        } else {
            render("home");
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // Never let the focus fall off the actions (the screen has nothing else focusable)
        if (getCurrentFocus() == null && mActs.getChildCount() > 0
                && (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                || keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN)) {
            mActs.getChildAt(0).requestFocus();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    // ------------------------------------------------------------------ pairing

    private final Runnable mLateHint = this::lateHint;

    /** 45 s and no page opened: most likely the phone is not on the TV's network. */
    private void lateHint() {
        if ("pairing".equals(mState)) {
            mWifi.setText(R.string.oculo_ai_key_wifi_late);
            mWifi.setTextColor(ContextCompat.getColor(this, R.color.oculo_white_focus));
        }
    }

    private void startPairing() {
        stopPairing();
        InetAddress lan = PairingServer.lanAddress();
        if (lan == null) {
            render("nonet");
            return;
        }
        final int gen = ++mGen;
        try {
            KeyPairing p = KeyPairing.create(mSlot.id, new SecureRandom(), System.currentTimeMillis());
            String lang = OculoAi.appLang(this);
            byte[] page = PairPage.build(this, p, lang, PairPage.config(p, lang, mProvider.displayName(), mProvider.keyPageUrl(),
                    mProvider.keyPageLabel(), mProvider.id(), mProvider.keyPrefix(), mProvider.hasFreeTier(), mSlot == OculoAiSlot.VOICE));
            mServer = PairingServer.start(lan, p, page, this::accept, new Events(gen));
            String url = mServer.url();
            mAddress.setText(url.replaceAll("/$", ""));
            mCode.setText(p.displayCode());
            setQr(url + "#" + p.code());
            sPairingInfo = "url=" + url + " code=" + p.code() + " session=" + p.session() + " pub=" + p.publicKey()
                    + " name=" + p.name() + " provider=" + mProvider.id() + " expires=" + p.expiresAt();
            OculoAi.log("keys: pairing open on %s (code shown on screen and to adb only)", url);
        } catch (Exception e) {
            OculoAi.log("keys: pairing failed (%s)", e.getClass().getSimpleName());
            stopPairing();
            render("error");
            return;
        }
        render("pairing");
        mWhere.setVisibility(View.GONE);
        setWait(getString(R.string.oculo_ai_key_wait), true);
        setStatus(null);
        mWifi.setText(R.string.oculo_ai_key_wifi);
        mWifi.setTextColor(ContextCompat.getColor(this, R.color.oculo_ai_muted));
        mMain.postDelayed(mLateHint, 45_000);
    }

    private void stopPairing() {
        mGen++;
        sPairingInfo = null;
        if (mServer != null) {
            mServer.stop();
            mServer = null;
        }
        mMain.removeCallbacks(mLateHint);
    }

    /** The server's sink (its thread): the provider's check, then the encrypted store. */
    private String accept(String name, String key) {
        OculoAiProvider provider = mProvider;
        OculoAiSlot slot = OculoAiSlot.of(name);
        if (provider == null || slot != mSlot) {
            return "store";
        }
        OculoAiProvider.Check r = provider.checkKey(OculoAi.baseUrl(this, provider), key);
        OculoAi.log("keys: %s check -> %s (%s slot)", provider.id(), r, slot.id);
        if (r == OculoAiProvider.Check.REFUSED) {
            return "refused";
        }
        if (r == OculoAiProvider.Check.NETWORK) {
            return "network";
        }
        return OculoAi.putKey(getApplicationContext(), slot, provider, key) ? null : "store";
    }

    /** Server events, moved to the main thread; dropped when that server is no longer the current one. */
    private final class Events implements PairingServer.Events {
        private final int mMine;

        Events(int gen) {
            mMine = gen;
        }

        private void post(Runnable r) {
            mMain.post(() -> {
                if (mMine == mGen && "pairing".equals(mState) && !isFinishing()) {
                    r.run();
                }
            });
        }

        @Override
        public void onPage() {
            post(() -> {
                mMain.removeCallbacks(mLateHint);
                mWifi.setText(R.string.oculo_ai_key_wifi);
                mWifi.setTextColor(ContextCompat.getColor(OculoAiKeyActivity.this, R.color.oculo_ai_muted));
                setWait(getString(R.string.oculo_ai_key_opened), false);
            });
        }

        @Override
        public void onChecking() {
            post(() -> {
                setWait(getString(R.string.oculo_ai_key_checking, mProvider.displayName()), true);
                setStatus(null);
            });
        }

        @Override
        public void onWrongCode(int left) {
            post(() -> setStatus(getString(R.string.oculo_ai_key_wrong_code, left)));
        }

        @Override
        public void onRejected(String why) {
            post(() -> {
                String p = mProvider.displayName();
                String text = "refused".equals(why) ? getString(R.string.oculo_ai_key_rejected_refused, p)
                        : "network".equals(why) ? getString(R.string.oculo_ai_key_rejected_network, p)
                        : "format".equals(why) ? getString(R.string.oculo_ai_key_rejected_format)
                        : getString(R.string.oculo_ai_key_rejected_store);
                setWait(getString(R.string.oculo_ai_key_opened), false);
                setStatus(text);
            });
        }

        @Override
        public void onSaved(String hint) {
            post(() -> {
                mSavedHint = hint;
                render("done");
            });
        }

        @Override
        public void onClosed(String why) {
            post(() -> render("locked".equals(why) ? "locked" : "expired".equals(why) ? "expired" : "error"));
        }

        @Override
        public void log(String line) {
            OculoAi.log("%s", line);
        }
    }

    // ------------------------------------------------------------------ check a saved key

    private void verify() {
        final OculoAi.Binding binding = OculoAi.binding(this, mSlot);
        if (binding == null) {
            render("home");
            return;
        }
        final String key = OculoAi.apiKey(this, binding);
        render("verifying");
        final android.content.Context app = getApplicationContext();
        final OculoAiProvider provider = binding.provider;
        final String base = OculoAi.baseUrl(this, provider);
        new Thread(() -> {
            OculoAiProvider.Check r = provider.checkKey(base, key);
            OculoAi.log("keys: %s check -> %s (%s slot)", provider.id(), r, binding.slot.id);
            if (r != OculoAiProvider.Check.NETWORK) {
                OculoAi.markRefused(app, binding, r == OculoAiProvider.Check.REFUSED);
            }
            final String hint = KeyBox.hint(key);
            mMain.post(() -> {
                if (!"verifying".equals(mState) || isFinishing()) {
                    return;
                }
                mNote = r == OculoAiProvider.Check.OK ? getString(R.string.oculo_ai_key_verified, provider.displayName(), hint)
                        : r == OculoAiProvider.Check.NETWORK ? getString(R.string.oculo_ai_key_verify_network, provider.displayName()) : null;
                render("home");
            });
        }, "oculo-key-check").start();
    }

    // ------------------------------------------------------------------ views

    private void setWait(String text, boolean spinner) {
        mWaitRow.setVisibility(text != null ? View.VISIBLE : View.GONE);
        mWaitSpinner.setVisibility(spinner ? View.VISIBLE : View.GONE);
        mWaitText.setText(text);
    }

    private void setStatus(String text) {
        mStatus.setText(text != null ? text : "");
        mStatus.setVisibility(text != null ? View.VISIBLE : View.GONE);
    }

    private void setQr(String data) {
        Bitmap b = OculoQr.toBitmap(data, 600);
        mQr.setImageDrawable(null);
        if (mQrBitmap != null) {
            mQrBitmap.recycle();
        }
        mQrBitmap = b;
        if (b != null) {
            BitmapDrawable d = new BitmapDrawable(getResources(), b);
            d.setFilterBitmap(false); // crisp modules
            mQr.setImageDrawable(d);
        }
    }

    /** A title line, then a smaller grey sentence (Roboto, as prose). */
    private CharSequence msg(String main, String small) {
        if (small == null) {
            return main;
        }
        SpannableStringBuilder sb = new SpannableStringBuilder(main).append("\n");
        int st = sb.length();
        sb.append(small);
        int size = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16, getResources().getDisplayMetrics());
        sb.setSpan(new AbsoluteSizeSpan(size), st, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(ContextCompat.getColor(this, R.color.oculo_ai_muted)), st, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new TypefaceSpan("sans-serif"), st, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    /** One action: the first is a filled pill, the others text buttons (white pill when focused), as on sign-in. */
    private Button act(String k, int label) {
        return act(k, getString(label));
    }

    private Button act(String k, CharSequence label) {
        boolean primary = mActs.getChildCount() == 0;
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        int pad = getResources().getDimensionPixelSize(R.dimen.oculo_pill_button_padding);
        b.setPadding(pad, 0, pad, 0);
        b.setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.oculo_pill_button_text_size));
        b.setTypeface(android.graphics.Typeface.create(primary ? "sans-serif-medium" : "sans-serif", android.graphics.Typeface.NORMAL));
        b.setBackgroundResource(primary ? R.drawable.oculo_pill_button_background : R.drawable.oculo_link_button_background);
        b.setTextColor(ContextCompat.getColorStateList(this, primary ? R.color.oculo_pill_button_text : R.color.oculo_link_button_text));
        b.setOnClickListener(v -> onAct(k));
        b.setId(View.generateViewId());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                getResources().getDimensionPixelSize(R.dimen.oculo_pill_button_height));
        if (!primary) {
            lp.leftMargin = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 12, getResources().getDisplayMetrics());
        }
        // D-pad: left and right along the row only (up and down stay)
        if (mActs.getChildCount() > 0) {
            View prev = mActs.getChildAt(mActs.getChildCount() - 1);
            prev.setNextFocusRightId(b.getId());
            b.setNextFocusLeftId(prev.getId());
        } else {
            b.setNextFocusLeftId(b.getId());
        }
        b.setNextFocusRightId(b.getId());
        b.setNextFocusUpId(b.getId());
        b.setNextFocusDownId(b.getId());
        mActs.addView(b, lp);
        return b;
    }

    // ------------------------------------------------------------------ lifetime

    /** The app went to the background, or another screen came over this one: no server while nobody sees the QR code. */
    @Override
    protected void onStop() {
        super.onStop();
        if ("pairing".equals(mState)) {
            OculoAi.log("keys: screen hidden, pairing stopped");
            render("home");
        }
    }

    @Override
    protected void onDestroy() {
        stopPairing();
        mMain.removeCallbacksAndMessages(null);
        mQr.setImageDrawable(null);
        if (mQrBitmap != null) {
            mQrBitmap.recycle();
            mQrBitmap = null;
        }
        super.onDestroy();
    }

    /**
     * {@code adb shell dumpsys activity com.francoisauger.oculo/com.liskovsoft.smartyoutubetv2.tv.oculo.ai.OculoAiKeyActivity
     * oculo-pairing}: the running pairing's address, code, session and public key (the DUMP permission: the shell and
     * the system, never another app), so a test script can hand a fake key over on the emulator. Never a key.
     */
    @Override
    public void dump(String prefix, FileDescriptor fd, PrintWriter writer, String[] args) {
        if (args != null && args.length > 0 && "oculo-pairing".equals(args[0])) {
            String info = sPairingInfo;
            writer.println(info != null ? info : "none");
            return;
        }
        super.dump(prefix, fd, writer, args);
    }
}
