/*
 * Copyright (C) 2011 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.latin;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.core.view.ViewKt;

import helium314.keyboard.accessibility.AccessibilityUtils;
import helium314.keyboard.keyboard.MainKeyboardView;
import helium314.keyboard.latin.common.ColorType;
import helium314.keyboard.latin.settings.Settings;
import helium314.keyboard.latin.suggestions.MoreSuggestionsView;
import helium314.keyboard.latin.suggestions.SuggestionStripView;
import helium314.keyboard.latin.utils.FloatingKeyboardUtils;
import kotlin.Unit;


public final class InputView extends FrameLayout {
    private final Rect mInputViewRect = new Rect();
    private MainKeyboardView mMainKeyboardView;
    private boolean mNeedsDarkContrastScrim = false;

    public void setNeedsDarkContrastScrim(final boolean needsScrim) {
        if (mNeedsDarkContrastScrim != needsScrim) {
            mNeedsDarkContrastScrim = needsScrim;
            updateLiquidGlassAppearance();
        }
    }
    private KeyboardTopPaddingForwarder mKeyboardTopPaddingForwarder;
    private MoreSuggestionsViewCanceler mMoreSuggestionsViewCanceler;
    private MotionEventForwarder<?, ?> mActiveForwarder;

    private static final class PasteCharParticle {
        final String text;
        final long startDelayMs;
        final long durationMs;
        final float startX;
        final float startY;
        final float spreadX;
        final float arcX;
        final float endY;
        final float startRotation;

        PasteCharParticle(String text, long startDelayMs, long durationMs,
                          float startX, float startY, float spreadX, float arcX,
                          float endY, float startRotation) {
            this.text = text;
            this.startDelayMs = startDelayMs;
            this.durationMs = durationMs;
            this.startX = startX;
            this.startY = startY;
            this.spreadX = spreadX;
            this.arcX = arcX;
            this.endY = endY;
            this.startRotation = startRotation;
        }
    }

    private final java.util.List<PasteCharParticle> mPasteParticles = new java.util.ArrayList<>();
    private final android.graphics.Paint mPasteParticlePaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private long mPasteAnimStartTime = 0L;
    private float mPasteClipBottomY = 0f;
    private boolean mIsPasteAnimRunning = false;
    private final Runnable mPasteAnimTickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!mIsPasteAnimRunning) return;
            invalidate();
            postOnAnimation(this);
        }
    };

    public InputView(final Context context, final AttributeSet attrs) {
        super(context, attrs, 0);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        final SuggestionStripView suggestionStripView =
                findViewById(R.id.suggestion_strip_view);
        mMainKeyboardView = findViewById(R.id.keyboard_view);
        mKeyboardTopPaddingForwarder = new KeyboardTopPaddingForwarder(
                mMainKeyboardView, suggestionStripView);
        mMoreSuggestionsViewCanceler = new MoreSuggestionsViewCanceler(
                mMainKeyboardView, suggestionStripView);
        ViewKt.doOnNextLayout(this, this::onNextLayout);
    }

    public void setKeyboardTopPadding(final int keyboardTopPadding) {
        mKeyboardTopPaddingForwarder.setKeyboardTopPadding(keyboardTopPadding);
    }

    public void startPasteParticleAnimation(final String rawText) {
        if (rawText == null || rawText.isEmpty()) return;
        float durationScale = android.provider.Settings.Global.getFloat(
                getContext().getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        if (durationScale == 0f || getWidth() <= 0 || getHeight() <= 0) return;

        final java.util.List<String> graphemes = new java.util.ArrayList<>();
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
            android.icu.text.BreakIterator it = android.icu.text.BreakIterator.getCharacterInstance();
            it.setText(rawText);
            int start = it.first();
            for (int end = it.next(); end != android.icu.text.BreakIterator.DONE; start = end, end = it.next()) {
                graphemes.add(rawText.substring(start, end));
                if (graphemes.size() >= 64) break;
            }
        } else {
            java.text.BreakIterator it = java.text.BreakIterator.getCharacterInstance();
            it.setText(rawText);
            int start = it.first();
            for (int end = it.next(); end != java.text.BreakIterator.DONE; start = end, end = it.next()) {
                graphemes.add(rawText.substring(start, end));
                if (graphemes.size() >= 64) break;
            }
        }

        // Hitung posisi tengah-belakang spacebar dalam koordinat InputView
        float density = getResources().getDisplayMetrics().density;
        float originX = getWidth() * 0.5f;
        float originY = getHeight() - 44f * density;

        View spaceOwner = null;
        helium314.keyboard.keyboard.Key spaceKey = null;
        if (mMainKeyboardView != null && mMainKeyboardView.isShown() && mMainKeyboardView.getKeyboard() != null) {
            spaceKey = mMainKeyboardView.getKeyboard().getKey(helium314.keyboard.latin.common.Constants.CODE_SPACE);
            spaceOwner = mMainKeyboardView;
        } else {
            View bottomRow = findViewById(R.id.bottom_row_keyboard);
            if (bottomRow instanceof MainKeyboardView bottomKv && bottomKv.isShown() && bottomKv.getKeyboard() != null) {
                spaceKey = bottomKv.getKeyboard().getKey(helium314.keyboard.latin.common.Constants.CODE_SPACE);
                spaceOwner = bottomKv;
            }
        }

        if (spaceOwner != null && spaceKey != null) {
            int[] myLoc = new int[2];
            int[] ownerLoc = new int[2];
            getLocationInWindow(myLoc);
            spaceOwner.getLocationInWindow(ownerLoc);
            originX = (ownerLoc[0] - myLoc[0]) + spaceOwner.getPaddingLeft()
                    + spaceKey.getDrawX() + spaceKey.getDrawWidth() * 0.5f;
            originY = (ownerLoc[1] - myLoc[1]) + spaceOwner.getPaddingTop()
                    + spaceKey.getY() + spaceKey.getHeight() * 0.28f;
        } else {
            View frame = findViewById(R.id.main_keyboard_frame);
            if (frame != null && frame.getWidth() > 0) {
                originX = frame.getLeft() + frame.getWidth() * 0.5f;
                originY = frame.getBottom() - 42f * density;
            }
        }

        mPasteParticles.clear();
        mPasteClipBottomY = originY + 8f * density;

        int visibleCount = 0;
        for (String g : graphemes) {
            if (!g.trim().isEmpty()) visibleCount++;
        }
        int maxParticles = 34;
        int effectiveCount = Math.min(visibleCount, maxParticles);
        if (effectiveCount <= 0) return;

        long staggerMs = Math.max(10L, Math.min(22L, 250L / Math.max(1, effectiveCount)));
        float maxSpreadPx = Math.min(getWidth() * 0.24f, 62f * density);
        float endY = -14f * density;

        int slotIndex = 0;
        int emitted = 0;
        for (String g : graphemes) {
            if (g.trim().isEmpty()) {
                slotIndex++;
                continue;
            }
            if (emitted >= maxParticles) break;

            // Sebaran lateral halus agar tiap huruf terpisah rapi satu per satu
            float lane = ((emitted % 7) - 3) / 3f;
            float wave = (float) Math.sin(emitted * 1.65f);
            float spreadX = (lane * 0.65f + wave * 0.35f) * maxSpreadPx;
            float arcX = ((emitted % 2 == 0) ? 1f : -1f) * (10f + (emitted % 3) * 6f) * density;
            float startRot = lane * 11f;
            long delay = slotIndex * staggerMs;
            long dur = 330L + (emitted % 3) * 28L;

            mPasteParticles.add(new PasteCharParticle(
                    g, delay, dur, originX, originY, spreadX, arcX, endY, startRot));
            slotIndex++;
            emitted++;
        }

        setWillNotDraw(false);
        mPasteAnimStartTime = android.os.SystemClock.uptimeMillis();
        if (!mIsPasteAnimRunning) {
            mIsPasteAnimRunning = true;
            postOnAnimation(mPasteAnimTickRunnable);
        }
        invalidate();
    }

    public void cancelPasteParticleAnimation() {
        mIsPasteAnimRunning = false;
        removeCallbacks(mPasteAnimTickRunnable);
        if (!mPasteParticles.isEmpty()) {
            mPasteParticles.clear();
            invalidate();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelPasteParticleAnimation();
        super.onDetachedFromWindow();
    }

    @Override
    protected void dispatchDraw(@androidx.annotation.NonNull android.graphics.Canvas canvas) {
        super.dispatchDraw(canvas);
        if (mPasteParticles.isEmpty()) return;

        long elapsed = android.os.SystemClock.uptimeMillis() - mPasteAnimStartTime;
        float density = getResources().getDisplayMetrics().density;
        float baseTextSize = android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_SP, 19f, getResources().getDisplayMetrics());

        int textColor = android.graphics.Color.WHITE;
        helium314.keyboard.latin.settings.SettingsValues sv = Settings.getValues();
        if (sv != null && sv.mColors != null) {
            textColor = sv.mColors.get(ColorType.KEY_TEXT);
        }
        int baseRgb = textColor & 0x00FFFFFF;
        boolean isLightText = (android.graphics.Color.red(textColor) * 299
                + android.graphics.Color.green(textColor) * 587
                + android.graphics.Color.blue(textColor) * 114) / 1000 > 128;
        int shadowBase = isLightText ? 0x000000 : 0xFFFFFF;

        mPasteParticlePaint.setTextAlign(android.graphics.Paint.Align.CENTER);

        boolean anyAlive = false;
        int saveClip = canvas.save();
        canvas.clipRect(0f, -40f * density, getWidth(), mPasteClipBottomY);

        for (int i = 0; i < mPasteParticles.size(); i++) {
            PasteCharParticle p = mPasteParticles.get(i);
            long localTime = elapsed - p.startDelayMs;
            if (localTime < 0L) {
                anyAlive = true;
                continue;
            }
            if (localTime >= p.durationMs) {
                continue;
            }
            anyAlive = true;

            float t = localTime / (float) p.durationMs;
            float inv = 1f - t;
            float easeOut = 1f - inv * inv * inv;

            float curY = p.startY + (p.endY - p.startY) * easeOut;
            // Membuka memencar di tengah lintasan lalu sedikit mengarah ke textbox
            float spreadCurve = (float) Math.sin(t * Math.PI * 0.85);
            float curX = p.startX + p.spreadX * spreadCurve + p.arcX * (float) Math.sin(t * Math.PI);

            float scale;
            if (t < 0.25f) {
                float st = t / 0.25f;
                scale = 0.45f + 0.70f * (1f - (1f - st) * (1f - st));
            } else {
                float st = (t - 0.25f) / 0.75f;
                scale = 1.15f - 0.30f * st;
            }

            float alpha;
            if (t < 0.14f) {
                alpha = t / 0.14f;
            } else if (t > 0.72f) {
                alpha = Math.max(0f, (1f - t) / 0.28f);
            } else {
                alpha = 1f;
            }

            int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
            if (a <= 2) continue;

            mPasteParticlePaint.setTypeface(
                    helium314.keyboard.keyboard.KeyboardTypeface.resolve(p.text, android.graphics.Typeface.DEFAULT_BOLD));
            mPasteParticlePaint.setTextSize(baseTextSize * scale);
            mPasteParticlePaint.setColor((a << 24) | baseRgb);
            mPasteParticlePaint.setShadowLayer(4f * density, 0f, 1.5f * density, ((Math.round(a * 0.35f)) << 24) | shadowBase);

            float rot = p.startRotation * (1f - easeOut);
            canvas.save();
            canvas.translate(curX, curY);
            canvas.rotate(rot);
            canvas.drawText(p.text, 0f, 0f, mPasteParticlePaint);
            canvas.restore();
        }

        canvas.restoreToCount(saveClip);
        mPasteParticlePaint.clearShadowLayer();

        if (!anyAlive) {
            mPasteParticles.clear();
            mIsPasteAnimRunning = false;
            removeCallbacks(mPasteAnimTickRunnable);
        }
    }

    @Override
    protected boolean dispatchHoverEvent(final MotionEvent event) {
        if (AccessibilityUtils.Companion.getInstance().isTouchExplorationEnabled()
                && mMainKeyboardView.isShowingPopupKeysPanel()) {
            // With accessibility mode on, discard hover events while a popup keys keyboard is shown.
            // The {@link PopupKeysKeyboard} receives hover events directly from the platform.
            return true;
        }
        return super.dispatchHoverEvent(event);
    }

    @Override
    public boolean onInterceptTouchEvent(final MotionEvent me) {
        final Rect rect = mInputViewRect;
        getGlobalVisibleRect(rect);
        final int index = me.getActionIndex();
        final int x = (int)me.getX(index) + rect.left;
        final int y = (int)me.getY(index) + rect.top;

        // The touch events that hit the top padding of keyboard should be forwarded to
        // {@link SuggestionStripView}.
        if (mKeyboardTopPaddingForwarder.onInterceptTouchEvent(x, y, me)) {
            mActiveForwarder = mKeyboardTopPaddingForwarder;
            return true;
        }

        // To cancel {@link MoreSuggestionsView}, we should intercept a touch event to
        // {@link MainKeyboardView} and dismiss the {@link MoreSuggestionsView}.
        if (mMoreSuggestionsViewCanceler.onInterceptTouchEvent(x, y, me)) {
            mActiveForwarder = mMoreSuggestionsViewCanceler;
            return true;
        }

        mActiveForwarder = null;
        return false;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(final MotionEvent me) {
        if (mActiveForwarder == null) {
            return super.onTouchEvent(me);
        }

        final Rect rect = mInputViewRect;
        getGlobalVisibleRect(rect);
        final int index = me.getActionIndex();
        final int x = (int)me.getX(index) + rect.left;
        final int y = (int)me.getY(index) + rect.top;
        return mActiveForwarder.onTouchEvent(x, y, me);
    }

    private Unit onNextLayout(View v) {
        updateLiquidGlassAppearance();

        // Work around inset application being unreliable
        requestApplyInsets();

        // need to update the floating keyboard position after applying insets
        if (Settings.getValues().mIsFloatingKeyboard)
            FloatingKeyboardUtils.setFloating(this);
        return null;
    }

    public void updateLiquidGlassAppearance() {
        View mainKeyboardFrame = findViewById(R.id.main_keyboard_frame);
        helium314.keyboard.latin.settings.SettingsValues settings = helium314.keyboard.latin.settings.Settings.getInstance().getCurrent();

        float highlightSizePx = android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_DIP, settings.mGlassHighlightSize, getResources().getDisplayMetrics());
        float highlightBlurPx = android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_DIP, settings.mGlassHighlightBlur, getResources().getDisplayMetrics());
        float cornerRadiusPx = android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_DIP, settings.mGlassCornerRadius, getResources().getDisplayMetrics());
        boolean isFloating = settings.mIsFloatingKeyboard;

        int fillAlpha = (int) (settings.mGlassFillOpacity * 255f / 100f);
        int highlightAlpha = (int) (settings.mGlassHighlightOpacity * 255f / 100f);
        int fillColor = android.graphics.Color.argb(fillAlpha, android.graphics.Color.red(settings.mGlassFillColor), android.graphics.Color.green(settings.mGlassFillColor), android.graphics.Color.blue(settings.mGlassFillColor));
        if (mNeedsDarkContrastScrim) {
            int scrimColor = android.graphics.Color.argb(145, 0, 0, 0);
            fillColor = androidx.core.graphics.ColorUtils.compositeColors(fillColor, scrimColor);
        }
        int highlightColor = android.graphics.Color.argb(highlightAlpha, android.graphics.Color.red(settings.mGlassHighlightColor), android.graphics.Color.green(settings.mGlassHighlightColor), android.graphics.Color.blue(settings.mGlassHighlightColor));

        float fakeDepthBlurPx = android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_DIP, settings.mGlassFakeDepthBlur, getResources().getDisplayMetrics());
        float fakeDepthGapPx = android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_DIP, settings.mGlassFakeDepthGap, getResources().getDisplayMetrics());
        helium314.keyboard.latin.common.SquircleFrameDrawable bg = new helium314.keyboard.latin.common.SquircleFrameDrawable(
            fillColor, highlightColor, highlightSizePx, highlightBlurPx, settings.mGlassHighlightBlendMode, cornerRadiusPx, isFloating,
            helium314.keyboard.latin.common.SquircleKeyDrawable.DEFAULT_SMOOTHING,
            settings.mGlassFakeDepth, settings.mGlassFakeDepthOpacity, fakeDepthBlurPx, fakeDepthGapPx,
            settings.mGlassHighlightGradientY, settings.mGlassHighlightGradientScale
        );

        boolean isNight = helium314.keyboard.latin.utils.ResourceUtils.isNight(getResources())
            && helium314.keyboard.latin.utils.KtxKt.prefs(getContext()).getBoolean(
                helium314.keyboard.latin.settings.Settings.PREF_THEME_DAY_NIGHT,
                helium314.keyboard.latin.settings.Defaults.PREF_THEME_DAY_NIGHT
            );
        android.graphics.drawable.Drawable userBgDrawable =
            helium314.keyboard.latin.settings.Settings.readUserBackgroundImage(getContext(), isNight);
        android.graphics.Bitmap userBitmap = (userBgDrawable instanceof android.graphics.drawable.BitmapDrawable)
            ? ((android.graphics.drawable.BitmapDrawable) userBgDrawable).getBitmap()
            : null;

        if (userBitmap != null && !userBitmap.isRecycled() && settings.mWallpaperLiquidGlass) {
            final android.graphics.Bitmap bmp = userBitmap;
            mainKeyboardFrame.setBackground(new android.graphics.drawable.Drawable() {
                private final android.graphics.Path clipPath = new android.graphics.Path();
                private final android.graphics.Matrix matrix = new android.graphics.Matrix();
                private final android.graphics.Paint paint = new android.graphics.Paint(
                    android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
                private int lastW = -1;
                private int lastH = -1;
                private helium314.keyboard.latin.common.WallpaperGlassBackdrop backdrop;

                private void updateMatrix(int w, int h) {
                    if (w <= 0 || h <= 0 || bmp.isRecycled()) return;
                    float bw = bmp.getWidth();
                    float bh = bmp.getHeight();
                    float scale = Math.max(w / bw, h / bh);
                    float dx = (w - bw * scale) * 0.5f;
                    float dy = (h - bh * scale) * 0.5f;
                    matrix.reset();
                    matrix.postScale(scale, scale);
                    matrix.postTranslate(dx, dy);
                    if (backdrop != null) {
                        backdrop.recycle();
                    }
                    backdrop = new helium314.keyboard.latin.common.WallpaperGlassBackdrop(bmp, w, h);
                    if (mMainKeyboardView != null) {
                        mMainKeyboardView.setWallpaperGlassBackdrop(backdrop, mainKeyboardFrame, 0f, 0f);
                    }
                }

                @Override
                public void draw(@androidx.annotation.NonNull android.graphics.Canvas canvas) {
                    android.graphics.Rect b = getBounds();
                    int w = b.width();
                    int h = b.height();
                    if (w <= 0 || h <= 0) return;

                    if (w != lastW || h != lastH) {
                        lastW = w;
                        lastH = h;
                        updateMatrix(w, h);
                        helium314.keyboard.latin.common.SquircleKeyDrawable.buildSquirclePath(
                            clipPath, 0f, 0f, w, h, cornerRadiusPx,
                            helium314.keyboard.latin.common.SquircleKeyDrawable.DEFAULT_SMOOTHING, isFloating
                        );
                    }

                    if (mMainKeyboardView != null && backdrop != null) {
                        int[] frameLoc = new int[2];
                        int[] kvLoc = new int[2];
                        mainKeyboardFrame.getLocationInWindow(frameLoc);
                        mMainKeyboardView.getLocationInWindow(kvLoc);
                        mMainKeyboardView.setWallpaperGlassBackdrop(backdrop, mainKeyboardFrame, kvLoc[0] - frameLoc[0], kvLoc[1] - frameLoc[1]);
                    }

                    int save = canvas.save();
                    canvas.translate(b.left, b.top);
                    canvas.clipPath(clipPath);
                    if (!bmp.isRecycled() && backdrop != null) {
                        canvas.drawBitmap(backdrop.getSharpBitmap(), 0f, 0f, paint);
                    }
                    canvas.restoreToCount(save);
                    bg.setAlpha(0);
                    bg.setBounds(b);
                    bg.draw(canvas);
                }

                @Override
                public void setAlpha(int alpha) {
                    paint.setAlpha(alpha);
                }

                @Override
                public void setColorFilter(@androidx.annotation.Nullable android.graphics.ColorFilter colorFilter) {
                    paint.setColorFilter(colorFilter);
                }

                @Override
                public int getOpacity() {
                    return android.graphics.PixelFormat.TRANSLUCENT;
                }
            });
        } else if (userBitmap != null && !userBitmap.isRecycled()) {
            if (mMainKeyboardView != null) mMainKeyboardView.setWallpaperGlassBackdrop(null, null, 0f, 0f);
            final android.graphics.Bitmap bmp = userBitmap;
            final float bgBlurPx = android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_DIP, settings.mGlassBlurRadius * 0.35f, getResources().getDisplayMetrics());
            mainKeyboardFrame.setBackground(new android.graphics.drawable.Drawable() {
                private final android.graphics.Path clipPath = new android.graphics.Path();
                private final android.graphics.Matrix matrix = new android.graphics.Matrix();
                private final android.graphics.Paint paint = new android.graphics.Paint(
                    android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
                private android.graphics.RenderNode blurNode = null;
                private int lastW = -1;
                private int lastH = -1;

                private void updateMatrix(int w, int h) {
                    if (w <= 0 || h <= 0 || bmp.isRecycled()) return;
                    float bw = bmp.getWidth();
                    float bh = bmp.getHeight();
                    float scale = Math.max(w / bw, h / bh);
                    float dx = (w - bw * scale) * 0.5f;
                    float dy = (h - bh * scale) * 0.5f;
                    matrix.reset();
                    matrix.postScale(scale, scale);
                    matrix.postTranslate(dx, dy);
                }

                @Override
                public void draw(@androidx.annotation.NonNull android.graphics.Canvas canvas) {
                    android.graphics.Rect b = getBounds();
                    int w = b.width();
                    int h = b.height();
                    if (w <= 0 || h <= 0) return;

                    if (w != lastW || h != lastH) {
                        lastW = w;
                        lastH = h;
                        updateMatrix(w, h);
                        helium314.keyboard.latin.common.SquircleKeyDrawable.buildSquirclePath(
                            clipPath, 0f, 0f, w, h, cornerRadiusPx,
                            helium314.keyboard.latin.common.SquircleKeyDrawable.DEFAULT_SMOOTHING, isFloating
                        );
                        if (blurNode != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                            blurNode.discardDisplayList();
                            blurNode = null;
                        }
                    }

                    int save = canvas.save();
                    canvas.translate(b.left, b.top);
                    canvas.clipPath(clipPath);

                    if (!bmp.isRecycled()) {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                                && canvas.isHardwareAccelerated() && bgBlurPx > 0.5f) {
                            if (blurNode == null) {
                                blurNode = new android.graphics.RenderNode("KeyboardBgImageBlur");
                                blurNode.setPosition(0, 0, w, h);
                                blurNode.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(
                                    bgBlurPx, bgBlurPx, android.graphics.Shader.TileMode.CLAMP));
                                android.graphics.RecordingCanvas rc = blurNode.beginRecording();
                                rc.drawBitmap(bmp, matrix, paint);
                                blurNode.endRecording();
                            }
                            canvas.drawRenderNode(blurNode);
                        } else {
                            canvas.drawBitmap(bmp, matrix, paint);
                        }
                    }
                    canvas.restoreToCount(save);

                    bg.setBounds(b);
                    bg.draw(canvas);
                }

                @Override
                public void setAlpha(int alpha) {
                    paint.setAlpha(alpha);
                    bg.setAlpha(alpha);
                }

                @Override
                public void setColorFilter(@androidx.annotation.Nullable android.graphics.ColorFilter colorFilter) {
                    paint.setColorFilter(colorFilter);
                    bg.setColorFilter(colorFilter);
                }

                @Override
                public int getOpacity() {
                    return android.graphics.PixelFormat.TRANSLUCENT;
                }
            });
        } else {
            if (mMainKeyboardView != null) mMainKeyboardView.setWallpaperGlassBackdrop(null, null, 0f, 0f);
            mainKeyboardFrame.setBackground(bg);
        }

        mainKeyboardFrame.setOutlineProvider(new android.view.ViewOutlineProvider() {
            private final android.graphics.Path outlinePath = new android.graphics.Path();
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                helium314.keyboard.latin.common.SquircleKeyDrawable.buildSquirclePath(
                    outlinePath, 0f, 0f, view.getWidth(), view.getHeight(), cornerRadiusPx, helium314.keyboard.latin.common.SquircleKeyDrawable.DEFAULT_SMOOTHING, isFloating
                );
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    outline.setPath(outlinePath);
                } else {
                    outline.setConvexPath(outlinePath);
                }
            }
        });
        mainKeyboardFrame.setClipToOutline(cornerRadiusPx > 0f);

        setBackgroundColor(android.graphics.Color.TRANSPARENT);
        View wrapper = findViewById(R.id.keyboard_view_wrapper);
        if (wrapper != null) wrapper.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        View keyboardView = findViewById(R.id.keyboard_view);
        if (keyboardView != null) keyboardView.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        View suggestionStrip = findViewById(R.id.suggestion_strip_view);
        if (suggestionStrip != null) suggestionStrip.setBackgroundColor(android.graphics.Color.TRANSPARENT);

        float bottomPaddingScale = Settings.getValues().mBottomPaddingScale;
        int negativePaddingPx = 0;
        if (bottomPaddingScale < 0 && !isFloating) {
            float maxDownwardOffset = 48f * getResources().getDisplayMetrics().density;
            negativePaddingPx = (int) (-bottomPaddingScale * maxDownwardOffset);
        }

        View strip = findViewById(R.id.strip_container);
        View translateBar = findViewById(R.id.translate_bar_container);
        boolean hasTopBar = (strip != null && strip.getVisibility() == View.VISIBLE)
                || (translateBar != null && translateBar.getVisibility() == View.VISIBLE);
        int topPadPx = (int) android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_DIP, hasTopBar ? 2f : 8f, getResources().getDisplayMetrics());

        if (settings.mFullscreenCameraCutout && !isFloating) {
            int pad8dp = (int) android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_DIP, 8f, getResources().getDisplayMetrics());
            setPadding(0, getPaddingTop(), 0, getPaddingBottom());
            mainKeyboardFrame.setPadding(pad8dp, mainKeyboardFrame.getPaddingTop(), pad8dp, 0);
            if (wrapper != null) {
                wrapper.setPadding(0, topPadPx, 0, wrapper.getPaddingBottom());
            }
            if (keyboardView != null) {
                keyboardView.setFitsSystemWindows(true);
            }
        } else if (isFloating) {
            int pad4dp = (int) android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_DIP, 4f, getResources().getDisplayMetrics());
            setPadding(0, 0, 0, 0);
            mainKeyboardFrame.setPadding(0, 0, 0, pad4dp);
            if (wrapper != null) {
                if (wrapper instanceof KeyboardWrapperView wrapperView) {
                    wrapperView.setOneHandedModeEnabled(false);
                }
                wrapper.setPadding(0, 0, 0, 0);
                if (wrapper.getLayoutParams() instanceof MarginLayoutParams wrapperParams) {
                    wrapperParams.leftMargin = 0;
                    wrapperParams.rightMargin = 0;
                    if (wrapperParams instanceof android.widget.LinearLayout.LayoutParams lp) {
                        lp.gravity = android.view.Gravity.CENTER_HORIZONTAL;
                    }
                    wrapper.setLayoutParams(wrapperParams);
                }
            }
            if (keyboardView != null) {
                keyboardView.setFitsSystemWindows(false);
                keyboardView.setPadding(0, 0, 0, 0);
                if (keyboardView.getLayoutParams() instanceof MarginLayoutParams kbParams) {
                    kbParams.leftMargin = 0;
                    kbParams.rightMargin = 0;
                    if (kbParams instanceof android.widget.FrameLayout.LayoutParams lp) {
                        lp.gravity = android.view.Gravity.CENTER_HORIZONTAL;
                    }
                    keyboardView.setLayoutParams(kbParams);
                }
            }
        } else {
            int pad8dp = (int) android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_DIP, 8f, getResources().getDisplayMetrics());
            mainKeyboardFrame.setPadding(
                mainKeyboardFrame.getPaddingLeft(),
                mainKeyboardFrame.getPaddingTop(),
                mainKeyboardFrame.getPaddingRight(),
                0
            );
            if (wrapper != null) {
                wrapper.setPadding(pad8dp, topPadPx, pad8dp, wrapper.getPaddingBottom());
            }
            if (keyboardView != null) {
                keyboardView.setFitsSystemWindows(true);
            }
        }

        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) mainKeyboardFrame.getLayoutParams();
        if (params != null) {
            params.bottomMargin = -negativePaddingPx;
            mainKeyboardFrame.setLayoutParams(params);
            mainKeyboardFrame.requestLayout();
        }

        setImeNavBarVisible(false);
        post(() -> {
            setImeNavBarVisible(false);
            helium314.keyboard.latin.utils.LiquidGlassBackgroundKt.updateWindowBlurMaskForFloating(this);
        });
    }

    @Override
    public android.view.WindowInsets onApplyWindowInsets(android.view.WindowInsets insets) {
        android.view.WindowInsets result = super.onApplyWindowInsets(insets);
        post(() -> setImeNavBarVisible(false));
        return result;
    }

    private void setImeNavBarVisible(boolean visible) {
        View root = getRootView();
        if (root instanceof ViewGroup rootGroup) {
            updateImeNavBarRecursive(rootGroup, visible);
        }
    }

    private void updateImeNavBarRecursive(ViewGroup group, boolean visible) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child == this) continue;
            String cls = child.getClass().getName().toLowerCase(java.util.Locale.ROOT);
            if (cls.contains("navigationbar")) {
                child.setVisibility(visible ? View.VISIBLE : View.GONE);
                child.setAlpha(visible ? 1f : 0f);
                continue;
            }
            if (child instanceof ViewGroup childGroup) {
                updateImeNavBarRecursive(childGroup, visible);
            }
        }
    }

    /**
     * This class forwards series of {@link MotionEvent}s from <code>SenderView</code> to
     * <code>ReceiverView</code>.
     *
     * @param <SenderView> a {@link View} that may send a {@link MotionEvent} to <ReceiverView>.
     * @param <ReceiverView> a {@link View} that receives forwarded {@link MotionEvent} from
     *     <SenderView>.
     */
    private static abstract class
            MotionEventForwarder<SenderView extends View, ReceiverView extends View> {
        protected final SenderView mSenderView;
        protected final ReceiverView mReceiverView;

        protected final Rect mEventSendingRect = new Rect();
        protected final Rect mEventReceivingRect = new Rect();

        public MotionEventForwarder(final SenderView senderView, final ReceiverView receiverView) {
            mSenderView = senderView;
            mReceiverView = receiverView;
        }

        // Return true if a touch event of global coordinate x, y needs to be forwarded.
        protected abstract boolean needsToForward(final int x, final int y);

        // Translate global x-coordinate to <code>ReceiverView</code> local coordinate.
        protected int translateX(final int x) {
            return x - mEventReceivingRect.left;
        }

        // Translate global y-coordinate to <code>ReceiverView</code> local coordinate.
        protected int translateY(final int y) {
            return y - mEventReceivingRect.top;
        }

        /**
         * Callback when a {@link MotionEvent} is forwarded.
         * @param me the motion event to be forwarded.
         */
        protected void onForwardingEvent(final MotionEvent me) {}

        // Returns true if a {@link MotionEvent} is needed to be forwarded to
        // <code>ReceiverView</code>. Otherwise returns false.
        public boolean onInterceptTouchEvent(final int x, final int y, final MotionEvent me) {
            // Forwards a {link MotionEvent} only if both <code>SenderView</code> and
            // <code>ReceiverView</code> are visible.
            if (mSenderView.getVisibility() != View.VISIBLE ||
                    mReceiverView.getVisibility() != View.VISIBLE) {
                return false;
            }
            mSenderView.getGlobalVisibleRect(mEventSendingRect);
            if (!mEventSendingRect.contains(x, y)) {
                return false;
            }

            if (me.getActionMasked() == MotionEvent.ACTION_DOWN) {
                // If the down event happens in the forwarding area, successive
                // {@link MotionEvent}s should be forwarded to <code>ReceiverView</code>.
                return needsToForward(x, y);
            }

            return false;
        }

        // Returns true if a {@link MotionEvent} is forwarded to <code>ReceiverView</code>.
        // Otherwise returns false.
        public boolean onTouchEvent(final int x, final int y, final MotionEvent me) {
            mReceiverView.getGlobalVisibleRect(mEventReceivingRect);
            // Translate global coordinates to <code>ReceiverView</code> local coordinates.
            me.setLocation(translateX(x), translateY(y));
            mReceiverView.dispatchTouchEvent(me);
            onForwardingEvent(me);
            return true;
        }
    }

    /**
     * This class forwards {@link MotionEvent}s happened in the top padding of
     * {@link MainKeyboardView} to {@link SuggestionStripView}.
     */
    private static class KeyboardTopPaddingForwarder
            extends MotionEventForwarder<MainKeyboardView, SuggestionStripView> {
        private int mKeyboardTopPadding;

        public KeyboardTopPaddingForwarder(final MainKeyboardView mainKeyboardView,
                final SuggestionStripView suggestionStripView) {
            super(mainKeyboardView, suggestionStripView);
        }

        public void setKeyboardTopPadding(final int keyboardTopPadding) {
            mKeyboardTopPadding = keyboardTopPadding;
        }

        private boolean isInKeyboardTopPadding(final int y) {
            return y < mEventSendingRect.top + mKeyboardTopPadding;
        }

        @Override
        protected boolean needsToForward(final int x, final int y) {
            // Forwarding an event only when {@link MainKeyboardView} is visible.
            // Because the visibility of {@link MainKeyboardView} is controlled by its parent
            // view in {@link KeyboardSwitcher#setMainKeyboardFrame()}, we should check the
            // visibility of the parent view.
            final View mainKeyboardFrame = (View)mSenderView.getParent();
            return mainKeyboardFrame.getVisibility() == View.VISIBLE && isInKeyboardTopPadding(y);
        }

        @Override
        protected int translateY(final int y) {
            final int translatedY = super.translateY(y);
            if (isInKeyboardTopPadding(y)) {
                // The forwarded event should have coordinates that are inside of the target.
                return Math.min(translatedY, mEventReceivingRect.height() - 1);
            }
            return translatedY;
        }
    }

    /**
     * This class forwards {@link MotionEvent}s happened in the {@link MainKeyboardView} to
     * {@link SuggestionStripView} when the {@link MoreSuggestionsView} is showing.
     * {@link SuggestionStripView} dismisses {@link MoreSuggestionsView} when it receives any event
     * outside of it.
     */
    private static class MoreSuggestionsViewCanceler
            extends MotionEventForwarder<MainKeyboardView, SuggestionStripView> {
        public MoreSuggestionsViewCanceler(final MainKeyboardView mainKeyboardView,
                final SuggestionStripView suggestionStripView) {
            super(mainKeyboardView, suggestionStripView);
        }

        @Override
        protected boolean needsToForward(final int x, final int y) {
            return mReceiverView.isShowingMoreSuggestionPanel() && mEventSendingRect.contains(x, y);
        }

        @Override
        protected void onForwardingEvent(final MotionEvent me) {
            if (me.getActionMasked() == MotionEvent.ACTION_DOWN) {
                mReceiverView.dismissMoreSuggestionsPanel();
            }
        }
    }
}
