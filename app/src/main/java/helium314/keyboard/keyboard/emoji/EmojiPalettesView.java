/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.keyboard.emoji;

import java.util.HashMap;
import java.util.Map;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import helium314.keyboard.event.HapticEvent;
import helium314.keyboard.keyboard.Key;
import helium314.keyboard.keyboard.Keyboard;
import helium314.keyboard.keyboard.KeyboardActionListener;
import helium314.keyboard.keyboard.KeyboardElement;
import helium314.keyboard.keyboard.KeyboardLayoutSet;
import helium314.keyboard.keyboard.KeyboardSwitcher;
import helium314.keyboard.keyboard.KeyboardView;
import helium314.keyboard.keyboard.MainKeyboardView;
import helium314.keyboard.keyboard.PointerTracker;
import helium314.keyboard.keyboard.internal.KeyDrawParams;
import helium314.keyboard.keyboard.internal.KeyVisualAttributes;
import helium314.keyboard.keyboard.internal.keyboard_parser.EmojiParserKt;
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode;
import helium314.keyboard.latin.AudioAndHapticFeedbackManager;
import helium314.keyboard.latin.R;
import helium314.keyboard.latin.RichInputMethodManager;
import helium314.keyboard.latin.RichInputMethodSubtype;
import helium314.keyboard.latin.SingleDictionaryFacilitator;
import helium314.keyboard.latin.common.ColorType;
import helium314.keyboard.latin.common.Colors;
import helium314.keyboard.latin.settings.Settings;
import helium314.keyboard.latin.settings.SettingsValues;
import helium314.keyboard.latin.utils.ResourceUtils;

import static helium314.keyboard.latin.common.Constants.NOT_A_COORDINATE;

/**
 * View class to implement Emoji palettes.
 * The Emoji keyboard consists of group of views layout/emoji_palettes_view.
 * <ol>
 * <li> Emoji category tabs.
 * <li> Delete button.
 * <li> Emoji keyboard pages that can be scrolled by swiping horizontally or by selecting a tab.
 * <li> Back to main keyboard button and enter button.
 * </ol>
 * Because of the above reasons, this class doesn't extend {@link KeyboardView}.
 */
public final class EmojiPalettesView extends android.widget.FrameLayout
        implements View.OnClickListener, EmojiViewCallback {
    private static final class PagerViewHolder extends RecyclerView.ViewHolder {
        private long mCategoryId;

        private PagerViewHolder(View itemView) {
            super(itemView);
        }
    }

    private float mLastTouchY = -1f;

    // Physics state for stagger animation
    private boolean mHasInitialScrollX = false;
    private float mTargetScrollX = 0f;
    private static final int STAGGER_SLOTS = 8;
    private final float[] mSlotScrollX = new float[STAGGER_SLOTS];
    private final float[] mSlotVelocity = new float[STAGGER_SLOTS];
    private final float[] mSlotLagPx = new float[STAGGER_SLOTS];
    private long mLastUpdateTime = 0;
    private boolean mIsPhysicsLoopRunning = false;

    private android.graphics.RenderNode mBackdropRenderNode = null;
    private android.graphics.RenderNode mPagerRenderNode = null;
    private helium314.keyboard.latin.common.LiveGlassLensRenderer mLiveGlassLens;
    private final float[] mGlassFrameOffset = new float[2];
    private Runnable mCollapseEndAction = null;
    private boolean mIsCollapsing = false;

    public boolean isCollapsing() {
        return mIsCollapsing;
    }

    public void cancelCollapseAnimation() {
        mCollapseEndAction = null;
        mIsCollapsing = false;
        if (mRevealAnimator != null) {
            mRevealAnimator.cancel();
        }
    }

    private final Runnable mStaggerPhysicsRunnable = new Runnable() {
        @Override
        public void run() {
            if (mPager == null) {
                mIsPhysicsLoopRunning = false;
                return;
            }
            long now = android.os.SystemClock.uptimeMillis();
            float dt = Math.max(0.001f, Math.min(0.033f, (now - mLastUpdateTime) / 1000f));
            mLastUpdateTime = now;

            boolean allIdle = mPager.getScrollState() == ViewPager2.SCROLL_STATE_IDLE;
            float anchorNormY = (mLastTouchY >= 0f && mPager.getHeight() > 0) ? Math.max(0f, Math.min(1f, mLastTouchY / (float) mPager.getHeight())) : 0.5f;
            float maxLagPx = android.util.TypedValue.applyDimension(
                    android.util.TypedValue.COMPLEX_UNIT_DIP, 140f, getResources().getDisplayMetrics());

            for (int i = 0; i < STAGGER_SLOTS; i++) {
                float slotNormY = i / (float) (STAGGER_SLOTS - 1);
                float distNorm = Math.min(1f, Math.abs(slotNormY - anchorNormY));

                float stiffness = 650f - (distNorm * 590f);
                float damping = 2f * (float) Math.sqrt(stiffness) * 0.88f;

                float displacement = mTargetScrollX - mSlotScrollX[i];
                float accel = stiffness * displacement - damping * mSlotVelocity[i];
                mSlotVelocity[i] += accel * dt;
                mSlotScrollX[i] += mSlotVelocity[i] * dt;

                float lag = mTargetScrollX - mSlotScrollX[i];
                mSlotLagPx[i] = Math.max(-maxLagPx, Math.min(lag, maxLagPx));

                if (Math.abs(displacement) >= 0.5f || Math.abs(mSlotVelocity[i]) >= 1f) {
                    allIdle = false;
                }
            }

            applyRowLagToVisiblePages(mSlotLagPx);
            EmojiPalettesView.this.invalidate();

            if (allIdle) {
                applyRowLagToVisiblePages(null);
                mIsPhysicsLoopRunning = false;
            } else {
                mPager.postOnAnimation(this);
            }
        }
    };

    private void applyRowLagToVisiblePages(@androidx.annotation.Nullable float[] lagPx) {
        if (mPager == null || mPager.getChildCount() == 0) return;
        View pagerChild = mPager.getChildAt(0);
        if (!(pagerChild instanceof RecyclerView)) return;
        RecyclerView pagerRv = (RecyclerView) pagerChild;
        int pagerHeight = Math.max(1, mPager.getHeight());
        for (int p = 0; p < pagerRv.getChildCount(); p++) {
            View page = pagerRv.getChildAt(p);
            RecyclerView emojiRv = page.findViewById(R.id.emoji_keyboard_list);
            if (emojiRv == null) continue;
            for (int i = 0; i < emojiRv.getChildCount(); i++) {
                View row = emojiRv.getChildAt(i);
                if (row instanceof EmojiPageKeyboardView) {
                    ((EmojiPageKeyboardView) row).setRowLagOffsets(
                            lagPx,
                            lagPx != null ? row.getTop() : 0,
                            lagPx != null ? pagerHeight : 1
                    );
                }
            }
        }
    }

    private void startStaggerPhysicsLoop() {
        if (!mIsPhysicsLoopRunning && mPager != null) {
            mIsPhysicsLoopRunning = true;
            mLastUpdateTime = android.os.SystemClock.uptimeMillis();
            mPager.postOnAnimation(mStaggerPhysicsRunnable);
        }
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
            if (mIsCollapsing && mRevealAnimator != null) {
                mRevealAnimator.cancel(); // immediately skip collapse to not block touches
            }
        }
        if (ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN || ev.getActionMasked() == android.view.MotionEvent.ACTION_MOVE) {
            if (mPager != null) {
                mLastTouchY = Math.max(0f, Math.min(ev.getY() - mPager.getTop(), mPager.getHeight()));
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    private final class PagerAdapter extends RecyclerView.Adapter<PagerViewHolder> {
        private boolean mInitialized;
        private final Map<Integer, RecyclerView> mViews = new HashMap<>(mEmojiCategory.getShownCategories().size());

        private PagerAdapter(ViewPager2 pager) {
            setHasStableIds(true);
            pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
                @Override
                public void onPageSelected(int position) {
                    var categoryId = (int) getItemId(position);
                    setCurrentCategory(EmojiCategory.Category.getEntries().get(categoryId), false);
                    var recyclerView = mViews.get(position);
                    if (recyclerView != null) {
                        updateState(recyclerView, categoryId);
                    }
                }

                @Override
                public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {
                    if (mPager != null) {
                        float pageWidth = Math.max(1f, mPager.getWidth());
                        mTargetScrollX = (position + positionOffset) * pageWidth;
                        if (!mHasInitialScrollX) {
                            mHasInitialScrollX = true;
                            for (int i = 0; i < mSlotScrollX.length; i++) {
                                mSlotScrollX[i] = mTargetScrollX;
                                mSlotVelocity[i] = 0f;
                            }
                        }
                        startStaggerPhysicsLoop();
                    }
                }

                @Override
                public void onPageScrollStateChanged(int state) {
                    if (state == ViewPager2.SCROLL_STATE_IDLE) {
                        if (!mIsPhysicsLoopRunning) {
                            for (RecyclerView rv : mViews.values()) {
                                if (rv != null) {
                                    for (int i = 0; i < rv.getChildCount(); i++) {
                                        View row = rv.getChildAt(i);
                                        if (row instanceof EmojiPageKeyboardView) {
                                            ((EmojiPageKeyboardView) row).setRowLagOffsets(null, 0, 1);
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            });
        }

        @Override
        public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
            recyclerView.setItemViewCacheSize(mEmojiCategory.getShownCategories().size());
        }

        @NonNull
        @Override
        public PagerViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            var view = LayoutInflater.from(parent.getContext()).inflate(R.layout.emoji_category_view, parent, false);
            if (view instanceof ViewGroup) {
                ((ViewGroup) view).setClipChildren(false);
                ((ViewGroup) view).setClipToPadding(false);
            }
            var viewHolder = new PagerViewHolder(view);
            var emojiRecyclerView = getRecyclerView(view);

            emojiRecyclerView.setClipChildren(false);
            emojiRecyclerView.setClipToPadding(false);
            emojiRecyclerView.setPadding(emojiRecyclerView.getPaddingLeft(), emojiRecyclerView.getPaddingTop(), emojiRecyclerView.getPaddingRight(), mEmojiLayoutParams.getBottomRowKeyboardHeight());

            emojiRecyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                    super.onScrollStateChanged(recyclerView, newState);
                    // Ignore this message. Only want the actual page selected.
                }

                @Override
                public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                    updateState(recyclerView, viewHolder.mCategoryId);
                    EmojiPalettesView.this.invalidate();
                }
            });

            emojiRecyclerView.setPersistentDrawingCache(PERSISTENT_NO_CACHE);
            return viewHolder;
        }

        @Override
        public void onBindViewHolder(PagerViewHolder holder, int position) {
            holder.mCategoryId = getItemId(position);
            var recyclerView = getRecyclerView(holder.itemView);
            mViews.put(position, recyclerView);
            recyclerView.setAdapter(new EmojiPalettesAdapter(
                mEmojiCategory,
                EmojiCategory.Category.getEntries().get((int) holder.mCategoryId),
                EmojiPalettesView.this
            ));

            if (! mInitialized) {
                recyclerView.scrollToPosition(mEmojiCategory.getCurrentCategoryPageId());
                mInitialized = true;
            }
        }

        @Override
        public int getItemCount() {
            return mEmojiCategory.getShownCategories().size();
        }

        @Override
        public void onViewDetachedFromWindow(PagerViewHolder holder) {
            if (holder.mCategoryId == EmojiCategory.Category.RECENTS.ordinal()) {
                // Needs to save pending updates for recent keys when we get out of the recents
                // category because we don't want to move the recent emojis around while the user
                // is in the recents category.
                getRecentsKeyboard().flushPendingRecentKeys();
                getRecyclerView(holder.itemView).getAdapter().notifyDataSetChanged();
            }
        }

        @Override
        public long getItemId(int position) {
            return mEmojiCategory.getShownCategories().get(position).getCategory().ordinal();
        }

        private static RecyclerView getRecyclerView(View view) {
            return view.findViewById(R.id.emoji_keyboard_list);
        }

        private void updateState(@NonNull RecyclerView recyclerView, long categoryId) {
            if (categoryId != mEmojiCategory.getCurrentCategory().ordinal()) {
                return;
            }

            final int offset = recyclerView.computeVerticalScrollOffset();
            final int extent = recyclerView.computeVerticalScrollExtent();
            final int range = recyclerView.computeVerticalScrollRange();
            final float percentage = offset / (float) (range - extent);

            final int currentCategorySize = mEmojiCategory.getCurrentCategoryPageCount();
            final int a = (int) (percentage * currentCategorySize);
            final float b = percentage * currentCategorySize - a;
            mEmojiCategoryPageIndicatorView.setCategoryPageId(currentCategorySize, a, b);

            LinearLayoutManager layoutManager = (LinearLayoutManager) recyclerView.getLayoutManager();
            final int firstCompleteVisibleBoard = layoutManager.findFirstCompletelyVisibleItemPosition();
            final int firstVisibleBoard = layoutManager.findFirstVisibleItemPosition();
            mEmojiCategory.setCurrentCategoryPageId(
                    firstCompleteVisibleBoard > 0 ? firstCompleteVisibleBoard : firstVisibleBoard);
        }
    }

    private static SingleDictionaryFacilitator sDictionaryFacilitator;

    private boolean initialized = false;
    private final Colors mColors;
    private final EmojiLayoutParams mEmojiLayoutParams;
    private LinearLayout mTabStrip;
    private EmojiCategoryPageIndicatorView mEmojiCategoryPageIndicatorView;
    private KeyboardActionListener mKeyboardActionListener = KeyboardActionListener.EMPTY_LISTENER;
    private final EmojiCategory mEmojiCategory;
    private ViewPager2 mPager;

    public EmojiPalettesView(final Context context, final AttributeSet attrs) {
        this(context, attrs, R.attr.emojiPalettesViewStyle);
    }

    public EmojiPalettesView(final Context context, final AttributeSet attrs, final int defStyle) {
        super(context, attrs, defStyle);
        mColors = Settings.getValues().mColors;
        final KeyboardLayoutSet.Builder builder = new KeyboardLayoutSet.Builder(context, null, null);
        final Resources res = context.getResources();
        mEmojiLayoutParams = new EmojiLayoutParams(res);
        builder.setSubtype(RichInputMethodSubtype.Companion.getEmojiSubtype());
        builder.setKeyboardGeometry(ResourceUtils.getKeyboardWidth(context, Settings.getValues()),
                mEmojiLayoutParams.getEmojiKeyboardHeight());
        final KeyboardLayoutSet layoutSet = builder.build();
        final TypedArray emojiPalettesViewAttr = context.obtainStyledAttributes(attrs,
                R.styleable.EmojiPalettesView, defStyle, R.style.EmojiPalettesView);
        mEmojiCategory = new EmojiCategory(context, layoutSet, emojiPalettesViewAttr);
        emojiPalettesViewAttr.recycle();
        mLiveGlassLens = new helium314.keyboard.latin.common.LiveGlassLensRenderer(res.getDisplayMetrics().density);
        setFitsSystemWindows(true);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        applyBottomNavigationInset();
    }

    private void applyBottomNavigationInset() {
        if (Settings.getValues().mIsFloatingKeyboard) {
            if (getPaddingBottom() != 0) {
                setPadding(getPaddingLeft(), getPaddingTop(), getPaddingRight(), 0);
            }
            return;
        }
        androidx.core.view.WindowInsetsCompat rootInsets = androidx.core.view.ViewCompat.getRootWindowInsets(this);
        if (rootInsets == null) {
            rootInsets = androidx.core.view.ViewCompat.getRootWindowInsets(getRootView());
        }
        if (rootInsets != null) {
            int bottomInset = rootInsets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            if (getPaddingBottom() != bottomInset) {
                setPadding(getPaddingLeft(), getPaddingTop(), getPaddingRight(), bottomInset);
            }
        }
    }

    @Override
    protected void onMeasure(final int widthMeasureSpec, final int heightMeasureSpec) {
        final Resources res = getContext().getResources();
        // The main keyboard expands to the entire this {@link KeyboardView}.
        final int width = ResourceUtils.getKeyboardWidth(getContext(), Settings.getValues())
                + getPaddingLeft() + getPaddingRight();
        final int height = ResourceUtils.getSecondaryKeyboardHeight(res, Settings.getValues())
                + getPaddingTop() + getPaddingBottom();

        super.onMeasure(
                MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        );
        if (mEmojiCategoryPageIndicatorView != null) {
            mEmojiCategoryPageIndicatorView.mWidth = width;
        }
        setMeasuredDimension(width, height);
    }

    private void addTab(LinearLayout host, EmojiCategory.Category category) {
        final ImageView iconView = new ImageView(getContext());
        iconView.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        mColors.setColor(iconView, ColorType.EMOJI_CATEGORY);
        iconView.setScaleType(ImageView.ScaleType.CENTER);
        iconView.setImageResource(mEmojiCategory.getCategoryTabIcon(category));
        iconView.setContentDescription(mEmojiCategory.getAccessibilityDescription(category));
        iconView.setTag(category);
        host.addView(iconView);
        iconView.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        iconView.setOnClickListener(this);
        if (category == EmojiCategory.Category.RECENTS) {
            iconView.setOnLongClickListener(v -> {
                AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_LONG_PRESS);
                clearRecentKeys();

                return true;
            });
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    public void initialize() { // needs to be delayed for access to EmojiTabStrip, which is not a child of this view
        if (initialized) return;
        mEmojiCategory.initialize();
        mTabStrip = (LinearLayout) KeyboardSwitcher.getInstance().getEmojiTabStrip();
        if (Settings.getValues().isSecondaryStripVisible()) {
            for (EmojiCategory.CategoryProperties properties : mEmojiCategory.getShownCategories()) {
                addTab(mTabStrip, properties.getCategory());
            }
        }

        mPager = findViewById(R.id.emoji_pager);
        mPager.setAdapter(new PagerAdapter(mPager));
        mPager.setClipChildren(false);
        mPager.setClipToPadding(false);
        mPager.setOffscreenPageLimit(1);
        View pagerRv = mPager.getChildAt(0);
        if (pagerRv instanceof ViewGroup) {
            ((ViewGroup) pagerRv).setClipChildren(false);
            ((ViewGroup) pagerRv).setClipToPadding(false);
        }

        mEmojiLayoutParams.setEmojiListProperties(mPager);
        mEmojiCategoryPageIndicatorView = findViewById(R.id.emoji_category_page_id_view);
        mEmojiLayoutParams.setCategoryPageIdViewProperties(mEmojiCategoryPageIndicatorView);
        setCurrentCategory(mEmojiCategory.getCurrentCategory(), true);
        mEmojiCategoryPageIndicatorView.setColors(mColors.get(ColorType.EMOJI_CATEGORY_SELECTED), android.graphics.Color.TRANSPARENT);
        if (android.os.Build.VERSION.SDK_INT < 33 || !Settings.getValues().mWallpaperLiquidGlass || resolveSharpWallpaperBitmap() == null) {
            helium314.keyboard.latin.utils.LiquidGlassBackgroundKt.applyBottomGradientBlur(mPager, mEmojiLayoutParams.getBottomRowKeyboardHeight(), 10f);
        } else {
            mPager.setRenderEffect(null);
        }
        initialized = true;
    }

    /**
     * Called from {@link EmojiPageKeyboardView} through {@link android.view.View.OnClickListener}
     * interface to handle non-canceled touch-up events from View-based elements such as the space
     * bar.
     */
    @Override
    public void onClick(View v) {
        final Object tag = v.getTag();
        if (tag instanceof EmojiCategory.Category category) {
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS);
            if (category != mEmojiCategory.getCurrentCategory()) {
                setCurrentCategory(category, false);
                updateEmojiCategoryPageIdView();
            }
        }
    }

    /**
     * Called from {@link EmojiPageKeyboardView} through {@link EmojiViewCallback}
     * interface to handle touch events from non-View-based elements such as Emoji buttons.
     */
    @Override
    public void onPressKey(final Key key) {
        final int code = key.getCode();
        mKeyboardActionListener.onPressKey(code, 0, 1, HapticEvent.KEY_PRESS);
    }

    /**
     * Called from {@link EmojiPageKeyboardView} through {@link EmojiViewCallback}
     * interface to handle touch events from non-View-based elements such as Emoji buttons.
     * This may be called without any prior call to {@link EmojiViewCallback#onPressKey(Key)}.
     */
    @Override
    public void onReleaseKey(final Key key) {
        addRecentKey(key);
        final int code = key.getCode();
        if (code == KeyCode.MULTIPLE_CODE_POINTS) {
            // todo: when we enter some emoticons, e.g. :-D, inline emoji search is triggered and emoji view is closed
            //  (one more instance of "emoji search should recognize emoticons", but in this case could be fixed in other ways)
            mKeyboardActionListener.onTextInput(key.getOutputText());
        } else if (code != KeyCode.UNSPECIFIED) {
            mKeyboardActionListener.onCodeInput(code, NOT_A_COORDINATE, NOT_A_COORDINATE, false);
        }
        mKeyboardActionListener.onReleaseKey(code, false);
        if (Settings.getValues().mAlphaAfterEmojiInEmojiView)
            mKeyboardActionListener.onCodeInput(KeyCode.ALPHA, NOT_A_COORDINATE, NOT_A_COORDINATE, false);
    }

    @Override
    public void onRemoveRecentsKey(Key key)
    {
        getRecentsKeyboard().removeRecentsKey(key);
    }

    private void clearRecentKeys() {
        if (RecentEmojis.get().isEmpty()) return;
        RecentEmojis.clear();
        getRecentsKeyboard().removeAllKeys();
        mPager.getAdapter().notifyItemChanged(mEmojiCategory.getRecentTabId());
        KeyboardSwitcher.getInstance().showToast(getResources().getString(R.string.recent_emojis_cleared), true);
    }

    @Override
    public String getDescription(String emoji) {
        if (sDictionaryFacilitator == null) {
            return null;
        }

        var wordProperty = sDictionaryFacilitator.getWordProperty(EmojiParserKt.getEmojiNeutralVersion(emoji));
        if (wordProperty == null || ! wordProperty.mHasShortcuts) {
            return null;
        }

        return wordProperty.mShortcutTargets.get(0).mWord;
    }

    public void setHardwareAcceleratedDrawingEnabled(final boolean enabled) {
        if (!enabled) return;
        // TODO: Should use LAYER_TYPE_SOFTWARE when hardware acceleration is off?
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    public void startEmojiPalettes(final KeyVisualAttributes keyVisualAttr,
               final EditorInfo editorInfo, final KeyboardActionListener keyboardActionListener) {
        initialize();

        setupBottomRowKeyboard(editorInfo, keyboardActionListener);
        final KeyDrawParams params = new KeyDrawParams();
        params.updateParams(mEmojiLayoutParams.getBottomRowKeyboardHeight(), keyVisualAttr);
        new EmojiLayoutParams(getResources()).setEmojiListProperties(mPager); // necessary when floating
        if (android.os.Build.VERSION.SDK_INT < 33 || !Settings.getValues().mWallpaperLiquidGlass || resolveSharpWallpaperBitmap() == null) {
            helium314.keyboard.latin.utils.LiquidGlassBackgroundKt.applyBottomGradientBlur(mPager, mEmojiLayoutParams.getBottomRowKeyboardHeight(), 10f);
        } else {
            mPager.setRenderEffect(null);
        }
        mEmojiCategory.reloadRecents(); // in case recents changed from outside emoji keyboards
        setupSidePadding();
        int pageGapPx = Math.round(android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_DIP, 24f, getResources().getDisplayMetrics()));
        mPager.setPageTransformer(new androidx.viewpager2.widget.MarginPageTransformer(
                Math.max(pageGapPx, mPager.getPaddingLeft() + mPager.getPaddingRight() + pageGapPx)));
        initDictionaryFacilitator();
        applyBottomNavigationInset();
        androidx.core.view.ViewCompat.requestApplyInsets(this);
        requestLayout();
    }

    private void addRecentKey(Key key) {
        if (Settings.getValues().mIncognitoModeEnabled) {
            // We do not want to log recent keys while being in incognito
            return;
        }
        if (mEmojiCategory.isInRecentTab()) {
            getRecentsKeyboard().addPendingKey(key);
            return;
        }
        getRecentsKeyboard().addKeyFirst(key);
        mPager.getAdapter().notifyItemChanged(mEmojiCategory.getRecentTabId());
    }

    private void setupBottomRowKeyboard(EditorInfo editorInfo, KeyboardActionListener keyboardActionListener) {
        MainKeyboardView keyboardView = findViewById(R.id.bottom_row_keyboard);
        boolean isFloating = Settings.getValues().mIsFloatingKeyboard;
        keyboardView.setFitsSystemWindows(!isFloating);
        if (isFloating) {
            keyboardView.setPadding(0, 0, 0, 0);
        }
        keyboardView.setKeyboardActionListener(keyboardActionListener);
        PointerTracker.switchTo(keyboardView);
        KeyboardLayoutSet kls = KeyboardLayoutSet.Builder.Companion.buildEmojiClipBottomRow(getContext(), editorInfo);
        Keyboard keyboard = kls.getKeyboard(KeyboardElement.EMOJI_BOTTOM_ROW);
        keyboardView.setKeyboard(keyboard);
    }

    private void setupSidePadding() {
        final SettingsValues sv = Settings.getValues();
        final int keyboardWidth = ResourceUtils.getKeyboardWidth(getContext(), sv);
        final TypedArray keyboardAttr = getContext().obtainStyledAttributes(
                null, R.styleable.Keyboard, R.attr.keyboardStyle, R.style.Keyboard);
        final float leftPadding = keyboardAttr.getFraction(R.styleable.Keyboard_keyboardLeftPadding,
                keyboardWidth, keyboardWidth, 0f) * sv.mSidePaddingScale;
        final float rightPadding =  keyboardAttr.getFraction(R.styleable.Keyboard_keyboardRightPadding,
                keyboardWidth, keyboardWidth, 0f) * sv.mSidePaddingScale;
        keyboardAttr.recycle();
        mPager.setPadding(
                (int) leftPadding,
                mPager.getPaddingTop(),
                (int) rightPadding,
                mPager.getPaddingBottom()
        );
        mEmojiCategoryPageIndicatorView.setPadding(
                (int) leftPadding,
                mEmojiCategoryPageIndicatorView.getPaddingTop(),
                (int) rightPadding,
                mEmojiCategoryPageIndicatorView.getPaddingBottom()
        );
        // setting width does not do anything, so we have some workaround in EmojiCategoryPageIndicatorView
    }

    public void stopEmojiPalettes() {
        if (!initialized) return;
        getRecentsKeyboard().flushPendingRecentKeys();
        if (mPager != null) {
            mPager.removeCallbacks(mStaggerPhysicsRunnable);
        }
        mIsPhysicsLoopRunning = false;
        cancelCollapseAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (mPager != null) {
            mPager.removeCallbacks(mStaggerPhysicsRunnable);
        }
        mIsPhysicsLoopRunning = false;
        cancelCollapseAnimation();
    }

    private DynamicGridKeyboard getRecentsKeyboard() {
        return mEmojiCategory.getKeyboard(EmojiCategory.Category.RECENTS, 0);
    }

    public void setKeyboardActionListener(final KeyboardActionListener listener) {
        mKeyboardActionListener = listener;
    }

    private void updateEmojiCategoryPageIdView() {
        if (mEmojiCategoryPageIndicatorView == null) {
            return;
        }
        mEmojiCategoryPageIndicatorView.setCategoryPageId(
                mEmojiCategory.getCurrentCategoryPageCount(),
                mEmojiCategory.getCurrentCategoryPageId(), 0.0f);
    }

    private void setCurrentCategory(EmojiCategory.Category category, boolean initial) {
        EmojiCategory.Category oldCategory = mEmojiCategory.getCurrentCategory();
        if (initial || oldCategory != category) {
            if (!initial && mPager != null) {
                mLastTouchY = mPager.getHeight() * 0.5f;
            }
            mEmojiCategory.setCurrentCategory(category);

            if (mPager.getScrollState() != ViewPager2.SCROLL_STATE_DRAGGING) {
                // Not swiping
                mPager.setCurrentItem(mEmojiCategory.getTabIdFromCategoryId(
                                mEmojiCategory.getCurrentCategory()), ! initial && ! isAnimationsDisabled());
            }

            if (Settings.getValues().isSecondaryStripVisible()) {
                View old = mTabStrip.findViewWithTag(oldCategory);
                View current = mTabStrip.findViewWithTag(category);

                if (old instanceof ImageView)
                    Settings.getValues().mColors.setColor((ImageView) old, ColorType.EMOJI_CATEGORY);
                if (current instanceof ImageView)
                    Settings.getValues().mColors.setColor((ImageView) current, ColorType.EMOJI_CATEGORY_SELECTED);
            }
        }
    }

    private boolean isAnimationsDisabled() {
        return android.provider.Settings.Global.getFloat(getContext().getContentResolver(),
                                                         android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f) == 0.0f;
    }

    public void clearKeyboardCache() {
        if (!initialized) {
            return;
        }

        mEmojiCategory.clearKeyboardCache();
        mPager.getAdapter().notifyDataSetChanged();
        closeDictionaryFacilitator();
    }

    private void initDictionaryFacilitator() {
        if (Settings.getValues().mShowEmojiDescriptions) {
            var locale = RichInputMethodManager.getInstance().getCurrentSubtype().getLocale();
            if (sDictionaryFacilitator == null || ! sDictionaryFacilitator.isForLocale(locale)) {
                closeDictionaryFacilitator();
                sDictionaryFacilitator = EmojiSearchActivity.createEmojiDictFacilitatorForCurrentSettings(getContext());
            }
        } else {
            closeDictionaryFacilitator();
        }
    }

    public static void closeDictionaryFacilitator() {
        if (sDictionaryFacilitator != null) {
            sDictionaryFacilitator.closeDictionaries();
            sDictionaryFacilitator = null;
        }
    }

    private android.graphics.RectF mRevealStartRect = new android.graphics.RectF();
    private android.graphics.RectF mCurrentRevealRect = new android.graphics.RectF();
    private float mRevealStartRadius = 0f;
    private android.graphics.Paint mRevealFillPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private android.graphics.Bitmap mOutgoingKeyboardBitmap = null;
    private float mRevealProgress = 1f;
    private android.graphics.Path mRevealClipPath = new android.graphics.Path();
    private android.animation.ValueAnimator mRevealAnimator = null;

    private android.graphics.RenderNode mOutgoingKeyboardRenderNode = null;
    private int mOutgoingBackdropHeight = 0;
    private helium314.keyboard.latin.common.LiquidGlassKeyRenderer mRevealLiquidGlassRenderer = null;
    private float mRevealFrameOffsetX = 0f;
    private float mRevealFrameOffsetY = 0f;

    public void startSpacebarRevealAnimation(@NonNull android.graphics.RectF startRect, float startCornerRadiusPx, int spacebarFillColor, @androidx.annotation.Nullable android.graphics.Bitmap outgoingKeyboardBitmap, @androidx.annotation.Nullable android.graphics.RenderNode outgoingNode, int backdropHeight, @androidx.annotation.Nullable helium314.keyboard.latin.common.LiquidGlassKeyRenderer renderer, float frameOffsetX, float frameOffsetY) {
        boolean animatorsEnabled = true;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            animatorsEnabled = android.animation.ValueAnimator.areAnimatorsEnabled();
        }
        if (!animatorsEnabled ||
            android.provider.Settings.Global.getFloat(getContext().getContentResolver(), android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f) == 0.0f) {
            if (outgoingKeyboardBitmap != null && !outgoingKeyboardBitmap.isRecycled()) {
                outgoingKeyboardBitmap.recycle();
            }
            return;
        }

        mCollapseEndAction = null;
        mIsCollapsing = false;
        if (mRevealAnimator != null) {
            mRevealAnimator.cancel();
        }

        if (mOutgoingKeyboardBitmap != null && !mOutgoingKeyboardBitmap.isRecycled()) {
            mOutgoingKeyboardBitmap.recycle();
        }

        mRevealStartRect.set(startRect);
        mRevealStartRadius = startCornerRadiusPx;
        mRevealFillPaint.setColor(spacebarFillColor);
        mRevealFillPaint.setStyle(android.graphics.Paint.Style.FILL);
        mOutgoingKeyboardBitmap = outgoingKeyboardBitmap;
        mOutgoingKeyboardRenderNode = outgoingNode;
        mOutgoingBackdropHeight = backdropHeight;
        mRevealLiquidGlassRenderer = renderer;
        mRevealFrameOffsetX = frameOffsetX;
        mRevealFrameOffsetY = frameOffsetY;
        mRevealProgress = 0f;

        Runnable startAnim = new Runnable() {
            @Override
            public void run() {
                mRevealAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f);
                mRevealAnimator.setDuration(520L);
                mRevealAnimator.setInterpolator(new android.view.animation.PathInterpolator(0.30f, 0.0f, 0.12f, 1.0f));
                mRevealAnimator.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                    @Override
                    public void onAnimationUpdate(android.animation.ValueAnimator anim) {
                        mRevealProgress = (float) anim.getAnimatedValue();
                        invalidate();
                    }
                });
                mRevealAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(android.animation.Animator animation) {
                        mRevealProgress = 1f;
                        if (mOutgoingKeyboardBitmap != null && !mOutgoingKeyboardBitmap.isRecycled()) {
                            mOutgoingKeyboardBitmap.recycle();
                        }
                        mOutgoingKeyboardBitmap = null;
                        mOutgoingKeyboardRenderNode = null;
                        mRevealLiquidGlassRenderer = null;
                        invalidate();
                    }
                    @Override
                    public void onAnimationCancel(android.animation.Animator animation) {
                        mRevealProgress = 1f;
                        if (mOutgoingKeyboardBitmap != null && !mOutgoingKeyboardBitmap.isRecycled()) {
                            mOutgoingKeyboardBitmap.recycle();
                        }
                        mOutgoingKeyboardBitmap = null;
                        mOutgoingKeyboardRenderNode = null;
                        mRevealLiquidGlassRenderer = null;
                        invalidate();
                    }
                });
                mRevealAnimator.start();
            }
        };

        if (getWidth() == 0 || getHeight() == 0) {
            getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    getViewTreeObserver().removeOnPreDrawListener(this);
                    startAnim.run();
                    return true;
                }
            });
        } else {
            startAnim.run();
        }
    }

    public void startSpacebarCollapseAnimation(@NonNull android.graphics.RectF targetRect, float targetCornerRadiusPx, int spacebarFillColor, @androidx.annotation.Nullable android.graphics.Bitmap incomingKeyboardBitmap, @androidx.annotation.Nullable android.graphics.RenderNode incomingNode, int backdropHeight, @androidx.annotation.Nullable helium314.keyboard.latin.common.LiquidGlassKeyRenderer renderer, float frameOffsetX, float frameOffsetY, @NonNull Runnable onFinished) {
        boolean animatorsEnabled = true;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            animatorsEnabled = android.animation.ValueAnimator.areAnimatorsEnabled();
        }
        if (!animatorsEnabled ||
            android.provider.Settings.Global.getFloat(getContext().getContentResolver(), android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f) == 0.0f) {
            if (incomingKeyboardBitmap != null && !incomingKeyboardBitmap.isRecycled()) {
                incomingKeyboardBitmap.recycle();
            }
            onFinished.run();
            return;
        }

        mCollapseEndAction = null;
        mIsCollapsing = false;
        if (mRevealAnimator != null) {
            mRevealAnimator.cancel();
        }
        if (mOutgoingKeyboardBitmap != null && !mOutgoingKeyboardBitmap.isRecycled()) {
            mOutgoingKeyboardBitmap.recycle();
        }

        mRevealStartRect.set(targetRect);
        mRevealStartRadius = targetCornerRadiusPx;
        mRevealFillPaint.setColor(spacebarFillColor);
        mRevealFillPaint.setStyle(android.graphics.Paint.Style.FILL);
        mOutgoingKeyboardBitmap = incomingKeyboardBitmap;
        mOutgoingKeyboardRenderNode = incomingNode;
        mOutgoingBackdropHeight = backdropHeight;
        mRevealLiquidGlassRenderer = renderer;
        mRevealFrameOffsetX = frameOffsetX;
        mRevealFrameOffsetY = frameOffsetY;
        mCollapseEndAction = onFinished;
        mIsCollapsing = true;
        mRevealProgress = 1f;

        mRevealAnimator = android.animation.ValueAnimator.ofFloat(1f, 0f);
        mRevealAnimator.setDuration(480L);
        mRevealAnimator.setInterpolator(new android.view.animation.PathInterpolator(0.30f, 0.0f, 0.12f, 1.0f));
        mRevealAnimator.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator anim) {
                mRevealProgress = (float) anim.getAnimatedValue();
                invalidate();
            }
        });
        mRevealAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                finishCollapse();
            }
            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                finishCollapse();
            }

            private void finishCollapse() {
                mRevealProgress = 1f;
                mIsCollapsing = false;
                if (mOutgoingKeyboardBitmap != null && !mOutgoingKeyboardBitmap.isRecycled()) {
                    mOutgoingKeyboardBitmap.recycle();
                }
                mOutgoingKeyboardBitmap = null;
                mOutgoingKeyboardRenderNode = null;
                mRevealLiquidGlassRenderer = null;
                Runnable action = mCollapseEndAction;
                mCollapseEndAction = null;
                if (action != null) action.run();
                invalidate();
            }
        });
        mRevealAnimator.start();
    }

    private android.graphics.Bitmap resolveSharpWallpaperBitmap() {
        helium314.keyboard.latin.common.LiquidGlassKeyRenderer renderer = mRevealLiquidGlassRenderer;
        if (renderer == null) {
            MainKeyboardView mainKv = KeyboardSwitcher.getInstance().getMainKeyboardView();
            if (mainKv != null) renderer = mainKv.getLiquidGlassRenderer();
        }
        if (renderer != null && renderer.getBackdrop() != null && renderer.getBackdrop().isValid()) {
            return renderer.getBackdrop().getSharpBitmap();
        }
        return null;
    }

    private void drawEmojiContentWithGlass(@NonNull android.graphics.Canvas canvas) {
        MainKeyboardView bottomRow = findViewById(R.id.bottom_row_keyboard);
        android.graphics.Bitmap sharpBmp = Settings.getValues().mWallpaperLiquidGlass ? resolveSharpWallpaperBitmap() : null;
        if (android.os.Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated()
                && sharpBmp != null
                && mPager != null && bottomRow != null && bottomRow.getKeyboard() != null) {
            bottomRow.setSuppressKeyBackgroundDraw(true);
            if (mPagerRenderNode == null) {
                mPagerRenderNode = new android.graphics.RenderNode("EmojiPagerUnderlay");
            }
            mPagerRenderNode.setPosition(0, 0, getWidth(), getHeight());
            android.graphics.RecordingCanvas prc = mPagerRenderNode.beginRecording();
            drawChild(prc, mPager, getDrawingTime());
            mPagerRenderNode.endRecording();

            canvas.drawRenderNode(mPagerRenderNode);
            if (mEmojiCategoryPageIndicatorView != null && mEmojiCategoryPageIndicatorView.getVisibility() == VISIBLE) {
                drawChild(canvas, mEmojiCategoryPageIndicatorView, getDrawingTime());
            }

            boolean hasOffset = helium314.keyboard.latin.common.LiquidGlassKeyRenderer
                    .computeOffsetInMainKeyboardFrame(this, mGlassFrameOffset);
            mLiveGlassLens.drawBottomRowGlassKeys(
                    canvas, this, bottomRow, mPagerRenderNode,
                    hasOffset ? sharpBmp : null,
                    mGlassFrameOffset[0], mGlassFrameOffset[1]
            );
            drawChild(canvas, bottomRow, getDrawingTime());
            return;
        }
        if (bottomRow != null) {
            bottomRow.setSuppressKeyBackgroundDraw(false);
        }
        super.dispatchDraw(canvas);
    }

    @Override
    protected void dispatchDraw(@NonNull android.graphics.Canvas canvas) {
        if ((mRevealProgress < 1f || mIsCollapsing) && getWidth() > 0 && getHeight() > 0) {
            float t = mRevealProgress;

            // Outgoing keyboard backdrop dissolve + staggered key dodge
            float backdropHeight = (mOutgoingKeyboardRenderNode != null) ? mOutgoingBackdropHeight : ((mOutgoingKeyboardBitmap != null) ? mOutgoingKeyboardBitmap.getHeight() : 0);
            float backdropTop = (backdropHeight > 0) ? (getHeight() - backdropHeight) : 0f;
            float startOffsetY = (backdropHeight > 0) ? (getHeight() - backdropHeight) : 0f;

            mCurrentRevealRect.set(
                mRevealStartRect.left + (0f - mRevealStartRect.left) * t,
                (mRevealStartRect.top + startOffsetY) + (0f - (mRevealStartRect.top + startOffsetY)) * t,
                mRevealStartRect.right + (getWidth() - mRevealStartRect.right) * t,
                (mRevealStartRect.bottom + startOffsetY) + (getHeight() - (mRevealStartRect.bottom + startOffsetY)) * t
            );

            float frameCornerPx = android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_DIP,
                Settings.getValues().mGlassCornerRadius,
                getResources().getDisplayMetrics()
            );
            float insetPx = Settings.getValues().mIsFloatingKeyboard ? 0f : android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_DIP, 8f, getResources().getDisplayMetrics()
            );
            float targetRadius = Math.max(0f, frameCornerPx - insetPx);
            float r = mRevealStartRadius + (targetRadius - mRevealStartRadius) * t;
            mRevealClipPath.reset();
            helium314.keyboard.latin.common.SquircleKeyDrawable.buildSquirclePath(
                mRevealClipPath,
                mCurrentRevealRect.left, mCurrentRevealRect.top, mCurrentRevealRect.right, mCurrentRevealRect.bottom,
                r, helium314.keyboard.latin.common.SquircleKeyDrawable.DEFAULT_SMOOTHING, true
            );

            android.graphics.RectF localExpandRect = new android.graphics.RectF(
                mCurrentRevealRect.left,
                mCurrentRevealRect.top - backdropTop,
                mCurrentRevealRect.right,
                mCurrentRevealRect.bottom - backdropTop
            );
            MainKeyboardView mainKv = KeyboardSwitcher.getInstance().getMainKeyboardView();
            boolean canDrawLiveDodge = mainKv != null && mainKv.getKeyboard() != null && mainKv.getWidth() > 0;
            boolean hasBackdropNodeReady = false;

            if (canDrawLiveDodge || mOutgoingKeyboardRenderNode != null || (mOutgoingKeyboardBitmap != null && !mOutgoingKeyboardBitmap.isRecycled())) {
                float bgAlpha = Math.max(0f, 1f - (t / 0.78f));
                if (bgAlpha > 0.01f) {
                    float blurPx = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, 8f * Math.min(1f, t / 0.75f), getResources().getDisplayMetrics());

                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && canvas.isHardwareAccelerated()) {
                        if (mBackdropRenderNode == null) {
                            mBackdropRenderNode = new android.graphics.RenderNode("EmojiBackdropBlur");
                        }
                        mBackdropRenderNode.setPosition(0, 0, getWidth(), getHeight());
                        mBackdropRenderNode.setAlpha(bgAlpha);
                        if (blurPx > 0.5f) {
                            mBackdropRenderNode.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(blurPx, blurPx, android.graphics.Shader.TileMode.CLAMP));
                        } else {
                            mBackdropRenderNode.setRenderEffect(null);
                        }
                        android.graphics.RecordingCanvas rc = mBackdropRenderNode.beginRecording();
                        rc.save();
                        rc.translate(0f, backdropTop);
                        if (canDrawLiveDodge) {
                            mainKv.drawBackdropKeysDodgingRect(rc, localExpandRect, t);
                        } else if (mOutgoingKeyboardRenderNode != null) {
                            rc.drawRenderNode(mOutgoingKeyboardRenderNode);
                        } else if (mOutgoingKeyboardBitmap != null) {
                            rc.drawBitmap(mOutgoingKeyboardBitmap, 0f, 0f, null);
                        }
                        rc.restore();
                        mBackdropRenderNode.endRecording();
                        canvas.save();
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                            canvas.clipOutPath(mRevealClipPath);
                        }
                        canvas.drawRenderNode(mBackdropRenderNode);
                        canvas.restore();
                        hasBackdropNodeReady = true;
                    } else if (canDrawLiveDodge) {
                        int saveLayer = canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(bgAlpha * 255f));
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                            canvas.clipOutPath(mRevealClipPath);
                        }
                        canvas.translate(0f, backdropTop);
                        mainKv.drawBackdropKeysDodgingRect(canvas, localExpandRect, t);
                        canvas.restoreToCount(saveLayer);
                    } else if (mOutgoingKeyboardBitmap != null) {
                        canvas.save();
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                            canvas.clipOutPath(mRevealClipPath);
                        }
                        android.graphics.Paint alphaPaint = new android.graphics.Paint();
                        alphaPaint.setAlpha(Math.round(bgAlpha * 255f));
                        canvas.drawBitmap(mOutgoingKeyboardBitmap, 0f, backdropTop, alphaPaint);
                        canvas.restore();
                    }
                }
            }

            float contentAlpha = Math.max(0f, Math.min(1f, (t - 0.04f) / 0.34f));
            float contentScale = 0.88f + 0.12f * t;

            // Animasi ekspansi spacebar dengan refraksi hidup ala iOS 27 (hanya saat Liquid Glass aktif)
            android.graphics.Bitmap sharpBmp = Settings.getValues().mWallpaperLiquidGlass ? resolveSharpWallpaperBitmap() : null;
            boolean hasOffset = sharpBmp != null && helium314.keyboard.latin.common.LiquidGlassKeyRenderer
                    .computeOffsetInMainKeyboardFrame(this, mGlassFrameOffset);
            if (sharpBmp != null && mLiveGlassLens.drawRevealGlassSheet(
                    canvas, getWidth(), getHeight(), mCurrentRevealRect, r, t,
                    hasBackdropNodeReady ? mBackdropRenderNode : null,
                    hasOffset ? sharpBmp : null,
                    mGlassFrameOffset[0], mGlassFrameOffset[1],
                    rc -> {
                        if (contentAlpha > 0.01f) {
                            rc.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(contentAlpha * 255f));
                            rc.scale(contentScale, contentScale, mCurrentRevealRect.centerX(), mCurrentRevealRect.centerY());
                            drawEmojiContentWithGlass(rc);
                            rc.restore();
                        }
                    }
            )) {
                return;
            }

            // Fallback untuk API < 33 / software canvas
            canvas.save();
            canvas.clipPath(mRevealClipPath);

            float fillFade = (t < 0.55f) ? 1f : Math.max(0f, 1f - ((t - 0.55f) / 0.37f));
            int originalAlpha = mRevealFillPaint.getAlpha();
            mRevealFillPaint.setAlpha(Math.round(originalAlpha * fillFade));
            canvas.drawPath(mRevealClipPath, mRevealFillPaint);
            mRevealFillPaint.setAlpha(originalAlpha);

            if (contentAlpha > 0.01f) {
                canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(contentAlpha * 255f));
                canvas.scale(contentScale, contentScale, mCurrentRevealRect.centerX(), mCurrentRevealRect.centerY());
                super.dispatchDraw(canvas);
                canvas.restore();
            }

            canvas.restore();
            return;
        }

        drawEmojiContentWithGlass(canvas);
    }
}
