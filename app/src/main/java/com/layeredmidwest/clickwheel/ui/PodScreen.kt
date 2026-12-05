package com.layeredmidwest.clickwheel.ui

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.layeredmidwest.clickwheel.MenuPage
import com.layeredmidwest.clickwheel.NowPlaying
import com.layeredmidwest.clickwheel.NowPlayingPage
import com.layeredmidwest.clickwheel.PodViewModel
import com.layeredmidwest.clickwheel.Source
import kotlinx.coroutines.delay

data class PodColors(
    val bodyTop: Color, val bodyBottom: Color,
    val wheelTop: Color, val wheelBottom: Color, val wheelEdge: Color, val wheelLabel: Color,
    val centerTop: Color, val centerBottom: Color, val bezel: Color,
) {
    companion object {
        val Silver = PodColors(
            bodyTop = Color(0xFFF4F4F6), bodyBottom = Color(0xFFD9D9DE),
            wheelTop = Color(0xFFFFFFFF), wheelBottom = Color(0xFFECECEF), wheelEdge = Color(0xFFC4C4CA),
            wheelLabel = Color(0xFFA2A2AA), centerTop = Color(0xFFF3F3F5), centerBottom = Color(0xFFDADADF),
            bezel = Color(0xFF2A2A2E),
        )
        val Black = PodColors(
            bodyTop = Color(0xFF2A2A2D), bodyBottom = Color(0xFF111113),
            wheelTop = Color(0xFF3A3A3E), wheelBottom = Color(0xFF26262A), wheelEdge = Color(0xFF151517),
            wheelLabel = Color(0xFFB9B9C0), centerTop = Color(0xFF2E2E32), centerBottom = Color(0xFF1C1C1F),
            bezel = Color(0xFF000000),
        )
    }
}

private val LcdText = Color(0xFF1B1B1F)
private val SelTop = Color(0xFF6DB3F2)
private val SelBottom = Color(0xFF2B6FC4)

@Composable
fun PodScreen(vm: PodViewModel) {
    val colors = if (vm.darkTheme) PodColors.Black else PodColors.Silver
    val haptic = LocalHapticFeedback.current

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(colors.bodyTop, colors.bodyBottom)))
            .systemBarsPadding()
            .padding(horizontal = 22.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The display
        Box(
            Modifier
                .fillMaxWidth()
                .weight(0.48f)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.bezel)
                .padding(5.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.White)
        ) {
            Display(vm)
        }

        Spacer(Modifier.height(26.dp))

        ClickWheel(
            colors = colors,
            onScroll = { d ->
                if (vm.canScroll(d)) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                vm.scroll(d)
            },
            onCenter = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); vm.select() },
            onMenu = { vm.menu() },
            onPlayPause = { vm.playPause() },
            onNext = { vm.next() },
            onPrevious = { vm.previous() },
            modifier = Modifier.fillMaxWidth().weight(0.52f),
        )
    }
}

@Composable
private fun Display(vm: PodViewModel) {
    val (page, selected) = vm.top
    Column(Modifier.fillMaxSize()) {
        TitleBar(page.title, vm.nowPlaying?.playing == true, vm.battery, vm.charging)
        when (page) {
            is MenuPage -> MenuList(page.items().map { it.label to it.chevron }, selected)
            is NowPlayingPage -> NowPlayingView(vm)
        }
    }
}

@Composable
private fun TitleBar(title: String, playing: Boolean, battery: Int, charging: Boolean) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(30.dp)
            .background(Brush.verticalGradient(listOf(Color(0xFFF7F7F9), Color(0xFFCFCFD6))))
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (playing) "▶" else "❚❚", fontSize = 11.sp, color = LcdText,
            modifier = Modifier.align(Alignment.CenterStart),
        )
        Text(
            title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = LcdText,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 40.dp),
        )
        Battery(battery, charging, Modifier.align(Alignment.CenterEnd))
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF9A9AA3)))
}

@Composable
private fun Battery(level: Int, charging: Boolean, modifier: Modifier) {
    val fill = if (level <= 15 && !charging) listOf(Color(0xFFF08A7E), Color(0xFFC9372A))
        else listOf(Color(0xFF8BE07A), Color(0xFF3E9E2F))
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (charging) Text("⚡", fontSize = 10.sp, color = LcdText)
        Box(
            Modifier.size(width = 22.dp, height = 11.dp)
                .border(1.dp, LcdText, RoundedCornerShape(2.dp))
                .padding(2.dp)
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth((level / 100f).coerceIn(0.05f, 1f)).background(Brush.verticalGradient(fill)))
        }
        Box(Modifier.size(width = 2.dp, height = 5.dp).background(LcdText))
    }
}

@Composable
private fun MenuList(items: List<Pair<String, Boolean>>, selected: Int) {
    val state = rememberLazyListState()
    LaunchedEffect(selected, items.size) {
        val visible = state.layoutInfo.visibleItemsInfo
        if (visible.isEmpty()) { state.scrollToItem(selected); return@LaunchedEffect }
        val first = visible.first().index
        val fullyVisible = visible.count { it.offset + it.size <= state.layoutInfo.viewportEndOffset }
        val last = first + fullyVisible - 1
        when {
            selected < first -> state.scrollToItem(selected)
            selected > last -> state.scrollToItem((selected - fullyVisible + 1).coerceAtLeast(0))
        }
    }
    LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
        itemsIndexed(items) { i, (label, chevron) ->
            val sel = i == selected
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .background(
                        if (sel) Brush.verticalGradient(listOf(SelTop, SelBottom))
                        else Brush.verticalGradient(listOf(Color.White, Color.White))
                    )
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label, color = if (sel) Color.White else LcdText, fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (chevron) Text("›", color = if (sel) Color.White else LcdText, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun NowPlayingView(vm: PodViewModel) {
    val np = vm.nowPlaying
    if (np == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Nothing playing", color = LcdText, fontSize = 16.sp)
        }
        return
    }
    val now by produceState(SystemClock.elapsedRealtime()) {
        while (true) { value = SystemClock.elapsedRealtime(); delay(200) }
    }
    val showVolume = now < vm.volumeVisibleUntil

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text(
            if (np.count > 0) "${np.index} of ${np.count}" else if (np.source == Source.YT) "YouTube Music" else "",
            color = LcdText, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Art(np, Modifier.fillMaxHeight().aspectRatio(1f))
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(np.title, color = LcdText, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(np.artist, color = LcdText, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(np.album, color = Color(0xFF55555C), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (np.source == Source.YT) Text("YouTube Music", color = Color(0xFFC4302B), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(10.dp))
        if (showVolume) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🔈", fontSize = 12.sp)
                Bar(vm.volume, Modifier.weight(1f).padding(horizontal = 6.dp))
                Text("🔊", fontSize = 12.sp)
            }
        } else {
            val frac = if (np.durationMs > 0) np.positionMs.toFloat() / np.durationMs else 0f
            Bar(frac, Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().padding(top = 3.dp)) {
                Text(fmt(np.positionMs), color = LcdText, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text("-" + fmt((np.durationMs - np.positionMs).coerceAtLeast(0)), color = LcdText, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun Art(np: NowPlaying, modifier: Modifier) {
    val shape = RoundedCornerShape(4.dp)
    val m = modifier.clip(shape).background(Color(0xFFE4E4E8))
    when {
        np.artBitmap != null -> Image(np.artBitmap.asImageBitmap(), null, m, contentScale = ContentScale.Crop)
        np.artBytes != null || np.artUri != null -> AsyncImage(
            model = np.artBytes ?: np.artUri, contentDescription = null, contentScale = ContentScale.Crop, modifier = m,
        )
        else -> Box(m, contentAlignment = Alignment.Center) { Text("♪", fontSize = 40.sp, color = Color(0xFF9A9AA3)) }
    }
}

@Composable
private fun Bar(fraction: Float, modifier: Modifier) {
    Box(
        modifier.height(10.dp)
            .border(1.dp, Color(0xFF8A8A92), RoundedCornerShape(2.dp))
            .padding(1.dp)
    ) {
        Box(
            Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(Brush.verticalGradient(listOf(SelTop, SelBottom)))
        )
    }
}

private fun fmt(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}
