package amora.app.ui

import amora.core.chat.Phase
import amora.core.model.HairColor
import amora.core.text.Mood
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** How her face looks for each mood. All values are blended smoothly when the mood changes. */
private data class Face(
    val smile: Float, // -1 sad .. 1 big smile
    val browRaise: Float, // both brows up
    val browInner: Float, // inner ends up (worried / sad)
    val browAsym: Float, // one brow up (playful)
    val squint: Float, // smiling eyes
    val wide: Float, // surprised eyes
    val blush: Float,
    val mouthO: Float, // "oh!" mouth
    val smirk: Float,
    val gazeDown: Float,
)

private fun faceFor(mood: Mood) = when (mood) {
    Mood.NEUTRAL -> Face(0.25f, 0f, 0f, 0f, 0.1f, 0f, 0.25f, 0f, 0f, 0f)
    Mood.HAPPY -> Face(0.85f, 0.2f, 0f, 0f, 0.4f, 0f, 0.45f, 0f, 0f, 0f)
    Mood.LOVING -> Face(0.6f, 0.1f, 0.15f, 0f, 0.5f, 0f, 0.8f, 0f, 0f, 0.15f)
    Mood.PLAYFUL -> Face(0.5f, 0.1f, 0f, 0.7f, 0.25f, 0f, 0.4f, 0f, 0.6f, 0f)
    Mood.SAD -> Face(-0.55f, -0.1f, 0.85f, 0f, 0f, 0f, 0.1f, 0f, 0f, 0.6f)
    Mood.SURPRISED -> Face(0.05f, 0.9f, 0f, 0f, 0f, 0.65f, 0.35f, 0.65f, 0f, 0f)
}

fun hairColorOf(h: HairColor): Color = when (h) {
    HairColor.DARK_BROWN -> Color(0xFF3B2A24)
    HairColor.BLACK -> Color(0xFF1E1A1D)
    HairColor.CHESTNUT -> Color(0xFF6B3E26)
    HairColor.BLONDE -> Color(0xFFD4AA62)
    HairColor.AUBURN -> Color(0xFF8E3B2E)
}

private val Skin = Color(0xFFF7D5C2)
private val SkinShade = Color(0xFFE9B9A2)
private val Lips = Color(0xFFD65A6E)
private val MouthInside = Color(0xFF7E2636)
private val Iris = Color(0xFF6A4632)
private val Lash = Color(0xFF2E2124)
private val Dress = Color(0xFFE8557A)
private val DressShade = Color(0xFFC93C63)

/**
 * An original illustrated woman, drawn entirely in code, who is always alive: she breathes,
 * blinks and sways; leans in and glows while listening; glances up while thinking; moves her
 * mouth while speaking; and her face follows the mood of her latest reply.
 */
@Composable
fun AnimatedWoman(
    phase: Phase,
    mood: Mood,
    hair: HairColor,
    voiceLevel: Float,
    modifier: Modifier = Modifier,
) {
    val loop = rememberInfiniteTransition(label = "alive")
    val breath by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(3600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath")
    val sway by loop.animateFloat(-1f, 1f, infiniteRepeatable(tween(5200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "sway")
    val wander by loop.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "wander")
    val float by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "float")
    val dots by loop.animateFloat(0f, 3f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "dots")

    // Blinking at natural, random intervals (sometimes twice).
    val eyeOpen = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(2200, 5200))
            repeat(if (Random.nextInt(5) == 0) 2 else 1) {
                eyeOpen.animateTo(0f, tween(70))
                eyeOpen.animateTo(1f, tween(110))
            }
        }
    }

    // Mouth movement while she speaks.
    val mouth = remember { Animatable(0f) }
    LaunchedEffect(phase) {
        if (phase == Phase.SPEAKING) {
            while (true) {
                mouth.animateTo(Random.nextFloat() * 0.75f + 0.2f, tween(Random.nextInt(70, 130)))
                mouth.animateTo(Random.nextFloat() * 0.25f, tween(Random.nextInt(60, 110)))
            }
        } else {
            mouth.animateTo(0f, tween(150))
        }
    }

    val target = faceFor(mood)
    val spec = tween<Float>(450)
    val smile by animateFloatAsState(target.smile + if (phase == Phase.THINKING) -0.1f else 0f, spec, label = "smile")
    val browRaise by animateFloatAsState(target.browRaise + if (phase == Phase.LISTENING) 0.25f else 0f, spec, label = "browRaise")
    val browInner by animateFloatAsState(target.browInner + if (phase == Phase.THINKING) 0.25f else 0f, spec, label = "browInner")
    val browAsym by animateFloatAsState(target.browAsym, spec, label = "browAsym")
    val squint by animateFloatAsState(target.squint, spec, label = "squint")
    val wide by animateFloatAsState(target.wide + if (phase == Phase.LISTENING) 0.15f else 0f, spec, label = "wide")
    val blush by animateFloatAsState(target.blush, spec, label = "blush")
    val mouthO by animateFloatAsState(target.mouthO, spec, label = "mouthO")
    val smirk by animateFloatAsState(target.smirk, spec, label = "smirk")
    val gazeDown by animateFloatAsState(target.gazeDown, spec, label = "gazeDown")
    val lean by animateFloatAsState(if (phase == Phase.LISTENING) 1f else 0f, tween(500), label = "lean")
    val thinking by animateFloatAsState(if (phase == Phase.THINKING) 1f else 0f, tween(400), label = "thinking")
    val level by animateFloatAsState(voiceLevel, tween(120), label = "level")
    val hearts by animateFloatAsState(if (mood == Mood.LOVING) 1f else 0f, tween(600), label = "hearts")

    val hairColor = hairColorOf(hair)

    Canvas(modifier) {
        val u = size.minDimension / 100f
        val ox = (size.width - 100f * u) / 2f
        val oy = (size.height - 100f * u) / 2f
        fun p(x: Float, y: Float) = Offset(ox + x * u, oy + y * u)

        // Soft glow behind her: breathes, and pulses with the owner's voice while listening.
        val glowR = (40f + breath * 1.5f + level * 9f * lean) * u
        drawCircle(
            Brush.radialGradient(
                listOf(Dress.copy(alpha = 0.28f + 0.35f * level * lean + 0.1f * lean), Color.Transparent),
                center = p(50f, 48f), radius = glowR,
            ),
            radius = glowR, center = p(50f, 48f),
        )

        val swayX = sway * 1.6f
        val breathY = -breath * 0.9f

        // Body (shoulders, neck) moves with breathing only.
        withTransform({ translate(0f, breathY * 0.5f * u) }) {
            drawBody(::p, u)
        }

        // Head, hair and face lean in while listening and tilt gently.
        withTransform({
            translate(0f, breathY * u)
            rotate(degrees = sway * 1.8f + thinking * 3f, pivot = p(50f, 70f))
            scale(1f + 0.035f * lean, 1f + 0.035f * lean, pivot = p(50f, 70f))
        }) {
            drawBackHair(::p, u, hairColor, swayX)
            drawFace(::p, u)
            val gx = sin(wander) * 0.5f * (1f - lean) + thinking * 0.9f
            val gy = sin(wander * 2f) * 0.25f * (1f - lean) - thinking * 0.9f + gazeDown * 0.8f
            val open = eyeOpen.value * (1f - 0.45f * squint) * (1f + 0.35f * wide)
            drawEye(::p, u, 43f, 45f, open, gx, gy, squint, mirror = false)
            drawEye(::p, u, 57f, 45f, open, gx, gy, squint, mirror = true)
            drawBrows(::p, u, lerp(hairColor, Lash, 0.4f), browRaise, browInner, browAsym)
            drawNose(::p, u)
            drawBlush(::p, u, blush)
            drawMouth(::p, u, smile, maxOf(mouth.value, mouthO), mouthO, smirk)
            drawFringe(::p, u, hairColor, swayX)
            drawHairClip(::p, u)
        }

        if (thinking > 0.01f) drawThinkingDots(::p, u, thinking, dots)
        if (hearts > 0.01f) drawHearts(::p, u, hearts, float)
    }
}

private typealias P = (Float, Float) -> Offset

private fun DrawScope.drawBody(p: P, u: Float) {
    // Neck.
    val neck = Path().apply {
        moveTo(p(45f, 56f).x, p(45f, 56f).y)
        lineTo(p(55f, 56f).x, p(55f, 56f).y)
        lineTo(p(56f, 74f).x, p(56f, 74f).y)
        lineTo(p(44f, 74f).x, p(44f, 74f).y)
        close()
    }
    drawPath(neck, Skin)
    drawPath(Path().apply {
        moveTo(p(45f, 60f).x, p(45f, 60f).y)
        quadraticTo(p(50f, 64f).x, p(50f, 64f).y, p(55f, 60f).x, p(55f, 60f).y)
        lineTo(p(55f, 57f).x, p(55f, 57f).y)
        lineTo(p(45f, 57f).x, p(45f, 57f).y)
        close()
    }, SkinShade.copy(alpha = 0.6f))
    // Dress / shoulders.
    val dress = Path().apply {
        moveTo(p(10f, 102f).x, p(10f, 102f).y)
        cubicTo(p(12f, 86f).x, p(12f, 86f).y, p(24f, 75f).x, p(24f, 75f).y, p(38f, 71.5f).x, p(38f, 71.5f).y)
        quadraticTo(p(50f, 84f).x, p(50f, 84f).y, p(62f, 71.5f).x, p(62f, 71.5f).y)
        cubicTo(p(76f, 75f).x, p(76f, 75f).y, p(88f, 86f).x, p(88f, 86f).y, p(90f, 102f).x, p(90f, 102f).y)
        close()
    }
    drawPath(dress, Brush.verticalGradient(listOf(Dress, DressShade), startY = p(0f, 71f).y, endY = p(0f, 102f).y))
    // A thin necklace with a small heart.
    drawArc(
        Color(0xFFF2C46D), startAngle = 20f, sweepAngle = 140f, useCenter = false,
        topLeft = p(41f, 63f), size = Size(18f * u, 14f * u), style = Stroke(0.5f * u),
    )
    drawHeart(p(50f, 77.8f), 1.5f * u, Color(0xFFF2C46D))
}

private fun DrawScope.drawBackHair(p: P, u: Float, color: Color, swayX: Float) {
    drawCircle(color, radius = 23.5f * u, center = p(50f, 39f))
    for (mirror in listOf(false, true)) {
        fun x(v: Float) = if (mirror) 100f - v else v
        val s = if (mirror) -swayX else swayX
        val path = Path().apply {
            moveTo(p(x(28f), 34f).x, p(x(28f), 34f).y)
            cubicTo(p(x(23f), 52f).x, p(x(23f), 52f).y, p(x(21f) + s, 72f).x, p(x(21f) + s, 72f).y, p(x(19f) + s * 1.3f, 90f).x, p(x(19f) + s * 1.3f, 90f).y)
            quadraticTo(p(x(27f) + s, 96f).x, p(x(27f) + s, 96f).y, p(x(36f) + s * 0.6f, 88f).x, p(x(36f) + s * 0.6f, 88f).y)
            cubicTo(p(x(36f), 74f).x, p(x(36f), 74f).y, p(x(35f), 54f).x, p(x(35f), 54f).y, p(x(37f), 34f).x, p(x(37f), 34f).y)
            close()
        }
        drawPath(path, color)
    }
}

private fun DrawScope.drawFace(p: P, u: Float) {
    // Face oval with a soft chin.
    val face = Path().apply {
        moveTo(p(33f, 40f).x, p(33f, 40f).y)
        cubicTo(p(33f, 22f).x, p(33f, 22f).y, p(67f, 22f).x, p(67f, 22f).y, p(67f, 40f).x, p(67f, 40f).y)
        cubicTo(p(67f, 52f).x, p(67f, 52f).y, p(59f, 63f).x, p(59f, 63f).y, p(50f, 64f).x, p(50f, 64f).y)
        cubicTo(p(41f, 63f).x, p(41f, 63f).y, p(33f, 52f).x, p(33f, 52f).y, p(33f, 40f).x, p(33f, 40f).y)
        close()
    }
    drawPath(face, Skin)
    // Ears peeking out.
    drawOval(Skin, topLeft = p(31.2f, 42f), size = Size(3.6f * u, 6.5f * u))
    drawOval(Skin, topLeft = p(65.2f, 42f), size = Size(3.6f * u, 6.5f * u))
    drawCircle(Color(0xFFF2C46D), radius = 0.8f * u, center = p(33f, 49.5f))
    drawCircle(Color(0xFFF2C46D), radius = 0.8f * u, center = p(67f, 49.5f))
}

private fun DrawScope.drawEye(p: P, u: Float, cx: Float, cy: Float, open: Float, gx: Float, gy: Float, squint: Float, mirror: Boolean) {
    val outer = if (mirror) 1f else -1f
    if (open < 0.18f) {
        // Closed (blink): a soft curved line.
        drawPath(Path().apply {
            moveTo(p(cx - 4.4f, cy).x, p(cx - 4.4f, cy).y)
            quadraticTo(p(cx, cy + 1.6f).x, p(cx, cy + 1.6f).y, p(cx + 4.4f, cy).x, p(cx + 4.4f, cy).y)
        }, Lash, style = Stroke(0.9f * u, cap = StrokeCap.Round))
        return
    }
    val ry = 3.1f * open
    val white = Path().apply {
        moveTo(p(cx - 4.4f, cy).x, p(cx - 4.4f, cy).y)
        quadraticTo(p(cx, cy - ry * 1.6f).x, p(cx, cy - ry * 1.6f).y, p(cx + 4.4f, cy).x, p(cx + 4.4f, cy).y)
        quadraticTo(p(cx, cy + ry * 1.3f).x, p(cx, cy + ry * 1.3f).y, p(cx - 4.4f, cy).x, p(cx - 4.4f, cy).y)
        close()
    }
    drawPath(white, Color.White)
    clipPath(white) {
        val ic = p(cx + gx * 1.3f, cy + gy * 0.9f)
        drawCircle(Brush.radialGradient(listOf(Color(0xFF9A6A4A), Iris), center = ic, radius = 2.6f * u), radius = 2.6f * u, center = ic)
        drawCircle(Color(0xFF1E1416), radius = 1.15f * u, center = ic)
        drawCircle(Color.White, radius = 0.6f * u, center = ic + Offset(-0.8f * u, -0.9f * u))
        drawCircle(Color.White.copy(alpha = 0.7f), radius = 0.3f * u, center = ic + Offset(0.8f * u, 0.7f * u))
    }
    // Upper lash line with a little flick at the outer corner.
    drawPath(Path().apply {
        moveTo(p(cx - 4.7f, cy + 0.2f).x, p(cx - 4.7f, cy + 0.2f).y)
        quadraticTo(p(cx, cy - ry * 1.75f).x, p(cx, cy - ry * 1.75f).y, p(cx + 4.7f, cy + 0.2f).x, p(cx + 4.7f, cy + 0.2f).y)
    }, Lash, style = Stroke(1.05f * u, cap = StrokeCap.Round))
    val corner = cx + outer * 4.6f
    drawLine(Lash, p(corner, cy), p(corner + outer * 1.4f, cy - 1.3f), strokeWidth = 0.8f * u, cap = StrokeCap.Round)
    // Smiling eyes: lower lid pushed up.
    if (squint > 0.2f) {
        drawPath(Path().apply {
            moveTo(p(cx - 4f, cy + 1.2f).x, p(cx - 4f, cy + 1.2f).y)
            quadraticTo(p(cx, cy + 0.2f - squint).x, p(cx, cy + 0.2f - squint).y, p(cx + 4f, cy + 1.2f).x, p(cx + 4f, cy + 1.2f).y)
        }, SkinShade.copy(alpha = squint), style = Stroke(0.7f * u, cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawBrows(p: P, u: Float, color: Color, raise: Float, inner: Float, asym: Float) {
    for (mirror in listOf(false, true)) {
        fun x(v: Float) = if (mirror) 100f - v else v
        val extra = if (mirror) asym * 1.6f else 0f
        val base = 38.6f - raise * 2.2f - extra
        val innerY = base + 0.4f - inner * 1.8f
        drawPath(Path().apply {
            moveTo(p(x(46.8f), innerY).x, p(x(46.8f), innerY).y)
            quadraticTo(p(x(43f), base - 1.5f).x, p(x(43f), base - 1.5f).y, p(x(38.6f), base + 0.9f).x, p(x(38.6f), base + 0.9f).y)
        }, color, style = Stroke(1.15f * u, cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawNose(p: P, u: Float) {
    drawPath(Path().apply {
        moveTo(p(50.3f, 48.5f).x, p(50.3f, 48.5f).y)
        quadraticTo(p(49f, 51.5f).x, p(49f, 51.5f).y, p(50.8f, 51.8f).x, p(50.8f, 51.8f).y)
    }, SkinShade, style = Stroke(0.7f * u, cap = StrokeCap.Round))
}

private fun DrawScope.drawBlush(p: P, u: Float, amount: Float) {
    val c = Color(0xFFFF7A95).copy(alpha = 0.18f + 0.35f * amount)
    drawOval(c, topLeft = p(36.2f, 49.6f), size = Size(6.4f * u, 3.2f * u))
    drawOval(c, topLeft = p(57.4f, 49.6f), size = Size(6.4f * u, 3.2f * u))
}

private fun DrawScope.drawMouth(p: P, u: Float, smile: Float, open: Float, o: Float, smirk: Float) {
    val half = (3.6f + smile.coerceAtLeast(0f) * 0.9f) * (1f - o * 0.45f)
    val cy = 56.6f
    val lift = smile * 1.5f
    val lx = 50f - half
    val rx = 50f + half
    val ly = cy - lift
    val ry = cy - lift - smirk * 1.0f
    if (open > 0.05f) {
        val shape = Path().apply {
            moveTo(p(lx, ly).x, p(lx, ly).y)
            quadraticTo(p(50f, cy - 0.6f - open * 0.6f).x, p(50f, cy - 0.6f - open * 0.6f).y, p(rx, ry).x, p(rx, ry).y)
            quadraticTo(p(50f, cy + smile * 1.2f + open * 3.6f).x, p(50f, cy + smile * 1.2f + open * 3.6f).y, p(lx, ly).x, p(lx, ly).y)
            close()
        }
        drawPath(shape, MouthInside)
        clipPath(shape) {
            drawRect(Color.White.copy(alpha = 0.9f), topLeft = p(lx, cy - 2f), size = Size((rx - lx) * u, 1.6f * u))
            drawOval(Color(0xFFE07A8A), topLeft = p(48f, cy + open * 1.6f), size = Size(4f * u, 3f * u))
        }
        drawPath(shape, Lips, style = Stroke(0.9f * u))
    } else {
        drawPath(Path().apply {
            moveTo(p(lx, ly).x, p(lx, ly).y)
            quadraticTo(p(50f, cy + smile * 1.6f).x, p(50f, cy + smile * 1.6f).y, p(rx, ry).x, p(rx, ry).y)
        }, Lips, style = Stroke(1.1f * u, cap = StrokeCap.Round))
        // Soft lower lip.
        drawPath(Path().apply {
            moveTo(p(48f, cy + 1.3f + smile * 0.6f).x, p(48f, cy + 1.3f + smile * 0.6f).y)
            quadraticTo(p(50f, cy + 2.3f + smile * 0.7f).x, p(50f, cy + 2.3f + smile * 0.7f).y, p(52f, cy + 1.3f + smile * 0.6f).x, p(52f, cy + 1.3f + smile * 0.6f).y)
        }, Lips.copy(alpha = 0.45f), style = Stroke(0.8f * u, cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawFringe(p: P, u: Float, color: Color, swayX: Float) {
    val s = swayX * 0.3f
    val fringe = Path().apply {
        moveTo(p(31f, 42f).x, p(31f, 42f).y)
        cubicTo(p(29f, 22f).x, p(29f, 22f).y, p(44f, 15f).x, p(44f, 15f).y, p(53f, 16f).x, p(53f, 16f).y)
        cubicTo(p(64f, 16.5f).x, p(64f, 16.5f).y, p(72f, 25f).x, p(72f, 25f).y, p(69f, 44f).x, p(69f, 44f).y)
        cubicTo(p(66.5f, 34f).x, p(66.5f, 34f).y, p(62f, 29f).x, p(62f, 29f).y, p(57f + s, 26.5f).x, p(57f + s, 26.5f).y)
        cubicTo(p(53f + s, 32f).x, p(53f + s, 32f).y, p(46f + s, 34f).x, p(46f + s, 34f).y, p(40f + s, 33.5f).x, p(40f + s, 33.5f).y)
        quadraticTo(p(35f, 35f).x, p(35f, 35f).y, p(31f, 42f).x, p(31f, 42f).y)
        close()
    }
    drawPath(fringe, color)
    // Shine.
    drawPath(Path().apply {
        moveTo(p(38f, 23f).x, p(38f, 23f).y)
        quadraticTo(p(47f, 17.5f).x, p(47f, 17.5f).y, p(58f, 19.5f).x, p(58f, 19.5f).y)
    }, Color.White.copy(alpha = 0.13f), style = Stroke(1.3f * u, cap = StrokeCap.Round))
}

private fun DrawScope.drawHairClip(p: P, u: Float) {
    val c = p(63.5f, 24f)
    for (i in 0 until 5) {
        val a = (i * 72f - 90f) * (PI / 180f).toFloat()
        drawCircle(Color(0xFFFF9EB5), radius = 1.25f * u, center = c + Offset(kotlin.math.cos(a) * 1.4f * u, kotlin.math.sin(a) * 1.4f * u))
    }
    drawCircle(Color(0xFFF2C46D), radius = 0.8f * u, center = c)
}

private fun DrawScope.drawThinkingDots(p: P, u: Float, alpha: Float, phase: Float) {
    val spots = listOf(Triple(74f, 24f, 1.1f), Triple(78.5f, 18.5f, 1.7f), Triple(84f, 12f, 2.5f))
    spots.forEachIndexed { i, (x, y, r) ->
        val pulse = 0.45f + 0.55f * (1f - kotlin.math.abs(((phase - i) % 3f + 3f) % 3f - 0.5f).coerceAtMost(1f))
        drawCircle(Color.White.copy(alpha = alpha * pulse), radius = r * u, center = p(x, y))
        drawCircle(Dress.copy(alpha = alpha * 0.5f * pulse), radius = r * u, center = p(x, y), style = Stroke(0.3f * u))
    }
}

private fun DrawScope.drawHearts(p: P, u: Float, alpha: Float, t: Float) {
    for (i in 0 until 3) {
        val k = (t + i / 3f) % 1f
        val x = 74f + i * 4f + sin(k * 6f + i) * 1.5f
        val y = 46f - k * 30f
        drawHeart(p(x, y), (1.4f + i * 0.4f) * u, Color(0xFFFF6F91).copy(alpha = alpha * (1f - k)))
    }
}

private fun DrawScope.drawHeart(center: Offset, r: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x, center.y + r * 1.1f)
        cubicTo(center.x - r * 1.9f, center.y - r * 0.2f, center.x - r * 0.9f, center.y - r * 1.6f, center.x, center.y - r * 0.6f)
        cubicTo(center.x + r * 0.9f, center.y - r * 1.6f, center.x + r * 1.9f, center.y - r * 0.2f, center.x, center.y + r * 1.1f)
        close()
    }
    drawPath(path, color)
}
