/*
 * Copyright (C) 2011 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.keyboard;

import android.animation.AnimatorInflater;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.animation.AnimatorListenerAdapter;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Paint.Align;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import helium314.keyboard.accessibility.AccessibilityUtils;
import helium314.keyboard.accessibility.MainKeyboardAccessibilityDelegate;
import helium314.keyboard.compat.ConfigurationCompatKt;
import helium314.keyboard.keyboard.internal.DrawingPreviewPlacerView;
import helium314.keyboard.keyboard.internal.DrawingProxy;
import helium314.keyboard.keyboard.internal.GestureFloatingTextDrawingPreview;
import helium314.keyboard.keyboard.internal.GestureTrailsDrawingPreview;
import helium314.keyboard.keyboard.internal.KeyDrawParams;
import helium314.keyboard.keyboard.internal.KeyPreviewChoreographer;
import helium314.keyboard.keyboard.internal.KeyPreviewDrawParams;
import helium314.keyboard.keyboard.internal.KeyPreviewView;
import helium314.keyboard.keyboard.internal.PopupKeySpec;
import helium314.keyboard.keyboard.internal.NonDistinctMultitouchHelper;
import helium314.keyboard.keyboard.internal.SlidingKeyInputDrawingPreview;
import helium314.keyboard.keyboard.internal.TimerHandler;
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode;
import helium314.keyboard.latin.R;
import helium314.keyboard.latin.RichInputMethodSubtype;
import helium314.keyboard.latin.common.ColorType;
import helium314.keyboard.latin.common.Colors;
import helium314.keyboard.latin.common.Constants;
import helium314.keyboard.latin.common.CoordinateUtils;
import helium314.keyboard.latin.define.DebugFlags;
import helium314.keyboard.latin.settings.DebugSettings;
import helium314.keyboard.latin.settings.Defaults;
import helium314.keyboard.latin.settings.Settings;
import helium314.keyboard.latin.suggestions.SuggestedWords;
import helium314.keyboard.latin.utils.KtxKt;
import helium314.keyboard.latin.utils.LanguageOnSpacebarUtils;
import helium314.keyboard.latin.utils.Log;
import android.view.Gravity;
import helium314.keyboard.latin.utils.TypefaceUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.WeakHashMap;

/** A view that is responsible for detecting key presses and touch movements. */
public final class MainKeyboardView extends KeyboardView implements DrawingProxy,
        PopupKeysPanel.Controller {
    private static final String TAG = MainKeyboardView.class.getSimpleName();

    /** Listener for {@link KeyboardActionListener}. */
    private KeyboardActionListener mKeyboardActionListener;

    /* Space key and its icon and background. */
    private Key mSpaceKey;
    // Stuff to draw language name on spacebar.
    private final int mLanguageOnSpacebarFinalAlpha;
    private final ObjectAnimator mLanguageOnSpacebarFadeoutAnimator;
    private int mLanguageOnSpacebarFormatType;
    private boolean mHasMultipleEnabledIMEsOrSubtypes;
    private int mLanguageOnSpacebarAnimAlpha = Constants.Color.ALPHA_OPAQUE;
    private final float mLanguageOnSpacebarTextRatio;
    private float mLanguageOnSpacebarTextSize;
    private final int mLanguageOnSpacebarTextColor;
    private final float mLanguageOnSpacebarTextShadowRadius;
    private final int mLanguageOnSpacebarTextShadowColor;
    private static final float LANGUAGE_ON_SPACEBAR_TEXT_SHADOW_RADIUS_DISABLED = -1.0f;
    // The minimum x-scale to fit the language name on spacebar.
    private static final float MINIMUM_XSCALE_OF_LANGUAGE_NAME = 0.8f;

    // Stuff to draw altCodeWhileTyping keys.
    private final ObjectAnimator mAltCodeKeyWhileTypingFadeoutAnimator;
    private final ObjectAnimator mAltCodeKeyWhileTypingFadeinAnimator;

    // Drawing preview placer view
    private final DrawingPreviewPlacerView mDrawingPreviewPlacerView;
    private final int[] mOriginCoords = CoordinateUtils.newInstance();
    private final int[] mScreenOriginCoords = CoordinateUtils.newInstance();
    private final GestureFloatingTextDrawingPreview mGestureFloatingTextDrawingPreview;
    private final GestureTrailsDrawingPreview mGestureTrailsDrawingPreview;
    private final SlidingKeyInputDrawingPreview mSlidingKeyInputDrawingPreview;

    // Key preview
    private final KeyPreviewDrawParams mKeyPreviewDrawParams;
    private final KeyPreviewChoreographer mKeyPreviewChoreographer;

    // Key spring physics
    private final Paint mKeySpringPaint = new Paint();

    private static final class KeySpringState {
        float scale = 1f;
        float velocity = 0f;
        float offsetX = 0f;
        float offsetY = 0f;
        float velX = 0f;
        float velY = 0f;
        float targetOffsetX = 0f;
        float targetOffsetY = 0f;
        float targetScale = 1f;
        float customStiffness = 0f;
        boolean wasPressed = false;
        boolean isWaveActive = false;
    }

    private final java.util.Map<Key, KeySpringState> mKeySprings = new java.util.HashMap<>();
    private final android.util.SparseArray<Key> mPointerDragKeys = new android.util.SparseArray<>();
    private final android.util.SparseArray<float[]> mPointerDownCoords = new android.util.SparseArray<>();
    private boolean mIsKeySpringLoopRunning = false;
    private long mLastKeySpringTime = 0L;

    // Gestural circular staggered wave state
    private boolean mGesturalFieldActive = false;
    private int mGesturalFieldPointerId = -1;
    private float mGesturalFieldX = 0f;
    private float mGesturalFieldY = 0f;
    private float mGesturalSmoothVx = 0f;
    private float mGesturalSmoothVy = 0f;
    private long mGesturalLastMoveTime = 0L;

    private boolean mGesturalWaveActive = false;
    private long mWaveStartTime = 0L;
    private float mWaveOriginX = 0f;
    private float mWaveOriginY = 0f;
    private float mWaveDirX = 0f;
    private float mWaveDirY = 0f;

    private void updateGesturalWaveTargets(final long now, final float dt) {
        if (!mGesturalFieldActive && !mGesturalWaveActive) return;
        final Keyboard keyboard = getKeyboard();
        if (keyboard == null) {
            mGesturalFieldActive = false;
            mGesturalWaveActive = false;
            return;
        }
        final float density = getResources().getDisplayMetrics().density;

        if (mGesturalFieldActive) {
            if (now - mGesturalLastMoveTime > 40L) {
                final float decay = (float) Math.pow(0.015, dt);
                mGesturalSmoothVx *= decay;
                mGesturalSmoothVy *= decay;
            }
            final float radiusPx = 128f * density;
            final float maxShiftPx = 12.5f * density;
            final float maxRadialPx = 4.5f * density;
            final float dirStrengthX = (float) Math.tanh(mGesturalSmoothVx / (280f * density));
            final float dirStrengthY = (float) Math.tanh(mGesturalSmoothVy / (420f * density));

            for (final Key key : keyboard.getSortedKeys()) {
                if (key.isSpacer()) continue;
                final float kx = key.getX() + key.getWidth() * 0.5f;
                final float ky = key.getY() + key.getHeight() * 0.5f;
                final float dx = kx - mGesturalFieldX;
                final float dy = ky - mGesturalFieldY;
                final float dist = (float) Math.hypot(dx, dy);

                if (dist < radiusPx) {
                    final float norm = 1f - (dist / radiusPx);
                    final float falloff = norm * norm * (3f - 2f * norm);
                    float targetX = dirStrengthX * maxShiftPx * falloff;
                    float targetY = dirStrengthY * maxShiftPx * 0.35f * falloff;
                    if (dist > 1f) {
                        final float ring = (float) Math.sin(norm * Math.PI) * maxRadialPx;
                        targetX += (dx / dist) * ring;
                        targetY += (dy / dist) * ring;
                    }
                    KeySpringState state = mKeySprings.get(key);
                    if (state == null) {
                        state = new KeySpringState();
                        mKeySprings.put(key, state);
                    }
                    if (!state.wasPressed) {
                        state.isWaveActive = true;
                        state.targetOffsetX = targetX;
                        state.targetOffsetY = targetY;
                        state.targetScale = 1f - 0.085f * falloff;
                        // Stiffness makin kecil di tepi lingkaran -> efek geser staggered beruntun ke key sebelahnya
                        state.customStiffness = 460f - (1f - norm) * 310f;
                    }
                } else {
                    final KeySpringState state = mKeySprings.get(key);
                    if (state != null && state.isWaveActive) {
                        state.isWaveActive = false;
                        state.targetOffsetX = 0f;
                        state.targetOffsetY = 0f;
                        state.targetScale = 1f;
                    }
                }
            }
        } else if (mGesturalWaveActive) {
            final long elapsed = now - mWaveStartTime;
            final long duration = 340L;
            if (elapsed >= duration) {
                mGesturalWaveActive = false;
                for (final KeySpringState state : mKeySprings.values()) {
                    if (state.isWaveActive) {
                        state.isWaveActive = false;
                        state.targetOffsetX = 0f;
                        state.targetOffsetY = 0f;
                        state.targetScale = 1f;
                    }
                }
                return;
            }
            final float progress = elapsed / (float) duration;
            final float eased = 1f - (1f - progress) * (1f - progress);
            final float maxWaveRadiusPx = 235f * density;
            final float waveRadiusPx = eased * maxWaveRadiusPx;
            final float bandPx = 68f * density;
            final float maxShiftPx = 11.5f * density;
            final float maxRadialPx = 4.0f * density;

            for (final Key key : keyboard.getSortedKeys()) {
                if (key.isSpacer()) continue;
                final float kx = key.getX() + key.getWidth() * 0.5f;
                final float ky = key.getY() + key.getHeight() * 0.5f;
                final float dx = kx - mWaveOriginX;
                final float dy = ky - mWaveOriginY;
                final float dist = (float) Math.hypot(dx, dy);
                final float ringDelta = Math.abs(dist - waveRadiusPx);

                if (ringDelta < bandPx) {
                    final float ringStrength = (float) Math.cos((ringDelta / bandPx) * (Math.PI * 0.5));
                    final float atten = Math.max(0.22f, 1f - (dist / (maxWaveRadiusPx * 1.15f)));
                    final float env = ringStrength * atten;
                    float targetX = mWaveDirX * maxShiftPx * env;
                    float targetY = mWaveDirY * maxShiftPx * env;
                    if (dist > 1f) {
                        targetX += (dx / dist) * maxRadialPx * env;
                        targetY += (dy / dist) * maxRadialPx * env;
                    }
                    KeySpringState state = mKeySprings.get(key);
                    if (state == null) {
                        state = new KeySpringState();
                        mKeySprings.put(key, state);
                    }
                    if (!state.wasPressed) {
                        state.isWaveActive = true;
                        state.targetOffsetX = targetX;
                        state.targetOffsetY = targetY;
                        state.targetScale = 1f - 0.085f * env;
                        state.customStiffness = 340f - Math.min(1f, dist / maxWaveRadiusPx) * 140f;
                    }
                } else {
                    final KeySpringState state = mKeySprings.get(key);
                    if (state != null && state.isWaveActive) {
                        state.isWaveActive = false;
                        state.targetOffsetX = 0f;
                        state.targetOffsetY = 0f;
                        state.targetScale = 1f;
                    }
                }
            }
        }
    }

    private final Runnable mKeySpringRunnable = new Runnable() {
        @Override
        public void run() {
            final long now = android.os.SystemClock.uptimeMillis();
            float dt = (now - mLastKeySpringTime) / 1000f;
            dt = Math.max(0.001f, Math.min(0.033f, dt));
            mLastKeySpringTime = now;

            updateGesturalWaveTargets(now, dt);

            final java.util.Iterator<java.util.Map.Entry<Key, KeySpringState>> iterator = mKeySprings.entrySet().iterator();
            while (iterator.hasNext()) {
                final java.util.Map.Entry<Key, KeySpringState> entry = iterator.next();
                final KeySpringState state = entry.getValue();

                final float targetScale;
                final float stiffness;
                final float dampingRatio;
                final float posStiffness;
                final float posDampingRatio;

                if (state.wasPressed) {
                    targetScale = 0.88f;
                    stiffness = 380f;
                    dampingRatio = 0.85f;
                    posStiffness = 460f;
                    posDampingRatio = 0.78f;
                } else if (state.isWaveActive) {
                    targetScale = state.targetScale;
                    stiffness = state.customStiffness > 0f ? state.customStiffness : 260f;
                    dampingRatio = 0.68f;
                    posStiffness = state.customStiffness > 0f ? state.customStiffness : 260f;
                    posDampingRatio = 0.62f;
                } else {
                    targetScale = 1.0f;
                    stiffness = 195f;
                    dampingRatio = 0.44f;
                    posStiffness = state.customStiffness > 0f ? Math.max(150f, state.customStiffness * 0.72f) : 220f;
                    posDampingRatio = 0.44f;
                }

                final float damping = 2f * (float) Math.sqrt(stiffness) * dampingRatio;
                final float displacement = targetScale - state.scale;
                final float accel = stiffness * displacement - damping * state.velocity;

                state.velocity += accel * dt;
                state.scale += state.velocity * dt;
                state.scale = Math.max(0.80f, Math.min(1.12f, state.scale));

                final float posDamping = 2f * (float) Math.sqrt(posStiffness) * posDampingRatio;
                final float accelX = posStiffness * (state.targetOffsetX - state.offsetX) - posDamping * state.velX;
                final float accelY = posStiffness * (state.targetOffsetY - state.offsetY) - posDamping * state.velY;
                state.velX += accelX * dt;
                state.velY += accelY * dt;
                state.offsetX += state.velX * dt;
                state.offsetY += state.velY * dt;

                final boolean scaleSettled = Math.abs(1.0f - state.scale) < 0.002f && Math.abs(state.velocity) < 0.02f;
                final boolean posSettled = Math.abs(state.offsetX) < 0.25f && Math.abs(state.offsetY) < 0.25f
                        && Math.abs(state.velX) < 1.5f && Math.abs(state.velY) < 1.5f;

                if (!state.wasPressed && !state.isWaveActive && scaleSettled && posSettled) {
                    iterator.remove();
                }
            }

            if (mLiquidGlassRenderer != null && mLiquidGlassRenderer.isReady() && Settings.getValues().mWallpaperLiquidGlass) {
                invalidateAllKeys(); // Liquid glass requires continuous redraw on animation
            }
            if (mSuppressKeyBackgroundDraw && getParent() instanceof View) {
                ((View) getParent()).invalidate();
            }

            if (mKeySprings.isEmpty() && !mGesturalFieldActive && !mGesturalWaveActive) {
                mIsKeySpringLoopRunning = false;
                invalidateAllKeys();
            } else {
                invalidate();
                postOnAnimation(this);
            }
        }
    };

    public void getKeySpringTransform(@NonNull final Key key, @NonNull final float[] outScaleOffsetXY) {
        final KeySpringState state = mKeySprings.get(key);
        if (state != null) {
            outScaleOffsetXY[0] = state.scale;
            outScaleOffsetXY[1] = state.offsetX;
            outScaleOffsetXY[2] = state.offsetY;
        } else {
            outScaleOffsetXY[0] = 1f;
            outScaleOffsetXY[1] = 0f;
            outScaleOffsetXY[2] = 0f;
        }
    }

    private void startKeySpringLoop() {
        if (!mIsKeySpringLoopRunning) {
            mIsKeySpringLoopRunning = true;
            mLastKeySpringTime = android.os.SystemClock.uptimeMillis();
            postOnAnimation(mKeySpringRunnable);
        }
    }

    // More keys keyboard
    private final Paint mBackgroundDimAlphaPaint = new Paint(); // todo: not used at all
    private final View mPopupKeysKeyboardContainer;
    private final View mPopupKeysKeyboardForActionContainer;
    private final WeakHashMap<Key, Keyboard> mPopupKeysKeyboardCache = new WeakHashMap<>();
    private final boolean mConfigShowPopupKeysKeyboardAtTouchedPoint;
    // More keys panel (used by both popup keys keyboard and more suggestions view)
    // TODO: Consider extending to support multiple popup keys panels
    private PopupKeysPanel mPopupKeysPanel;

    // Gesture floating preview text
    private final int mGestureFloatingPreviewTextLingerTimeout;

    private final KeyDetector mKeyDetector;
    private final NonDistinctMultitouchHelper mNonDistinctMultitouchHelper;

    private final TimerHandler mTimerHandler;
    private final int mLanguageOnSpacebarHorizontalMargin;

    // Inline popup morph state
    private boolean mIsInlinePopupActive = false;
    private android.graphics.RenderNode mBlurredKeysRenderNode = null;
    private boolean mBlurredKeysDirty = true;
    private final Paint mInlinePopupPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final java.util.HashMap<Key, PopupKeySpec> mInlinePopupMap = new java.util.HashMap<>();
    private Key mActiveInlineKey = null;

    private MainKeyboardAccessibilityDelegate mAccessibilityDelegate;

    private float mLayoutAnimProgress = 1f;
    private ValueAnimator mLayoutSwitchAnimator = null;

    private boolean mIsShiftRippleActive = false;
    private float mShiftRippleProgress = 1f;
    private float mShiftRippleOriginX = 0f;
    private float mShiftRippleOriginY = 0f;
    private ValueAnimator mShiftRippleAnimator = null;
    private final java.util.HashMap<Key, Key> mShiftRippleKeyMap = new java.util.HashMap<>();

    public void startShiftRippleTransition(@Nullable Keyboard outgoingKeyboard) {
        float durationScale = android.provider.Settings.Global.getFloat(getContext().getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        final Keyboard incomingKeyboard = getKeyboard();
        if (outgoingKeyboard == null || incomingKeyboard == null || durationScale == 0f
                || (android.os.Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())) {
            if (mShiftRippleAnimator != null) mShiftRippleAnimator.cancel();
            mIsShiftRippleActive = false;
            mShiftRippleKeyMap.clear();
            mShiftRippleProgress = 1f;
            return;
        }

        if (mShiftRippleAnimator != null) {
            mShiftRippleAnimator.cancel();
        }
        mShiftRippleKeyMap.clear();

        // Cari posisi tombol Shift sebagai pusat ripple
        Key shiftKey = incomingKeyboard.getKey(KeyCode.SHIFT);
        if (shiftKey != null) {
            mShiftRippleOriginX = shiftKey.getX() + shiftKey.getWidth() * 0.5f;
            mShiftRippleOriginY = shiftKey.getY() + shiftKey.getHeight() * 0.5f;
        } else {
            mShiftRippleOriginX = getWidth() * 0.1f;
            mShiftRippleOriginY = getHeight() * 0.7f;
        }

        // Petakan tiap tombol baru ke tombol lama di posisi yang sama
        final java.util.List<Key> oldKeys = outgoingKeyboard.getSortedKeys();
        for (final Key newKey : incomingKeyboard.getSortedKeys()) {
            if (newKey.isSpacer()) continue;
            final float nx = newKey.getX() + newKey.getWidth() * 0.5f;
            final float ny = newKey.getY() + newKey.getHeight() * 0.5f;
            Key matchedOld = null;
            float bestDistSq = Float.MAX_VALUE;
            for (final Key oldKey : oldKeys) {
                if (oldKey.isSpacer()) continue;
                final float ox = oldKey.getX() + oldKey.getWidth() * 0.5f;
                final float oy = oldKey.getY() + oldKey.getHeight() * 0.5f;
                final float dSq = (nx - ox) * (nx - ox) + (ny - oy) * (ny - oy);
                if (dSq < bestDistSq) {
                    bestDistSq = dSq;
                    matchedOld = oldKey;
                }
            }
            if (matchedOld != null) {
                mShiftRippleKeyMap.put(newKey, matchedOld);
            }
        }

        mIsShiftRippleActive = true;
        mShiftRippleProgress = 0f;
        mShiftRippleAnimator = ValueAnimator.ofFloat(0f, 1f);
        mShiftRippleAnimator.setDuration(920L);
        mShiftRippleAnimator.setInterpolator(new android.view.animation.LinearInterpolator());
        mShiftRippleAnimator.addUpdateListener(anim -> {
            mShiftRippleProgress = (float) anim.getAnimatedValue();
            invalidate();
        });
        mShiftRippleAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                mIsShiftRippleActive = false;
                mShiftRippleProgress = 1f;
                mShiftRippleKeyMap.clear();
                invalidateAllKeys();
            }
            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                mIsShiftRippleActive = false;
                mShiftRippleProgress = 1f;
                mShiftRippleKeyMap.clear();
                invalidateAllKeys();
            }
        });
        mShiftRippleAnimator.start();
    }

    private boolean mIsFasterSignatureActive = false;
    private float mFasterSignatureProgress = 1f;
    private ValueAnimator mFasterSignatureAnimator = null;

    private static float evalFasterSignatureSpring(final float u) {
        if (u <= 0f) return 0f;
        if (u >= 1f) return 1f;
        final double zeta = 0.42;
        final double omega = 12.0;
        final double sqrtTerm = Math.sqrt(1.0 - zeta * zeta);
        final double omegaD = omega * sqrtTerm;
        final double decay = Math.exp(-zeta * omega * u);
        return (float) (1.0 - decay * (Math.cos(omegaD * u) + (zeta / sqrtTerm) * Math.sin(omegaD * u)));
    }

    public void startFasterSignatureTransition() {
        if (mEntranceAnimator != null) {
            mEntranceAnimator.cancel();
            mEntranceAnimProgress = 1f;
        }
        if (mStaggeredZoomAnimator != null) {
            mStaggeredZoomAnimator.cancel();
        }
        mIsStaggeredZoomActive = false;
        mStaggeredOutKeys.clear();
        mStaggeredZoomProgress = 1f;
        if (mLayoutSwitchAnimator != null) {
            mLayoutSwitchAnimator.cancel();
        }
        mMorphPairs.clear();
        mLayoutAnimProgress = 1f;
        if (mFasterSignatureAnimator != null) {
            mFasterSignatureAnimator.cancel();
        }

        float durationScale = android.provider.Settings.Global.getFloat(getContext().getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        if (getKeyboard() == null || durationScale == 0f
                || (android.os.Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())) {
            mIsFasterSignatureActive = false;
            mFasterSignatureProgress = 1f;
            return;
        }

        mIsFasterSignatureActive = true;
        mFasterSignatureProgress = 0f;
        invalidate();
        mFasterSignatureAnimator = ValueAnimator.ofFloat(0f, 1f);
        mFasterSignatureAnimator.setDuration(560L);
        mFasterSignatureAnimator.setInterpolator(new android.view.animation.LinearInterpolator());
        mFasterSignatureAnimator.addUpdateListener(anim -> {
            mFasterSignatureProgress = (float) anim.getAnimatedValue();
            invalidate();
        });
        mFasterSignatureAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                mIsFasterSignatureActive = false;
                mFasterSignatureProgress = 1f;
                invalidateAllKeys();
            }
            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                mIsFasterSignatureActive = false;
                mFasterSignatureProgress = 1f;
                invalidateAllKeys();
            }
        });
        mFasterSignatureAnimator.start();
    }

    private boolean mIsStaggeredZoomActive = false;
    private float mStaggeredZoomProgress = 1f;
    private ValueAnimator mStaggeredZoomAnimator = null;
    private final java.util.List<Key> mStaggeredOutKeys = new java.util.ArrayList<>();
    private final android.view.animation.OvershootInterpolator mStaggeredInOvershoot = new android.view.animation.OvershootInterpolator(1.15f);
    private android.graphics.RenderNode mStaggeredOutRenderNode = null;
    private android.graphics.RenderNode mStaggeredInRenderNode = null;

    public void startStaggeredZoomTransition(@Nullable Keyboard outgoingKeyboard) {
        if (mEntranceAnimator != null) {
            mEntranceAnimator.cancel();
            mEntranceAnimProgress = 1f;
        }
        if (mStaggeredZoomAnimator != null) {
            mStaggeredZoomAnimator.cancel();
        }
        mIsStaggeredZoomActive = false;
        mStaggeredOutKeys.clear();
        mStaggeredZoomProgress = 1f;
        if (mLayoutSwitchAnimator != null) {
            mLayoutSwitchAnimator.cancel();
        }
        mMorphPairs.clear();
        mLayoutAnimProgress = 1f;

        float durationScale = android.provider.Settings.Global.getFloat(getContext().getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        if (outgoingKeyboard == null || getKeyboard() == null || durationScale == 0f
                || (android.os.Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())) {
            if (mStaggeredZoomAnimator != null) mStaggeredZoomAnimator.cancel();
            mIsStaggeredZoomActive = false;
            mStaggeredOutKeys.clear();
            mStaggeredZoomProgress = 1f;
            return;
        }

        if (mStaggeredZoomAnimator != null) {
            mStaggeredZoomAnimator.cancel();
        }
        mStaggeredOutKeys.clear();
        for (Key k : outgoingKeyboard.getSortedKeys()) {
            if (!k.isSpacer()) mStaggeredOutKeys.add(k);
        }

        mIsStaggeredZoomActive = true;
        mStaggeredZoomProgress = 0f;
        mStaggeredZoomAnimator = ValueAnimator.ofFloat(0f, 1f);
        mStaggeredZoomAnimator.setDuration(460L);
        mStaggeredZoomAnimator.setInterpolator(new android.view.animation.LinearInterpolator());
        mStaggeredZoomAnimator.addUpdateListener(anim -> {
            mStaggeredZoomProgress = (float) anim.getAnimatedValue();
            invalidate();
        });
        mStaggeredZoomAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (mStaggeredOutRenderNode != null) mStaggeredOutRenderNode.discardDisplayList();
                if (mStaggeredInRenderNode != null) mStaggeredInRenderNode.discardDisplayList();
                mIsStaggeredZoomActive = false;
                mStaggeredZoomProgress = 1f;
                mStaggeredOutKeys.clear();
                invalidateAllKeys();
            }
            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                if (mStaggeredOutRenderNode != null) mStaggeredOutRenderNode.discardDisplayList();
                if (mStaggeredInRenderNode != null) mStaggeredInRenderNode.discardDisplayList();
                mIsStaggeredZoomActive = false;
                mStaggeredZoomProgress = 1f;
                mStaggeredOutKeys.clear();
                invalidateAllKeys();
            }
        });
        mStaggeredZoomAnimator.start();
    }

    private float mMorphFillAlpha = 0.24f;

    private static final class KeyVisualProfile {
        final int opaqueRgb;
        final float alpha; // 0f = invisible/borderless
        final float insetLeft;
        final float insetTop;
        final float insetRight;
        final float insetBottom;
        final float cornerRadiusPx;
        final boolean isFullPill;

        KeyVisualProfile(int opaqueRgb, float alpha, float insetLeft, float insetTop,
                         float insetRight, float insetBottom, float cornerRadiusPx, boolean isFullPill) {
            this.opaqueRgb = opaqueRgb;
            this.alpha = alpha;
            this.insetLeft = insetLeft;
            this.insetTop = insetTop;
            this.insetRight = insetRight;
            this.insetBottom = insetBottom;
            this.cornerRadiusPx = cornerRadiusPx;
            this.isFullPill = isFullPill;
        }
    }

    private KeyVisualProfile probeDrawableProfile(@NonNull Drawable template, @NonNull ColorType colorType, int probeW, int probeH) {
        android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(probeW, probeH, android.graphics.Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Drawable d = template.getConstantState() != null
                ? template.getConstantState().newDrawable(getResources()).mutate()
                : template;
        Settings.getValues().mColors.setColor(d, colorType);
        d.setAlpha(template.getAlpha());
        d.setState(new int[] { android.R.attr.state_enabled });
        d.setBounds(0, 0, probeW, probeH);
        d.jumpToCurrentState();
        d.draw(c);

        int centerPx = bmp.getPixel(probeW / 2, probeH / 2);
        int centerAlpha = Color.alpha(centerPx);
        if (centerAlpha < 4) {
            bmp.recycle();
            return new KeyVisualProfile(Color.TRANSPARENT, 0f, 0f, 0f, 0f, 0f, 0f, false);
        }

        int opaqueRgb = Color.rgb(Color.red(centerPx), Color.green(centerPx), Color.blue(centerPx));
        float alpha = centerAlpha / 255f;

        int thresh = Math.max(4, Math.round(centerAlpha * 0.65f));
        int visLeft = probeW / 2;
        int visRight = probeW / 2;
        int visTop = probeH / 2;
        int visBottom = probeH / 2;

        for (int x = 0; x <= probeW / 2; x++) {
            if (Color.alpha(bmp.getPixel(x, probeH / 2)) >= thresh) { visLeft = x; break; }
        }
        for (int x = probeW - 1; x >= probeW / 2; x--) {
            if (Color.alpha(bmp.getPixel(x, probeH / 2)) >= thresh) { visRight = x; break; }
        }
        for (int y = 0; y <= probeH / 2; y++) {
            if (Color.alpha(bmp.getPixel(probeW / 2, y)) >= thresh) { visTop = y; break; }
        }
        for (int y = probeH - 1; y >= probeH / 2; y--) {
            if (Color.alpha(bmp.getPixel(probeW / 2, y)) >= thresh) { visBottom = y; break; }
        }

        float inL = visLeft;
        float inT = visTop;
        float inR = (probeW - 1) - visRight;
        float inB = (probeH - 1) - visBottom;

        int visW = visRight - visLeft + 1;
        int visH = visBottom - visTop + 1;
        float exactD = 0f;
        int maxDiag = Math.min(visW, visH) / 2;
        for (int dist = 0; dist <= maxDiag; dist++) {
            int a = Color.alpha(bmp.getPixel(visLeft + dist, visTop + dist));
            if (a >= thresh) {
                exactD = dist;
                if (dist > 0) {
                    int prevA = Color.alpha(bmp.getPixel(visLeft + dist - 1, visTop + dist - 1));
                    exactD = (dist - 1) + (float)(thresh - prevA) / Math.max(1, a - prevA);
                }
                break;
            }
        }

        float radiusPx = exactD * 3.4142135f;
        float halfMin = Math.min(visW, visH) * 0.5f;
        boolean isFullPill = radiusPx >= halfMin * 0.86f;
        radiusPx = Math.max(0f, Math.min(radiusPx, halfMin));

        bmp.recycle();
        return new KeyVisualProfile(opaqueRgb, alpha, inL, inT, inR, inB, radiusPx, isFullPill);
    }

    private KeyVisualProfile getKeyVisualProfile(@NonNull Key key, KeyVisualProfile normalP, KeyVisualProfile funcP, KeyVisualProfile spaceP, KeyVisualProfile actionP) {
        if (key.hasActionKeyBackground()) return actionP;
        else if (key.hasFunctionalBackground()) return funcP;
        else if (key.getBackgroundType() == Key.BACKGROUND_TYPE_SPACEBAR) return spaceP;
        else return normalP;
    }

    private android.graphics.RectF computeVisualKeyRect(@NonNull Key key, @NonNull KeyVisualProfile profile, int pl, int pt, boolean isLiquidGlass) {
        int keyDrawX = key.getDrawX() + pl;
        int keyDrawY = key.getY() + pt;
        int keyWidth = key.getDrawWidth();
        int keyHeight = key.getHeight();
        float iconScale = mIconScaleFactor > 0f ? mIconScaleFactor : 1f;
        int bgX, bgY, bgWidth, bgHeight;

        if (key.needsToKeepBackgroundAspectRatio(mDefaultKeyLabelFlags) && !key.hasCustomActionLabel()) {
            Drawable template = mKeyBackground;
            if (key.hasActionKeyBackground()) template = mActionKeyBackground;
            else if (key.hasFunctionalBackground()) template = mFunctionalKeyBackground;
            else if (key.getBackgroundType() == Key.BACKGROUND_TYPE_SPACEBAR) template = mSpacebarBackground;

            bgWidth = (int)(template.getIntrinsicWidth() * iconScale);
            bgHeight = (int)(template.getIntrinsicHeight() * iconScale);
            bgX = (keyWidth - bgWidth) / 2;
            bgY = (keyHeight - bgHeight) / 2;
        } else {
            bgWidth = keyWidth + mKeyBackgroundPadding.left + mKeyBackgroundPadding.right;
            bgHeight = keyHeight + mKeyBackgroundPadding.top + mKeyBackgroundPadding.bottom;
            bgX = -mKeyBackgroundPadding.left;
            bgY = -mKeyBackgroundPadding.top;
        }

        if (isLiquidGlass) {
            return new android.graphics.RectF(keyDrawX + bgX, keyDrawY + bgY, keyDrawX + bgX + bgWidth, keyDrawY + bgY + bgHeight);
        }

        android.graphics.RectF r = new android.graphics.RectF(keyDrawX + bgX + profile.insetLeft, keyDrawY + bgY + profile.insetTop, keyDrawX + bgX + bgWidth - profile.insetRight, keyDrawY + bgY + bgHeight - profile.insetBottom);
        if (r.right <= r.left || r.bottom <= r.top) {
            return new android.graphics.RectF(keyDrawX, keyDrawY, keyDrawX + keyWidth, keyDrawY + keyHeight);
        }
        return r;
    }

    private static final class MorphPair {
        final android.graphics.RectF startRect;
        final android.graphics.RectF endRect;
        final float startRadius;
        final float endRadius;
        @Nullable final Key oldKey;
        @Nullable final Key newKey;
        final Key targetKey;
        final boolean isGooeyMorph;
        final boolean isSlideMorph;
        final int startRgb;
        final int endRgb;
        final float startAlpha;
        final float endAlpha;

        MorphPair(android.graphics.RectF startRect, android.graphics.RectF endRect, float startRadius, float endRadius,
                  @Nullable Key oldKey, @Nullable Key newKey, Key targetKey, boolean isGooeyMorph, boolean isSlideMorph, int startRgb, int endRgb, float startAlpha, float endAlpha) {
            this.startRect = startRect;
            this.endRect = endRect;
            this.startRadius = startRadius;
            this.endRadius = endRadius;
            this.oldKey = oldKey;
            this.newKey = newKey;
            this.targetKey = targetKey;
            this.isGooeyMorph = isGooeyMorph;
            this.isSlideMorph = isSlideMorph;
            this.startRgb = startRgb;
            this.endRgb = endRgb;
            this.startAlpha = startAlpha;
            this.endAlpha = endAlpha;
        }
    }
    private final android.graphics.Path mTempMorphPath = new android.graphics.Path();
    private final java.util.List<MorphPair> mMorphPairs = new java.util.ArrayList<>();
    private final android.graphics.RectF mTempMorphRect = new android.graphics.RectF();
    private final Paint mMorphShapePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private android.graphics.RenderNode mGooeyRenderNode = null;
    private android.graphics.RuntimeShader mGooeyShader = null;
    private android.graphics.RenderNode mOutLabelsRenderNode = null;
    private android.graphics.RenderNode mInLabelsRenderNode = null;
    private boolean mIsRestartingMorph = false;

    private static final class InFlightKeyState {
        final android.graphics.RectF rect;
        final float radius;
        final int rgb;
        final float alpha;

        InFlightKeyState(android.graphics.RectF rect, float radius, int rgb, float alpha) {
            this.rect = rect;
            this.radius = radius;
            this.rgb = rgb;
            this.alpha = alpha;
        }
    }

    private float mEntranceAnimProgress = 1f;
    private ValueAnimator mEntranceAnimator = null;

    private static float evalEntranceSpring(final float u) {
        if (u <= 0f) return 0f;
        if (u >= 1f) return 1f;
        final double zeta = 0.48;
        final double omega = 10.5;
        final double sqrtTerm = Math.sqrt(1.0 - zeta * zeta);
        final double omegaD = omega * sqrtTerm;
        final double decay = Math.exp(-zeta * omega * u);
        return (float) (1.0 - decay * (Math.cos(omegaD * u) + (zeta / sqrtTerm) * Math.sin(omegaD * u)));
    }

    public void startEntranceRowStaggerAnimation() {
        float durationScale = android.provider.Settings.Global.getFloat(getContext().getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        if (durationScale == 0f || getKeyboard() == null
                || (android.os.Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())) {
            mEntranceAnimProgress = 1f;
            return;
        }
        if (mEntranceAnimator != null) {
            mEntranceAnimator.cancel();
        }
        final int prevLayerType = getLayerType();
        if (prevLayerType == LAYER_TYPE_HARDWARE) {
            setLayerType(LAYER_TYPE_NONE, null);
        }
        mEntranceAnimProgress = 0f;
        invalidate();
        mEntranceAnimator = ValueAnimator.ofFloat(0f, 1f);
        mEntranceAnimator.setDuration(740L);
        mEntranceAnimator.setInterpolator(new android.view.animation.LinearInterpolator());
        mEntranceAnimator.addUpdateListener(anim -> {
            mEntranceAnimProgress = (float) anim.getAnimatedValue();
            invalidate();
        });
        mEntranceAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (prevLayerType == LAYER_TYPE_HARDWARE) {
                    setLayerType(LAYER_TYPE_HARDWARE, null);
                }
                mEntranceAnimProgress = 1f;
                invalidateAllKeys();
            }
            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                if (prevLayerType == LAYER_TYPE_HARDWARE) {
                    setLayerType(LAYER_TYPE_HARDWARE, null);
                }
                mEntranceAnimProgress = 1f;
                invalidateAllKeys();
            }
        });
        mEntranceAnimator.start();
    }

    private float getMorphCornerRadius(@NonNull KeyVisualProfile profile, @NonNull android.graphics.RectF rect) {
        float halfMin = Math.min(rect.width(), rect.height()) * 0.5f;
        return profile.isFullPill ? halfMin : Math.min(profile.cornerRadiusPx, halfMin);
    }

    public void startLiquidMorphTransition(@Nullable Keyboard outgoingKeyboard) {
        if (mEntranceAnimator != null) {
            mEntranceAnimator.cancel();
            mEntranceAnimProgress = 1f;
        }
        if (mStaggeredZoomAnimator != null) {
            mStaggeredZoomAnimator.cancel();
        }
        mIsStaggeredZoomActive = false;
        mStaggeredOutKeys.clear();
        mStaggeredZoomProgress = 1f;

        float durationScale = android.provider.Settings.Global.getFloat(getContext().getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);

        if (outgoingKeyboard == null || getKeyboard() == null || durationScale == 0f || (android.os.Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())) {
            if (mLayoutSwitchAnimator != null) {
                mLayoutSwitchAnimator.cancel();
            }
            mMorphPairs.clear();
            mLayoutAnimProgress = 1f;
            return;
        }
        java.util.HashMap<Key, InFlightKeyState> inFlightMap = new java.util.HashMap<>();

        if (mLayoutAnimProgress < 1f && !mMorphPairs.isEmpty()) {
            float curT = mLayoutAnimProgress;
            for (MorphPair pair : mMorphPairs) {
                if (pair.targetKey != null && !inFlightMap.containsKey(pair.targetKey)) {
                    android.graphics.RectF curRect = new android.graphics.RectF(
                            pair.startRect.left + (pair.endRect.left - pair.startRect.left) * curT,
                            pair.startRect.top + (pair.endRect.top - pair.startRect.top) * curT,
                            pair.startRect.right + (pair.endRect.right - pair.startRect.right) * curT,
                            pair.startRect.bottom + (pair.endRect.bottom - pair.startRect.bottom) * curT
                    );
                    float curR = pair.startRadius + (pair.endRadius - pair.startRadius) * curT;
                    int cr = Math.round(Color.red(pair.startRgb) + (Color.red(pair.endRgb) - Color.red(pair.startRgb)) * curT);
                    int cg = Math.round(Color.green(pair.startRgb) + (Color.green(pair.endRgb) - Color.green(pair.startRgb)) * curT);
                    int cb = Math.round(Color.blue(pair.startRgb) + (Color.blue(pair.endRgb) - Color.blue(pair.startRgb)) * curT);
                    float curA = pair.startAlpha + (pair.endAlpha - pair.startAlpha) * curT;
                    inFlightMap.put(pair.targetKey, new InFlightKeyState(curRect, curR, Color.rgb(cr, cg, cb), curA));
                }
            }
        }

        mIsRestartingMorph = true;
        if (mLayoutSwitchAnimator != null) {
            mLayoutSwitchAnimator.cancel();
        }
        mIsRestartingMorph = false;
        mMorphPairs.clear();

        final java.util.List<Key> oldList = outgoingKeyboard.getSortedKeys();
        final java.util.List<Key> newList = getKeyboard().getSortedKeys();

        int pl = getPaddingLeft();
        int pt = getPaddingTop();

        class RawLink {
            final Key oldKey;
            final Key newKey;
            RawLink(Key oldKey, Key newKey) {
                this.oldKey = oldKey;
                this.newKey = newKey;
            }
        }
        java.util.List<RawLink> rawLinks = new java.util.ArrayList<>();
        java.util.HashSet<Key> matchedNewKeys = new java.util.HashSet<>();

        for (Key oldKey : oldList) {
            if (oldKey.isSpacer()) continue;
            android.graphics.RectF oldRect = new android.graphics.RectF(oldKey.getDrawX() + pl, oldKey.getY() + pt,
                    oldKey.getDrawX() + pl + oldKey.getDrawWidth(), oldKey.getY() + pt + oldKey.getHeight());
            float oldCx = oldRect.centerX();
            float oldCy = oldRect.centerY();

            Key nearestNewKey = null;
            float minDistSq = Float.MAX_VALUE;
            for (Key newKey : newList) {
                if (newKey.isSpacer()) continue;
                android.graphics.RectF newRect = new android.graphics.RectF(newKey.getDrawX() + pl, newKey.getY() + pt,
                        newKey.getDrawX() + pl + newKey.getDrawWidth(), newKey.getY() + pt + newKey.getHeight());
                float newCx = newRect.centerX();
                float newCy = newRect.centerY();
                float distSq = (oldCx - newCx) * (oldCx - newCx) + (oldCy - newCy) * (oldCy - newCy);
                if (distSq < minDistSq) {
                    minDistSq = distSq;
                    nearestNewKey = newKey;
                }
            }
            if (nearestNewKey != null) {
                rawLinks.add(new RawLink(oldKey, nearestNewKey));
                matchedNewKeys.add(nearestNewKey);
            }
        }

        for (Key newKey : newList) {
            if (newKey.isSpacer()) continue;
            if (matchedNewKeys.contains(newKey)) continue;
            android.graphics.RectF newRect = new android.graphics.RectF(newKey.getDrawX() + pl, newKey.getY() + pt,
                    newKey.getDrawX() + pl + newKey.getDrawWidth(), newKey.getY() + pt + newKey.getHeight());
            float newCx = newRect.centerX();
            float newCy = newRect.centerY();

            Key nearestOldKey = null;
            float minDistSq = Float.MAX_VALUE;
            for (Key oldKey : oldList) {
                if (oldKey.isSpacer()) continue;
                android.graphics.RectF oldRect = new android.graphics.RectF(oldKey.getDrawX() + pl, oldKey.getY() + pt,
                        oldKey.getDrawX() + pl + oldKey.getDrawWidth(), oldKey.getY() + pt + oldKey.getHeight());
                float oldCx = oldRect.centerX();
                float oldCy = oldRect.centerY();
                float distSq = (oldCx - newCx) * (oldCx - newCx) + (oldCy - newCy) * (oldCy - newCy);
                if (distSq < minDistSq) {
                    minDistSq = distSq;
                    nearestOldKey = oldKey;
                }
            }
            if (nearestOldKey != null) {
                rawLinks.add(new RawLink(nearestOldKey, newKey));
            }
        }

        java.util.HashMap<Key, Integer> oldUseCount = new java.util.HashMap<>();
        java.util.HashMap<Key, Integer> newUseCount = new java.util.HashMap<>();
        for (RawLink link : rawLinks) {
            oldUseCount.put(link.oldKey, oldUseCount.containsKey(link.oldKey) ? oldUseCount.get(link.oldKey) + 1 : 1);
            newUseCount.put(link.newKey, newUseCount.containsKey(link.newKey) ? newUseCount.get(link.newKey) + 1 : 1);
        }

        float tol = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, 3.0f, getResources().getDisplayMetrics());
        java.util.HashSet<Key> seenOld = new java.util.HashSet<>();
        java.util.HashSet<Key> seenNew = new java.util.HashSet<>();

        int probeW = Math.max(128, getKeyboard().mMostCommonKeyWidth);
        int probeH = Math.max(100, getKeyboard().mMostCommonKeyHeight - getKeyboard().mVerticalGap);

        KeyVisualProfile normalP = probeDrawableProfile(mKeyBackground, ColorType.KEY_BACKGROUND, probeW, probeH);
        KeyVisualProfile funcP = probeDrawableProfile(mFunctionalKeyBackground, ColorType.FUNCTIONAL_KEY_BACKGROUND, probeW, probeH);
        KeyVisualProfile spaceP = probeDrawableProfile(mSpacebarBackground, ColorType.SPACE_BAR_BACKGROUND, probeW, probeH);
        KeyVisualProfile actionP = probeDrawableProfile(mActionKeyBackground, ColorType.ACTION_KEY_BACKGROUND, probeW, probeH);

        mMorphFillAlpha = normalP.alpha > 0.01f ? normalP.alpha : (funcP.alpha > 0.01f ? funcP.alpha : (spaceP.alpha > 0.01f ? spaceP.alpha : actionP.alpha));

        for (RawLink link : rawLinks) {
            Key oldKey = link.oldKey;
            Key newKey = link.newKey;

            KeyVisualProfile startP = getKeyVisualProfile(oldKey, normalP, funcP, spaceP, actionP);
            KeyVisualProfile endP = getKeyVisualProfile(newKey, normalP, funcP, spaceP, actionP);

            boolean isLiquidGlass = isWallpaperLiquidGlassActive();
            android.graphics.RectF newRect = computeVisualKeyRect(newKey, endP, pl, pt, isLiquidGlass);
            float newR = getMorphCornerRadius(endP, newRect);

            boolean isSquircleStyle = helium314.keyboard.keyboard.KeyboardTheme.STYLE_SQUIRCLE.equals(helium314.keyboard.latin.settings.Settings.getValues().mColors.getThemeStyle());
            if (isSquircleStyle) {
                float squircleRadiusPx = android.util.TypedValue.applyDimension(
                        android.util.TypedValue.COMPLEX_UNIT_DIP,
                        helium314.keyboard.latin.common.SquircleKeyDrawable.DEFAULT_CORNER_RADIUS_DP,
                        getResources().getDisplayMetrics());
                newR = squircleRadiusPx;
            }

            android.graphics.RectF oldRect;
            float oldR;
            int startRgb;
            float startAlpha;

            InFlightKeyState mid = inFlightMap.get(oldKey);
            if (mid != null) {
                oldRect = new android.graphics.RectF(mid.rect);
                oldR = mid.radius;
                startRgb = mid.rgb;
                startAlpha = mid.alpha;
            } else {
                oldRect = computeVisualKeyRect(oldKey, startP, pl, pt, isLiquidGlass);
                oldR = getMorphCornerRadius(startP, oldRect);
                if (isSquircleStyle) {
                    float squircleRadiusPx = android.util.TypedValue.applyDimension(
                            android.util.TypedValue.COMPLEX_UNIT_DIP,
                            helium314.keyboard.latin.common.SquircleKeyDrawable.DEFAULT_CORNER_RADIUS_DP,
                            getResources().getDisplayMetrics());
                    oldR = squircleRadiusPx;
                }
                startRgb = startP.opaqueRgb;
                startAlpha = startP.alpha;
            }

            boolean isSplitOrMerge = oldUseCount.get(oldKey) > 1 || newUseCount.get(newKey) > 1;
            boolean rectChanged = Math.abs(oldRect.left - newRect.left) > tol
                    || Math.abs(oldRect.top - newRect.top) > tol
                    || Math.abs(oldRect.right - newRect.right) > tol
                    || Math.abs(oldRect.bottom - newRect.bottom) > tol
                    || Math.abs(oldR - newR) > tol;
            boolean isGooeyMorph = isSplitOrMerge;
            boolean isSlideMorph = !isSplitOrMerge && rectChanged;

            Key drawOld = seenOld.add(oldKey) ? oldKey : null;
            Key drawNew = seenNew.add(newKey) ? newKey : null;

            mMorphPairs.add(new MorphPair(oldRect, newRect, oldR, newR, drawOld, drawNew, newKey, isGooeyMorph, isSlideMorph, startRgb, endP.opaqueRgb, startAlpha, endP.alpha));
        }

        mLayoutAnimProgress = 0f;
        mLayoutSwitchAnimator = ValueAnimator.ofFloat(0f, 1f);
        mLayoutSwitchAnimator.setDuration(440L);
        mLayoutSwitchAnimator.setInterpolator(new android.view.animation.PathInterpolator(0.32f, 0.0f, 0.18f, 1.0f));
        mLayoutSwitchAnimator.addUpdateListener(anim -> {
            mLayoutAnimProgress = (float) anim.getAnimatedValue();
            invalidate();
        });
        mLayoutSwitchAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (mGooeyRenderNode != null) mGooeyRenderNode.discardDisplayList();
                if (mOutLabelsRenderNode != null) mOutLabelsRenderNode.discardDisplayList();
                if (mInLabelsRenderNode != null) mInLabelsRenderNode.discardDisplayList();
                if (getKeyboard() != null) {
                    for (Key key : getKeyboard().getSortedKeys()) {
                        if (key.isPressed()) key.onReleased();
                    }
                }
                jumpKeyBackgroundsToCurrentState();
                mMorphPairs.clear();
                mLayoutAnimProgress = 1f;
                invalidateAllKeys();
            }
            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                if (mIsRestartingMorph) return;
                if (mGooeyRenderNode != null) mGooeyRenderNode.discardDisplayList();
                if (mOutLabelsRenderNode != null) mOutLabelsRenderNode.discardDisplayList();
                if (mInLabelsRenderNode != null) mInLabelsRenderNode.discardDisplayList();
                if (getKeyboard() != null) {
                    for (Key key : getKeyboard().getSortedKeys()) {
                        if (key.isPressed()) key.onReleased();
                    }
                }
                jumpKeyBackgroundsToCurrentState();
                mMorphPairs.clear();
                mLayoutAnimProgress = 1f;
                invalidateAllKeys();
            }
        });
        mLayoutSwitchAnimator.start();
    }

    public MainKeyboardView(final Context context, final AttributeSet attrs) {
        this(context, attrs, R.attr.mainKeyboardViewStyle);
    }

    public MainKeyboardView(final Context context, final AttributeSet attrs, final int defStyle) {
        super(context, attrs, defStyle);

        final DrawingPreviewPlacerView drawingPreviewPlacerView =
                new DrawingPreviewPlacerView(new ContextThemeWrapper(context, R.style.platformActivityTheme), attrs);

        final TypedArray mainKeyboardViewAttr = context.obtainStyledAttributes(
                attrs, R.styleable.MainKeyboardView, defStyle, R.style.MainKeyboardView);
        final int ignoreAltCodeKeyTimeout = mainKeyboardViewAttr.getInt(
                R.styleable.MainKeyboardView_ignoreAltCodeKeyTimeout, 0);
        final int gestureRecognitionUpdateTime = mainKeyboardViewAttr.getInt(
                R.styleable.MainKeyboardView_gestureRecognitionUpdateTime, 0);
        mTimerHandler = new TimerHandler(this, ignoreAltCodeKeyTimeout, gestureRecognitionUpdateTime);

        final float keyHysteresisDistance = mainKeyboardViewAttr.getDimension(
                R.styleable.MainKeyboardView_keyHysteresisDistance, 0.0f);
        final float keyHysteresisDistanceForSlidingModifier = mainKeyboardViewAttr.getDimension(
                R.styleable.MainKeyboardView_keyHysteresisDistanceForSlidingModifier, 0.0f);
        mKeyDetector = new KeyDetector(keyHysteresisDistance, keyHysteresisDistanceForSlidingModifier);

        PointerTracker.init(mainKeyboardViewAttr, mTimerHandler, this /* DrawingProxy */);

        final SharedPreferences prefs = KtxKt.prefs(context);
        final boolean forceNonDistinctMultitouch = prefs.getBoolean(
                DebugSettings.PREF_FORCE_NON_DISTINCT_MULTITOUCH, Defaults.PREF_FORCE_NON_DISTINCT_MULTITOUCH);
        final boolean hasDistinctMultitouch = context.getPackageManager()
                .hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH_DISTINCT)
                && !forceNonDistinctMultitouch;
        mNonDistinctMultitouchHelper = hasDistinctMultitouch ? null : new NonDistinctMultitouchHelper();

        final int backgroundDimAlpha = mainKeyboardViewAttr.getInt(
                R.styleable.MainKeyboardView_backgroundDimAlpha, 0);
        mBackgroundDimAlphaPaint.setColor(Color.BLACK);
        mBackgroundDimAlphaPaint.setAlpha(backgroundDimAlpha);
        mLanguageOnSpacebarTextRatio = mainKeyboardViewAttr.getFraction(
                R.styleable.MainKeyboardView_languageOnSpacebarTextRatio, 1, 1, 1.0f)
                * Settings.getValues().mFontSizeMultiplier;
        final Colors colors = Settings.getValues().mColors;
        mLanguageOnSpacebarTextColor = colors.get(ColorType.SPACE_BAR_TEXT);
        mLanguageOnSpacebarTextShadowRadius = mainKeyboardViewAttr.getFloat(
                R.styleable.MainKeyboardView_languageOnSpacebarTextShadowRadius,
                LANGUAGE_ON_SPACEBAR_TEXT_SHADOW_RADIUS_DISABLED);
        mLanguageOnSpacebarTextShadowColor = mainKeyboardViewAttr.getColor(
                R.styleable.MainKeyboardView_languageOnSpacebarTextShadowColor, 0);
        mLanguageOnSpacebarFinalAlpha = Color.alpha(mLanguageOnSpacebarTextColor);
        final int languageOnSpacebarFadeoutAnimatorResId = mainKeyboardViewAttr.getResourceId(
                R.styleable.MainKeyboardView_languageOnSpacebarFadeoutAnimator, 0);
        final int altCodeKeyWhileTypingFadeoutAnimatorResId = mainKeyboardViewAttr.getResourceId(
                R.styleable.MainKeyboardView_altCodeKeyWhileTypingFadeoutAnimator, 0);
        final int altCodeKeyWhileTypingFadeinAnimatorResId = mainKeyboardViewAttr.getResourceId(
                R.styleable.MainKeyboardView_altCodeKeyWhileTypingFadeinAnimator, 0);

        mKeyPreviewDrawParams = new KeyPreviewDrawParams(mainKeyboardViewAttr);
        mKeyPreviewChoreographer = new KeyPreviewChoreographer(mKeyPreviewDrawParams);

        final int popupKeysKeyboardLayoutId = mainKeyboardViewAttr.getResourceId(
                R.styleable.MainKeyboardView_popupKeysKeyboardLayout, 0);
        final int popupKeysKeyboardForActionLayoutId = mainKeyboardViewAttr.getResourceId(
                R.styleable.MainKeyboardView_popupKeysKeyboardForActionLayout,
                popupKeysKeyboardLayoutId);
        mConfigShowPopupKeysKeyboardAtTouchedPoint = mainKeyboardViewAttr.getBoolean(
                R.styleable.MainKeyboardView_showPopupKeysKeyboardAtTouchedPoint, false);

        final int gestureTrailFadeoutDuration = Settings.getValues().mGestureTrailFadeoutDuration;
        mGestureFloatingPreviewTextLingerTimeout = gestureTrailFadeoutDuration / 4;

        mGestureFloatingTextDrawingPreview = new GestureFloatingTextDrawingPreview(mainKeyboardViewAttr);
        mGestureFloatingTextDrawingPreview.setDrawingView(drawingPreviewPlacerView);

        mGestureTrailsDrawingPreview = new GestureTrailsDrawingPreview(mainKeyboardViewAttr);
        mGestureTrailsDrawingPreview.setDrawingView(drawingPreviewPlacerView);

        mSlidingKeyInputDrawingPreview = new SlidingKeyInputDrawingPreview(mainKeyboardViewAttr);
        mSlidingKeyInputDrawingPreview.setDrawingView(drawingPreviewPlacerView);
        mainKeyboardViewAttr.recycle();

        mDrawingPreviewPlacerView = drawingPreviewPlacerView;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            mDrawingPreviewPlacerView.setForceDarkAllowed(false);
        }

        final LayoutInflater inflater = LayoutInflater.from(getContext());
        mPopupKeysKeyboardContainer = inflater.inflate(popupKeysKeyboardLayoutId, null);
        mPopupKeysKeyboardForActionContainer = inflater.inflate(popupKeysKeyboardForActionLayoutId, null);
        mLanguageOnSpacebarFadeoutAnimator = loadObjectAnimator(languageOnSpacebarFadeoutAnimatorResId, this);
        if (mLanguageOnSpacebarFadeoutAnimator != null)
            mLanguageOnSpacebarFadeoutAnimator.setIntValues(255, mLanguageOnSpacebarFinalAlpha);
        mAltCodeKeyWhileTypingFadeoutAnimator = loadObjectAnimator(altCodeKeyWhileTypingFadeoutAnimatorResId, this);
        mAltCodeKeyWhileTypingFadeinAnimator = loadObjectAnimator(altCodeKeyWhileTypingFadeinAnimatorResId, this);

        mKeyboardActionListener = KeyboardActionListener.EMPTY_LISTENER;

        mLanguageOnSpacebarHorizontalMargin = (int) getResources().getDimension(
                R.dimen.config_language_on_spacebar_horizontal_margin);
    }

    @Override
    public void setHardwareAcceleratedDrawingEnabled(final boolean enabled) {
        super.setHardwareAcceleratedDrawingEnabled(enabled);
        mDrawingPreviewPlacerView.setHardwareAcceleratedDrawingEnabled(enabled);
    }

    private ObjectAnimator loadObjectAnimator(final int resId, final Object target) {
        if (resId == 0) {
            // TODO: Stop returning null.
            return null;
        }
        final ObjectAnimator animator = (ObjectAnimator)AnimatorInflater.loadAnimator(
                getContext(), resId);
        if (animator != null) {
            animator.setTarget(target);
        }
        return animator;
    }

    private static void cancelAndStartAnimators(final ObjectAnimator animatorToCancel,
            final ObjectAnimator animatorToStart) {
        if (animatorToCancel == null || animatorToStart == null) {
            // TODO: Stop using null as a no-operation animator.
            return;
        }
        float startFraction = 0.0f;
        if (animatorToCancel.isStarted()) {
            animatorToCancel.cancel();
            startFraction = 1.0f - animatorToCancel.getAnimatedFraction();
        }
        final long startTime = (long)(animatorToStart.getDuration() * startFraction);
        animatorToStart.start();
        animatorToStart.setCurrentPlayTime(startTime);
    }

    // Implements {@link DrawingProxy#startWhileTypingAnimation(int)}.
    /**
     * Called when a while-typing-animation should be started.
     * @param fadeInOrOut {@link DrawingProxy#FADE_IN} starts while-typing-fade-in animation.
     * {@link DrawingProxy#FADE_OUT} starts while-typing-fade-out animation.
     */
    @Override
    public void startWhileTypingAnimation(final int fadeInOrOut) {
        switch (fadeInOrOut) {
            case DrawingProxy.FADE_IN -> cancelAndStartAnimators(
                    mAltCodeKeyWhileTypingFadeoutAnimator, mAltCodeKeyWhileTypingFadeinAnimator);
            case DrawingProxy.FADE_OUT -> cancelAndStartAnimators(
                    mAltCodeKeyWhileTypingFadeinAnimator, mAltCodeKeyWhileTypingFadeoutAnimator);
        }
    }

    public void setLanguageOnSpacebarAnimAlpha(final int alpha) {
        mLanguageOnSpacebarAnimAlpha = alpha;
        invalidateKey(mSpaceKey);
    }

    public void setKeyboardActionListener(final KeyboardActionListener listener) {
        mKeyboardActionListener = listener;
        PointerTracker.setKeyboardActionListener(listener);
    }

    // TODO: We should reconsider which coordinate system should be used to represent keyboard event.
    public int getKeyX(final int x) {
        return Constants.isValidCoordinate(x) ? mKeyDetector.getTouchX(x) : x;
    }

    // TODO: We should reconsider which coordinate system should be used to represent keyboard event.
    public int getKeyY(final int y) {
        return Constants.isValidCoordinate(y) ? mKeyDetector.getTouchY(y) : y;
    }

    /**
     * Attaches a keyboard to this view. The keyboard can be switched at any time and the
     * view will re-layout itself to accommodate the keyboard.
     * @see Keyboard
     * @see #getKeyboard()
     * @param keyboard the keyboard to display in this view
     */
    @Override
    public void setKeyboard(@NonNull final Keyboard keyboard) {
        // Remove any pending messages, except dismissing preview and key repeat.
        mTimerHandler.cancelLongPressTimers();
        super.setKeyboard(keyboard);
        mKeySprings.clear();
        mGesturalFieldActive = false;
        mGesturalWaveActive = false;
        mGesturalFieldPointerId = -1;
        removeCallbacks(mKeySpringRunnable);
        mIsKeySpringLoopRunning = false;
        mKeyDetector.setKeyboard(
                keyboard, -getPaddingLeft(), -getPaddingTop() + getVerticalCorrection());
        PointerTracker.setKeyDetector(mKeyDetector);
        mPopupKeysKeyboardCache.clear();

        mSpaceKey = keyboard.getKey(Constants.CODE_SPACE);
        final int keyHeight = keyboard.mMostCommonKeyHeight - keyboard.mVerticalGap;
        mLanguageOnSpacebarTextSize = keyHeight * mLanguageOnSpacebarTextRatio;

        if (AccessibilityUtils.Companion.getInstance().isAccessibilityEnabled()) {
            if (mAccessibilityDelegate == null) {
                mAccessibilityDelegate = new MainKeyboardAccessibilityDelegate(this, mKeyDetector);
            }
            mAccessibilityDelegate.setKeyboard(keyboard);
        } else {
            mAccessibilityDelegate = null;
        }
    }

    /**
     * Enables or disables the key preview popup. This is a popup that shows a magnified
     * version of the depressed key. By default the preview is enabled.
     * @param previewEnabled whether or not to enable the key feedback preview
     */
    public void setKeyPreviewPopupEnabled(final boolean previewEnabled) {
        mKeyPreviewDrawParams.setPopupEnabled(false);
    }

    private void locatePreviewPlacerView() {
        getLocationInWindow(mOriginCoords);
        mDrawingPreviewPlacerView.setKeyboardViewGeometry(mOriginCoords, getWidth(), getHeight());
    }

    private void installPreviewPlacerView() {
        final View rootView = getRootView();
        if (rootView == null) {
            Log.w(TAG, "Cannot find root view");
            return;
        }
        final ViewGroup windowContentView = rootView.findViewById(android.R.id.content);
        // Note: It'd be very weird if we get null by android.R.id.content.
        if (windowContentView == null) {
            Log.w(TAG, "Cannot find android.R.id.content view to add DrawingPreviewPlacerView");
            return;
        }
        if (mDrawingPreviewPlacerView.getParent() instanceof ViewGroup) {
            ((ViewGroup) mDrawingPreviewPlacerView.getParent()).removeView(mDrawingPreviewPlacerView);
        }
        windowContentView.addView(mDrawingPreviewPlacerView);
    }

    @Override
    public void invalidateKey(@Nullable final Key key) {
        super.invalidateKey(key);
        if (mSuppressKeyBackgroundDraw && getParent() instanceof View) {
            ((View) getParent()).invalidate();
        }
        if (key == null || getKeyboard() == null) return;

        float durationScale = android.provider.Settings.Global.getFloat(getContext().getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        if (durationScale == 0f) return;

        final boolean pressed = key.isPressed();
        KeySpringState state = mKeySprings.get(key);

        if (pressed) {
            if (state == null) {
                state = new KeySpringState();
                mKeySprings.put(key, state);
            }
            if (!state.wasPressed) {
                state.wasPressed = true;
                state.isWaveActive = false;
                state.targetScale = 1f;
                state.customStiffness = 0f;
                state.velocity = Math.min(state.velocity, -1.6f);
                startKeySpringLoop();
            }
        } else {
            if (state != null && state.wasPressed) {
                state.wasPressed = false;
                state.targetOffsetX = 0f;
                state.targetOffsetY = 0f;
                startKeySpringLoop();
            }
        }
    }

    // Implements {@link DrawingProxy#onKeyPressed(Key,boolean)}.
    @Override
    public void onKeyPressed(@NonNull final Key key, final boolean withPreview) {
        key.onPressed();
        invalidateKey(key);
    }

    private void showKeyPreview(@NonNull final Key key) {
        locatePreviewPlacerView();
        getLocationInWindow(mOriginCoords);
        mKeyPreviewChoreographer.placeAndShowKeyPreview(key, getKeyboard().mIconsSet, getKeyDrawParams(),
                getWidth(), mOriginCoords, mDrawingPreviewPlacerView);
    }

    private void dismissKeyPreviewWithoutDelay(@NonNull final Key key) {
        mKeyPreviewChoreographer.dismissKeyPreview(key);
        invalidateKey(key);
    }

    // Implements {@link DrawingProxy#onKeyReleased(Key,boolean)}.
    @Override
    public void onKeyReleased(@NonNull final Key key, final boolean withAnimation) {
        key.onReleased();
        invalidateKey(key);
        if (key.hasPreview()) {
            if (withAnimation) {
                dismissKeyPreview(key);
            } else {
                dismissKeyPreviewWithoutDelay(key);
            }
        }
    }

    private void dismissKeyPreview(@NonNull final Key key) {
        if (isHardwareAccelerated()) {
            mKeyPreviewChoreographer.dismissKeyPreview(key);
        }
    }

    public void setSlidingKeyInputPreviewEnabled(final boolean enabled) {
        mSlidingKeyInputDrawingPreview.setPreviewEnabled(enabled);
    }

    @Override
    public void showSlidingKeyInputPreview(@Nullable final PointerTracker tracker) {
        locatePreviewPlacerView();
        if (tracker != null) {
            mSlidingKeyInputDrawingPreview.setPreviewPosition(tracker);
        } else {
            mSlidingKeyInputDrawingPreview.dismissSlidingKeyInputPreview();
        }
    }

    private void setGesturePreviewMode(final boolean isGestureTrailEnabled,
            final boolean isGestureFloatingPreviewTextEnabled) {
        mGestureFloatingTextDrawingPreview.setPreviewEnabled(isGestureFloatingPreviewTextEnabled);
        mGestureTrailsDrawingPreview.setPreviewEnabled(isGestureTrailEnabled);
    }

    public void showGestureFloatingPreviewText(@NonNull final SuggestedWords suggestedWords,
            final boolean dismissDelayed) {
        locatePreviewPlacerView();
        mGestureFloatingTextDrawingPreview.setSuggestedWords(suggestedWords);
        if (dismissDelayed) {
            mTimerHandler.postDismissGestureFloatingPreviewText(
                    mGestureFloatingPreviewTextLingerTimeout);
        }
    }

    // Implements {@link DrawingProxy#dismissGestureFloatingPreviewTextWithoutDelay()}.
    @Override
    public void dismissGestureFloatingPreviewTextWithoutDelay() {
        mGestureFloatingTextDrawingPreview.dismissGestureFloatingPreviewText();
    }

    @Override
    public void showGestureTrail(@NonNull final PointerTracker tracker,
            final boolean showsFloatingPreviewText) {
        locatePreviewPlacerView();
        if (showsFloatingPreviewText) {
            mGestureFloatingTextDrawingPreview.setPreviewPosition(tracker);
        }
        mGestureTrailsDrawingPreview.setPreviewPosition(tracker);
    }

    // Note that this method is called from a non-UI thread.
    @SuppressWarnings("static-method")
    public void setMainDictionaryAvailability(final boolean mainDictionaryAvailable) {
        PointerTracker.setMainDictionaryAvailability(mainDictionaryAvailable);
    }

    public void setGestureHandlingEnabledByUser(final boolean isGestureHandlingEnabledByUser,
            final boolean isGestureTrailEnabled,
            final boolean isGestureFloatingPreviewTextEnabled) {
        PointerTracker.setGestureHandlingEnabledByUser(isGestureHandlingEnabledByUser);
        setGesturePreviewMode(isGestureHandlingEnabledByUser && isGestureTrailEnabled,
                isGestureHandlingEnabledByUser && isGestureFloatingPreviewTextEnabled);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        installPreviewPlacerView();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        mDrawingPreviewPlacerView.removeAllViews();
        mKeyPreviewChoreographer.dismissAllKeyPreviews();
        onDismissPopupKeysPanel();
    }

    // Implements {@link DrawingProxy@showPopupKeysKeyboard(Key,PointerTracker)}.
    @Override
    @Nullable
    public PopupKeysPanel showPopupKeysKeyboard(@NonNull final Key key,
                                                @NonNull final PointerTracker tracker) {
        final PopupKeySpec[] popupKeys = key.getPopupKeys();
        if (popupKeys == null) {
            return null;
        }

        final List<PopupKeySpec> popupKeySpecList = new ArrayList<>(Arrays.asList(popupKeys));
        final String hintLabel = key.getHintLabel();
        if (hintLabel != null && !hintLabel.isEmpty()) {
            for (int i = 0; i < popupKeySpecList.size(); i++) {
                final PopupKeySpec spec = popupKeySpecList.get(i);
                if (hintLabel.equalsIgnoreCase(spec.mLabel) || hintLabel.equalsIgnoreCase(spec.mOutputText)) {
                    popupKeySpecList.remove(i);
                    popupKeySpecList.add(0, spec);
                    break;
                }
            }
        }

        mInlinePopupMap.clear();
        mIsInlinePopupActive = true;
        mBlurredKeysDirty = true;
        mActiveInlineKey = key;

        boolean onlyHinted = Settings.getInstance().getCurrent().mOnlyHintedPopupKey;
        if (onlyHinted) {
            mInlinePopupMap.put(key, popupKeySpecList.get(0));
        } else {
            mInlinePopupMap.put(key, popupKeySpecList.get(0));
            int popupIdx = 1;

            final Keyboard keyboard = getKeyboard();
            if (keyboard != null) {
                final List<Key> sortedKeys = new ArrayList<>(keyboard.getSortedKeys());
                final int cx = key.getX() + key.getWidth() / 2;
                final int cy = key.getY() + key.getHeight() / 2;

                java.util.Collections.sort(sortedKeys, (k1, k2) -> {
                    final int cx1 = k1.getX() + k1.getWidth() / 2;
                    final int cy1 = k1.getY() + k1.getHeight() / 2;
                    final int cx2 = k2.getX() + k2.getWidth() / 2;
                    final int cy2 = k2.getY() + k2.getHeight() / 2;

                    final double d1 = Math.hypot(cx1 - cx, cy1 - cy);
                    final double d2 = Math.hypot(cx2 - cx, cy2 - cy);
                    return Double.compare(d1, d2);
                });

                for (Key candidate : sortedKeys) {
                    if (popupIdx >= popupKeySpecList.size()) break;
                    if (candidate == key || candidate.isSpacer()) continue;

                    mInlinePopupMap.put(candidate, popupKeySpecList.get(popupIdx++));
                }
            }
        }

        mKeyPreviewChoreographer.dismissAllKeyPreviews();
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        invalidateAllKeys();

        return new InlinePopupKeysPanel();
    }

    private class InlinePopupKeysPanel implements PopupKeysPanel {
        @Override
        public void showPopupKeysPanel(View parentView, Controller controller, int pointX, int pointY, KeyboardActionListener listener) { }
        @Override
        public void showPopupKeysPanel(View parentView, Controller controller, int pointX, int pointY, kotlin.jvm.functions.Function1<Key, kotlin.Unit> onReleaseKey) { }
        @Override
        public void dismissPopupKeysPanel() {
            mIsInlinePopupActive = false;
            mBlurredKeysDirty = true;
            mInlinePopupMap.clear();
            mActiveInlineKey = null;
            invalidateAllKeys();
        }
        @Override
        public void onMoveEvent(int x, int y, int pointerId, long eventTime) {
            final Key key = mKeyDetector.detectHitKey(x, y);
            if (key != null && mInlinePopupMap.containsKey(key)) {
                if (mActiveInlineKey != key) {
                    mActiveInlineKey = key;
                    performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                    invalidateAllKeys();
                }
            } else if (mActiveInlineKey != null) {
                mActiveInlineKey = null;
                invalidateAllKeys();
            }
        }
        @Override
        public void onDownEvent(int x, int y, int pointerId, long eventTime) { }
        @Override
        public void onUpEvent(int x, int y, int pointerId, long eventTime) {
            if (mActiveInlineKey != null) {
                final PopupKeySpec spec = mInlinePopupMap.get(mActiveInlineKey);
                if (spec != null) {
                    if (spec.mCode == KeyCode.MULTIPLE_CODE_POINTS) {
                        mKeyboardActionListener.onTextInput(spec.mOutputText);
                    } else {
                        mKeyboardActionListener.onCodeInput(spec.mCode, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false);
                    }
                }
            }
            dismissPopupKeysPanel();
        }
        @Override
        public int translateX(int x) { return x; }
        @Override
        public int translateY(int y) { return y; }
        @Override
        public View getContainerView() { return MainKeyboardView.this; }
        @Override
        public void showInParent(ViewGroup parentView) { }
        @Override
        public void removeFromParent() { }
        @Override
        public boolean isShowingInParent() { return mIsInlinePopupActive; }
    }

    public boolean isInDraggingFinger() {
        if (isShowingPopupKeysPanel()) {
            return true;
        }
        return PointerTracker.isAnyInDraggingFinger();
    }

    @Override
    public void onShowPopupKeysPanel(final PopupKeysPanel panel) {
        locatePreviewPlacerView();
        // Dismiss another {@link PopupKeysPanel} that may be being showed.
        onDismissPopupKeysPanel();
        // Dismiss all key previews that may be being showed.
        PointerTracker.setReleasedKeyGraphicsToAllKeys();
        // Dismiss sliding key input preview that may be being showed.
        mSlidingKeyInputDrawingPreview.dismissSlidingKeyInputPreview();
        panel.showInParent(mDrawingPreviewPlacerView);
        mPopupKeysPanel = panel;
    }

    public boolean isShowingPopupKeysPanel() {
        return mPopupKeysPanel != null && mPopupKeysPanel.isShowingInParent();
    }

    @Override
    public void onCancelPopupKeysPanel() {
        PointerTracker.dismissAllPopupKeysPanels();
    }

    @Override
    public void onDismissPopupKeysPanel() {
        if (isShowingPopupKeysPanel()) {
            mPopupKeysPanel.removeFromParent();
            mPopupKeysPanel = null;
        }
    }

    public void startDoubleTapShiftKeyTimer() {
        mTimerHandler.startDoubleTapShiftKeyTimer();
    }

    public void cancelDoubleTapShiftKeyTimer() {
        mTimerHandler.cancelDoubleTapShiftKeyTimer();
    }

    public boolean popDoubleTapShiftKeyTimer() {
        return mTimerHandler.popDoubleTapShiftKeyTimer();
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(final MotionEvent event) {
        if (getKeyboard() == null) {
            return false;
        }
        if (mNonDistinctMultitouchHelper != null) {
            if (event.getPointerCount() > 1 && mTimerHandler.isInKeyRepeat()) {
                // Key repeating timer will be canceled if 2 or popup keys are in action.
                mTimerHandler.cancelKeyRepeatTimers();
            }
            // Non distinct multitouch screen support
            mNonDistinctMultitouchHelper.processMotionEvent(event, mKeyDetector);
            return true;
        }
        return processMotionEvent(event);
    }

    private void updateRubberDragFromEvent(final MotionEvent event) {
        if (mIsInlinePopupActive || isShowingPopupKeysPanel() || mLayoutAnimProgress < 1f || mIsStaggeredZoomActive || mGesturalFieldActive) {
            mPointerDragKeys.clear();
            mPointerDownCoords.clear();
            return;
        }
        final int action = event.getActionMasked();
        final int actionIndex = event.getActionIndex();
        final int pointerId = event.getPointerId(actionIndex);

        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            final float x = event.getX(actionIndex);
            final float y = event.getY(actionIndex);
            final Key hitKey = mKeyDetector.detectHitKey((int) x, (int) y);
            if (hitKey != null && !hitKey.isSpacer()) {
                mPointerDragKeys.put(pointerId, hitKey);
                mPointerDownCoords.put(pointerId, new float[] { x, y });
            }
        } else if (action == MotionEvent.ACTION_MOVE) {
            final float maxPullPx = android.util.TypedValue.applyDimension(
                    android.util.TypedValue.COMPLEX_UNIT_DIP, 14f, getResources().getDisplayMetrics());
            final int count = event.getPointerCount();
            for (int i = 0; i < count; i++) {
                final int id = event.getPointerId(i);
                final Key dragKey = mPointerDragKeys.get(id);
                final float[] down = mPointerDownCoords.get(id);
                if (dragKey == null || down == null) continue;

                final KeySpringState state = mKeySprings.get(dragKey);
                if (state == null || !state.wasPressed) {
                    mPointerDragKeys.remove(id);
                    mPointerDownCoords.remove(id);
                    continue;
                }
                final float dx = event.getX(i) - down[0];
                final float dy = event.getY(i) - down[1];
                final float dist = (float) Math.hypot(dx, dy);
                if (dist > 0.5f) {
                    final float resisted = maxPullPx * (float) Math.tanh(dist / (maxPullPx * 2.2f));
                    state.targetOffsetX = (dx / dist) * resisted;
                    state.targetOffsetY = (dy / dist) * resisted;
                    startKeySpringLoop();
                }
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            final Key dragKey = mPointerDragKeys.get(pointerId);
            if (dragKey != null) {
                final KeySpringState state = mKeySprings.get(dragKey);
                if (state != null) {
                    state.targetOffsetX = 0f;
                    state.targetOffsetY = 0f;
                    startKeySpringLoop();
                }
                mPointerDragKeys.remove(pointerId);
                mPointerDownCoords.remove(pointerId);
            }
        } else if (action == MotionEvent.ACTION_CANCEL) {
            for (int i = 0; i < mPointerDragKeys.size(); i++) {
                final Key dragKey = mPointerDragKeys.valueAt(i);
                final KeySpringState state = mKeySprings.get(dragKey);
                if (state != null) {
                    state.targetOffsetX = 0f;
                    state.targetOffsetY = 0f;
                }
            }
            mPointerDragKeys.clear();
            mPointerDownCoords.clear();
            if (!mKeySprings.isEmpty()) startKeySpringLoop();
        }
    }

    private void startGesturalDragField(final int pointerId, final float viewX, final float viewY, final int initialDirX) {
        final float durationScale = android.provider.Settings.Global.getFloat(
                getContext().getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        if (durationScale == 0f || getKeyboard() == null) return;

        mPointerDragKeys.clear();
        mPointerDownCoords.clear();
        mGesturalWaveActive = false;
        mGesturalFieldActive = true;
        mGesturalFieldPointerId = pointerId;
        mGesturalFieldX = viewX - getPaddingLeft();
        mGesturalFieldY = viewY - getPaddingTop();
        final float density = getResources().getDisplayMetrics().density;
        mGesturalSmoothVx = initialDirX * 420f * density;
        mGesturalSmoothVy = 0f;
        mGesturalLastMoveTime = android.os.SystemClock.uptimeMillis();
        startKeySpringLoop();
    }

    private void updateGesturalDragField(final float viewX, final float viewY) {
        final long now = android.os.SystemClock.uptimeMillis();
        final float kx = viewX - getPaddingLeft();
        final float ky = viewY - getPaddingTop();
        final float dt = Math.max(0.004f, Math.min(0.05f, (now - mGesturalLastMoveTime) / 1000f));
        final float vx = (kx - mGesturalFieldX) / dt;
        final float vy = (ky - mGesturalFieldY) / dt;
        final float alpha = Math.min(1f, dt * 18f);
        mGesturalSmoothVx += (vx - mGesturalSmoothVx) * alpha;
        mGesturalSmoothVy += (vy - mGesturalSmoothVy) * alpha;
        mGesturalFieldX = kx;
        mGesturalFieldY = ky;
        mGesturalLastMoveTime = now;
        startKeySpringLoop();
    }

    private void stopGesturalDragField() {
        if (!mGesturalFieldActive) return;
        mGesturalFieldActive = false;
        mGesturalFieldPointerId = -1;
        for (final KeySpringState state : mKeySprings.values()) {
            if (state.isWaveActive) {
                state.isWaveActive = false;
                state.targetOffsetX = 0f;
                state.targetOffsetY = 0f;
                state.targetScale = 1f;
            }
        }
        if (!mKeySprings.isEmpty()) {
            startKeySpringLoop();
        }
    }

    private void startGesturalRippleWave(final float viewX, final float viewY, final int dirX, final int dirY) {
        final float durationScale = android.provider.Settings.Global.getFloat(
                getContext().getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        if (durationScale == 0f || getKeyboard() == null) return;

        mPointerDragKeys.clear();
        mPointerDownCoords.clear();
        mGesturalFieldActive = false;
        mGesturalFieldPointerId = -1;
        mGesturalWaveActive = true;
        mWaveStartTime = android.os.SystemClock.uptimeMillis();
        mWaveOriginX = viewX - getPaddingLeft();
        mWaveOriginY = viewY - getPaddingTop();
        mWaveDirX = dirX;
        mWaveDirY = dirY;
        startKeySpringLoop();
    }

    private void updateGesturalWaveFromEvent(final MotionEvent event, final PointerTracker tracker, final int prevMode) {
        final int action = event.getActionMasked();
        final int actionIndex = event.getActionIndex();
        final int pointerId = event.getPointerId(actionIndex);

        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                || (action == MotionEvent.ACTION_POINTER_UP && pointerId == mGesturalFieldPointerId)) {
            stopGesturalDragField();
            return;
        }

        if (action != MotionEvent.ACTION_MOVE) return;

        final int newMode = tracker.getGesturalMode();
        if (prevMode == PointerTracker.GESTURAL_MODE_NONE && newMode != PointerTracker.GESTURAL_MODE_NONE) {
            final int pIdx = event.findPointerIndex(pointerId);
            if (pIdx < 0) return;
            final float x = event.getX(pIdx);
            final float y = event.getY(pIdx);
            if (newMode == PointerTracker.GESTURAL_MODE_HORIZONTAL_SELECT) {
                startGesturalDragField(pointerId, x, y, tracker.getGesturalDirX());
            } else if (newMode == PointerTracker.GESTURAL_MODE_ONE_SHOT) {
                startGesturalRippleWave(x, y, tracker.getGesturalDirX(), tracker.getGesturalDirY());
            }
        } else if (mGesturalFieldActive) {
            final int pIdx = event.findPointerIndex(mGesturalFieldPointerId);
            if (pIdx >= 0) {
                updateGesturalDragField(event.getX(pIdx), event.getY(pIdx));
            }
        }
    }

    public boolean processMotionEvent(final MotionEvent event) {
        final int index = event.getActionIndex();
        final int id = event.getPointerId(index);
        final PointerTracker tracker = PointerTracker.getPointerTracker(id);
        // When a popup keys panel is showing, we should ignore other fingers' single touch events
        // other than the finger that is showing the popup keys panel.
        if (isShowingPopupKeysPanel() && !tracker.isShowingPopupKeysPanel()
                && PointerTracker.getActivePointerTrackerCount() == 1) {
            return true;
        }
        final int prevGesturalMode = tracker.getGesturalMode();
        updateRubberDragFromEvent(event);
        tracker.processMotionEvent(event, mKeyDetector);
        updateGesturalWaveFromEvent(event, tracker, prevGesturalMode);
        return true;
    }

    public void cancelAllOngoingEvents() {
        mTimerHandler.cancelAllMessages();
        PointerTracker.setReleasedKeyGraphicsToAllKeys();
        mGestureFloatingTextDrawingPreview.dismissGestureFloatingPreviewText();
        mSlidingKeyInputDrawingPreview.dismissSlidingKeyInputPreview();
        PointerTracker.dismissAllPopupKeysPanels();
        PointerTracker.cancelAllPointerTrackers();
    }

    public void closing() {
        if (mEntranceAnimator != null) mEntranceAnimator.cancel();
        mEntranceAnimProgress = 1f;
        if (mLayoutSwitchAnimator != null) mLayoutSwitchAnimator.cancel();
        mMorphPairs.clear();
        mLayoutAnimProgress = 1f;
        if (mFasterSignatureAnimator != null) mFasterSignatureAnimator.cancel();
        mIsFasterSignatureActive = false;
        mFasterSignatureProgress = 1f;
        if (mStaggeredZoomAnimator != null) mStaggeredZoomAnimator.cancel();
        mIsStaggeredZoomActive = false;
        mStaggeredOutKeys.clear();
        mStaggeredZoomProgress = 1f;
        if (mShiftRippleAnimator != null) mShiftRippleAnimator.cancel();
        mIsShiftRippleActive = false;
        mShiftRippleKeyMap.clear();
        mShiftRippleProgress = 1f;
        mKeySprings.clear();
        mGesturalFieldActive = false;
        mGesturalWaveActive = false;
        mGesturalFieldPointerId = -1;
        removeCallbacks(mKeySpringRunnable);
        mIsKeySpringLoopRunning = false;

        cancelAllOngoingEvents();
        mPopupKeysKeyboardCache.clear();
        mKeyPreviewChoreographer.dismissAllKeyPreviews();
        mIsInlinePopupActive = false;
        mBlurredKeysDirty = true;
        mInlinePopupMap.clear();
        mActiveInlineKey = null;
        invalidateAllKeys();
    }

    public void onHideWindow() {
        if (mEntranceAnimator != null) mEntranceAnimator.cancel();
        mEntranceAnimProgress = 1f;
        if (mLayoutSwitchAnimator != null) mLayoutSwitchAnimator.cancel();
        mMorphPairs.clear();
        mLayoutAnimProgress = 1f;
        if (mStaggeredZoomAnimator != null) mStaggeredZoomAnimator.cancel();
        mIsStaggeredZoomActive = false;
        mStaggeredOutKeys.clear();
        mStaggeredZoomProgress = 1f;
        if (mShiftRippleAnimator != null) mShiftRippleAnimator.cancel();
        mIsShiftRippleActive = false;
        mShiftRippleKeyMap.clear();
        mShiftRippleProgress = 1f;
        mKeySprings.clear();
        mGesturalFieldActive = false;
        mGesturalWaveActive = false;
        mGesturalFieldPointerId = -1;
        removeCallbacks(mKeySpringRunnable);
        mIsKeySpringLoopRunning = false;

        onDismissPopupKeysPanel();
        mKeyPreviewChoreographer.dismissAllKeyPreviews();
        mIsInlinePopupActive = false;
        mBlurredKeysDirty = true;
        mInlinePopupMap.clear();
        mActiveInlineKey = null;
        invalidateAllKeys();
        final MainKeyboardAccessibilityDelegate accessibilityDelegate = mAccessibilityDelegate;
        if (accessibilityDelegate != null
                && AccessibilityUtils.Companion.getInstance().isAccessibilityEnabled()) {
            accessibilityDelegate.onHideWindow();
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean onHoverEvent(final MotionEvent event) {
        final MainKeyboardAccessibilityDelegate accessibilityDelegate = mAccessibilityDelegate;
        if (accessibilityDelegate != null
                && AccessibilityUtils.Companion.getInstance().isTouchExplorationEnabled()) {
            return accessibilityDelegate.onHoverEvent(event);
        }
        return super.onHoverEvent(event);
    }

    public void updateShortcutKey(final boolean available) {
        final Keyboard keyboard = getKeyboard();
        if (keyboard == null) {
            return;
        }
        final Key shortcutKey = keyboard.getKey(KeyCode.VOICE_INPUT);
        if (shortcutKey == null) {
            return;
        }
        shortcutKey.setEnabled(available);
        invalidateKey(shortcutKey);
    }

    public void updateLockState(final int keyCode, final boolean locked) {
        final Keyboard keyboard = getKeyboard();
        if (keyboard == null) {
            return;
        }
        final Key lockKey = keyboard.getKey(keyCode);
        if (lockKey == null) {
            return;
        }
        lockKey.setLocked(locked);
        invalidateKey(lockKey);
    }

    // the whole language on spacebar thing could probably be simplified quite a bit
    public void startDisplayLanguageOnSpacebar(final boolean subtypeChanged,
            final int languageOnSpacebarFormatType,
            final boolean hasMultipleEnabledIMEsOrSubtypes) {
        if (subtypeChanged) {
            KeyPreviewView.clearTextCache();
        }
        mLanguageOnSpacebarFormatType = languageOnSpacebarFormatType;
        mHasMultipleEnabledIMEsOrSubtypes = hasMultipleEnabledIMEsOrSubtypes;
        final ObjectAnimator animator = mLanguageOnSpacebarFadeoutAnimator;
        if (animator == null) {
            mLanguageOnSpacebarFormatType = LanguageOnSpacebarUtils.FORMAT_TYPE_NONE;
        } else {
            if (subtypeChanged
                    && languageOnSpacebarFormatType != LanguageOnSpacebarUtils.FORMAT_TYPE_NONE) {
                setLanguageOnSpacebarAnimAlpha(Constants.Color.ALPHA_OPAQUE);
                if (animator.isStarted()) {
                    animator.cancel();
                }
                animator.start();
            } else {
                if (!animator.isStarted()) {
                    mLanguageOnSpacebarAnimAlpha = mLanguageOnSpacebarFinalAlpha;
                }
            }
        }
        invalidateKey(mSpaceKey);
    }

    @Override
    protected void onSizeChanged(final int w, final int h, final int oldw, final int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        mBlurredKeysDirty = true;
    }

    public void drawBackdropKeysDodgingRect(@NonNull final Canvas canvas,
            @NonNull final android.graphics.RectF expandRect, final float progress) {
        final Keyboard keyboard = getKeyboard();
        if (keyboard == null) return;

        final int pl = getPaddingLeft();
        final int pt = getPaddingTop();
        final float density = getResources().getDisplayMetrics().density;
        final float originX = getWidth() * 0.5f;
        final float originY = getHeight() * 0.88f;
        final float maxDist = Math.max(1f, (float) Math.hypot(getWidth() * 0.55f, getHeight()));
        final float influencePx = 110f * density;
        final float maxPushPx = 28f * density;

        for (final Key key : keyboard.getSortedKeys()) {
            if (key.isSpacer() || key.getCode() == Constants.CODE_SPACE) continue;

            final float kx = key.getX() + key.getWidth() * 0.5f + pl;
            final float ky = key.getY() + key.getHeight() * 0.5f + pt;
            final float dx = kx - originX;
            final float dy = ky - originY;
            final float dist = (float) Math.hypot(dx, dy);
            final float normDist = Math.min(1f, dist / maxDist);

            // Stagger berdasarkan jarak dari spacebar
            final float delay = normDist * 0.26f;
            final float localT = Math.max(0f, Math.min(1f, (progress - delay) / (1f - delay)));
            final float eased = 1f - (1f - localT) * (1f - localT);

            // Dorongan ekstra saat tepi kotak expand mendekati/menyentuh tombol
            final float nearX = Math.max(expandRect.left, Math.min(kx, expandRect.right));
            final float nearY = Math.max(expandRect.top, Math.min(ky, expandRect.bottom));
            final float edgeDist = (float) Math.hypot(kx - nearX, ky - nearY);
            final float prox = Math.max(0f, Math.min(1f, 1f - (edgeDist / influencePx)));

            final float dodge = eased * (0.45f + 0.55f * prox);
            final float dirX = (dist > 1f) ? (dx / dist) : 0f;
            final float dirY = (dist > 1f) ? (dy / dist) : -1f;
            final float offsetX = dirX * maxPushPx * dodge;
            final float offsetY = dirY * maxPushPx * dodge;
            final float scale = 1f - 0.14f * dodge;

            canvas.save();
            canvas.translate(offsetX, offsetY);
            canvas.scale(scale, scale, kx, ky);

            mCurrentKeyAnimOffsetX = offsetX;
            mCurrentKeyAnimOffsetY = offsetY;
            mCurrentKeyAnimScale = scale;
            onDrawKey(key, canvas, mKeySpringPaint);
            mCurrentKeyAnimOffsetX = 0f;
            mCurrentKeyAnimOffsetY = 0f;
            mCurrentKeyAnimScale = 1f;

            canvas.restore();
        }
    }

    @Override
    protected void onDraw(@NonNull final Canvas canvas) {
        syncDrawState();
        if (mIsShiftRippleActive && mShiftRippleProgress < 1f && !mIsInlinePopupActive
                && !mIsStaggeredZoomActive && mLayoutAnimProgress >= 1f && getKeyboard() != null) {
            final float t = mShiftRippleProgress;
            final float density = getResources().getDisplayMetrics().density;
            final float tailPx = 320f * density;
            final float maxDist = (float) Math.hypot(
                    Math.max(mShiftRippleOriginX, getWidth() - mShiftRippleOriginX),
                    Math.max(mShiftRippleOriginY, getHeight() - mShiftRippleOriginY)
            ) + tailPx;

            final float waveRadius = t * maxDist;
            final float maxPushPx = 6.0f * density;

            for (final Key newKey : getKeyboard().getSortedKeys()) {
                if (newKey.isSpacer()) continue;
                final float kx = newKey.getX() + newKey.getWidth() * 0.5f;
                final float ky = newKey.getY() + newKey.getHeight() * 0.5f;
                final float dx = kx - mShiftRippleOriginX;
                final float dy = ky - mShiftRippleOriginY;
                final float dist = (float) Math.hypot(dx, dy);

                // Tombol berubah ke kapital/kecil tepat saat ujung gelombang menyentuhnya
                final Key oldKey = mShiftRippleKeyMap.get(newKey);
                final Key keyToDraw = (dist <= waveRadius || oldKey == null) ? newKey : oldKey;

                float offsetX = 0f;
                float offsetY = 0f;
                float scale = 1f;

                final float passed = waveRadius - dist;
                if (passed > 0f && passed < tailPx && dist > 1f) {
                    final float localT = passed / tailPx;
                    // Decay lebih lambat + frekuensi lebih santai -> besar ke kecil turun pelan dengan overshoot halus
                    final float decay = (float) Math.exp(-3.2 * localT);
                    final float elastic = (float) Math.sin(localT * Math.PI * 1.8) * decay;
                    final float push = maxPushPx * elastic;
                    offsetX = (dx / dist) * push;
                    offsetY = (dy / dist) * push;
                    scale = 1f + 0.065f * elastic;
                }

                // Tetap gabungkan dengan spring tekan tombol (misal tombol Shift yang baru ditekan)
                final KeySpringState spring = mKeySprings.get(newKey);
                if (spring != null) {
                    scale *= spring.scale;
                    offsetX += spring.offsetX;
                    offsetY += spring.offsetY;
                }

                if (Math.abs(scale - 1f) > 0.001f || Math.abs(offsetX) > 0.1f || Math.abs(offsetY) > 0.1f) {
                    canvas.save();
                    canvas.translate(offsetX, offsetY);
                    canvas.scale(scale, scale, kx, ky);

                    mCurrentKeyAnimOffsetX = offsetX;
                    mCurrentKeyAnimOffsetY = offsetY;
                    mCurrentKeyAnimScale = scale;
                    onDrawKey(keyToDraw, canvas, mKeySpringPaint);
                    mCurrentKeyAnimOffsetX = 0f;
                    mCurrentKeyAnimOffsetY = 0f;
                    mCurrentKeyAnimScale = 1f;

                    canvas.restore();
                } else {
                    onDrawKey(keyToDraw, canvas, mKeySpringPaint);
                }
            }
            return;
        }

        if (mIsFasterSignatureActive && mFasterSignatureProgress < 1f && !mIsInlinePopupActive && getKeyboard() != null) {
            final float viewHeight = Math.max(1f, getHeight());
            final float maxRowDelay = 0.28f;
            final float localWindow = 1f - maxRowDelay;
            for (final Key key : getKeyboard().getSortedKeys()) {
                if (key.isSpacer()) continue;
                final float kx = key.getX() + key.getWidth() * 0.5f;
                final float ky = key.getY() + key.getHeight() * 0.5f;
                final float rowFromTop = Math.max(0f, Math.min(1f, ky / viewHeight));
                final float delay = rowFromTop * maxRowDelay;
                final float localP = Math.max(0f, Math.min(1f, (mFasterSignatureProgress - delay) / localWindow));
                if (localP <= 0f) continue;

                final float scale = Math.max(0f, evalFasterSignatureSpring(localP));
                if (scale <= 0.005f) continue;

                canvas.save();
                canvas.scale(scale, scale, kx, ky);

                mCurrentKeyAnimOffsetX = 0f;
                mCurrentKeyAnimOffsetY = 0f;
                mCurrentKeyAnimScale = scale;
                onDrawKey(key, canvas, mKeySpringPaint);
                mCurrentKeyAnimScale = 1f;

                canvas.restore();
            }
            return;
        }

        if (mIsStaggeredZoomActive && mStaggeredZoomProgress < 1f && !mIsInlinePopupActive && getKeyboard() != null) {
            final float t = mStaggeredZoomProgress;
            final float cx = getWidth() * 0.5f;
            final float cy = getHeight() * 0.5f;
            final float maxDist = Math.max(1f, (float) Math.hypot(cx, cy));
            final boolean canBlur = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                    && canvas.isHardwareAccelerated();
            final float maxMotionBlurPx = android.util.TypedValue.applyDimension(
                    android.util.TypedValue.COMPLEX_UNIT_DIP, 6.5f, getResources().getDisplayMetrics());

            // 1. Outgoing keys: staggered zoom out + stretch (tanpa shear pada spacebar) + motion blur
            if (t < 0.50f && !mStaggeredOutKeys.isEmpty()) {
                final float outPhase = Math.min(1f, t / 0.50f);
                final float outBlurPx = maxMotionBlurPx * (float) Math.sin(outPhase * Math.PI);
                final Canvas targetCanvas;
                if (canBlur) {
                    if (mStaggeredOutRenderNode == null) {
                        mStaggeredOutRenderNode = new android.graphics.RenderNode("StaggeredZoomOut");
                    }
                    mStaggeredOutRenderNode.setPosition(0, 0, getWidth(), getHeight());
                    mStaggeredOutRenderNode.setRenderEffect(outBlurPx > 0.5f
                            ? android.graphics.RenderEffect.createBlurEffect(outBlurPx, outBlurPx, android.graphics.Shader.TileMode.DECAL)
                            : null);
                    targetCanvas = mStaggeredOutRenderNode.beginRecording();
                } else {
                    targetCanvas = canvas;
                }

                for (final Key key : mStaggeredOutKeys) {
                    final float kx = key.getX() + key.getWidth() * 0.5f;
                    final float ky = key.getY() + key.getHeight() * 0.5f;
                    final float dist = (float) Math.hypot(kx - cx, ky - cy);
                    final float normDist = Math.min(1f, dist / maxDist);

                    final float delay = normDist * 0.14f;
                    final float localT = Math.max(0f, Math.min(1f, (t - delay) / 0.34f));
                    if (localT >= 1f) continue;

                    final float easeIn = localT * localT;
                    final boolean isWideKey = key.getCode() == Constants.CODE_SPACE || key.getWidth() > key.getHeight() * 2.2f;
                    final float pullX = isWideKey ? 0f : (cx - kx) * easeIn * 0.42f;
                    final float pullY = (cy - ky) * easeIn * 0.42f;
                    final float baseScale = 1f - 0.55f * easeIn;
                    final float stretchWave = (float) Math.sin(localT * Math.PI);
                    final int alpha = Math.max(0, Math.min(255, Math.round((1f - easeIn) * 255f)));
                    if (alpha <= 2) continue;

                    int layer = -1;
                    if (alpha < 252) {
                        layer = targetCanvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), alpha);
                    }
                    targetCanvas.save();
                    targetCanvas.translate(kx + pullX, ky + pullY);
                    if (isWideKey) {
                        // Spacebar / tombol lebar: stretch vertikal lurus tanpa rotasi agar tidak miring
                        targetCanvas.scale(baseScale * (1f - 0.12f * stretchWave), baseScale * (1f + 0.24f * stretchWave));
                    } else if (dist > 1f) {
                        final float sx = baseScale * (1f + 0.32f * stretchWave);
                        final float sy = baseScale * (1f - 0.16f * stretchWave);
                        final float angleDeg = (float) Math.toDegrees(Math.atan2(cy - ky, cx - kx));
                        targetCanvas.rotate(angleDeg);
                        targetCanvas.scale(sx, sy);
                        targetCanvas.rotate(-angleDeg);
                    } else {
                        targetCanvas.scale(baseScale, baseScale);
                    }
                    targetCanvas.translate(-kx, -ky);

                    mCurrentKeyAnimOffsetX = pullX;
                    mCurrentKeyAnimOffsetY = pullY;
                    mCurrentKeyAnimScale = baseScale;
                    onDrawKey(key, targetCanvas, mKeySpringPaint);
                    mCurrentKeyAnimOffsetX = 0f;
                    mCurrentKeyAnimOffsetY = 0f;
                    mCurrentKeyAnimScale = 1f;

                    targetCanvas.restore();
                    if (layer != -1) targetCanvas.restoreToCount(layer);
                }

                if (canBlur) {
                    mStaggeredOutRenderNode.endRecording();
                    canvas.drawRenderNode(mStaggeredOutRenderNode);
                }
            }

            // 2. Incoming keys: radial staggered drop/zoom + motion blur yang mereda saat mendarat
            if (t > 0.30f) {
                final float inPhase = Math.max(0f, Math.min(1f, (t - 0.30f) / 0.70f));
                final float inBlurPx = maxMotionBlurPx * (1f - inPhase) * (1f - inPhase);
                final Canvas targetCanvas;
                if (canBlur) {
                    if (mStaggeredInRenderNode == null) {
                        mStaggeredInRenderNode = new android.graphics.RenderNode("StaggeredZoomIn");
                    }
                    mStaggeredInRenderNode.setPosition(0, 0, getWidth(), getHeight());
                    mStaggeredInRenderNode.setRenderEffect(inBlurPx > 0.5f
                            ? android.graphics.RenderEffect.createBlurEffect(inBlurPx, inBlurPx, android.graphics.Shader.TileMode.DECAL)
                            : null);
                    targetCanvas = mStaggeredInRenderNode.beginRecording();
                } else {
                    targetCanvas = canvas;
                }

                for (final Key key : getKeyboard().getSortedKeys()) {
                    if (key.isSpacer()) continue;
                    final float kx = key.getX() + key.getWidth() * 0.5f;
                    final float ky = key.getY() + key.getHeight() * 0.5f;
                    final float dist = (float) Math.hypot(kx - cx, ky - cy);
                    final float normDist = Math.min(1f, dist / maxDist);

                    final float delay = 0.30f + normDist * 0.24f;
                    final float localT = Math.max(0f, Math.min(1f, (t - delay) / 0.46f));
                    if (localT <= 0f) continue;

                    final float eased = mStaggeredInOvershoot.getInterpolation(localT);
                    final float inv = 1f - eased;
                    final boolean isWideKey = key.getCode() == Constants.CODE_SPACE || key.getWidth() > key.getHeight() * 2.2f;
                    final float offsetX = isWideKey ? 0f : (kx - cx) * 0.34f * inv;
                    final float offsetY = (ky - cy) * 0.34f * inv;
                    final float scale = 1f + 0.30f * inv;
                    final int alpha = Math.max(0, Math.min(255, Math.round(Math.min(1f, localT / 0.35f) * 255f)));
                    if (alpha <= 2) continue;

                    int layer = -1;
                    if (alpha < 252) {
                        layer = targetCanvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), alpha);
                    }
                    targetCanvas.save();
                    targetCanvas.translate(offsetX, offsetY);
                    targetCanvas.scale(scale, scale, kx, ky);

                    mCurrentKeyAnimOffsetX = offsetX;
                    mCurrentKeyAnimOffsetY = offsetY;
                    mCurrentKeyAnimScale = scale;
                    onDrawKey(key, targetCanvas, mKeySpringPaint);
                    mCurrentKeyAnimOffsetX = 0f;
                    mCurrentKeyAnimOffsetY = 0f;
                    mCurrentKeyAnimScale = 1f;

                    targetCanvas.restore();
                    if (layer != -1) targetCanvas.restoreToCount(layer);
                }

                if (canBlur) {
                    mStaggeredInRenderNode.endRecording();
                    canvas.drawRenderNode(mStaggeredInRenderNode);
                }
            }
            return;
        }

        if (mLayoutAnimProgress < 1f && !mMorphPairs.isEmpty() && !mIsInlinePopupActive) {
            float t = mLayoutAnimProgress;
            float gooeyFactor = (float) Math.sin(t * Math.PI);

            for (MorphPair pair : mMorphPairs) {
                if (!pair.isGooeyMorph && !pair.isSlideMorph && pair.newKey != null && !pair.newKey.isSpacer()) {
                    final int keyDrawX = pair.newKey.getDrawX() + getPaddingLeft();
                    final int keyDrawY = pair.newKey.getY() + getPaddingTop();
                    canvas.translate(keyDrawX, keyDrawY);
                    final Drawable bg = pair.newKey.selectBackgroundDrawable(
                            mKeyBackground, mFunctionalKeyBackground, mSpacebarBackground, mActionKeyBackground);
                    super.onDrawKeyBackground(pair.newKey, canvas, bg);
                    canvas.translate(-keyDrawX, -keyDrawY);
                }
            }

            boolean useLiquidGlassMorph = isWallpaperLiquidGlassActive() && canvas.isHardwareAccelerated();
            if (useLiquidGlassMorph) {
                float[] frameOffset = new float[2];
                getFrameOffset(frameOffset);
                boolean isSquircle = helium314.keyboard.keyboard.KeyboardTheme.STYLE_SQUIRCLE.equals(helium314.keyboard.latin.settings.Settings.getValues().mColors.getThemeStyle());

                for (MorphPair pair : mMorphPairs) {
                    if (pair.isSlideMorph || pair.isGooeyMorph) {
                        float left = pair.startRect.left + (pair.endRect.left - pair.startRect.left) * t;
                        float top = pair.startRect.top + (pair.endRect.top - pair.startRect.top) * t;
                        float right = pair.startRect.right + (pair.endRect.right - pair.startRect.right) * t;
                        float bottom = pair.startRect.bottom + (pair.endRect.bottom - pair.startRect.bottom) * t;
                        float r = pair.startRadius + (pair.endRadius - pair.startRadius) * t;

                        mTempMorphRect.set(left, top, right, bottom);
                        float originX = frameOffset[0] + left;
                        float originY = frameOffset[1] + top;
                        boolean isFunctional = pair.targetKey != null && (pair.targetKey.hasFunctionalBackground() || pair.targetKey.hasActionKeyBackground());

                        mLiquidGlassRenderer.drawLiquidGlassRect(canvas, mTempMorphRect, originX, originY, r, isSquircle, false, isFunctional, 1f, 1f);
                    }
                }
            } else {
                boolean hasSlideMorph = false;
                boolean hasGooeyMorph = false;
                for (MorphPair pair : mMorphPairs) {
                    if (pair.isSlideMorph) hasSlideMorph = true;
                    if (pair.isGooeyMorph) hasGooeyMorph = true;
                }

                if (hasSlideMorph) {
                    for (MorphPair pair : mMorphPairs) {
                        if (pair.isSlideMorph && (pair.startAlpha > 0.01f || pair.endAlpha > 0.01f)) {
                            float left = pair.startRect.left + (pair.endRect.left - pair.startRect.left) * t;
                            float top = pair.startRect.top + (pair.endRect.top - pair.startRect.top) * t;
                            float right = pair.startRect.right + (pair.endRect.right - pair.startRect.right) * t;
                            float bottom = pair.startRect.bottom + (pair.endRect.bottom - pair.startRect.bottom) * t;
                            float r = pair.startRadius + (pair.endRadius - pair.startRadius) * t;

                            int cr = Math.round(android.graphics.Color.red(pair.startRgb) + (android.graphics.Color.red(pair.endRgb) - android.graphics.Color.red(pair.startRgb)) * t);
                            int cg = Math.round(android.graphics.Color.green(pair.startRgb) + (android.graphics.Color.green(pair.endRgb) - android.graphics.Color.green(pair.startRgb)) * t);
                            int cb = Math.round(android.graphics.Color.blue(pair.startRgb) + (android.graphics.Color.blue(pair.endRgb) - android.graphics.Color.blue(pair.startRgb)) * t);
                            float interpA = pair.startAlpha + (pair.endAlpha - pair.startAlpha) * t;
                            mMorphShapePaint.setColor(android.graphics.Color.argb(Math.round(interpA * 255f), cr, cg, cb));

                            mTempMorphRect.set(left, top, right, bottom);
                            if (helium314.keyboard.keyboard.KeyboardTheme.STYLE_SQUIRCLE.equals(helium314.keyboard.latin.settings.Settings.getValues().mColors.getThemeStyle())) {
                                float tlR = (isConcentricTopLeftKey(pair.targetKey) || isConcentricTopLeftKey(pair.oldKey)) ? getConcentricTopCornerRadiusPx() : r;
                                float trR = (isConcentricTopRightKey(pair.targetKey) || isConcentricTopRightKey(pair.oldKey)) ? getConcentricTopCornerRadiusPx() : r;
                                helium314.keyboard.latin.common.SquircleKeyDrawable.buildSquirclePath(mTempMorphPath,
                                        mTempMorphRect.left, mTempMorphRect.top, mTempMorphRect.right, mTempMorphRect.bottom,
                                        tlR, trR, r, r, helium314.keyboard.latin.common.SquircleKeyDrawable.DEFAULT_SMOOTHING);
                                canvas.drawPath(mTempMorphPath, mMorphShapePaint);
                            } else {
                                canvas.drawRoundRect(mTempMorphRect, r, r, mMorphShapePaint);
                            }
                        }
                    }
                }

                if (hasGooeyMorph && mMorphFillAlpha > 0.01f) {
                    float keyFillAlpha = mMorphFillAlpha;

                    boolean canUseRenderNode = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated();
                    if (canUseRenderNode) {
                        if (mGooeyRenderNode == null) {
                            mGooeyRenderNode = new android.graphics.RenderNode("KeyGooeyMorph");
                            mGooeyShader = new android.graphics.RuntimeShader(
                                "uniform shader content;\n" +
                                "uniform float u_strength;\n" +
                                "uniform float u_fillAlpha;\n" +
                                "half4 main(float2 fragCoord) {\n" +
                                "    half4 c = content.eval(fragCoord);\n" +
                                "    if (u_strength <= 0.01) return half4(c.rgb * u_fillAlpha, c.a * u_fillAlpha);\n" +
                                "    float a = smoothstep(0.24, 0.44, float(c.a));\n" +
                                "    if (a <= 0.001) return half4(0.0);\n" +
                                "    float rim = smoothstep(0.24, 0.35, float(c.a)) * (1.0 - smoothstep(0.35, 0.52, float(c.a)));\n" +
                                "    half3 baseRgb = (c.a > 0.001) ? (c.rgb / c.a) : half3(0.5);\n" +
                                "    half3 outRgb = clamp(baseRgb + half3(rim * 0.06 * u_strength), 0.0, 1.0);\n" +
                                "    half outAlpha = half(a * u_fillAlpha);\n" +
                                "    return half4(outRgb * outAlpha, outAlpha);\n" +
                                "}"
                            );
                        }
                        mGooeyRenderNode.setPosition(0, 0, getWidth(), getHeight());

                        float blurPx = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, 6.2f * gooeyFactor, getResources().getDisplayMetrics());

                        mGooeyRenderNode.setAlpha(1f);
                        mGooeyShader.setFloatUniform("u_fillAlpha", keyFillAlpha);
                        if (blurPx > 0.5f) {
                            mGooeyShader.setFloatUniform("u_strength", gooeyFactor);
                            android.graphics.RenderEffect blur = android.graphics.RenderEffect.createBlurEffect(
                                    blurPx, blurPx, android.graphics.Shader.TileMode.CLAMP);
                            android.graphics.RenderEffect gooey = android.graphics.RenderEffect.createRuntimeShaderEffect(
                                    mGooeyShader, "content");
                            mGooeyRenderNode.setRenderEffect(android.graphics.RenderEffect.createChainEffect(gooey, blur));
                        } else {
                            mGooeyShader.setFloatUniform("u_strength", 0f);
                            mGooeyRenderNode.setRenderEffect(
                                    android.graphics.RenderEffect.createRuntimeShaderEffect(mGooeyShader, "content"));
                        }

                        final android.graphics.RecordingCanvas rc = mGooeyRenderNode.beginRecording();
                        for (MorphPair pair : mMorphPairs) {
                            if (pair.isGooeyMorph && Math.max(pair.startAlpha, pair.endAlpha) > 0.01f) {
                                int cr = Math.round(android.graphics.Color.red(pair.startRgb) + (android.graphics.Color.red(pair.endRgb) - android.graphics.Color.red(pair.startRgb)) * t);
                                int cg = Math.round(android.graphics.Color.green(pair.startRgb) + (android.graphics.Color.green(pair.endRgb) - android.graphics.Color.green(pair.startRgb)) * t);
                                int cb = Math.round(android.graphics.Color.blue(pair.startRgb) + (android.graphics.Color.blue(pair.endRgb) - android.graphics.Color.blue(pair.startRgb)) * t);
                                mMorphShapePaint.setColor(android.graphics.Color.rgb(cr, cg, cb));

                                float left = pair.startRect.left + (pair.endRect.left - pair.startRect.left) * t;
                                float top = pair.startRect.top + (pair.endRect.top - pair.startRect.top) * t;
                                float right = pair.startRect.right + (pair.endRect.right - pair.startRect.right) * t;
                                float bottom = pair.startRect.bottom + (pair.endRect.bottom - pair.startRect.bottom) * t;
                                float r = pair.startRadius + (pair.endRadius - pair.startRadius) * t;

                                mTempMorphRect.set(left, top, right, bottom);
                                if (helium314.keyboard.keyboard.KeyboardTheme.STYLE_SQUIRCLE.equals(helium314.keyboard.latin.settings.Settings.getValues().mColors.getThemeStyle())) {
                                    float tlR = (isConcentricTopLeftKey(pair.targetKey) || isConcentricTopLeftKey(pair.oldKey)) ? getConcentricTopCornerRadiusPx() : r;
                                    float trR = (isConcentricTopRightKey(pair.targetKey) || isConcentricTopRightKey(pair.oldKey)) ? getConcentricTopCornerRadiusPx() : r;
                                    helium314.keyboard.latin.common.SquircleKeyDrawable.buildSquirclePath(mTempMorphPath,
                                            mTempMorphRect.left, mTempMorphRect.top, mTempMorphRect.right, mTempMorphRect.bottom,
                                            tlR, trR, r, r, helium314.keyboard.latin.common.SquircleKeyDrawable.DEFAULT_SMOOTHING);
                                    rc.drawPath(mTempMorphPath, mMorphShapePaint);
                                } else {
                                    rc.drawRoundRect(mTempMorphRect, r, r, mMorphShapePaint);
                                }
                            }
                        }
                        mGooeyRenderNode.endRecording();
                        canvas.drawRenderNode(mGooeyRenderNode);
                    } else {
                        int layer = canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(keyFillAlpha * 255f));
                        for (MorphPair pair : mMorphPairs) {
                            if (pair.isGooeyMorph && Math.max(pair.startAlpha, pair.endAlpha) > 0.01f) {
                                int cr = Math.round(android.graphics.Color.red(pair.startRgb) + (android.graphics.Color.red(pair.endRgb) - android.graphics.Color.red(pair.startRgb)) * t);
                                int cg = Math.round(android.graphics.Color.green(pair.startRgb) + (android.graphics.Color.green(pair.endRgb) - android.graphics.Color.green(pair.startRgb)) * t);
                                int cb = Math.round(android.graphics.Color.blue(pair.startRgb) + (android.graphics.Color.blue(pair.endRgb) - android.graphics.Color.blue(pair.startRgb)) * t);
                                mMorphShapePaint.setColor(android.graphics.Color.rgb(cr, cg, cb));

                                float left = pair.startRect.left + (pair.endRect.left - pair.startRect.left) * t;
                                float top = pair.startRect.top + (pair.endRect.top - pair.startRect.top) * t;
                                float right = pair.startRect.right + (pair.endRect.right - pair.startRect.right) * t;
                                float bottom = pair.startRect.bottom + (pair.endRect.bottom - pair.startRect.bottom) * t;
                                float r = pair.startRadius + (pair.endRadius - pair.startRadius) * t;

                                mTempMorphRect.set(left, top, right, bottom);
                                if (helium314.keyboard.keyboard.KeyboardTheme.STYLE_SQUIRCLE.equals(helium314.keyboard.latin.settings.Settings.getValues().mColors.getThemeStyle())) {
                                    helium314.keyboard.latin.common.SquircleKeyDrawable.buildSquirclePath(mTempMorphPath,
                                            mTempMorphRect.left, mTempMorphRect.top, mTempMorphRect.right, mTempMorphRect.bottom,
                                            r, helium314.keyboard.latin.common.SquircleKeyDrawable.DEFAULT_SMOOTHING);
                                    canvas.drawPath(mTempMorphPath, mMorphShapePaint);
                                } else {
                                    canvas.drawRoundRect(mTempMorphRect, r, r, mMorphShapePaint);
                                }
                            }
                        }
                        canvas.restoreToCount(layer);
                    }
                }
            }

            float maxLabelBlurPx = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, 5.0f, getResources().getDisplayMetrics());

            if (t < 0.50f) {
                float outProgress = Math.min(1f, t / 0.50f);
                float outAlpha = 1f - outProgress;
                float outBlurPx = maxLabelBlurPx * outProgress;

                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && canvas.isHardwareAccelerated()) {
                    if (mOutLabelsRenderNode == null) mOutLabelsRenderNode = new android.graphics.RenderNode("MorphOutLabels");
                    mOutLabelsRenderNode.setPosition(0, 0, getWidth(), getHeight());
                    mOutLabelsRenderNode.setAlpha(outAlpha);
                    mOutLabelsRenderNode.setRenderEffect(outBlurPx > 0.5f ? android.graphics.RenderEffect.createBlurEffect(outBlurPx, outBlurPx, android.graphics.Shader.TileMode.DECAL) : null);

                    final android.graphics.RecordingCanvas rc = mOutLabelsRenderNode.beginRecording();
                    for (MorphPair pair : mMorphPairs) {
                        if (pair.oldKey != null) {
                            float dx = (pair.endRect.centerX() - pair.startRect.centerX()) * t * 0.5f;
                            float dy = (pair.endRect.centerY() - pair.startRect.centerY()) * t * 0.5f;
                            rc.save();
                            rc.translate(dx, dy);
                            onDrawKey(pair.oldKey, rc, mMorphShapePaint);
                            rc.restore();
                        }
                    }
                    mOutLabelsRenderNode.endRecording();
                    canvas.drawRenderNode(mOutLabelsRenderNode);
                } else {
                    int saveCount;
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                        saveCount = canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), (int)(255 * outAlpha));
                    } else {
                        saveCount = canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), (int)(255 * outAlpha), Canvas.ALL_SAVE_FLAG);
                    }
                    for (MorphPair pair : mMorphPairs) {
                        if (pair.oldKey != null) {
                            float dx = (pair.endRect.centerX() - pair.startRect.centerX()) * t * 0.5f;
                            float dy = (pair.endRect.centerY() - pair.startRect.centerY()) * t * 0.5f;
                            canvas.save();
                            canvas.translate(dx, dy);
                            onDrawKey(pair.oldKey, canvas, mMorphShapePaint);
                            canvas.restore();
                        }
                    }
                    canvas.restoreToCount(saveCount);
                }
            }

            if (t > 0.30f) {
                float inProgress = Math.max(0f, Math.min(1f, (t - 0.30f) / 0.70f));
                float inAlpha = inProgress;
                float inBlurPx = maxLabelBlurPx * (1f - inProgress);

                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && canvas.isHardwareAccelerated()) {
                    if (mInLabelsRenderNode == null) mInLabelsRenderNode = new android.graphics.RenderNode("MorphInLabels");
                    mInLabelsRenderNode.setPosition(0, 0, getWidth(), getHeight());
                    mInLabelsRenderNode.setAlpha(inAlpha);
                    mInLabelsRenderNode.setRenderEffect(inBlurPx > 0.5f ? android.graphics.RenderEffect.createBlurEffect(inBlurPx, inBlurPx, android.graphics.Shader.TileMode.DECAL) : null);

                    final android.graphics.RecordingCanvas rc = mInLabelsRenderNode.beginRecording();
                    for (MorphPair pair : mMorphPairs) {
                        if (pair.newKey != null) {
                            float dx = (pair.startRect.centerX() - pair.endRect.centerX()) * (1f - t) * 0.5f;
                            float dy = (pair.startRect.centerY() - pair.endRect.centerY()) * (1f - t) * 0.5f;
                            rc.save();
                            rc.translate(dx, dy);
                            onDrawKey(pair.newKey, rc, mMorphShapePaint);
                            rc.restore();
                        }
                    }
                    mInLabelsRenderNode.endRecording();
                    canvas.drawRenderNode(mInLabelsRenderNode);
                } else {
                    int saveCount;
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                        saveCount = canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), (int)(255 * inAlpha));
                    } else {
                        saveCount = canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), (int)(255 * inAlpha), Canvas.ALL_SAVE_FLAG);
                    }
                    for (MorphPair pair : mMorphPairs) {
                        if (pair.newKey != null) {
                            float dx = (pair.startRect.centerX() - pair.endRect.centerX()) * (1f - t) * 0.5f;
                            float dy = (pair.startRect.centerY() - pair.endRect.centerY()) * (1f - t) * 0.5f;
                            canvas.save();
                            canvas.translate(dx, dy);
                            onDrawKey(pair.newKey, canvas, mMorphShapePaint);
                            canvas.restore();
                        }
                    }
                    canvas.restoreToCount(saveCount);
                }
            }
            return;
        }

        if (mIsInlinePopupActive && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && canvas.isHardwareAccelerated()) {
            if (mBlurredKeysDirty || mBlurredKeysRenderNode == null ||
                mBlurredKeysRenderNode.getWidth() != getWidth() || mBlurredKeysRenderNode.getHeight() != getHeight()) {
                if (mBlurredKeysRenderNode == null) {
                    mBlurredKeysRenderNode = new android.graphics.RenderNode("BlurredKeys");
                }
                mBlurredKeysRenderNode.setPosition(0, 0, getWidth(), getHeight());
                final float blurPx = android.util.TypedValue.applyDimension(
                        android.util.TypedValue.COMPLEX_UNIT_DIP, 6f, getResources().getDisplayMetrics());
                mBlurredKeysRenderNode.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(
                        blurPx, blurPx, android.graphics.Shader.TileMode.DECAL));
                mBlurredKeysRenderNode.setAlpha(0.55f);

                final android.graphics.RecordingCanvas rc = mBlurredKeysRenderNode.beginRecording();
                final Keyboard keyboard = getKeyboard();
                if (keyboard != null) {
                    for (final Key key : keyboard.getSortedKeys()) {
                        if (!mInlinePopupMap.containsKey(key)) {
                            onDrawKey(key, rc, mInlinePopupPaint);
                        }
                    }
                }
                mBlurredKeysRenderNode.endRecording();
                mBlurredKeysDirty = false;
            }
            canvas.drawRenderNode(mBlurredKeysRenderNode);

            final Keyboard keyboard = getKeyboard();
            if (keyboard != null) {
                for (final Key key : mInlinePopupMap.keySet()) {
                    onDrawKey(key, canvas, mInlinePopupPaint);
                }
            }
            return;
        }

        if (mEntranceAnimProgress < 1f && !mIsInlinePopupActive && mLayoutAnimProgress >= 1f && getKeyboard() != null) {
            final float viewHeight = Math.max(1f, getHeight());
            final float startOffsetY = android.util.TypedValue.applyDimension(
                    android.util.TypedValue.COMPLEX_UNIT_DIP, 56f, getResources().getDisplayMetrics());
            final float maxRowDelay = 0.18f;
            final float localWindow = 1f - maxRowDelay;
            for (final Key key : getKeyboard().getSortedKeys()) {
                if (key.isSpacer()) continue;
                final float kx = key.getX() + key.getWidth() * 0.5f;
                final float ky = key.getY() + key.getHeight() * 0.5f;
                final float rowFromTop = Math.max(0f, Math.min(1f, 0.20f + 0.80f * (ky / viewHeight)));
                final float delay = rowFromTop * maxRowDelay;
                final float localP = Math.max(0f, Math.min(1f, (mEntranceAnimProgress - delay) / localWindow));
                final float eased = evalEntranceSpring(localP);
                final float translateY = startOffsetY * (1f - eased);
                final float entranceScale = 0.92f + 0.08f * eased;

                final KeySpringState state = mKeySprings.get(key);
                final float totalScale = entranceScale * (state != null ? state.scale : 1f);
                final float totalOffsetX = (state != null ? state.offsetX : 0f);
                final float totalOffsetY = translateY + (state != null ? state.offsetY : 0f);

                canvas.save();
                canvas.translate(totalOffsetX, totalOffsetY);
                if (Math.abs(totalScale - 1f) > 0.001f) {
                    canvas.scale(totalScale, totalScale, kx, ky);
                }

                mCurrentKeyAnimOffsetX = totalOffsetX;
                mCurrentKeyAnimOffsetY = totalOffsetY;
                mCurrentKeyAnimScale = totalScale;
                onDrawKey(key, canvas, mKeySpringPaint);
                mCurrentKeyAnimOffsetX = 0f;
                mCurrentKeyAnimOffsetY = 0f;
                mCurrentKeyAnimScale = 1f;

                canvas.restore();
            }
            return;
        }

        if (!mKeySprings.isEmpty() && !mIsInlinePopupActive && mLayoutAnimProgress >= 1f && getKeyboard() != null) {
            final float maxPullPx = android.util.TypedValue.applyDimension(
                    android.util.TypedValue.COMPLEX_UNIT_DIP, 14f, getResources().getDisplayMetrics());
            for (final Key key : getKeyboard().getSortedKeys()) {
                final KeySpringState state = mKeySprings.get(key);
                if (state != null && (Math.abs(state.scale - 1f) > 0.001f
                        || Math.abs(state.offsetX) > 0.1f || Math.abs(state.offsetY) > 0.1f)) {
                    final float kx = key.getX() + key.getWidth() * 0.5f;
                    final float ky = key.getY() + key.getHeight() * 0.5f;
                    final float pullDist = (float) Math.hypot(state.offsetX, state.offsetY);
                    canvas.save();
                    if (pullDist > 0.5f) {
                        final float angleDeg = (float) Math.toDegrees(Math.atan2(state.offsetY, state.offsetX));
                        final float stretch = Math.min(0.14f, (pullDist / Math.max(1f, maxPullPx)) * 0.14f);
                        final float sx = state.scale * (1f + stretch);
                        final float sy = state.scale * (1f - stretch * 0.45f);
                        canvas.translate(kx + state.offsetX, ky + state.offsetY);
                        canvas.rotate(angleDeg);
                        canvas.scale(sx, sy);
                        canvas.rotate(-angleDeg);
                        canvas.translate(-kx, -ky);
                    } else {
                        canvas.translate(state.offsetX, state.offsetY);
                        canvas.scale(state.scale, state.scale, kx, ky);
                    }

                    mCurrentKeyAnimOffsetX = state.offsetX;
                    mCurrentKeyAnimOffsetY = state.offsetY;
                    mCurrentKeyAnimScale = state.scale;
                    onDrawKey(key, canvas, mKeySpringPaint);
                    mCurrentKeyAnimOffsetX = 0f;
                    mCurrentKeyAnimOffsetY = 0f;
                    mCurrentKeyAnimScale = 1f;

                    canvas.restore();
                } else {
                    onDrawKey(key, canvas, mKeySpringPaint);
                }
            }
            return;
        }

        super.onDraw(canvas);
    }

    @Override
    protected void onDrawKeyBackground(@NonNull final Key key, @NonNull final Canvas canvas,
            @NonNull final Drawable background) {
        if (mLayoutAnimProgress < 1f && !mMorphPairs.isEmpty()) {
            return;
        }
        if (mIsInlinePopupActive) {
            if (mInlinePopupMap.containsKey(key)) {
                if (key == mActiveInlineKey) {
                    final int[] state = background.getState();
                    background.setState(new int[] { android.R.attr.state_pressed, android.R.attr.state_enabled });
                    super.onDrawKeyBackground(key, canvas, background);
                    background.setState(state);
                    return;
                }
            } else {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && canvas.isHardwareAccelerated()) {
                    super.onDrawKeyBackground(key, canvas, background);
                    return;
                }
                int saveCount;
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                    saveCount = canvas.saveLayerAlpha(0, 0, key.getWidth(), key.getHeight(), 90);
                } else {
                    saveCount = canvas.saveLayerAlpha(0, 0, key.getWidth(), key.getHeight(), 90, Canvas.ALL_SAVE_FLAG);
                }
                super.onDrawKeyBackground(key, canvas, background);
                canvas.restoreToCount(saveCount);
                return;
            }
        }
        super.onDrawKeyBackground(key, canvas, background);
    }

    @Override
    protected void onDrawKeyTopVisuals(@NonNull final Key key, @NonNull final Canvas canvas,
            @NonNull final Paint paint, @NonNull final KeyDrawParams params) {
        if (mIsInlinePopupActive) {
            if (mInlinePopupMap.containsKey(key)) {
                final PopupKeySpec spec = mInlinePopupMap.get(key);
                final int keyWidth = key.getDrawWidth();
                final int keyHeight = key.getHeight();
                final float centerX = keyWidth * 0.5f;
                final float centerY = keyHeight * 0.5f;

                if (spec.mIconName != null) {
                    final Keyboard keyboard = getKeyboard();
                    if (keyboard != null) {
                        Drawable icon = keyboard.mIconsSet.getIconDrawable(spec.mIconName);
                        if (icon != null) {
                            int iconWidth = (int) (Math.min(icon.getIntrinsicWidth(), keyWidth));
                            int iconHeight = (int) (icon.getIntrinsicHeight());
                            int iconX = (keyWidth - iconWidth) / 2;
                            int iconY = (keyHeight - iconHeight) / 2;
                            Settings.getValues().mColors.setColor(icon, ColorType.KEY_TEXT);
                            icon.setBounds(0, 0, iconWidth, iconHeight);
                            canvas.translate(iconX, iconY);
                            icon.draw(canvas);
                            canvas.translate(-iconX, -iconY);
                        }
                    }
                } else if (spec.mLabel != null) {
                    paint.setTypeface(KeyboardTypeface.resolve(spec.mLabel, key.selectTypeface(params)));
                    paint.setTextSize(key.selectTextSize(params) * mFontSizeMultiplier);
                    final float labelCharHeight = TypefaceUtils.getReferenceCharHeight(paint);
                    float labelBaseline = centerY + labelCharHeight / 2.0f;
                    paint.setTextAlign(Paint.Align.CENTER);
                    paint.setColor(key.selectTextColor(params));
                    paint.clearShadowLayer();
                    canvas.drawText(spec.mLabel, 0, spec.mLabel.length(), centerX, labelBaseline, paint);
                }
                return;
            } else {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && canvas.isHardwareAccelerated()) {
                    super.onDrawKeyTopVisuals(key, canvas, paint, params);
                    return;
                }
                int saveCount;
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                    saveCount = canvas.saveLayerAlpha(0, 0, key.getWidth(), key.getHeight(), 90);
                } else {
                    saveCount = canvas.saveLayerAlpha(0, 0, key.getWidth(), key.getHeight(), 90, Canvas.ALL_SAVE_FLAG);
                }
                super.onDrawKeyTopVisuals(key, canvas, paint, params);
                canvas.restoreToCount(saveCount);
                return;
            }
        }

        if (key.altCodeWhileTyping() && key.isEnabled()) {
            params.mAnimAlpha = Constants.Color.ALPHA_OPAQUE;
        }
        super.onDrawKeyTopVisuals(key, canvas, paint, params);
        final int code = key.getCode();
        if (code == Constants.CODE_SPACE) {
            // If input language are explicitly selected.
            if (mLanguageOnSpacebarFormatType != LanguageOnSpacebarUtils.FORMAT_TYPE_NONE) {
                drawLanguageOnSpacebar(key, canvas, paint);
            }
            // Whether space key needs to show the "..." popup hint for special purposes
            if (key.isLongPressEnabled() && mHasMultipleEnabledIMEsOrSubtypes && Settings.getValues().mSpaceForLangChange) {
                drawKeyPopupHint(key, canvas, paint, params);
            }
        } else if (code == KeyCode.LANGUAGE_SWITCH) {
            drawKeyPopupHint(key, canvas, paint, params);
        }
    }

    private boolean fitsTextIntoWidth(final int width, final String text, final Paint paint) {
        final int maxTextWidth = width - mLanguageOnSpacebarHorizontalMargin * 2;
        paint.setTextScaleX(1.0f);
        final float textWidth = TypefaceUtils.getStringWidth(text, paint);
        if (textWidth < width) {
            return true;
        }

        final float scaleX = maxTextWidth / textWidth;
        if (scaleX < MINIMUM_XSCALE_OF_LANGUAGE_NAME) {
            return false;
        }

        paint.setTextScaleX(scaleX);
        return TypefaceUtils.getStringWidth(text, paint) < maxTextWidth;
    }

    // Layout language name on spacebar.
    private String layoutLanguageOnSpacebar(final Paint paint,
            final RichInputMethodSubtype subtype, final int width) {
        // Choose appropriate language name to fit into the width.

        final List<Locale> secondaryLocales = Settings.getValues().mSecondaryLocales;
        // avoid showing same language twice
        final List<Locale> secondaryLocalesToUse = withoutDuplicateLanguages(secondaryLocales, subtype.getLocale().getLanguage());
        if (!secondaryLocalesToUse.isEmpty()) {
            StringBuilder sb = new StringBuilder(subtype.getMiddleDisplayName());
            final Locale displayLocale = ConfigurationCompatKt.locale(getResources().getConfiguration());
            for (Locale locale : secondaryLocales) {
                sb.append(" - ");
                sb.append(locale.getDisplayLanguage(displayLocale));
            }
            final String full = sb.toString();
            if (fitsTextIntoWidth(width, full, paint)) {
                return full;
            }
            sb.setLength(0);
            sb.append(subtype.getLocale().getLanguage().toUpperCase(displayLocale));
            for (Locale locale : secondaryLocales) {
                sb.append(" - ");
                sb.append(locale.getLanguage().toUpperCase(displayLocale));
            }
            final String middle = sb.toString();
            if (fitsTextIntoWidth(width, middle, paint)) {
                return middle;
            }
        }

        if (mLanguageOnSpacebarFormatType == LanguageOnSpacebarUtils.FORMAT_TYPE_FULL_LOCALE) {
            final String fullText = subtype.getFullDisplayName();
            if (fitsTextIntoWidth(width, fullText, paint)) {
                return fullText;
            }
        }

        final String middleText = subtype.getMiddleDisplayName();
        if (fitsTextIntoWidth(width, middleText, paint)) {
            return middleText;
        }

        return "";
    }

    private List<Locale> withoutDuplicateLanguages(List<Locale> locales, String mainLanguage) {
        ArrayList<String> languages = new ArrayList<String>() {{ add(mainLanguage); }};
        ArrayList<Locale> newLocales = new ArrayList<>();
        for (Locale locale : locales) {
            boolean keep = true;
            for (String language : languages) {
                if (locale.getLanguage().equals(language))
                    keep = false;
            }
            if (!keep)
                continue;
            languages.add(locale.getLanguage());
            newLocales.add(locale);
        }
        return newLocales;
    }

    private void drawLanguageOnSpacebar(final Key key, final Canvas canvas, final Paint paint) {
        final Keyboard keyboard = getKeyboard();
        if (keyboard == null) {
            return;
        }
        final int width = key.getWidth();
        final int height = key.getHeight();
        paint.setTextAlign(Align.CENTER);
        paint.setTextSize(mLanguageOnSpacebarTextSize);
        final String customText = Settings.getValues().mSpaceBarText;
        final String spaceText;
        if (!customText.isEmpty()) {
            spaceText = customText;
        } else if (DebugFlags.DEBUG_ENABLED) {
            final String l = KeyboardSwitcher.getInstance().getLocaleAndConfidenceInfo();
            spaceText = l != null ? l : layoutLanguageOnSpacebar(paint, keyboard.mId.getSubtype(), width);
        }
        else
            spaceText = layoutLanguageOnSpacebar(paint, keyboard.mId.getSubtype(), width);
        paint.setTypeface(KeyboardTypeface.resolve(spaceText, Typeface.DEFAULT));
        // Draw language text with shadow
        final float descent = paint.descent();
        final float textHeight = -paint.ascent() + descent;
        final float baseline = height / 2f + textHeight / 2;
        if (mLanguageOnSpacebarTextShadowRadius > 0.0f) {
            paint.setShadowLayer(mLanguageOnSpacebarTextShadowRadius, 0, 0,
                    mLanguageOnSpacebarTextShadowColor);
        } else {
            paint.clearShadowLayer();
        }
        paint.setColor(mLanguageOnSpacebarTextColor);
        paint.setAlpha(mLanguageOnSpacebarAnimAlpha);
        if (!fitsTextIntoWidth(width, spaceText, paint)) {
            final float textWidth = TypefaceUtils.getStringWidth(spaceText, paint);
            paint.setTextScaleX((width - mLanguageOnSpacebarHorizontalMargin * 2) / textWidth);
        }
        canvas.drawText(spaceText, width / 2f, baseline - descent, paint);
        paint.clearShadowLayer();
        paint.setTextScaleX(1.0f);
    }

    @Override
    public void deallocateMemory() {
        super.deallocateMemory();
        mDrawingPreviewPlacerView.deallocateMemory();
    }
}
