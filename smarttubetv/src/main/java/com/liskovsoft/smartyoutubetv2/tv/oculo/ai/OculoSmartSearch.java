package com.liskovsoft.smartyoutubetv2.tv.oculo.ai;

import android.content.Context;
import android.content.res.Resources;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAi;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiFailure;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiModels;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiProvider;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoSmartQuery;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoSmartResult;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Oculo (0.15.0): smart search (OCULO.md « AI key, voice and smart search »). When a search, typed or spoken, looks
 * like a request in plain words ({@link OculoSmartQuery}) and the user has a key with « Smart search » on, the request
 * goes to the main key's provider (with its web search) which returns the YouTube search to run and one line saying what it
 * understood; Oculo then runs the normal YouTube search with that query. Plain keywords go straight to YouTube.
 * <p>
 * On screen, a line under the search bar: while it thinks, a spinner and « Understanding your request… »; then
 * « Search: Harrison Ford — <film>, trailer » over « Searched on YouTube: <query> ». A pill at its end, « Search the
 * exact words », runs the words as typed (then « Back to the smart search »); it is there from the first moment, so
 * nothing ever waits on the provider. Down from the field goes to it, down again to the results. Any failure or
 * {@link #DEADLINE_MS} without an answer: the exact words are searched, with one line saying why. Typing again hides it.
 * The expected title or channel, when the provider gives one, moves the matching video to the front of the first row.
 */
public final class OculoSmartSearch {
    public static final int DEADLINE_MS = 8_000;

    public interface Host {
        /** Runs the YouTube search (SearchPresenter.onSearch). */
        void search(String query);
    }

    private final Host mHost;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final View mBar;
    @Nullable private final TextView mEditor;
    @Nullable private final View mResults;
    private final LinearLayout mLine;
    private final ProgressBar mSpinner;
    private final TextView mMain1;
    private final TextView mMain2;
    private final Button mButton;
    private int mToken;
    private String mOriginal;
    @Nullable private OculoSmartResult mResult;
    private boolean mLiteral;
    private boolean mShown;
    private boolean mPreferDone;
    private int mResultsPadTop = -1;
    @Nullable private androidx.leanback.widget.VerticalGridView mGrid;

    private OculoSmartSearch(ViewGroup frame, View bar, Host host) {
        mHost = host;
        mBar = bar;
        Context c = frame.getContext();
        Resources res = c.getResources();
        mEditor = bar.findViewById(androidx.leanback.R.id.lb_search_text_editor);
        mResults = frame.findViewById(androidx.leanback.R.id.lb_results_frame);

        // Two lines: [spinner] « Search: what was understood », then [Search the exact words] « Searched on YouTube: … »
        mLine = new LinearLayout(c);
        mLine.setOrientation(LinearLayout.VERTICAL);
        mLine.setVisibility(View.GONE);
        LinearLayout row1 = new LinearLayout(c);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        mSpinner = new ProgressBar(c, null, android.R.attr.progressBarStyleSmall);
        mSpinner.setIndeterminateTintList(ContextCompat.getColorStateList(c, R.color.oculo_ai_teal));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(dp(c, 16), dp(c, 16));
        sLp.setMarginEnd(dp(c, 10));
        row1.addView(mSpinner, sLp);
        mMain1 = text(c, "sans-serif-condensed", 17, ContextCompat.getColor(c, R.color.oculo_white_focus));
        row1.addView(mMain1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mLine.addView(row1, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout row2 = new LinearLayout(c);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        mButton = new Button(c);
        mButton.setId(View.generateViewId());
        mButton.setAllCaps(false);
        mButton.setStateListAnimator(null);
        mButton.setMinHeight(0);
        mButton.setMinimumHeight(0);
        mButton.setMinWidth(0);
        mButton.setMinimumWidth(0);
        int pad = dp(c, 16);
        mButton.setPadding(pad, 0, pad, 0);
        mButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        mButton.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        mButton.setBackgroundResource(R.drawable.oculo_pill_button_background);
        mButton.setTextColor(ContextCompat.getColorStateList(c, R.color.oculo_pill_button_text));
        mButton.setOnClickListener(v -> onButton());
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(c, 28));
        bLp.setMarginEnd(dp(c, 14));
        row2.addView(mButton, bLp);
        mMain2 = text(c, "sans-serif", 13, ContextCompat.getColor(c, R.color.oculo_ai_muted));
        row2.addView(mMain2, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2Lp.topMargin = dp(c, 6);
        r2Lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
        mLine.addView(row2, r2Lp);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(res.getDimensionPixelSize(R.dimen.oculo_ai_smart_width),
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        lp.topMargin = res.getDimensionPixelSize(R.dimen.oculo_ai_smart_top);
        lp.setMarginStart(res.getDimensionPixelSize(R.dimen.oculo_search_content_start));
        frame.addView(mLine, lp);

        if (mEditor != null) {
            mEditor.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    onTyped(s.toString());
                }
            });
        }
        // Upstream hides the search bar as soon as the results have the focus: the line then takes the bar's place, and
        // goes away once the user scrolls past the first rows of results
        final float lift = -(res.getDimensionPixelSize(R.dimen.oculo_ai_smart_top)
                - (res.getDimensionPixelSize(R.dimen.oculo_rail_avatar_center) - res.getDimensionPixelSize(R.dimen.oculo_top_bar_height) / 2f));
        frame.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                boolean barShown = mBar.getVisibility() == View.VISIBLE;
                int want = mShown && (barShown || firstRows()) ? View.VISIBLE : View.GONE;
                float y = barShown ? 0f : lift;
                boolean changed = false;
                if (mLine.getVisibility() != want) {
                    mLine.setVisibility(want);
                    changed = true;
                }
                if (mLine.getTranslationY() != y) {
                    mLine.setTranslationY(y);
                }
                return !changed;
            }
        });
    }

    /** From {@code SearchSupportFragment.onCreateView()}; null when the AI features are off in this build. */
    @Nullable
    public static OculoSmartSearch attach(@Nullable ViewGroup frame, @Nullable View bar, Host host) {
        if (frame == null || bar == null || !OculoAi.isEnabled(frame.getContext())) {
            return null;
        }
        return new OculoSmartSearch(frame, bar, host);
    }

    /**
     * A search is about to run (typed or spoken). True when it is handled here (smart search started: the YouTube
     * search follows), false for the plain search.
     */
    public boolean onSearch(String query) {
        Context c = mLine.getContext();
        final OculoAi.Binding binding = OculoAi.smartBinding(c);
        if (binding == null || !OculoAi.isSmartSearchOn(c) || !OculoSmartQuery.looksNatural(query)) {
            if (!TextUtils.equals(query, mOriginal) || mResult == null) {
                hide();
            }
            return false;
        }
        final int token = ++mToken;
        mOriginal = query;
        mResult = null;
        mLiteral = false;
        mPreferDone = false;
        showThinking();
        final Context app = c.getApplicationContext();
        final OculoAiProvider provider = binding.provider;
        final String key = OculoAi.apiKey(app, binding);
        final String base = OculoAi.baseUrl(app, provider);
        final String model = OculoAiModels.smart(app, provider);
        final String lang = OculoAi.appLang(c);
        final String today = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
        final Runnable timeout = () -> {
            if (token == mToken && mResult == null && !mLiteral) {
                mToken++;
                OculoAi.log("smart: %s %s no answer within %d ms: exact words", provider.id(), model, DEADLINE_MS);
                failed(c.getString(R.string.oculo_ai_why_timeout));
            }
        };
        mMain.postDelayed(timeout, DEADLINE_MS + 300);
        new Thread(() -> {
            long t0 = SystemClock.elapsedRealtime();
            OculoSmartResult r = null;
            OculoAiFailure fail = null;
            try {
                r = provider.smartSearch(base, key, model, query, lang, today, DEADLINE_MS);
            } catch (OculoAiFailure f) {
                fail = f;
            }
            long ms = SystemClock.elapsedRealtime() - t0;
            if (fail != null) {
                OculoAi.log("smart: %s %s failed after %d ms: %s", provider.id(), model, ms, fail.shortReason());
                if (fail.kind == OculoAiFailure.Kind.AUTH) {
                    OculoAi.markRefused(app, binding, true);
                }
            } else {
                OculoAi.log("smart: %s %s %d ms (%s)%s", provider.id(), model, ms, r.usage,
                        r.sameAs(query) ? ", query unchanged" : "");
            }
            final OculoSmartResult fr = r;
            final OculoAiFailure ff = fail;
            mMain.post(() -> {
                if (token != mToken || mLiteral) {
                    return; // timed out, replaced by another search, or the exact words were asked for
                }
                mMain.removeCallbacks(timeout);
                if (ff != null) {
                    failed(reason(c, ff));
                } else {
                    mResult = fr;
                    if (fr.sameAs(query)) {
                        hide();
                    } else {
                        showResult();
                    }
                    mHost.search(fr.query);
                }
            });
        }, "oculo-smart-search").start();
        return true;
    }

    /** The first rows of the results: the expected video (title or channel) goes first, once per smart search. */
    public void prefer(VideoGroup group) {
        OculoSmartResult r = mResult;
        if (r == null || mLiteral || mPreferDone || group == null || group.isEmpty()) {
            return;
        }
        String title = norm(r.title);
        String channel = norm(r.channel);
        if (title.length() < 4 && channel.length() < 3) {
            return;
        }
        try {
            @SuppressWarnings("unchecked")
            List<Video> videos = (List<Video>) Helpers.getField(group, "mVideos");
            if (videos == null) {
                return;
            }
            int best = -1;
            for (int i = 0; i < Math.min(videos.size(), 20) && best < 0; i++) {
                Video v = videos.get(i);
                boolean titleOk = title.length() >= 4 && norm(v.getTitle()).contains(title);
                boolean channelOk = channel.length() >= 3 && norm(v.getAuthor()).equals(channel);
                if (titleOk && (channel.length() < 3 || channelOk) || (title.length() < 4 && channelOk)) {
                    best = i;
                }
            }
            if (best < 0) {
                for (int i = 0; i < Math.min(videos.size(), 20) && best < 0; i++) {
                    if (title.length() >= 4 && norm(videos.get(i).getTitle()).contains(title)) {
                        best = i;
                    }
                }
            }
            mPreferDone = true;
            if (best > 0) {
                videos.add(0, videos.remove(best));
                OculoAi.log("smart: expected video moved from #%d to the front", best + 1);
            }
        } catch (RuntimeException e) {
            mPreferDone = true;
        }
    }

    public void release() {
        mToken++;
        mMain.removeCallbacksAndMessages(null);
    }

    // ------------------------------------------------------------------ the line

    private void onButton() {
        if (mOriginal == null) {
            return;
        }
        Context c = mLine.getContext();
        if (!mLiteral) {
            mLiteral = true;
            mToken++; // a late answer is dropped
            OculoAi.log("smart: exact words asked for");
            mSpinner.setVisibility(View.GONE);
            mMain1.setText(c.getString(R.string.oculo_ai_smart_literal_shown, mOriginal));
            mMain2.setVisibility(View.GONE);
            if (mResult != null && !mResult.sameAs(mOriginal)) {
                mButton.setText(R.string.oculo_ai_smart_back);
                mButton.setVisibility(View.VISIBLE);
            } else {
                mButton.setVisibility(View.GONE);
                moveFocusOff();
            }
            mHost.search(mOriginal);
        } else if (mResult != null) {
            mLiteral = false;
            mPreferDone = false;
            showResult();
            mHost.search(mResult.query);
        }
    }

    private void showThinking() {
        Context c = mLine.getContext();
        mSpinner.setVisibility(View.VISIBLE);
        mMain1.setText(R.string.oculo_ai_smart_thinking);
        mMain2.setText(mOriginal);
        mMain2.setVisibility(View.VISIBLE);
        mButton.setText(R.string.oculo_ai_smart_literal);
        mButton.setVisibility(View.VISIBLE);
        show(c);
    }

    private void showResult() {
        Context c = mLine.getContext();
        mSpinner.setVisibility(View.GONE);
        mMain1.setText(c.getString(R.string.oculo_ai_smart_understood, mResult.understood));
        mMain2.setText(c.getString(R.string.oculo_ai_smart_query, mResult.query));
        mMain2.setVisibility(View.VISIBLE);
        mButton.setText(R.string.oculo_ai_smart_literal);
        mButton.setVisibility(View.VISIBLE);
        show(c);
    }

    private void failed(String why) {
        Context c = mLine.getContext();
        mSpinner.setVisibility(View.GONE);
        mMain1.setText(c.getString(R.string.oculo_ai_smart_failed, why));
        mMain2.setVisibility(View.GONE);
        mButton.setVisibility(View.GONE);
        moveFocusOff();
        mLiteral = true;
        show(c);
        mHost.search(mOriginal);
    }

    private void show(Context c) {
        mShown = true;
        mLine.setVisibility(View.VISIBLE);
        if (mResults != null) {
            if (mResultsPadTop < 0) {
                mResultsPadTop = mResults.getPaddingTop();
            }
            int top = mResultsPadTop + c.getResources().getDimensionPixelSize(R.dimen.oculo_ai_smart_push);
            if (mResults.getPaddingTop() != top) {
                mResults.setPaddingRelative(mResults.getPaddingStart(), top, mResults.getPaddingEnd(), mResults.getPaddingBottom());
            }
        }
        // Down from the bar reaches the pill first, then the results
        if (mEditor != null) {
            mEditor.setNextFocusDownId(mButton.getId());
        }
        View mic = mBar.findViewById(androidx.leanback.R.id.lb_search_bar_speech_orb);
        if (mic != null) {
            mic.setNextFocusDownId(mButton.getId());
        }
        mButton.setNextFocusUpId(androidx.leanback.R.id.lb_search_text_editor);
    }

    private void hide() {
        mToken++;
        mOriginal = null;
        mResult = null;
        mLiteral = false;
        if (!mShown) {
            return;
        }
        moveFocusOff();
        mShown = false;
        mLine.setVisibility(View.GONE);
        if (mResults != null && mResultsPadTop >= 0) {
            mResults.setPaddingRelative(mResults.getPaddingStart(), mResultsPadTop, mResults.getPaddingEnd(), mResults.getPaddingBottom());
        }
        if (mEditor != null) {
            mEditor.setNextFocusDownId(View.NO_ID);
        }
        View mic = mBar.findViewById(androidx.leanback.R.id.lb_search_bar_speech_orb);
        if (mic != null) {
            mic.setNextFocusDownId(View.NO_ID);
        }
    }

    /** The results' selected row is one of the first two (search tags, first results). */
    private boolean firstRows() {
        if (mGrid == null || !mGrid.isAttachedToWindow()) {
            mGrid = findGrid(mResults);
        }
        return mGrid == null || mGrid.getSelectedPosition() <= 1;
    }

    @Nullable
    private static androidx.leanback.widget.VerticalGridView findGrid(@Nullable View v) {
        if (v instanceof androidx.leanback.widget.VerticalGridView) {
            return (androidx.leanback.widget.VerticalGridView) v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                androidx.leanback.widget.VerticalGridView found = findGrid(g.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** The pill is going away: the focus goes back to the field rather than nowhere. */
    private void moveFocusOff() {
        if (mButton.hasFocus() && mEditor != null) {
            mEditor.requestFocus();
        }
    }

    /** The field changed by hand (not to the query being handled): the line goes. */
    private void onTyped(String text) {
        if (!mShown || mOriginal == null) {
            return;
        }
        if (TextUtils.equals(text, mOriginal)) {
            return;
        }
        hide();
    }

    private static String reason(Context c, OculoAiFailure f) {
        switch (f.kind) {
            case TIMEOUT:
                return c.getString(R.string.oculo_ai_why_timeout);
            case AUTH:
            case NO_KEY:
                return c.getString(R.string.oculo_ai_why_key);
            case QUOTA:
                return c.getString(R.string.oculo_ai_why_quota);
            case OFFLINE:
                return c.getString(R.string.oculo_ai_why_offline);
            case HTTP:
                return c.getString(R.string.oculo_ai_why_service);
            default:
                return c.getString(R.string.oculo_ai_why_other);
        }
    }

    private static String norm(@Nullable String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    private static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    private static TextView text(Context c, String family, float sp, int color) {
        TextView t = new TextView(c);
        t.setTypeface(android.graphics.Typeface.create(family, android.graphics.Typeface.NORMAL));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }
}
