/*
 * Copyright (C) 2010 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.keyboard;

import static helium314.keyboard.keyboard.KeyboardTheme.STYLE_ROUNDED;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Paint.Align;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.NinePatchDrawable;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import helium314.keyboard.keyboard.emoji.EmojiPageKeyboardView;
import helium314.keyboard.keyboard.internal.KeyDrawParams;
import helium314.keyboard.keyboard.internal.KeyVisualAttributes;
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode;
import helium314.keyboard.latin.R;
import helium314.keyboard.latin.common.ColorType;
import helium314.keyboard.latin.common.Colors;
import helium314.keyboard.latin.common.Constants;
import helium314.keyboard.latin.common.StringUtilsKt;
import helium314.keyboard.latin.settings.Settings;
import helium314.keyboard.latin.suggestions.MoreSuggestions;
import helium314.keyboard.latin.suggestions.MoreSuggestionsView;
import helium314.keyboard.latin.utils.TypefaceUtils;

import java.util.HashSet;

/** A view that renders a virtual {@link Keyboard}. */
// todo: this ThemeStyle-dependent stuff really should not be in here!
public class KeyboardView extends View {
    // XML attributes
    private final KeyVisualAttributes mKeyVisualAttributes;
    // Default keyLabelFlags from {@link KeyboardTheme}.
    // Currently only "alignHintLabelToBottom" is supported.
    protected final int mDefaultKeyLabelFlags;
    private final float mKeyHintLetterPadding;
    private final String mKeyPopupHintLetter;
    private final float mKeyPopupHintLetterPadding;
    private final float mKeyShiftedLetterHintPadding;
    private final float mKeyTextShadowRadius;
    private final float mVerticalCorrection;
    protected final Drawable mKeyBackground;
    protected final Drawable mFunctionalKeyBackground;
    protected final Drawable mActionKeyBackground;
    protected final Drawable mSpacebarBackground;
    private final float mSpacebarIconWidthRatio;
    protected final Rect mKeyBackgroundPadding = new Rect();
    private static final float KET_TEXT_SHADOW_RADIUS_DISABLED = -1.0f;
    private final Colors mColors;
    private float mKeyScaleForText;
    protected float mFontSizeMultiplier;
    protected float mHintFontSizeMultiplier;

    // The maximum key label width in the proportion to the key width.
    private static final float MAX_LABEL_RATIO = 0.90f;

    // Main keyboard
    // TODO: Consider having a dummy keyboard object to make this @NonNull
    @Nullable
    private Keyboard mKeyboard;
    @NonNull
    private final KeyDrawParams mKeyDrawParams = new KeyDrawParams();

    // Drawing
    /** True if all keys should be drawn */
    private boolean mInvalidateAllKeys;
    /** The keys that should be drawn */
    private final HashSet<Key> mInvalidatedKeys = new HashSet<>();
    private final java.util.HashMap<Long, Drawable> mSizedKeyBgCache = new java.util.HashMap<>();
    /** The working rectangle for clipping */
    private final Rect mClipRect = new Rect();
    /** The keyboard bitmap buffer for faster updates */
    private Bitmap mOffscreenBuffer;
    /** Flag for whether the key hints should be displayed */
    private boolean mShowsHints;
    /** Scale for downscaling icons and fixed size backgrounds if keyboard height is set below 80% */
    protected float mIconScaleFactor = 1f;
    /** The canvas for the above mutable keyboard bitmap */
    @NonNull
    private final Canvas mOffscreenCanvas = new Canvas();
    @NonNull
    private final Paint mPaint = new Paint();
    private final Paint.FontMetrics mFontMetrics = new Paint.FontMetrics();

    protected helium314.keyboard.latin.common.LiquidGlassKeyRenderer mLiquidGlassRenderer;
    protected float mCurrentKeyOffsetX = 0f;
    protected float mCurrentKeyOffsetY = 0f;
    protected float mCurrentKeyAnimOffsetX = 0f;
    protected float mCurrentKeyAnimOffsetY = 0f;
    protected float mCurrentKeyAnimScale = 1f;
    protected float mWallpaperGlassOffsetX = 0f;
    protected float mWallpaperGlassOffsetY = 0f;
    private boolean mSuppressSpacebarDraw = false;
    protected boolean mSuppressKeyBackgroundDraw = false;
    @Nullable
    private Key mTopLeftCornerKey = null;
    @Nullable
    private Key mTopRightCornerKey = null;
    private boolean mUseConcentricTopCorners = false;

    public void setSuppressKeyBackgroundDraw(boolean suppress) {
        if (mSuppressKeyBackgroundDraw != suppress) {
            mSuppressKeyBackgroundDraw = suppress;
            invalidateAllKeys();
        }
    }

    public void getKeyVisualRect(@NonNull final Key key, @NonNull final android.graphics.RectF outRect) {
        final int keyDrawX = key.getDrawX() + getPaddingLeft();
        final int keyDrawY = key.getY() + getPaddingTop();
        final int keyWidth = key.getDrawWidth();
        final int keyHeight = key.getHeight();
        final int bgWidth, bgHeight, bgX, bgY;
        if (key.needsToKeepBackgroundAspectRatio(mDefaultKeyLabelFlags) && !key.hasCustomActionLabel()) {
            final Drawable bg = key.selectBackgroundDrawable(
                    mKeyBackground, mFunctionalKeyBackground, mSpacebarBackground, mActionKeyBackground);
            final float iconScale = mIconScaleFactor > 0f ? mIconScaleFactor : 1f;
            bgWidth = (int) (bg.getIntrinsicWidth() * iconScale);
            bgHeight = (int) (bg.getIntrinsicHeight() * iconScale);
            bgX = (keyWidth - bgWidth) / 2;
            bgY = (keyHeight - bgHeight) / 2;
        } else {
            final Rect padding = mKeyBackgroundPadding;
            bgWidth = keyWidth + padding.left + padding.right;
            bgHeight = keyHeight + padding.top + padding.bottom;
            bgX = -padding.left;
            bgY = -padding.top;
        }
        outRect.set(keyDrawX + bgX, keyDrawY + bgY, keyDrawX + bgX + bgWidth, keyDrawY + bgY + bgHeight);
    }

    public boolean isWallpaperLiquidGlassActive() {
        return mLiquidGlassRenderer != null && mLiquidGlassRenderer.isReady() && Settings.getValues().mWallpaperLiquidGlass;
    }

    public helium314.keyboard.latin.common.LiquidGlassKeyRenderer getLiquidGlassRenderer() {
        return mLiquidGlassRenderer;
    }

    public void getFrameOffset(@NonNull float[] outXY) {
        outXY[0] = mWallpaperGlassOffsetX + mCurrentKeyOffsetX;
        outXY[1] = mWallpaperGlassOffsetY + mCurrentKeyOffsetY;
    }

    public void setSuppressSpacebarDraw(boolean suppress) {
        mSuppressSpacebarDraw = suppress;
    }

    public void setWallpaperGlassBackdrop(helium314.keyboard.latin.common.WallpaperGlassBackdrop backdrop, View anchorFrameView, float offsetX, float offsetY) {
        if (backdrop != null) {
            if (mLiquidGlassRenderer == null) {
                mLiquidGlassRenderer = new helium314.keyboard.latin.common.LiquidGlassKeyRenderer(getResources().getDisplayMetrics().density);
            }
            boolean changed = mLiquidGlassRenderer.getBackdrop() != backdrop
                    || Math.abs(mWallpaperGlassOffsetX - offsetX) > 0.5f
                    || Math.abs(mWallpaperGlassOffsetY - offsetY) > 0.5f;
            mLiquidGlassRenderer.setBackdrop(backdrop);
            mWallpaperGlassOffsetX = offsetX;
            mWallpaperGlassOffsetY = offsetY;
            if (changed) {
                invalidateAllKeys();
            }
        } else if (mLiquidGlassRenderer != null) {
            mLiquidGlassRenderer = null;
            invalidateAllKeys();
        }
    }

    public KeyboardView(final Context context, final AttributeSet attrs) {
        this(context, attrs, R.attr.keyboardViewStyle);
    }

    public KeyboardView(final Context context, final AttributeSet attrs, final int defStyle) {
        super(context, attrs, defStyle);
        mColors = Settings.getValues().mColors;

        final TypedArray keyboardViewAttr = context.obtainStyledAttributes(attrs,
                R.styleable.KeyboardView, defStyle, R.style.KeyboardView);
        if (this instanceof MoreSuggestionsView)
            mKeyBackground = mColors.selectAndColorDrawable(keyboardViewAttr, ColorType.MORE_SUGGESTIONS_WORD_BACKGROUND);
        else if (this instanceof PopupKeysKeyboardView)
            mKeyBackground = mColors.selectAndColorDrawable(keyboardViewAttr, ColorType.POPUP_KEYS_BACKGROUND);
        else
            mKeyBackground = mColors.selectAndColorDrawable(keyboardViewAttr, ColorType.KEY_BACKGROUND);
        mKeyBackground.getPadding(mKeyBackgroundPadding);
        mFunctionalKeyBackground = mColors.selectAndColorDrawable(keyboardViewAttr, ColorType.FUNCTIONAL_KEY_BACKGROUND);
        mSpacebarBackground = mColors.selectAndColorDrawable(keyboardViewAttr, ColorType.SPACE_BAR_BACKGROUND);
        if (this instanceof PopupKeysKeyboardView)
            mActionKeyBackground = mColors.selectAndColorDrawable(keyboardViewAttr, ColorType.ACTION_KEY_POPUP_KEYS_BACKGROUND);
        else
            mActionKeyBackground = mColors.selectAndColorDrawable(keyboardViewAttr, ColorType.ACTION_KEY_BACKGROUND);

        mSpacebarIconWidthRatio = keyboardViewAttr.getFloat(
                R.styleable.KeyboardView_spacebarIconWidthRatio, 1.0f);
        mKeyHintLetterPadding = keyboardViewAttr.getDimension(
                R.styleable.KeyboardView_keyHintLetterPadding, 0.0f);
        mKeyPopupHintLetter = Settings.getValues().mShowsPopupHints
                ? keyboardViewAttr.getString(R.styleable.KeyboardView_keyPopupHintLetter)
                : "";
        mKeyPopupHintLetterPadding = keyboardViewAttr.getDimension(
                R.styleable.KeyboardView_keyPopupHintLetterPadding, 0.0f);
        mKeyShiftedLetterHintPadding = keyboardViewAttr.getDimension(
                R.styleable.KeyboardView_keyShiftedLetterHintPadding, 0.0f);
        mKeyTextShadowRadius = keyboardViewAttr.getFloat(
                R.styleable.KeyboardView_keyTextShadowRadius, KET_TEXT_SHADOW_RADIUS_DISABLED);
        mVerticalCorrection = keyboardViewAttr.getDimension(
                R.styleable.KeyboardView_verticalCorrection, 0.0f);
        keyboardViewAttr.recycle();

        final TypedArray keyAttr = context.obtainStyledAttributes(attrs,
                R.styleable.Keyboard_Key, defStyle, R.style.KeyboardView);
        mDefaultKeyLabelFlags = keyAttr.getInt(R.styleable.Keyboard_Key_keyLabelFlags, 0);
        mKeyVisualAttributes = KeyVisualAttributes.newInstance(keyAttr);
        keyAttr.recycle();

        mPaint.setAntiAlias(true);
        setFitsSystemWindows(true);
    }

    @Nullable
    public KeyVisualAttributes getKeyVisualAttribute() {
        return mKeyVisualAttributes;
    }

    private static void blendAlpha(@NonNull final Paint paint, final int alpha) {
        final int color = paint.getColor();
        paint.setARGB((paint.getAlpha() * alpha) / Constants.Color.ALPHA_OPAQUE,
                Color.red(color), Color.green(color), Color.blue(color));
    }

    public void setHardwareAcceleratedDrawingEnabled(final boolean enabled) {
        if (!enabled) return;
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    /**
     * Attaches a keyboard to this view. The keyboard can be switched at any time and the
     * view will re-layout itself to accommodate the keyboard.
     * @see Keyboard
     * @see #getKeyboard()
     * @param keyboard the keyboard to display in this view
     */
    public void setKeyboard(@NonNull final Keyboard keyboard) {
        mSizedKeyBgCache.clear();
        if (keyboard instanceof MoreSuggestions) {
            mColors.setBackground(this, ColorType.MORE_SUGGESTIONS_BACKGROUND);
        } else if (keyboard instanceof PopupKeysKeyboard) {
            mColors.setBackground(this, ColorType.POPUP_KEYS_BACKGROUND);
        } else {
            // actual background color/drawable is applied to main_keyboard_frame
            setBackgroundColor(Color.TRANSPARENT);
        }

        mKeyboard = keyboard;
        mTopLeftCornerKey = null;
        mTopRightCornerKey = null;
        int minKeyY = Integer.MAX_VALUE;
        for (final Key k : keyboard.getSortedKeys()) {
            if (!k.isSpacer() && k.getY() < minKeyY) {
                minKeyY = k.getY();
            }
        }
        int minKeyX = Integer.MAX_VALUE;
        int maxKeyRight = Integer.MIN_VALUE;
        for (final Key k : keyboard.getSortedKeys()) {
            if (k.isSpacer()) continue;
            if (Math.abs(k.getY() - minKeyY) <= Math.max(4, k.getHeight() / 3)) {
                if (k.getDrawX() < minKeyX) {
                    minKeyX = k.getDrawX();
                    mTopLeftCornerKey = k;
                }
                int right = k.getDrawX() + k.getDrawWidth();
                if (right > maxKeyRight) {
                    maxKeyRight = right;
                    mTopRightCornerKey = k;
                }
            }
        }
        mKeyScaleForText = (float) Math.sqrt(1 / Settings.getValues().mKeyboardHeightScale);
        int scale = Math.min(2 * keyboard.mMostCommonKeyWidth, keyboard.mMostCommonKeyHeight - keyboard.mVerticalGap);
        int scaledKeySize = (int) (scale * mKeyScaleForText);
        mKeyDrawParams.updateParams(scaledKeySize, mKeyVisualAttributes);
        mKeyDrawParams.updateParams(scaledKeySize, keyboard.mKeyVisualAttributes);
        invalidateAllKeys();
        requestLayout();
        mFontSizeMultiplier = mKeyboard.mId.getElement().isEmojiLayout()
                // In the case of EmojiKeyFit, the size of emojis is taken care of by the size of the keys
                ? (Settings.getValues().mEmojiKeyFit ? 1 : Settings.getValues().mFontSizeMultiplierEmoji)
                : Settings.getValues().mFontSizeMultiplier;
        mHintFontSizeMultiplier = Settings.getValues().mHintFontSizeMultiplier;
        jumpKeyBackgroundsToCurrentState();
    }

    protected void jumpKeyBackgroundsToCurrentState() {
        mKeyBackground.jumpToCurrentState();
        mFunctionalKeyBackground.jumpToCurrentState();
        mActionKeyBackground.jumpToCurrentState();
        mSpacebarBackground.jumpToCurrentState();
    }

    /**
     * Returns the current keyboard being displayed by this view.
     * @return the currently attached keyboard
     * @see #setKeyboard(Keyboard)
     */
    @Nullable
    public Keyboard getKeyboard() {
        return mKeyboard;
    }

    protected float getVerticalCorrection() {
        return mVerticalCorrection;
    }

    @NonNull
    protected KeyDrawParams getKeyDrawParams() {
        return mKeyDrawParams;
    }

    protected void updateKeyDrawParams(final int keyHeight) {
        mKeyDrawParams.updateParams(keyHeight, mKeyVisualAttributes);
    }

    @Override
    protected void onMeasure(final int widthMeasureSpec, final int heightMeasureSpec) {
        final Keyboard keyboard = getKeyboard();
        if (keyboard == null) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            return;
        }
        // The main keyboard expands to the entire this {@link KeyboardView}.
        final int width = keyboard.mOccupiedWidth + getPaddingLeft() + getPaddingRight();
        final int height = keyboard.mOccupiedHeight + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(@NonNull final Canvas canvas) {
        super.onDraw(canvas);
        if (canvas.isHardwareAccelerated()) {
            onDrawKeyboard(canvas);
            return;
        }

        final boolean bufferNeedsUpdates = mInvalidateAllKeys || !mInvalidatedKeys.isEmpty();
        if (bufferNeedsUpdates || mOffscreenBuffer == null) {
            if (maybeAllocateOffscreenBuffer()) {
                mInvalidateAllKeys = true;
                // TODO: Stop using the offscreen canvas even when in software rendering
                mOffscreenCanvas.setBitmap(mOffscreenBuffer);
            }
            onDrawKeyboard(mOffscreenCanvas);
        }
        canvas.drawBitmap(mOffscreenBuffer, 0.0f, 0.0f, null);
    }

    private boolean maybeAllocateOffscreenBuffer() {
        final int width = getWidth();
        final int height = getHeight();
        if (width == 0 || height == 0) {
            return false;
        }
        if (mOffscreenBuffer != null && mOffscreenBuffer.getWidth() == width
                && mOffscreenBuffer.getHeight() == height) {
            return false;
        }
        freeOffscreenBuffer();
        mOffscreenBuffer = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        return true;
    }

    private void freeOffscreenBuffer() {
        mOffscreenCanvas.setBitmap(null);
        mOffscreenCanvas.setMatrix(null);
        if (mOffscreenBuffer != null) {
            mOffscreenBuffer.recycle();
            mOffscreenBuffer = null;
        }
    }

    protected void syncDrawState() {
        boolean hasTopBar = false;
        final View rootView = getRootView();
        if (rootView != null) {
            final View strip = rootView.findViewById(R.id.strip_container);
            final View translateBar = rootView.findViewById(R.id.translate_bar_container);
            hasTopBar = (strip != null && strip.getVisibility() == View.VISIBLE && strip.getHeight() > 0)
                    || (translateBar != null && translateBar.getVisibility() == View.VISIBLE && translateBar.getHeight() > 0);
        }
        mUseConcentricTopCorners = !hasTopBar
                && !Settings.getValues().mIsFloatingKeyboard
                && !(this instanceof PopupKeysKeyboardView)
                && !(this instanceof MoreSuggestionsView)
                && !(this instanceof EmojiPageKeyboardView);

        mShowsHints = Settings.getValues().mShowsHints;
        final float scale = Settings.getValues().mKeyboardHeightScale;
        mIconScaleFactor = scale < 0.8f ? scale + 0.2f : 1f;
    }

    private void onDrawKeyboard(@NonNull final Canvas canvas) {
        final Keyboard keyboard = getKeyboard();
        if (keyboard == null) {
            return;
        }

        syncDrawState();
        final Paint paint = mPaint;
        final Drawable background = getBackground();
        // Calculate clip region and set.
        final boolean drawAllKeys = mInvalidateAllKeys || mInvalidatedKeys.isEmpty();
        final boolean isHardwareAccelerated = canvas.isHardwareAccelerated();
        // TODO: Confirm if it's really required to draw all keys when hardware acceleration is on.
        if (drawAllKeys || isHardwareAccelerated) {
            if (!isHardwareAccelerated && background != null) {
                // Need to draw keyboard background on {@link #mOffscreenBuffer}.
                canvas.drawColor(Color.BLACK, PorterDuff.Mode.CLEAR);
                background.draw(canvas);
            }
            // Draw all keys.
            for (final Key key : keyboard.getSortedKeys()) {
                onDrawKey(key, canvas, paint);
            }
        } else {
            for (final Key key : mInvalidatedKeys) {
                if (!keyboard.hasKey(key)) {
                    continue;
                }
                if (background != null) {
                    // Need to redraw key's background on {@link #mOffscreenBuffer}.
                    final int x = key.getX() + getPaddingLeft();
                    final int y = key.getY() + getPaddingTop();
                    mClipRect.set(x, y, x + key.getWidth(), y + key.getHeight());
                    canvas.save();
                    canvas.clipRect(mClipRect);
                    canvas.drawColor(Color.BLACK, PorterDuff.Mode.CLEAR);
                    background.draw(canvas);
                    canvas.restore();
                }
                onDrawKey(key, canvas, paint);
            }
        }

        mInvalidatedKeys.clear();
        mInvalidateAllKeys = false;
    }

    protected void onDrawKey(@NonNull final Key key, @NonNull final Canvas canvas,
            @NonNull final Paint paint) {
        if (mSuppressSpacebarDraw && key.getCode() == Constants.CODE_SPACE) {
            return;
        }
        final int keyDrawX = key.getDrawX() + getPaddingLeft();
        final int keyDrawY = key.getY() + getPaddingTop();
        canvas.translate(keyDrawX, keyDrawY);

        final KeyVisualAttributes attr = key.getVisualAttributes();
        // don't use the raw key height, linear font scaling with height is too extreme
        final KeyDrawParams params = mKeyDrawParams.mayCloneAndUpdateParams((int) (key.getHeight() * mKeyScaleForText), attr);
        params.mAnimAlpha = Constants.Color.ALPHA_OPAQUE;

        if (!key.isSpacer()) {
            final Drawable background = key.selectBackgroundDrawable(
                    mKeyBackground, mFunctionalKeyBackground, mSpacebarBackground, mActionKeyBackground);
            onDrawKeyBackground(key, canvas, background);
        }
        onDrawKeyTopVisuals(key, canvas, paint, params);

        canvas.translate(-keyDrawX, -keyDrawY);
    }

    // Draw key background.
    protected void onDrawKeyBackground(@NonNull final Key key, @NonNull final Canvas canvas,
            @NonNull final Drawable background) {
        if (mSuppressKeyBackgroundDraw) {
            return;
        }
        if (key.getBackgroundType() == Key.BACKGROUND_TYPE_EMPTY && !key.isPressed() && !key.isLocked()) {
            return;
        }

        final int keyWidth = key.getDrawWidth();
        final int keyHeight = key.getHeight();
        final int bgWidth, bgHeight, bgX, bgY;
        if (key.needsToKeepBackgroundAspectRatio(mDefaultKeyLabelFlags)
                // HACK: To disable expanding normal/functional key background.
                && !key.hasCustomActionLabel()) {
            bgWidth = (int) (background.getIntrinsicWidth() * mIconScaleFactor);
            bgHeight = (int) (background.getIntrinsicHeight() * mIconScaleFactor);
            bgX = (keyWidth - bgWidth) / 2;
            bgY = (keyHeight - bgHeight) / 2;
        } else {
            final Rect padding = mKeyBackgroundPadding;
            bgWidth = keyWidth + padding.left + padding.right;
            bgHeight = keyHeight + padding.top + padding.bottom;
            bgY = -padding.top;
            bgX = -padding.left;
        }

        if (mLiquidGlassRenderer != null && mLiquidGlassRenderer.isReady() && Settings.getValues().mWallpaperLiquidGlass) {
            float cornerRadius = mColors.getThemeStyle().equals(STYLE_ROUNDED) ? Math.min(bgWidth, bgHeight) * 0.5f : helium314.keyboard.latin.common.SquircleKeyDrawable.DEFAULT_CORNER_RADIUS_DP * getResources().getDisplayMetrics().density;
            android.graphics.RectF keyRect = new android.graphics.RectF(bgX, bgY, bgX + bgWidth, bgY + bgHeight);

            float keyOriginX = key.getDrawX() + getPaddingLeft() + mWallpaperGlassOffsetX + mCurrentKeyOffsetX + bgX;
            float keyOriginY = key.getY() + getPaddingTop() + mWallpaperGlassOffsetY + mCurrentKeyOffsetY + bgY;

            boolean isFuncOrAction = key.hasFunctionalBackground() || key.hasActionKeyBackground();
            int tintColor = mColors.get(ColorType.KEY_BACKGROUND);

            float tlRadius = cornerRadius;
            float trRadius = cornerRadius;
            if (isConcentricTopLeftKey(key) || isConcentricTopRightKey(key)) {
                float concentricR = getConcentricTopCornerRadiusPx();
                if (isConcentricTopLeftKey(key)) tlRadius = concentricR;
                if (isConcentricTopRightKey(key)) trRadius = concentricR;
            }

            mLiquidGlassRenderer.drawLiquidGlassKey(
                canvas, keyRect, keyOriginX + mCurrentKeyAnimOffsetX, keyOriginY + mCurrentKeyAnimOffsetY, mCurrentKeyAnimScale, cornerRadius,
                mColors.getThemeStyle().equals(STYLE_ROUNDED) || mColors.getThemeStyle().equals(helium314.keyboard.keyboard.KeyboardTheme.STYLE_SQUIRCLE),
                key.isPressed(), isFuncOrAction, tintColor, tlRadius, trRadius
            );
            return;
        }

        int cornerMask = 0;
        if (isConcentricTopLeftKey(key)) cornerMask |= 1;
        if (isConcentricTopRightKey(key)) cornerMask |= 2;
        float concentricRadiusPx = cornerMask != 0 ? getConcentricTopCornerRadiusPx() : -1f;

        Drawable drawBg = getCachedSizedBackground(key, background, bgWidth, bgHeight, cornerMask, concentricRadiusPx);
        boolean resetTemplateCorner = false;
        if (drawBg == background) {
            if (cornerMask != 0) {
                applyTopCornerRadiusOverrides(drawBg,
                        (cornerMask & 1) != 0 ? concentricRadiusPx : -1f,
                        (cornerMask & 2) != 0 ? concentricRadiusPx : -1f);
                resetTemplateCorner = true;
            }
            drawBg.setBounds(0, 0, bgWidth, bgHeight);
            drawBg.jumpToCurrentState();
        }
        canvas.translate(bgX, bgY);
        drawBg.draw(canvas);
        canvas.translate(-bgX, -bgY);
        if (resetTemplateCorner) {
            applyTopCornerRadiusOverrides(drawBg, -1f, -1f);
        }
    }

    protected boolean isConcentricTopLeftKey(@Nullable final Key key) {
        if (!mUseConcentricTopCorners || key == null || mTopLeftCornerKey == null) return false;
        return key == mTopLeftCornerKey
                || (Math.abs(key.getDrawX() - mTopLeftCornerKey.getDrawX()) <= 6
                && Math.abs(key.getY() - mTopLeftCornerKey.getY()) <= 6);
    }

    protected boolean isConcentricTopRightKey(@Nullable final Key key) {
        if (!mUseConcentricTopCorners || key == null || mTopRightCornerKey == null) return false;
        int targetRight = mTopRightCornerKey.getDrawX() + mTopRightCornerKey.getDrawWidth();
        int keyRight = key.getDrawX() + key.getDrawWidth();
        return key == mTopRightCornerKey
                || (Math.abs(keyRight - targetRight) <= 6
                && Math.abs(key.getY() - mTopRightCornerKey.getY()) <= 6);
    }

    protected float getConcentricTopCornerRadiusPx() {
        float density = getResources().getDisplayMetrics().density;
        float frameRadiusPx = Settings.getValues().mGlassCornerRadius * density;
        float defaultKeyRadiusPx = helium314.keyboard.latin.common.SquircleKeyDrawable.DEFAULT_CORNER_RADIUS_DP * density;
        float target = defaultKeyRadiusPx + Math.max(0f, frameRadiusPx - defaultKeyRadiusPx) * 0.28f;
        return Math.min(target, 19.5f * density);
    }

    private float getTopRightCornerHintInsetPx() {
        if (!mUseConcentricTopCorners) return 0f;
        float density = getResources().getDisplayMetrics().density;
        float defaultKeyRadiusPx = helium314.keyboard.latin.common.SquircleKeyDrawable.DEFAULT_CORNER_RADIUS_DP * density;
        return Math.max(0f, (getConcentricTopCornerRadiusPx() - defaultKeyRadiusPx) * 0.22f);
    }

    private static void applyTopCornerRadiusOverrides(@Nullable Drawable d, float tlPx, float trPx) {
        if (d == null) return;
        if (d instanceof helium314.keyboard.latin.common.SquircleKeyDrawable sq) {
            sq.setTopCornerRadiusOverrides(tlPx, trPx);
            return;
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M
                && d instanceof android.graphics.drawable.DrawableWrapper wrapper) {
            applyTopCornerRadiusOverrides(wrapper.getDrawable(), tlPx, trPx);
            return;
        }
        if (d instanceof android.graphics.drawable.LayerDrawable layer) {
            for (int i = 0; i < layer.getNumberOfLayers(); i++) {
                applyTopCornerRadiusOverrides(layer.getDrawable(i), tlPx, trPx);
            }
            return;
        }
        if (d instanceof android.graphics.drawable.DrawableContainer container) {
            applyTopCornerRadiusOverrides(container.getCurrent(), tlPx, trPx);
        }
    }

    private Drawable getCachedSizedBackground(@NonNull final Key key, @NonNull Drawable template, int bgWidth, int bgHeight, int cornerMask, float concentricRadiusPx) {
        if (key.isPressed() || key.isLocked() || key.getBackgroundType() == Key.BACKGROUND_TYPE_EMPTY) {
            return template;
        }

        ColorType colorType;
        if (this instanceof MoreSuggestionsView) {
            colorType = ColorType.MORE_SUGGESTIONS_WORD_BACKGROUND;
        } else if (this instanceof PopupKeysKeyboardView) {
            colorType = key.hasActionKeyBackground() ? ColorType.ACTION_KEY_POPUP_KEYS_BACKGROUND : ColorType.POPUP_KEYS_BACKGROUND;
        } else if (key.hasActionKeyBackground()) {
            colorType = ColorType.ACTION_KEY_BACKGROUND;
        } else if (key.getBackgroundType() == Key.BACKGROUND_TYPE_FUNCTIONAL) {
            colorType = ColorType.FUNCTIONAL_KEY_BACKGROUND;
        } else if (key.getBackgroundType() == Key.BACKGROUND_TYPE_SPACEBAR) {
            colorType = ColorType.SPACE_BAR_BACKGROUND;
        } else {
            colorType = ColorType.KEY_BACKGROUND;
        }

        long cacheKey = (((long) cornerMask) << 48)
                | (((long) colorType.ordinal()) << 40)
                | (((long) (bgWidth & 0xFFFF)) << 16)
                | ((long) (bgHeight & 0xFFFF));

        Drawable cached = mSizedKeyBgCache.get(cacheKey);
        if (cached == null && template.getConstantState() != null) {
            cached = template.getConstantState().newDrawable(getResources()).mutate();
            mColors.setColor(cached, colorType);
            cached.setAlpha(template.getAlpha());
            cached.setState(new int[] { android.R.attr.state_enabled });
            if (cornerMask != 0) {
                applyTopCornerRadiusOverrides(cached,
                        (cornerMask & 1) != 0 ? concentricRadiusPx : -1f,
                        (cornerMask & 2) != 0 ? concentricRadiusPx : -1f);
            }
            cached.setBounds(0, 0, bgWidth, bgHeight);
            cached.jumpToCurrentState();
            mSizedKeyBgCache.put(cacheKey, cached);
        }

        return cached != null ? cached : template;
    }

    // Draw key top visuals.
    protected void onDrawKeyTopVisuals(@NonNull final Key key, @NonNull final Canvas canvas,
            @NonNull final Paint paint, @NonNull final KeyDrawParams params) {
        final int keyWidth = key.getDrawWidth();
        final int keyHeight = key.getHeight();
        final float centerX = keyWidth * 0.5f;
        final float centerY = keyHeight * 0.5f;

        // Draw key label.
        final Keyboard keyboard = getKeyboard();
        final Drawable icon = (keyboard == null) ? null
                : key.getIcon(keyboard.mIconsSet, params.mAnimAlpha);
        float labelX = centerX;
        float labelBaseline = centerY;
        final String label = key.getLabel();
        if (label != null) {
            paint.setTypeface(KeyboardTypeface.resolve(label, key.selectTypeface(params)));
            paint.setTextSize(key.selectTextSize(params) * mFontSizeMultiplier);
            final float labelCharHeight = TypefaceUtils.getReferenceCharHeight(paint);
            final float labelCharWidth = TypefaceUtils.getReferenceCharWidth(paint);

            // Vertical label text alignment.
            labelBaseline = centerY + labelCharHeight / 2.0f;

            // Horizontal label text alignment
            if (key.isAlignLabelOffCenter() && mShowsHints) {
                // The label is placed off center of the key. Currently used only on "phone number" layout
                // to have letter hints shown nicely. We don't want to align it off center if hints are off.
                // use a non-negative number to avoid label starting left of the letter for high keyboard scale on holo phone layout
                labelX = Math.max(0f, centerX + params.mLabelOffCenterRatio * labelCharWidth);
                paint.setTextAlign(Align.LEFT);
            } else {
                labelX = centerX;
                paint.setTextAlign(Align.CENTER);
            }
            if (key.needsAutoXScale()) {
                final int width;
                if (key.needsToKeepBackgroundAspectRatio(mDefaultKeyLabelFlags)) {
                    // make sure the text stays inside bounds of background drawable
                    Drawable bg = key.selectBackgroundDrawable(mKeyBackground, mFunctionalKeyBackground, mSpacebarBackground, mActionKeyBackground);
                    width = Math.min(bg.getBounds().bottom, bg.getBounds().right);
                } else width = keyWidth;
                final float ratio = Math.min(1.0f, (width * MAX_LABEL_RATIO) / TypefaceUtils.getStringWidth(label, paint));
                if (key.needsAutoScale()) {
                    final float autoSize = paint.getTextSize() * ratio;
                    paint.setTextSize(autoSize);
                } else {
                    paint.setTextScaleX(ratio);
                }
            }

            if (key.isEnabled()) {
                if (StringUtilsKt.isEmoji(label))
                    paint.setColor(key.selectTextColor(params) | 0xFF000000); // ignore alpha for emojis (though actually color isn't applied anyway and we could just set white)
                else if (key.hasActionKeyBackground())
                    paint.setColor(mColors.get(ColorType.ACTION_KEY_ICON));
                else if (this instanceof EmojiPageKeyboardView)
                    paint.setColor(mColors.get(ColorType.EMOJI_KEY_TEXT));
                else if (this instanceof PopupKeysKeyboardView)
                    paint.setColor(mColors.get(ColorType.POPUP_KEY_TEXT));
                else
                    paint.setColor(key.selectTextColor(params));
                // Set a drop shadow for the text if the shadow radius is positive value.
                if (mKeyTextShadowRadius > 0.0f) {
                    paint.setShadowLayer(mKeyTextShadowRadius, 0.0f, 0.0f, params.mTextShadowColor);
                } else {
                    paint.clearShadowLayer();
                }
            } else {
                // Make label invisible
                paint.setColor(Color.TRANSPARENT);
                paint.clearShadowLayer();
            }
            blendAlpha(paint, params.mAnimAlpha);
            canvas.drawText(label, 0, label.length(), labelX, labelBaseline, paint);
            // Turn off drop shadow and reset x-scale.
            paint.clearShadowLayer();
            paint.setTextScaleX(1.0f);
        }

        // Draw hint label.
        String hintLabel = key.getHintLabel();
        Drawable hintIcon = (keyboard == null || !mShowsHints || hintLabel != null) ? null
                        : key.getHintIcon(keyboard.mIconsSet, params.mAnimAlpha);
        if (hintLabel != null && mShowsHints) {
            paint.setTextSize(key.selectHintTextSize(params) * mHintFontSizeMultiplier * 0.80f);
            paint.setColor(key.selectHintTextColor(params));
            paint.setTypeface(KeyboardTypeface.resolve(hintLabel, Typeface.DEFAULT_BOLD));
            blendAlpha(paint, params.mAnimAlpha);
            final float density = getResources().getDisplayMetrics().density;
            final float labelCharHeight = TypefaceUtils.getReferenceCharHeight(paint);
            final float labelCharWidth = TypefaceUtils.getReferenceCharWidth(paint);
            final boolean isFunctionalKeyAndRoundedStyle = mColors.getThemeStyle().equals(STYLE_ROUNDED) && key.hasFunctionalBackground();
            final float hintX, hintBaseline;
            if (key.hasHintLabel()) {
                // The hint label is placed just right of the key label. Used mainly on
                // "phone number" layout.
                hintX = labelX + params.mHintLabelOffCenterRatio * labelCharWidth;
                if (key.isAlignHintLabelToBottom(mDefaultKeyLabelFlags)) {
                    hintBaseline = labelBaseline;
                } else {
                    hintBaseline = centerY + labelCharHeight / 2.0f;
                }
                paint.setTextAlign(Align.LEFT);
                // shrink hint label before it's off the key
                // looks bad, but still better than the alternative
                final float ratio = Math.min(1.0f, (keyWidth - hintX) * 0.95f / TypefaceUtils.getStringWidth(hintLabel, paint));
                final float autoSize = paint.getTextSize() * ratio;
                paint.setTextSize(autoSize);
            } else if (key.hasShiftedLetterHint()) {
                // The hint label is placed at top-right corner of the key. Used mainly on tablet.
                hintX = keyWidth - mKeyShiftedLetterHintPadding - labelCharWidth / 2.0f - 4.0f * density;
                paint.getFontMetrics(mFontMetrics);
                hintBaseline = -mFontMetrics.top + 3.5f * density;
                paint.setTextAlign(Align.CENTER);
            } else { // key.hasHintLetter()
                // The hint letter is placed at top-right corner of the key. Used mainly on phone.
                final float hintDigitWidth = TypefaceUtils.getReferenceDigitWidth(paint);
                final float hintLabelWidth = TypefaceUtils.getStringWidth(hintLabel, paint);
                final float cornerHintInset = isConcentricTopRightKey(key) ? getTopRightCornerHintInsetPx() : 0f;
                final float insetRight = 4.5f * density + cornerHintInset;
                final float insetTop = 3.5f * density + cornerHintInset;
                hintBaseline = -paint.ascent() + insetTop;
                hintX = isFunctionalKeyAndRoundedStyle
                        ? keyWidth - hintBaseline
                        : keyWidth - mKeyHintLetterPadding - insetRight - Math.max(hintDigitWidth, hintLabelWidth) / 2.0f;
                paint.setTextAlign(Align.CENTER);
            }
            final float adjustmentY = isFunctionalKeyAndRoundedStyle
                    ? hintBaseline * 0.5f
                    : params.mHintLabelVerticalAdjustment * labelCharHeight;
            canvas.drawText(hintLabel, 0, hintLabel.length(), hintX, hintBaseline + adjustmentY, paint);
        } else if (hintIcon != null) {
            int iconSize = (int) (key.selectHintTextSize(params) * mHintFontSizeMultiplier);
            boolean isFunctionalKeyAndRoundedStyle = mColors.getThemeStyle().equals(STYLE_ROUNDED) && (key.hasFunctionalBackground() || key.hasActionKeyBackground());
            float hintX, hintBaseline;
            if (key.hasHintLabel()) {
                // The hint icon is placed just right of the key label. Used mainly on "phone number" layout.
                hintX = labelX + params.mHintLabelOffCenterRatio * iconSize;
                hintBaseline = centerY + iconSize / 2.0f;
            } else if (key.hasShiftedLetterHintIcon()) {
                // The hint label is placed at top-right corner of the key. Used mainly on tablet.
                hintX = keyWidth - mKeyShiftedLetterHintPadding - iconSize / 2.0f;
                paint.getFontMetrics(mFontMetrics);
                hintBaseline = -mFontMetrics.top;
            } else { // key.hasHintLetter()
                // The hint letter is placed at top-right corner of the key. Used mainly on phone.
                hintBaseline = 0;
                hintX = isFunctionalKeyAndRoundedStyle
                        ? keyWidth - iconSize * 1.5f
                        : keyWidth - mKeyHintLetterPadding - iconSize;
            }
            float adjustmentY = isFunctionalKeyAndRoundedStyle
                                      ? iconSize * 0.5f
                                      : params.mHintLabelVerticalAdjustment * iconSize;
            hintIcon.setColorFilter(key.selectHintTextColor(params), PorterDuff.Mode.MULTIPLY);
            drawIcon(canvas, hintIcon, (int)hintX, (int)(hintBaseline + adjustmentY), iconSize, iconSize);
        } else if (key.getPopupKeys() != null && ! key.hasNoPanelAutoPopupKey()
                        && (key.hasActionKeyBackground() || key.getBackgroundType() == Key.BACKGROUND_TYPE_FUNCTIONAL)) {
            drawKeyPopupHint(key, canvas, paint, params);
        }

        // Draw key icon.
        if (label == null && icon != null) {
            int iconWidth;
            int iconHeight;
            if (key.getCode() == Constants.CODE_SPACE && icon instanceof NinePatchDrawable) {
                iconWidth = (int) (keyWidth * mSpacebarIconWidthRatio * mIconScaleFactor);
                iconHeight = (int) (icon.getIntrinsicHeight() * mIconScaleFactor);
            } else {
                float rawW = icon.getIntrinsicWidth() * mIconScaleFactor;
                float rawH = icon.getIntrinsicHeight() * mIconScaleFactor;
                float maxW = keyWidth * 0.72f;
                float maxH = keyHeight * 0.72f;
                float fitScale = 1.0f;
                if (rawW > 0f && rawH > 0f && maxW > 0f && maxH > 0f) {
                    fitScale = Math.min(1.0f, Math.min(maxW / rawW, maxH / rawH));
                }
                iconWidth = Math.max(1, Math.round(rawW * fitScale));
                iconHeight = Math.max(1, Math.round(rawH * fitScale));
            }
            int iconY = key.isAlignIconToBottom()
                ? keyHeight - iconHeight
                : (keyHeight - iconHeight) / 2; // Align vertically center.
            int iconX = (keyWidth - iconWidth) / 2; // Align horizontally center.
            setKeyIconColor(key, icon, keyboard);
            drawIcon(canvas, icon, iconX, iconY, iconWidth, iconHeight);
        }
    }

    // Draw popup hint "..." at the center or bottom right corner of the key, depending on style.
    protected void drawKeyPopupHint(@NonNull final Key key, @NonNull final Canvas canvas,
            @NonNull final Paint paint, @NonNull final KeyDrawParams params) {
        if (TextUtils.isEmpty(mKeyPopupHintLetter)) {
            return;
        }
        final int keyWidth = key.getDrawWidth();
        final int keyHeight = key.getHeight();
        final float labelCharWidth = TypefaceUtils.getReferenceCharWidth(paint);
        final float hintX;
        final float hintBaseline = paint.ascent();
        paint.setTypeface(params.mTypeface);
        paint.setTextSize(params.mHintLetterSize);
        paint.setColor(params.mHintLabelColor);
        paint.setTextAlign(Align.CENTER);
        if (mColors.getThemeStyle().equals(STYLE_ROUNDED)) {
            if (key.getBackgroundType() == Key.BACKGROUND_TYPE_SPACEBAR)
                hintX = keyWidth + hintBaseline + labelCharWidth * 0.1f;
            else
                hintX = key.hasFunctionalBackground() || key.hasActionKeyBackground() ? keyWidth / 2.0f : keyWidth - mKeyHintLetterPadding - labelCharWidth / 2.0f;
        } else {
            hintX = keyWidth - mKeyHintLetterPadding - TypefaceUtils.getReferenceCharWidth(paint) / 2.0f;
        }
        final float hintY = keyHeight - mKeyPopupHintLetterPadding;
        canvas.drawText(mKeyPopupHintLetter, hintX, hintY, paint);
    }

    protected static void drawIcon(@NonNull final Canvas canvas,@NonNull final Drawable icon,
            final int x, final int y, final int width, final int height) {
        canvas.translate(x, y);
        icon.setBounds(0, 0, width, height);
        icon.draw(canvas);
        canvas.translate(-x, -y);
    }

    public Paint newLabelPaint(@Nullable final Key key) {
        final Paint paint = new Paint();
        paint.setAntiAlias(true);
        if (key == null) {
            paint.setTypeface(mKeyDrawParams.mTypeface);
            paint.setTextSize(mKeyDrawParams.mLabelSize);
        } else {
            paint.setColor(key.selectTextColor(mKeyDrawParams));
            paint.setTypeface(key.selectTypeface(mKeyDrawParams));
            paint.setTextSize(key.selectTextSize(mKeyDrawParams) * mFontSizeMultiplier);
        }
        return paint;
    }

    /**
     * Requests a redraw of the entire keyboard. Calling {@link #invalidate} is not sufficient
     * because the keyboard renders the keys to an off-screen buffer and an invalidate() only
     * draws the cached buffer.
     * @see #invalidateKey(Key)
     */
    public void invalidateAllKeys() {
        mInvalidatedKeys.clear();
        mInvalidateAllKeys = true;
        invalidate();
    }

    /**
     * Invalidates a key so that it will be redrawn on the next repaint. Use this method if only
     * one key is changing it's content. Any changes that affect the position or size of the key
     * may not be honored.
     * @param key key in the attached {@link Keyboard}.
     * @see #invalidateAllKeys
     */
    public void invalidateKey(@Nullable final Key key) {
        if (mInvalidateAllKeys || key == null) {
            return;
        }
        mInvalidatedKeys.add(key);
        final int x = key.getX() + getPaddingLeft();
        final int y = key.getY() + getPaddingTop();
        invalidate(x, y, x + key.getWidth(), y + key.getHeight());
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        freeOffscreenBuffer();
        mSizedKeyBgCache.clear();
    }

    public void deallocateMemory() {
        freeOffscreenBuffer();
    }

    private void setKeyIconColor(Key key, Drawable icon, Keyboard keyboard) {
        if (key.hasActionKeyBackground()) {
            mColors.setColor(icon, ColorType.ACTION_KEY_ICON);
        } else if (key.isShift() && keyboard != null) {
            if (keyboard.mId.getElement().isAlphabetShifted())
                mColors.setColor(icon, ColorType.SHIFT_KEY_ICON);
            else
                mColors.setColor(icon, ColorType.KEY_ICON); // normal key if not shifted
        } else if (key.getBackgroundType() != Key.BACKGROUND_TYPE_NORMAL) {
            mColors.setColor(icon, ColorType.KEY_ICON);
        } else if (this instanceof PopupKeysKeyboardView) {
            mColors.setColor(icon, ColorType.POPUP_KEY_ICON);
        } else if (key.getCode() == Constants.CODE_SPACE || key.getCode() == KeyCode.ZWNJ) {
            // set color of default number pad space bar icon for Holo style, or for zero-width non-joiner (zwnj) on some layouts like nepal
            mColors.setColor(icon, ColorType.KEY_ICON);
        } else {
            mColors.setColor(icon, ColorType.KEY_TEXT);
        }
    }

}
