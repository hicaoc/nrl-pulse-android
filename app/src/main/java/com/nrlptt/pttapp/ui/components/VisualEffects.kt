package com.nrlptt.pttapp.ui.components

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Paint
import android.provider.Settings
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import com.nrlptt.pttapp.model.PttEffectType
import com.nrlptt.pttapp.model.SpectrumStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
}

@Composable
fun PttEffect(
    type: PttEffectType,
    amplitude: Float,
    color: Color,
    active: Boolean,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    AndroidView(
        factory = { context -> VisualEffectNativeView(context) },
        update = { view -> view.setPttEffect(type, amplitude, color.toArgb(), active, reducedMotion) },
        modifier = modifier.testTag("ptt-effect-${type.rawValue}"),
    )
}

@Composable
fun SpeakingSpectrum(
    style: SpectrumStyle,
    color: Color,
    level: Float,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    AndroidView(
        factory = { context -> VisualEffectNativeView(context) },
        update = { view -> view.setSpectrum(style, level, color.toArgb(), reducedMotion) },
        modifier = modifier.testTag("spectrum-${style.rawValue}"),
    )
}

private class VisualEffectNativeView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var effect: PttEffectType? = PttEffectType.RIPPLE
    private var spectrum: SpectrumStyle? = null
    private var amplitude = 0f
    private var baseColor = android.graphics.Color.RED
    private var reducedMotion = false
    private var active = false
    private var phase = 0f
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1500
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    fun setPttEffect(type: PttEffectType, level: Float, color: Int, shouldAnimate: Boolean, reduce: Boolean) {
        effect = type
        spectrum = null
        amplitude = level.coerceIn(0f, 1f)
        baseColor = color
        reducedMotion = reduce
        active = shouldAnimate
        animator.duration = 1500
        updateAnimation()
        invalidate()
    }

    fun setSpectrum(style: SpectrumStyle, level: Float, color: Int, reduce: Boolean) {
        spectrum = style
        amplitude = level.coerceIn(0.04f, 1f)
        baseColor = color
        reducedMotion = reduce
        active = level > 0.01f
        animator.duration = 900
        updateAnimation()
        invalidate()
    }

    private fun updateAnimation() {
        if (active && !reducedMotion && isAttachedToWindow) {
            if (!animator.isStarted) animator.start()
        } else {
            animator.cancel()
            phase = 0f
        }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); updateAnimation() }
    override fun onDetachedFromWindow() { animator.cancel(); super.onDetachedFromWindow() }

    private fun color(alpha: Float): Int {
        paint.color = baseColor
        paint.alpha = (paint.alpha * alpha.coerceIn(0f, 1f)).toInt()
        return paint.color
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val dimension = min(width, height).toFloat()
        if (dimension <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        paint.style = Paint.Style.FILL
        spectrum?.let { drawSpectrum(canvas, it, dimension, cx, cy) } ?: effect?.let { drawEffect(canvas, it, dimension, cx, cy) }
    }

    private fun drawEffect(canvas: android.graphics.Canvas, type: PttEffectType, dimension: Float, cx: Float, cy: Float) {
        val effective = min(amplitude * 1.6f + 0.12f, 1f)
        when (type) {
            PttEffectType.RIPPLE -> {
                paint.style = Paint.Style.STROKE
                val count = 3 + (effective * 3).toInt()
                for (index in 0 until count) {
                    val raw = (phase + index.toFloat() / count) % 1f
                    val progress = 1f - (1f - raw) * (1f - raw)
                    paint.strokeWidth = (2.5f + effective * 3f) * (1f - progress * 0.5f)
                    paint.color = color(min(raw * 4f, 1f) * (1f - raw) * 0.7f * (0.4f + effective * 0.6f))
                    canvas.drawCircle(cx, cy, dimension * (0.15f + 0.33f * progress), paint)
                }
                paint.style = Paint.Style.FILL
                paint.color = color(0.06f * effective)
                canvas.drawCircle(cx, cy, dimension * 0.15f * (0.8f + effective * 0.4f), paint)
            }
            PttEffectType.DOT_MATRIX -> {
                paint.color = color(0.08f * effective)
                canvas.drawCircle(cx, cy, dimension * (0.4f + effective * 0.06f), paint)
                for (ring in 0 until 2) {
                    val count = if (ring == 0) 32 else 40
                    for (index in 0 until count) {
                        val angle = index.toFloat() / count * (2 * PI).toFloat()
                        val wave = sin(angle * (if (ring == 0) 3 else 4) + phase * (2 * PI).toFloat()) * dimension * (if (ring == 0) 0.18f else 0.12f) * effective
                        val radius = dimension * (if (ring == 0) 0.32f else 0.42f) + wave
                        paint.color = color(if (ring == 0) 0.9f else 0.4f)
                        canvas.drawCircle(cx + cos(angle) * radius, cy + sin(angle) * radius, (if (ring == 0) 2.5f else 1.5f) + effective * 3f, paint)
                    }
                }
            }
            PttEffectType.SPECTRUM -> {
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                val inner = dimension * 0.22f
                for (index in 0 until 24) {
                    val angle = index.toFloat() / 24 * (2 * PI).toFloat() - (PI / 2).toFloat()
                    val factor = (0.7f + sin(index * 1.5f + phase * (16 * PI).toFloat()) * 0.3f) * effective
                    val end = inner + dimension * 0.25f * factor
                    paint.strokeWidth = dimension * 0.04f
                    paint.color = color(0.5f + factor * 0.5f)
                    canvas.drawLine(cx + cos(angle) * inner, cy + sin(angle) * inner, cx + cos(angle) * end, cy + sin(angle) * end, paint)
                }
                paint.style = Paint.Style.FILL
                paint.color = color(0.1f * effective)
                canvas.drawCircle(cx, cy, inner * 0.6f, paint)
            }
            PttEffectType.PARTICLE -> {
                val count = 15 + (effective * 20).toInt()
                for (index in 0 until count) {
                    val seed = index.toFloat() / count
                    val angle = seed * (2 * PI).toFloat() + phase * (2 * PI).toFloat() * 0.35f
                    val progress = (phase + seed * 1.7f) % 1f
                    val radius = dimension * (0.12f + 0.33f * progress)
                    paint.color = color((1f - progress) * effective)
                    canvas.drawCircle(cx + cos(angle) * radius, cy + sin(angle) * radius, 1.5f + (1f - progress) * 4f, paint)
                }
            }
            PttEffectType.GLOW_PULSE -> {
                paint.style = Paint.Style.STROKE
                val pulse = 1f + sin(phase * (2 * PI).toFloat()) * 0.08f * effective
                for (index in 0 until 4) {
                    val progress = index / 4f
                    paint.strokeWidth = (3f + effective * 2f) * (1f - progress * 0.3f)
                    paint.color = color((1f - progress * 0.6f) * effective * 0.6f)
                    canvas.drawCircle(cx, cy, dimension * (0.25f + progress * 0.2f) * pulse, paint)
                }
                paint.style = Paint.Style.FILL
                paint.color = color(0.08f * effective)
                canvas.drawCircle(cx, cy, dimension * 0.2f * pulse, paint)
            }
        }
    }

    private fun drawSpectrum(canvas: android.graphics.Canvas, style: SpectrumStyle, dimension: Float, cx: Float, cy: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        val count = when (style) {
            SpectrumStyle.CLASSIC -> 5
            SpectrumStyle.STANDARD, SpectrumStyle.TEXT_TOP -> 15
            SpectrumStyle.SYMMETRIC -> 9
            SpectrumStyle.WIDE_BAR -> 8
            SpectrumStyle.COMPACT -> 7
        }
        val slot = width.toFloat() / count
        val centerY = if (style == SpectrumStyle.TEXT_TOP) height * 0.72f else cy
        for (index in 0 until count) {
            val symmetricIndex = if (style == SpectrumStyle.SYMMETRIC) min(index, count - 1 - index) else index
            val wave = 0.35f + 0.65f * ((sin(phase * (2 * PI).toFloat() + symmetricIndex * 1.37f) + 1f) / 2f)
            val barHeight = max(2f, height * (if (style == SpectrumStyle.COMPACT) 0.55f else 0.9f) * amplitude * wave)
            val x = slot * (index + 0.5f)
            paint.strokeWidth = slot * if (style == SpectrumStyle.WIDE_BAR) 0.65f else 0.45f
            paint.color = color(0.55f + 0.45f * wave)
            canvas.drawLine(x, centerY - barHeight / 2, x, centerY + barHeight / 2, paint)
        }
    }
}
