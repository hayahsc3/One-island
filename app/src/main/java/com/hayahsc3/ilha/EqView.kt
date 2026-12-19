package com.hayahsc3.ilha

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.sin

/** Equalizador de 4 barrinhas que dança enquanto a música toca. */
class EqView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private var phase = 0f
    private var playing = false
    private var anim: ValueAnimator? = null

    fun setPlaying(p: Boolean) {
        playing = p
        updateAnim()
    }

    private fun updateAnim() {
        if (playing && isShown) {
            if (anim == null) {
                anim = ValueAnimator.ofFloat(0f, (2 * Math.PI).toFloat()).apply {
                    duration = 900
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()
                    addUpdateListener {
                        phase = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            }
        } else {
            anim?.cancel()
            anim = null
            invalidate()
        }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        updateAnim()
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        anim = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val n = 4
        val gap = width * 0.12f
        val bw = (width - gap * (n - 1)) / n
        for (i in 0 until n) {
            val f = if (playing) {
                0.35f + 0.65f * (0.5f + 0.5f * sin(phase * (1f + i * 0.3f) + i * 1.7f))
            } else 0.3f
            val h = height * f
            val l = i * (bw + gap)
            canvas.drawRoundRect(l, (height - h) / 2f, l + bw, (height + h) / 2f, bw / 2f, bw / 2f, paint)
        }
    }
}
