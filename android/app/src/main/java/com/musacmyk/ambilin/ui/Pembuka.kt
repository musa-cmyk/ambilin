package com.musacmyk.ambilin.ui

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import com.musacmyk.ambilin.standar.StandarConfig
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Opening animation: small video/music/photo cards in the platforms' colours drop into Ambilin's tray, the
 * arrow lands, the name appears, then the green closes into the tray and the app is there.
 * Same timeline as desktop-app/ui/static/pembuka.js (times in ms). A tap skips it.
 * [short] starts at the arrow: used when a link was shared to Ambilin and the user is waiting for it.
 */
@Composable
fun Pembuka(short: Boolean, onReveal: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val measurer = rememberTextMeasurer()
    var t by remember { mutableFloatStateOf(if (short) DROP else 0f) }
    var skip by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val activity = context as? ComponentActivity
        activity?.let { Tema.openingBars(it) }
        // "Remove animations" in the phone's accessibility settings: show the finished picture briefly.
        val calm = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        var last = -1L
        var waited = 0f
        var revealed = false
        while (t < END) {
            withInfiniteAnimationFrameMillis { now ->
                // A slow first frame must not swallow part of the animation.
                val step = if (last < 0) 0f else (now - last).toFloat().coerceAtMost(50f)
                last = now
                if (calm) {
                    waited += step
                    t = if (waited > 700f) END else EXIT - 1f
                } else {
                    t = if (skip && t < EXIT) EXIT else t + step
                }
            }
            // The app is drawn underneath once the picture stands still, ready for the reveal.
            if (!revealed && t >= STILL) { revealed = true; onReveal() }
        }
        if (!revealed) onReveal()
        activity?.let { Tema.normalBars(it) }
        onDone()
    }

    Canvas(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { skip = true } }
            .clearAndSetSemantics { contentDescription = "Membuka Ambilin" },
    ) { opening(t, measurer) }
}

private const val CARD0 = 180f
private const val GAP = 85f
private const val FALL = 500f
private const val DROP = 1230f
private const val WORD = 1420f
private const val STILL = 2010f
private const val EXIT = 2300f
private const val END = 2680f

private val GREEN = Color(0xFF1F4D3A)
private val GOLD = Color(0xFFF2C879)
private val INK = Color(0xFF1D1B18)
private val CARDS = listOf(0xFFFF4B3E, 0xFFFE2C55, 0xFFE1559B, 0xFF4A8DF8, 0xFFFFFFFF, 0xFFB9B4AA, 0xFFE0525C, 0xFF43B5EA).map { Color(it) }
private const val TAG = "Ambil video, audio, dan foto dari sosmed"

private fun span(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun easeOut(x: Float) = 1 - (1 - x).pow(3)
private fun easeInOut(x: Float) = if (x < .5f) 4 * x * x * x else 1 - (-2 * x + 2).pow(3) / 2
private fun easeBack(x: Float) = 1 + 2.9f * (x - 1).pow(3) + 1.9f * (x - 1).pow(2)

/** Tray squash: a short damped wobble after every landing. */
private fun squash(t: Float): Float {
    fun hit(at: Float, k: Float): Float {
        val d = t - at
        return if (d > 0 && d < 420) k * exp(-d / 95) * cos(d / 34) else 0f
    }
    var s = hit(DROP + 190, .2f)
    for (i in CARDS.indices) s += hit(CARD0 + i * GAP + FALL, .07f)
    return s
}

private fun DrawScope.opening(t: Float, measurer: TextMeasurer) {
    val g = density * (min(size.width, size.height) / density / 380f).coerceIn(1f, 1.6f)
    val w = size.width / g
    val h = size.height / g
    scale(g, g, Offset.Zero) {
        val p = easeInOut(span(t, 0f, 480f))
        val u = 2.2f - .6f * p // units per icon unit: starts at the app icon's size
        val cx = w / 2
        val cy = h / 2 - 62 * p
        fun y(v: Float) = cy + (v - 54) * u
        val trayY = y(66f)

        val e = easeInOut(span(t, EXIT, END))
        val iris = Path().apply {
            if (e > 0) addOval(Rect(Offset(cx, trayY), hypot(w, h) * (1 - e))) else addRect(Rect(0f, 0f, w, h))
        }
        clipPath(iris) {
            drawRect(GREEN, size = Size(w, h))

            val r0 = minOf(w * .46f, h / 2 - 90, 330f)
            CARDS.forEachIndexed { i, col ->
                val k = span(t, CARD0 + i * GAP, CARD0 + i * GAP + FALL)
                if (k <= 0f || k >= 1f) return@forEachIndexed
                val a = -PI.toFloat() * (.08f + .84f * ((i * 3) % 8) / 7)
                val sx = cx + cos(a) * r0
                val sy = trayY + sin(a) * r0
                fun at(q: Float) = Offset(
                    sx + (cx - sx) * (1 - (1 - q).pow(1.7f)),
                    sy + (trayY - sy) * q * q - sin(q * PI.toFloat()) * 26,
                )
                for (n in 5 downTo 1) {
                    val q = k - n * .04f
                    if (q > 0) drawCircle(col, 9f - n, at(q), alpha = .3f - n * .05f)
                }
                val o = at(k)
                translate(o.x, o.y) {
                    rotate((if (i % 2 == 1) 1 else -1) * (1 - k) * 63f, Offset.Zero) {
                        scale(1 - .45f * k * k, Offset.Zero) { card(col, i, min(1f, k * 6)) }
                    }
                }
            }

            // Gold ring when the arrow lands
            val r = span(t, DROP + 180, DROP + 720)
            if (r > 0 && r < 1) {
                drawCircle(GOLD, 30 + easeOut(r) * 120, Offset(cx, trayY - 8), alpha = (1 - r) * .7f, style = Stroke(3 * (1 - r) + .5f))
            }

            // Arrow: lifts away first, then drops in
            val up = span(t, 60f, 330f)
            val down = span(t, DROP, DROP + 330)
            val lift = if (t < DROP) -70 * up * up else -110 * (1 - easeBack(down))
            val seen = if (t < DROP) 1 - up else span(t, DROP, DROP + 90)
            fun shape(dy: Float, vararg v: Float) = Path().apply {
                for (i in v.indices step 2) {
                    val px = cx + (v[i] - 54) * u
                    val py = y(v[i + 1]) + dy
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            drawPath(
                shape(lift, 50.5f, 32f, 57.5f, 32f, 57.5f, 53f, 63f, 47.5f, 68f, 52.5f, 54f, 66.5f, 40f, 52.5f, 45f, 47.5f, 50.5f, 53f),
                Color.White, alpha = seen,
            )

            // Tray, squashed from its base
            val s = squash(t)
            scale(1 + s * .6f, 1 - s, Offset(cx, y(76f))) {
                drawPath(shape(0f, 34f, 62f, 40f, 62f, 40f, 70f, 68f, 70f, 68f, 62f, 74f, 62f, 74f, 76f, 34f, 76f), GOLD)
            }

            // Name, letter by letter, then the line below. Sizes are fixed (not scaled by the font setting).
            fun px(v: Float): TextUnit = (v / density / fontScale).let { androidx.compose.ui.unit.TextUnit(it, androidx.compose.ui.unit.TextUnitType.Sp) }
            val nameStyle = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = px(46f))
            val letters = StandarConfig.APP_NAME.map { measurer.measure(it.toString(), nameStyle) }
            var x = cx - letters.sumOf { it.size.width } / 2f
            letters.forEachIndexed { i, l ->
                val k = span(t, WORD + i * 42, WORD + i * 42 + 300)
                if (k > 0) drawText(l, Color.White, Offset(x, cy + 108 - l.firstBaseline + 26 * (1 - easeOut(k))), alpha = k)
                x += l.size.width
            }
            val fade = span(t, WORD + 330, WORD + 580)
            if (fade > 0) {
                val tag = measurer.measure(TAG, TextStyle(fontSize = px(15f)))
                drawText(tag, Color.White, Offset(cx - tag.size.width / 2f, cy + 140 - tag.firstBaseline), alpha = .85f * fade)
                val by = measurer.measure(StandarConfig.ATTRIBUTION, TextStyle(fontSize = px(12f)))
                drawText(by, Color.White, Offset(cx - by.size.width / 2f, h - 56 - by.size.height), alpha = .64f * fade)
            }
        }
    }
}

/** 30-unit rounded card with a play mark, a note or a picture, centred on the origin. */
private fun DrawScope.card(col: Color, i: Int, alpha: Float) {
    drawRoundRect(col, Offset(-15f, -15f), Size(30f, 30f), CornerRadius(8f), alpha = alpha)
    val mark = Path().apply {
        when (i % 3) {
            0 -> { moveTo(-5f, -7.5f); lineTo(8f, 0f); lineTo(-5f, 7.5f); close() }
            1 -> {
                addOval(Rect(-7.2f, 2.6f, 1.2f, 9.4f))
                addRect(Rect(-.8f, -8f, 1.2f, 6f))
                moveTo(1.2f, -8f); lineTo(7f, -5f); lineTo(7f, -1f); lineTo(1.2f, -4f); close()
            }
            else -> {
                moveTo(-9f, 7f); lineTo(-3f, -2f); lineTo(1f, 3f); lineTo(4f, 0f); lineTo(9f, 7f); close()
                addOval(Rect(2f, -7.5f, 7f, -2.5f))
            }
        }
    }
    drawPath(mark, if (col == Color.White) INK else Color.White, alpha = alpha)
}
