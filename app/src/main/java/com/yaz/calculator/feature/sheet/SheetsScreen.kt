package com.yaz.calculator.feature.sheet

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import com.yaz.calculator.ui.component.EmptyZone
import com.yaz.calculator.ui.component.LoadingMark
import com.yaz.calculator.ui.component.PageGutter
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import com.yaz.calculator.ui.component.PillItem
import com.yaz.calculator.ui.component.PillMenu
import com.yaz.calculator.ui.component.PillMotion
import com.yaz.calculator.ui.component.SwipeAction
import com.yaz.calculator.ui.component.SwipeRow
import com.yaz.calculator.ui.component.rememberPillMenu
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yaz.calculator.data.sheets.SheetStore
import com.yaz.calculator.navigation.LocalReadableInset
import com.yaz.calculator.ui.component.ZoneSurface
import com.yaz.calculator.ui.component.rememberHaptics
import com.yaz.calculator.ui.icon.AppIcons
import org.koin.compose.koinInject

/**
 * The sheets: a new one first, then the others, the last changed first,
 * each with its first lines. Cards wrap into columns on a wide screen.
 */
@Composable
fun SheetsScreen(padding: PaddingValues, grid: androidx.compose.foundation.lazy.grid.LazyGridState, onOpen: (String) -> Unit) {
    val store: SheetStore = koinInject()
    val sheets by store.sheets.collectAsState()
    val haptics = rememberHaptics()
    val inset = LocalReadableInset.current
    var deleted by remember { mutableStateOf<Pair<com.yaz.calculator.data.sheets.Sheet, Int>?>(null) }
    var renaming by remember { mutableStateOf<com.yaz.calculator.data.sheets.Sheet?>(null) }
    val loaded by store.loaded.collectAsState()
    val failed by store.isError.collectAsState()
    if (!loaded) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingMark(size = 72.dp) }
        return
    }
    if (failed) {
        Column(Modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.Center) {
            ErrorPanel(onRetry = { haptics.tick(); store.refresh() }, modifier = Modifier.fillMaxWidth())
        }
        return
    }
    val motion = MaterialTheme.motionScheme
    Box(Modifier.fillMaxSize()) {
    LazyVerticalGrid(
        state = grid,
        columns = GridCells.Adaptive(300.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = PageGutter + inset,
            end = PageGutter + inset,
            top = padding.calculateTopPadding() + 8.dp,
            bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            ZoneSurface(
                shape = MaterialTheme.shapes.extraLarge,
                accent = true,
                onClick = {
                    haptics.firm()
                    onOpen(store.create().id)
                },
                modifier = Modifier.fillMaxWidth()            ) {
                Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Icon(AppIcons.NoteAdd, contentDescription = null, modifier = Modifier.size(24.dp))
                    Text("New sheet", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 12.dp))
                }
            }
        }
        items(sheets, key = { it.id }) { sheet ->
            val menu = rememberPillMenu()
            // A swipe either way deletes, with Undo; held, Rename, Duplicate, Delete.
            fun delete() {
                val at = sheets.indexOfFirst { it.id == sheet.id }
                store.delete(sheet.id)
                haptics.done()
                deleted = sheet to at
            }
            // The card stays out where it was thrown while its gap closes, as the kit's dismissed row.
            val gone = SwipeAction(AppIcons.Delete, "Delete", danger = true, confirmValueChange = { true }) { delete() }
            val place = Modifier.animateItem(
                fadeInSpec = motion.defaultEffectsSpec(),
                placementSpec = motion.defaultSpatialSpec(),
                fadeOutSpec = motion.fastEffectsSpec()
            )
            SwipeRow(start = gone, end = gone, modifier = Modifier.fillMaxWidth().then(place).then(menu.tracker)) {
            ZoneSurface(
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).combinedClickable(
                    onClickLabel = "Open",
                    onLongClickLabel = "More",
                    onClick = {
                        haptics.tick()
                        onOpen(sheet.id)
                    },
                    onLongClick = menu::open
                )
            ) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                    // A name whole, on as many lines as it needs, in its own direction; a word wider than a line hyphenated.
                    // https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/main/java/com/yaz/contacts/feature/list/ForYou.kt
                    Text(
                        sheet.title.ifEmpty { "Sheet" },
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content, lineBreak = LineBreak.Simple, hyphens = Hyphens.Auto),
                        modifier = Modifier.fillMaxWidth()
                    )
                    val rest = sheet.text.lines().map { it.trim() }.filter { it.isNotEmpty() }.drop(1).take(3).joinToString("\n")
                    if (rest.isNotEmpty()) {
                        Text(
                            rest,
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                        )
                    }
                    Text(
                        DateUtils.getRelativeTimeSpanString(sheet.updated).toString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
            PillMenu(
                menu,
                listOf(
                    PillItem(AppIcons.Edit, "Rename", PillMotion.BOUNCE) { renaming = sheet },
                    PillItem(AppIcons.Copy, "Duplicate", PillMotion.BOUNCE) { haptics.done(); store.duplicate(sheet.id, "copy") },
                    PillItem(AppIcons.Delete, "Delete", PillMotion.WIGGLE, danger = true) { delete() }
                )
            )
            }
        }
    }
    // Deleted: Undo for a few seconds, floating at the foot.
    val last = deleted
    // As long as the calculator's Undo after a clear.
    LaunchedEffect(last) { if (last != null) { kotlinx.coroutines.delay(10_000); deleted = null } }
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation/samples/src/main/java/androidx/compose/animation/samples/AnimatedVisibilitySamples.kt#ExpandShrinkVerticallySample
    AnimatedVisibility(
        visible = last != null,
        enter = expandVertically(motion.defaultSpatialSpec(), expandFrom = Alignment.Top) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
    ) {
        ZoneSurface(shape = CircleShape, accent = true, onClick = {
            haptics.tick()
            deleted?.let { (sheet, at) -> store.restore(sheet, at) }
            deleted = null
        }, modifier = Modifier.heightIn(min = 48.dp)) {
            Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(AppIcons.Undo, contentDescription = null, modifier = Modifier.size(24.dp))
                Text("Undo", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
    renaming?.let { sheet -> RenameDialog(sheet.title, onDismiss = { renaming = null }) { name -> renaming = null; haptics.done(); store.rename(sheet.id, name) } }
    }
}

/**
 * The read that failed, as an empty page is: no zone around the words, centred, Try again under them.
 * https://raw.githubusercontent.com/213YaZ786/Frontr/main/app/src/main/java/com/frontr/app/ui/component/ErrorPanel.kt#ErrorPanel
 * not ported: AppError, present, ErrorAction, presentation (platform: one failure only)
 */
@Composable
private fun ErrorPanel(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    EmptyZone(
        title = "Sheets could not be opened",
        message = "",
        modifier = modifier,
        icon = null,
        actionLabel = "Try again",
        onAction = onRetry
    )
}

@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val state = androidx.compose.foundation.text.input.rememberTextFieldState(current)
    com.yaz.calculator.ui.component.ZoneAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename") },
        text = {
            androidx.compose.material3.OutlinedTextField(
                state = state,
                lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = { com.yaz.calculator.ui.component.BoldButton(filled = true, onClick = { state.text.toString().takeIf { it.isNotBlank() }?.let(onDone) }) { Text("Rename") } },
        dismissButton = { com.yaz.calculator.ui.component.QuietButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
