package com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.playerglue.tweaks;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.leanback.widget.Action;
import androidx.leanback.widget.ObjectAdapter;
import androidx.leanback.widget.PlaybackControlsRow;

import com.liskovsoft.smartyoutubetv2.common.oculo.OculoPlayerButtons;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.oculo.OculoPlayerBar;

import java.util.ArrayList;
import java.util.List;

/**
 * Oculo (0.17.0): the player's single row in three groups (docs/mockups/player-bar.html, option A), under the progress
 * bar. Used by the flavor's lb_control_bar.xml for the control bar the flavor's lb_playback_transport_controls_row.xml
 * places under the progress bar; the buttons are still made, bound, clicked and long-pressed by upstream's
 * ControlBarPresenter and ControlButtonPresenter (tooltips included). This class only lays them out and styles them:
 *
 * <ul>
 *     <li>Left (« Channel &amp; info »): the channel avatar (a ring when focused), Description and Subscribe as text
 *     pills (« Subscribed » when on).</li>
 *     <li>Center (« Playback »): previous, play / pause (larger), next, on translucent discs, centered on the screen.</li>
 *     <li>Right: a translucent pill with like, dislike, comments, save, then a pill with subtitles and the gear.</li>
 *     <li>Focused button = white filled disc, dark icon (Oculo's teal for a button that is on); its name or count is
 *     upstream's tooltip under it.</li>
 *     <li>Focus: left / right move from button to button across the groups (no wrap, FocusFinder); up / down enter the
 *     row on the last focused button, play / pause by default ({@link #focusPlayPause(View)} when the bar appears).</li>
 * </ul>
 *
 * Each child's action comes from the row's primary adapter ({@link #bind}); its group from {@link OculoPlayerButtons}.
 * Without an adapter (the empty secondary row, other uses) it behaves as upstream's ControlBar.
 */
public class OculoControlBar extends ControlBar {
    private static final int KIND_PILL = 0;
    private static final int KIND_SOLO = 1;
    private static final int KIND_SOLO_BIG = 2;
    private static final int KIND_AVATAR = 3;
    private static final int KIND_TEXT = 4;

    private ObjectAdapter mAdapter;
    private final ObjectAdapter.DataObserver mObserver = new ObjectAdapter.DataObserver() {
        @Override
        public void onChanged() {
            post(OculoControlBar.this::refresh);
        }

        @Override
        public void onItemRangeChanged(int positionStart, int itemCount) {
            post(OculoControlBar.this::refresh);
        }
    };
    private final ViewTreeObserver.OnGlobalFocusChangeListener mFocusListener = (oldFocus, newFocus) -> onFocusMoved(oldFocus, newFocus);
    private final Paint mPillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<RectF> mPills = new ArrayList<>();
    private int mFocusIndex = -1;
    private View mTinted;

    private final int mButton;
    private final int mButtonBig;
    private final int mIcon;
    private final int mIconBig;
    private final int mAvatar;
    private final int mAvatarRing;
    private final int mPillPad;
    private final int mGap;
    private final int mCenterGap;
    private final int mGroupGap;
    private final int mTextPad;
    private final int mFocusColor;
    private final int mIconFocused;
    private final int mIconOnFocused;
    private final int mTextColor;

    public OculoControlBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        Resources res = context.getResources();
        mButton = res.getDimensionPixelSize(R.dimen.oculo_bar_button);
        mButtonBig = res.getDimensionPixelSize(R.dimen.oculo_bar_button_big);
        mIcon = res.getDimensionPixelSize(R.dimen.oculo_bar_icon);
        mIconBig = res.getDimensionPixelSize(R.dimen.oculo_bar_icon_big);
        mAvatar = res.getDimensionPixelSize(R.dimen.oculo_bar_avatar);
        mAvatarRing = res.getDimensionPixelSize(R.dimen.oculo_bar_avatar_ring);
        mPillPad = res.getDimensionPixelSize(R.dimen.oculo_bar_pill_pad);
        mGap = res.getDimensionPixelSize(R.dimen.oculo_bar_gap);
        mCenterGap = res.getDimensionPixelSize(R.dimen.oculo_bar_center_gap);
        mGroupGap = res.getDimensionPixelSize(R.dimen.oculo_bar_group_gap);
        mTextPad = res.getDimensionPixelSize(R.dimen.oculo_bar_text_pad);
        mFocusColor = ContextCompat.getColor(context, R.color.oculo_bar_focus);
        mIconFocused = ContextCompat.getColor(context, R.color.oculo_bar_icon_focused);
        mIconOnFocused = ContextCompat.getColor(context, R.color.oculo_bar_icon_on_focused);
        mTextColor = ContextCompat.getColor(context, R.color.oculo_bar_text);
        mPillPaint.setColor(ContextCompat.getColor(context, R.color.oculo_bar_pill));
        setWillNotDraw(false);
        setClipChildren(false);
    }

    // -----------------------------------------------------------------------------------------------------------------
    // Hooks (PlaybackTransportRowPresenter, PlaybackFragment)

    /** PlaybackTransportRowPresenter.onBindRowViewHolder(): the primary row's actions. */
    static void bind(ControlBar bar, ObjectAdapter adapter) {
        if (bar instanceof OculoControlBar) {
            ((OculoControlBar) bar).setAdapter(adapter);
        }
    }

    /**
     * PlaybackFragment.showOverlay(true) when the controls were hidden (OK, or the app showing them): focus on play /
     * pause, as in the YouTube app. Left / right with the controls hidden still seek (the focus stays on the progress
     * bar then, upstream's onReappear()).
     *
     * @return false when the bar is not Oculo's or has no button
     */
    public static boolean focusPlayPause(View root) {
        View dock = root != null ? root.findViewById(androidx.leanback.R.id.controls_dock) : null;
        if (!(dock instanceof ViewGroup) || ((ViewGroup) dock).getChildCount() == 0) {
            return false;
        }
        View bar = ((ViewGroup) dock).getChildAt(0);
        return bar instanceof OculoControlBar && ((OculoControlBar) bar).focusDefault();
    }

    private void setAdapter(ObjectAdapter adapter) {
        if (mAdapter == adapter) {
            return;
        }
        if (mAdapter != null) {
            mAdapter.unregisterObserver(mObserver);
        }
        mAdapter = adapter;
        mFocusIndex = -1;
        if (mAdapter != null) {
            mAdapter.registerObserver(mObserver);
        }
        refresh();
    }

    private boolean focusDefault() {
        int index = defaultIndex();
        View child = index >= 0 && index < getChildCount() ? getChildAt(index) : null;
        if (child == null) {
            return false;
        }
        mFocusIndex = index;
        return child.requestFocus();
    }

    // -----------------------------------------------------------------------------------------------------------------
    // Children

    private boolean isActive() {
        return mAdapter != null && getChildCount() > 0;
    }

    private int buttonAt(int index) {
        if (mAdapter == null || index < 0 || index >= mAdapter.size()) {
            return 0;
        }
        Object item = mAdapter.get(index);
        return item instanceof Action ? OculoPlayerBar.buttonOf((Action) item) : 0;
    }

    private Action actionAt(int index) {
        if (mAdapter == null || index < 0 || index >= mAdapter.size()) {
            return null;
        }
        Object item = mAdapter.get(index);
        return item instanceof Action ? (Action) item : null;
    }

    private int groupAt(int index) {
        int button = buttonAt(index);
        return button != 0 ? OculoPlayerButtons.groupOf(button) : OculoPlayerButtons.GROUP_MORE;
    }

    private int kindOf(int button) {
        if (button == PlayerTweaksData.PLAYER_BUTTON_OPEN_CHANNEL) {
            return KIND_AVATAR;
        }
        if (button == PlayerTweaksData.PLAYER_BUTTON_VIDEO_INFO || button == PlayerTweaksData.PLAYER_BUTTON_SUBSCRIBE) {
            return KIND_TEXT;
        }
        if (button == PlayerTweaksData.PLAYER_BUTTON_PLAY_PAUSE) {
            return KIND_SOLO_BIG;
        }
        if (button != 0 && OculoPlayerButtons.groupOf(button) == OculoPlayerButtons.GROUP_PLAYBACK) {
            return KIND_SOLO;
        }
        return KIND_PILL;
    }

    @Override
    public void onViewAdded(View child) {
        super.onViewAdded(child);
        if (mAdapter != null) {
            post(this::refresh);
        }
    }

    /** Sizes, backgrounds and text pills of every child (cheap: a child is styled again only when its kind changes). */
    private void refresh() {
        if (!isActive()) {
            return;
        }
        for (int i = 0; i < getChildCount(); i++) {
            style(getChildAt(i), buttonAt(i), actionAt(i));
        }
        View focused = findFocus();
        tint(focused != null ? indexOfFocused(focused) : -1);
        requestLayout();
        invalidate();
    }

    private void style(View child, int button, Action action) {
        ImageView frame = child.findViewById(androidx.leanback.R.id.button);
        ImageView icon = child.findViewById(androidx.leanback.R.id.icon);
        if (frame == null || icon == null) {
            return;
        }

        int kind = kindOf(button);
        Object styled = child.getTag(R.id.oculo_bar_kind);

        if (styled == null || (Integer) styled != kind) {
            child.setTag(R.id.oculo_bar_kind, kind);
            int size = kind == KIND_SOLO_BIG ? mButtonBig : kind == KIND_AVATAR ? mAvatar + 2 * (mAvatarRing * 2) : mButton;
            int iconSize = kind == KIND_SOLO_BIG ? mIconBig : kind == KIND_AVATAR ? mAvatar : mIcon;

            FrameLayout.LayoutParams frameLp = new FrameLayout.LayoutParams(kind == KIND_TEXT ? ViewGroup.LayoutParams.MATCH_PARENT : size, size);
            frameLp.gravity = Gravity.CENTER;
            frame.setLayoutParams(frameLp);
            frame.setScaleType(ImageView.ScaleType.FIT_XY);
            frame.setBackground(null);
            frame.setImageDrawable(frameDrawable(kind));

            FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(iconSize, iconSize);
            iconLp.gravity = Gravity.CENTER;
            icon.setLayoutParams(iconLp);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setVisibility(kind == KIND_TEXT ? View.GONE : View.VISIBLE);

            TextView text = (TextView) child.getTag(R.id.oculo_bar_text);
            if (kind == KIND_TEXT && text == null) {
                text = new TextView(getContext());
                text.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
                text.setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.oculo_bar_text_size));
                text.setTextColor(mTextColor);
                text.setSingleLine(true);
                text.setGravity(Gravity.CENTER);
                text.setPadding(mTextPad, 0, mTextPad, 0);
                text.setFocusable(false);
                text.setDuplicateParentStateEnabled(false);
                FrameLayout.LayoutParams textLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, mButton);
                textLp.gravity = Gravity.CENTER;
                ((ViewGroup) child).addView(text, textLp);
                child.setTag(R.id.oculo_bar_text, text);
            } else if (kind != KIND_TEXT && text != null) {
                ((ViewGroup) child).removeView(text);
                child.setTag(R.id.oculo_bar_text, null);
            }
        }

        TextView text = (TextView) child.getTag(R.id.oculo_bar_text);
        if (text != null) {
            CharSequence name = action != null ? action.getLabel2() : null;
            if (button == PlayerTweaksData.PLAYER_BUTTON_SUBSCRIBE && action instanceof PlaybackControlsRow.MultiAction
                    && ((PlaybackControlsRow.MultiAction) action).getIndex() == 1) {
                name = getResources().getString(R.string.oculo_pb_subscribed);
            }
            if (name != null && !name.toString().contentEquals(text.getText())) {
                text.setText(name);
            }
            // The pill's frame takes the text's width (FrameLayout does not stretch a single match_parent child)
            int width = (int) Math.ceil(text.getPaint().measureText(text.getText().toString())) + 2 * mTextPad;
            ViewGroup.LayoutParams lp = frame.getLayoutParams();
            if (lp.width != width) {
                lp.width = width;
                frame.setLayoutParams(lp);
            }
        }
    }

    /** The focus look of a button: white disc (solo and pill buttons), white pill (text), white ring (avatar). */
    private Drawable frameDrawable(int kind) {
        StateListDrawable states = new StateListDrawable();
        GradientDrawable focused = new GradientDrawable();
        GradientDrawable normal = null;

        switch (kind) {
            case KIND_AVATAR:
                focused.setShape(GradientDrawable.OVAL);
                focused.setColor(Color.TRANSPARENT);
                focused.setStroke(mAvatarRing, mFocusColor);
                break;
            case KIND_TEXT:
                focused.setCornerRadius(mButton / 2f);
                focused.setColor(mFocusColor);
                normal = new GradientDrawable();
                normal.setCornerRadius(mButton / 2f);
                normal.setColor(mPillPaint.getColor());
                break;
            case KIND_SOLO:
            case KIND_SOLO_BIG:
                focused.setShape(GradientDrawable.OVAL);
                focused.setColor(mFocusColor);
                normal = new GradientDrawable();
                normal.setShape(GradientDrawable.OVAL);
                normal.setColor(mPillPaint.getColor());
                break;
            default:
                focused.setShape(GradientDrawable.OVAL);
                focused.setColor(mFocusColor);
                break;
        }

        states.addState(new int[] {android.R.attr.state_focused}, focused);
        states.addState(new int[] {}, normal != null ? normal : new ColorDrawable(Color.TRANSPARENT));
        return states;
    }

    // -----------------------------------------------------------------------------------------------------------------
    // Focus

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnGlobalFocusChangeListener(mFocusListener);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnGlobalFocusChangeListener(mFocusListener);
        super.onDetachedFromWindow();
    }

    private void onFocusMoved(View oldFocus, View newFocus) {
        if (!isActive()) {
            return;
        }
        int index = newFocus != null ? indexOfFocused(newFocus) : -1;
        if (index >= 0) {
            mFocusIndex = index;
        }
        tint(index);
    }

    /** Index of the child holding {@code focused}, -1 when it is not in this bar. */
    private int indexOfFocused(View focused) {
        View view = focused;
        while (view != null && view.getParent() != this) {
            view = view.getParent() instanceof View ? (View) view.getParent() : null;
        }
        return view != null ? indexOfChild(view) : -1;
    }

    /** Dark icon on the focused button (teal when the button is on), white elsewhere; dark text on a focused pill. */
    private void tint(int focusedIndex) {
        if (mTinted != null) {
            ImageView icon = mTinted.findViewById(androidx.leanback.R.id.icon);
            if (icon != null) {
                icon.clearColorFilter();
            }
            TextView text = (TextView) mTinted.getTag(R.id.oculo_bar_text);
            if (text != null) {
                text.setTextColor(mTextColor);
            }
            mTinted = null;
        }

        if (focusedIndex < 0 || focusedIndex >= getChildCount()) {
            return;
        }

        View child = getChildAt(focusedIndex);
        int button = buttonAt(focusedIndex);
        Action action = actionAt(focusedIndex);
        TextView text = (TextView) child.getTag(R.id.oculo_bar_text);
        if (text != null) {
            text.setTextColor(mIconFocused);
        }
        if (button != PlayerTweaksData.PLAYER_BUTTON_OPEN_CHANNEL) { // the avatar is a photo: a ring, no tint
            ImageView icon = child.findViewById(androidx.leanback.R.id.icon);
            if (icon != null) {
                boolean on = action instanceof PlaybackControlsRow.MultiAction
                        && !(action instanceof PlaybackControlsRow.PlayPauseAction)
                        && ((PlaybackControlsRow.MultiAction) action).getIndex() == 1;
                icon.setColorFilter(on ? mIconOnFocused : mIconFocused, PorterDuff.Mode.SRC_IN);
            }
        }
        mTinted = child;
    }

    private int defaultIndex() {
        int first = -1;
        for (int i = 0; i < getChildCount(); i++) {
            int button = buttonAt(i);
            if (button == PlayerTweaksData.PLAYER_BUTTON_PLAY_PAUSE) {
                return i;
            }
            if (first < 0) {
                first = i;
            }
        }
        return first;
    }

    @Override
    int getDefaultFocusIndex() {
        return isActive() ? Math.max(defaultIndex(), 0) : super.getDefaultFocusIndex();
    }

    private int entryIndex() {
        return mFocusIndex >= 0 && mFocusIndex < getChildCount() ? mFocusIndex : getDefaultFocusIndex();
    }

    @Override
    protected boolean onRequestFocusInDescendants(int direction, android.graphics.Rect previouslyFocusedRect) {
        if (!isActive()) {
            return super.onRequestFocusInDescendants(direction, previouslyFocusedRect);
        }
        View child = getChildAt(entryIndex());
        return (child != null && child.requestFocus(direction, previouslyFocusedRect))
                || super.onRequestFocusInDescendants(direction, previouslyFocusedRect);
    }

    @Override
    public void addFocusables(ArrayList<View> views, int direction, int focusableMode) {
        if (isActive() && (direction == View.FOCUS_UP || direction == View.FOCUS_DOWN)) {
            View child = getChildAt(entryIndex());
            if (child != null) {
                child.addFocusables(views, direction, focusableMode);
            }
            return;
        }
        super.addFocusables(views, direction, focusableMode);
    }

    // -----------------------------------------------------------------------------------------------------------------
    // Layout

    @Override
    public void setChildMarginFromCenter(int marginFromCenter) {
        super.setChildMarginFromCenter(isActive() || mAdapter != null ? 0 : marginFromCenter);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (!isActive()) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            return;
        }

        int unspecified = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        int maxHeight = 0;
        int sum = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) {
                continue;
            }
            child.measure(unspecified, unspecified);
            maxHeight = Math.max(maxHeight, child.getMeasuredHeight());
            sum += child.getMeasuredWidth() + mGap;
        }

        int width = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
                ? sum + 2 * mGroupGap + getPaddingLeft() + getPaddingRight() : MeasureSpec.getSize(widthMeasureSpec);
        setMeasuredDimension(width, resolveSize(maxHeight + getPaddingTop() + getPaddingBottom(), heightMeasureSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (!isActive()) {
            super.onLayout(changed, l, t, r, b);
            return;
        }

        List<List<View>> groups = new ArrayList<>();
        for (int g = 0; g < OculoPlayerButtons.GROUP_COUNT; g++) {
            groups.add(new ArrayList<>());
        }
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() != GONE) {
                groups.get(groupAt(i)).add(child);
            }
        }

        int width = r - l;
        int height = b - t;
        int left = getPaddingLeft();
        int right = width - getPaddingRight();
        mPills.clear();

        // Left: avatar and text pills
        int x = left;
        for (View child : groups.get(OculoPlayerButtons.GROUP_CHANNEL)) {
            place(child, x, height);
            x += child.getMeasuredWidth() + mGap * 2;
        }
        int leftEnd = x > left ? x - mGap * 2 : left;

        // Right: « More » pill at the right edge, « Actions » pill to its left
        int rightStart = right;
        int xr = right;
        int[] pillGroups = {OculoPlayerButtons.GROUP_MORE, OculoPlayerButtons.GROUP_ACTIONS};
        for (int g : pillGroups) {
            List<View> pill = groups.get(g);
            if (pill.isEmpty()) {
                continue;
            }
            int pillWidth = 2 * mPillPad;
            int pillHeight = 0;
            for (View child : pill) {
                pillWidth += child.getMeasuredWidth();
                pillHeight = Math.max(pillHeight, child.getMeasuredHeight());
            }
            int px = xr - pillWidth;
            int cx = px + mPillPad;
            for (View child : pill) {
                place(child, cx, height);
                cx += child.getMeasuredWidth();
            }
            int top = (height - pillHeight) / 2;
            mPills.add(new RectF(px, top, px + pillWidth, top + pillHeight));
            rightStart = px;
            xr = px - mGap;
        }

        // Center: transport, centered on the bar, kept between the two sides
        List<View> center = groups.get(OculoPlayerButtons.GROUP_PLAYBACK);
        if (!center.isEmpty()) {
            int total = 0;
            for (View child : center) {
                total += child.getMeasuredWidth();
            }
            total += mCenterGap * (center.size() - 1);
            int cx = (width - total) / 2;
            int min = leftEnd + mGroupGap;
            int max = rightStart - mGroupGap - total;
            if (cx < min) {
                cx = min;
            } else if (cx > max) {
                cx = Math.max(min, max);
            }
            for (View child : center) {
                place(child, cx, height);
                cx += child.getMeasuredWidth() + mCenterGap;
            }
        }
    }

    private static void place(View child, int x, int height) {
        int w = child.getMeasuredWidth();
        int h = child.getMeasuredHeight();
        int top = (height - h) / 2;
        child.layout(x, top, x + w, top + h);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (isActive()) {
            for (RectF pill : mPills) {
                float radius = pill.height() / 2f;
                canvas.drawRoundRect(pill, radius, radius, mPillPaint);
            }
        }
        super.dispatchDraw(canvas);
    }
}
