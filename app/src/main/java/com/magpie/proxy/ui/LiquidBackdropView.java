package com.magpie.proxy.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Ambient luminous backdrop behind translucent Android 17 Liquid Glass surfaces.
 * Uses hardware RenderEffect blur on API 31+ and pauses animation when off-screen.
 */
public class LiquidBackdropView extends View {

    private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ValueAnimator driftAnimator;
    private float phase = 0f;
    private boolean darkMode = true;

    public LiquidBackdropView(Context context) {
        super(context);
        init();
    }

    public LiquidBackdropView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public LiquidBackdropView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        darkMode = isNightMode();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setRenderEffect(RenderEffect.createBlurEffect(84f, 84f, Shader.TileMode.CLAMP));
        }
        driftAnimator = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2.0));
        driftAnimator.setDuration(18_000L);
        driftAnimator.setRepeatCount(ValueAnimator.INFINITE);
        driftAnimator.setInterpolator(new LinearInterpolator());
        driftAnimator.addUpdateListener(animation -> {
            phase = (float) animation.getAnimatedValue();
            invalidate();
        });
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        if (width <= 0 || height <= 0) return;
        darkMode = isNightMode();
        int[] colors = darkMode
                ? new int[]{
                        Color.parseColor("#050B16"),
                        Color.parseColor("#0A172B"),
                        Color.parseColor("#07111F")
                }
                : new int[]{
                        Color.parseColor("#E5F1FD"),
                        Color.parseColor("#F5FAFF"),
                        Color.parseColor("#E3F3F8")
                };
        basePaint.setShader(new LinearGradient(
                0f, 0f, width * 0.35f, height,
                colors,
                new float[]{0f, 0.52f, 1f},
                Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) return;

        canvas.drawRect(0f, 0f, width, height, basePaint);

        float sin = (float) Math.sin(phase);
        float cos = (float) Math.cos(phase);

        // Upper-right glacier cyan light source
        drawOrb(canvas,
                width * (0.82f + 0.06f * cos),
                height * (0.14f + 0.04f * sin),
                width * 0.62f,
                Color.parseColor(darkMode ? "#5238BDF8" : "#6638BDF8"),
                Color.parseColor("#0038BDF8"));

        // Mid-left aurora emerald glow
        drawOrb(canvas,
                width * (0.14f + 0.05f * sin),
                height * (0.46f + 0.05f * cos),
                width * 0.56f,
                Color.parseColor(darkMode ? "#4010B981" : "#4A34D399"),
                Color.parseColor("#0010B981"));

        // Lower-center ice-azure lift behind the floating glass dock
        drawOrb(canvas,
                width * (0.58f - 0.07f * cos),
                height * (0.88f - 0.03f * sin),
                width * 0.65f,
                Color.parseColor(darkMode ? "#4460A5FA" : "#5460A5FA"),
                Color.parseColor("#0060A5FA"));
    }

    private boolean isNightMode() {
        int nightFlags = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return nightFlags == Configuration.UI_MODE_NIGHT_YES;
    }

    private void drawOrb(Canvas canvas, float cx, float cy, float radius, int centerColor, int edgeColor) {
        orbPaint.setShader(new RadialGradient(cx, cy, radius, centerColor, edgeColor, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, orbPaint);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (driftAnimator != null && !driftAnimator.isStarted()) {
            driftAnimator.start();
        }
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (driftAnimator == null) return;
        if (visibility == VISIBLE) {
            if (driftAnimator.isPaused()) driftAnimator.resume();
            else if (!driftAnimator.isStarted()) driftAnimator.start();
        } else if (driftAnimator.isRunning()) {
            driftAnimator.pause();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (driftAnimator != null) {
            driftAnimator.cancel();
        }
        super.onDetachedFromWindow();
    }
}
