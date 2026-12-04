package com.layeredmidwest.clickwheel.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.min

/**
 * A click wheel. Drag around the ring to scroll (one step per 15°).
 * Tap the top/right/bottom/left of the ring for Menu / Next / Play-Pause / Previous,
 * and the centre button to select.
 */
@Composable
fun ClickWheel(
    colors: PodColors,
    onScroll: (Int) -> Unit,
    onCenter: () -> Unit,
    onMenu: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll by rememberUpdatedState(onScroll)
    val center by rememberUpdatedState(onCenter)
    val menu by rememberUpdatedState(onMenu)
    val play by rememberUpdatedState(onPlayPause)
    val next by rememberUpdatedState(onNext)
    val prev by rememberUpdatedState(onPrevious)

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val d = min(maxWidth.value, maxHeight.value).dp
        Box(
            Modifier
                .size(d)
                .pointerInput(Unit) {
                    val step = (PI / 12).toFloat() // 15°
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val radius = size.width / 2f
                        val startVec = down.position - c
                        val startDist = startVec.getDistance()
                        if (startDist > radius) return@awaitEachGesture
                        val onRing = startDist > radius * 0.36f
                        var last = atan2(startVec.y, startVec.x)
                        var acc = 0f
                        var moved = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) break
                            if (onRing) {
                                val v = change.position - c
                                val a = atan2(v.y, v.x)
                                var delta = a - last
                                if (delta > PI) delta -= (2 * PI).toFloat()
                                if (delta < -PI) delta += (2 * PI).toFloat()
                                last = a
                                acc += delta
                                while (acc > step) { scroll(1); acc -= step; moved = true }
                                while (acc < -step) { scroll(-1); acc += step; moved = true }
                                change.consume()
                            }
                        }
                        if (!moved) {
                            if (!onRing) center()
                            else {
                                val deg = Math.toDegrees(atan2(startVec.y, startVec.x).toDouble())
                                when {
                                    deg >= -45 && deg < 45 -> next()
                                    deg >= 45 && deg < 135 -> play()
                                    deg >= -135 && deg < -45 -> menu()
                                    else -> prev()
                                }
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                drawCircle(Brush.verticalGradient(listOf(colors.wheelTop, colors.wheelBottom)), r)
                drawCircle(colors.wheelEdge, r - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
                drawCircle(Brush.verticalGradient(listOf(colors.centerTop, colors.centerBottom)), r * 0.34f)
                drawCircle(colors.wheelEdge, r * 0.34f, style = Stroke(1.dp.toPx()))
            }
            val label = colors.wheelLabel
            val off = d * 0.40f
            Text("MENU", color = label, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.offset(y = -off))
            Text("▶❚❚", color = label, fontSize = 13.sp, modifier = Modifier.offset(y = off))
            Text("▶▶|", color = label, fontSize = 13.sp, modifier = Modifier.offset(x = off))
            Text("|◀◀", color = label, fontSize = 13.sp, modifier = Modifier.offset(x = -off))
        }
    }
}
