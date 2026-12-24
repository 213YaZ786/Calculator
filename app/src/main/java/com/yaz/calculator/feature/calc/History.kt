package com.yaz.calculator.feature.calc

import com.yaz.calculator.ui.component.PageGutter
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.IntOffset
import android.text.format.DateUtils
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yaz.calculator.feature.settings.ClearHistoryDialog
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import com.yaz.calculator.ui.component.PillItem
import com.yaz.calculator.ui.component.PillMenu
import com.yaz.calculator.ui.component.PillMotion
import com.yaz.calculator.ui.component.SwipeAction
import com.yaz.calculator.ui.component.SwipeRow
import com.yaz.calculator.ui.component.rememberPillMenu
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yaz.calculator.data.history.Entry
import com.yaz.calculator.engine.NumberStyle
import com.yaz.calculator.ui.component.EmptyZone
import com.yaz.calculator.ui.component.ZoneSurface
import com.yaz.calculator.ui.component.rememberHaptics
import com.yaz.calculator.ui.glass.LocalGlass
import com.yaz.calculator.ui.icon.AppIcons
import java.text.DateFormat
import java.util.Date

/**
 * Past calculations, the newest nearest the keys as on a paper roll, by day.
 * The expression of a line writes it again; its result is taken where the
 * cursor is.
 */
@Composable
fun HistoryList(vm: CalcViewModel, style: NumberStyle, padding: PaddingValues, onTaken: () -> Unit, state: androidx.compose.foundation.lazy.LazyListState, modifier: Modifier = Modifier) {
    val data by vm.entries.collectAsState()
    val haptics = rememberHaptics()
    val entries = data.entries
    if (entries.isEmpty()) {
        Column(modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.Center) {
            EmptyZone(title = "No calculations yet", message = "Each result appears here.", icon = AppIcons.History, modifier = Modifier.fillMaxWidth())
        }
        return
    }
    // Newest first in the list, drawn from the bottom up.
    val rows = remember(entries) { rowsOf(entries) }
    var clearing by remember { mutableStateOf(false) }
    if (clearing) ClearHistoryDialog(vm::clearHistory) { clearing = false }
    // The newest line is brought to the bottom when one is added.
    LaunchedEffect(entries.lastOrNull()?.at) { state.scrollToItem(0) }
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val place = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    LazyColumn(
        modifier.fillMaxSize(),
        state = state,
        reverseLayout = true,
        // The bottom as given, so that beside the keys the last line is level with their bottom row.
        contentPadding = PaddingValues(start = PageGutter, end = PageGutter, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding()),
        verticalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.Bottom)
    ) {
        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/samples/src/main/java/androidx/compose/foundation/samples/LazyDslSamples.kt#AnimateItemSample
        items(rows, key = { it.key }) { row ->
            val item = Modifier.animateItem(fadeInSpec = fade, placementSpec = place, fadeOutSpec = fade)
            when (row) {
                is Row.Day -> Text(
                    row.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = LocalGlass.current?.headingTint ?: MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = item.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp)
                )
                is Row.Line -> Line(vm, style, row.entry, onTaken, { clearing = true }, item)
            }
        }
    }
}

/**
 * A past calculation: a tap on its expression writes it again, on its result
 * takes the result; a swipe either way or its long press menu removes it.
 */
@Composable
private fun Line(vm: CalcViewModel, style: NumberStyle, entry: Entry, onTaken: () -> Unit, onClear: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = rememberHaptics()
    val menu = rememberPillMenu()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val delete = SwipeAction(AppIcons.Delete, "Delete", danger = true) { feelIt(haptics, vm.deleteEntry(entry)) }
    // A line in view works out the stored results its expression holds, again if the file opened late.
    val data by vm.entries.collectAsState()
    androidx.compose.runtime.LaunchedEffect(entry.expression, data.stored.size) {
        entry.expression.filter(com.yaz.calculator.engine.Sym::isRef).forEach(vm::showLater)
    }
    SwipeRow(start = delete, end = delete, modifier = modifier.fillMaxWidth().then(menu.tracker)) {
        ZoneSurface(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 4.dp)) {
                HistoryFormulaContainer(
                    style.show(vm.spelled(entry.expression)),
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .combinedClickable(onClickLabel = "Write again", onLongClickLabel = "More", onLongClick = { menu.open() }) {
                            feelIt(haptics, vm.takeExpression(entry))
                            onTaken()
                        }
                        .heightIn(min = 48.dp)
                        .wrapContentHeight()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )
                Text(
                    "= " + style.show(entry.shown),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .combinedClickable(onClickLabel = "Use this result", onLongClickLabel = "More", onLongClick = { menu.open() }) {
                            feelIt(haptics, vm.takeResult(entry))
                            onTaken()
                        }
                        .heightIn(min = 48.dp)
                        .wrapContentHeight()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
        }
        PillMenu(
            menu,
            menuResult(vm, haptics, "Copy the result", {
                haptics.done()
                scope.launch { vm.copyContent(style, entry)?.let { clipboard.setClipEntry(ClipEntry(it)) } }
            }, entry.result, entry.degrees) + listOf(
                PillItem(AppIcons.Delete, "Delete", PillMotion.WIGGLE, danger = true) { feelIt(haptics, vm.deleteEntry(entry)) },
                PillItem(AppIcons.Delete, "Clear the history", PillMotion.WIGGLE, danger = true) { onClear() }
            )
        )
    }
}

/**
 * A formula on one line, as wide as it is: a short one at the end, a long one read from its beginning, scrolled
 * sideways and faded where it is cut.
 */
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_ExactCalculator/lineage-24.0/res/layout/history_item.xml#history_formula_container
@Composable
private fun HistoryFormulaContainer(text: String, modifier: Modifier = Modifier) {
    val scroll = rememberScrollState()
    BoxWithConstraints(modifier) {
        val width = maxWidth
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            maxLines = 1,
            softWrap = false,
            // A formula that fits leaves the swipe to the row.
            modifier = Modifier.fadedEdges(scroll).widthIn(min = width)
        )
    }
}

/**
 * One line scrolled sideways by the finger, faded where it is cut: a history line's formula, a sheet's result. A line
 * that fits leaves the swipe to what is around it.
 */
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/samples/src/main/java/androidx/compose/foundation/samples/BasicMarqueeSamples.kt#BasicMarqueeWithFadedEdgesSample
// not ported: BasicMarqueeWithFadedEdgesSample (in app/src/main/java/com/yaz/calculator/feature/calc/History.kt#fadedEdges)
// not ported: basicMarquee, MarqueeSpacing, iterations (platform: scrolled by finger)
internal fun Modifier.fadedEdges(scroll: ScrollState): Modifier {
    val edgeWidth = 32.dp
    fun ContentDrawScope.drawFadedEdge(leftEdge: Boolean) {
        val edgeWidthPx = edgeWidth.toPx()
        drawRect(
            topLeft = Offset(if (leftEdge) 0f else size.width - edgeWidthPx, 0f),
            size = Size(edgeWidthPx, size.height),
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, Color.Black),
                startX = if (leftEdge) 0f else size.width,
                endX = if (leftEdge) edgeWidthPx else size.width - edgeWidthPx
            ),
            blendMode = BlendMode.DstIn
        )
    }
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            if (scroll.value > 0) drawFadedEdge(leftEdge = true)
            if (scroll.value < scroll.maxValue) drawFadedEdge(leftEdge = false)
        }
        .horizontalScroll(scroll, enabled = scroll.maxValue > 0 && scroll.maxValue < Int.MAX_VALUE)
}

private sealed interface Row {
    val key: String

    class Day(val label: String, override val key: String) : Row
    class Line(val entry: Entry, override val key: String) : Row
}

/** The lines newest first, a day's name after its last line (the list is drawn upwards). */
private fun rowsOf(entries: List<Entry>): List<Row> {
    val out = ArrayList<Row>()
    var day: String? = null
    // A line's key is its entry's, the same once another is deleted; two alike are told apart.
    val alike = HashMap<String, Int>()
    for (e in entries.asReversed()) {
        val label = dayLabel(e.at)
        if (day != null && label != day) out += Row.Day(day, "day-$day")
        day = label
        val key = "line-${e.at}-${e.expression}"
        val n = alike.merge(key, 1, Int::plus)
        out += Row.Line(e, "$key-$n")
    }
    if (day != null) out += Row.Day(day, "day-$day")
    return out
}

private fun dayLabel(at: Long): String = when {
    DateUtils.isToday(at) -> "Today"
    DateUtils.isToday(at + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
    else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at))
}
