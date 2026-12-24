package com.yaz.calculator.feature.settings


import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import com.yaz.calculator.BuildConfig
import com.yaz.calculator.R
import com.yaz.calculator.core.update.StoreLink
import com.yaz.calculator.core.update.UpdateMode
import com.yaz.calculator.core.update.Updates
import com.yaz.calculator.data.settings.ThemeMode
import com.yaz.calculator.engine.NumberStyle
import com.yaz.calculator.feature.calc.Eggs
import com.yaz.calculator.navigation.LocalReadableInset
import com.yaz.calculator.navigation.WidthClass
import com.yaz.calculator.ui.component.BoldButton
import com.yaz.calculator.ui.component.ChoiceDialog
import com.yaz.calculator.ui.component.FloatingFrame
import com.yaz.calculator.ui.component.FloatingTop
import com.yaz.calculator.ui.component.OneHandedMode
import com.yaz.calculator.ui.component.QuietButton
import com.yaz.calculator.ui.component.SettingsActionTile
import com.yaz.calculator.ui.component.SettingsFoldedSections
import com.yaz.calculator.ui.component.SettingsHeaderSpacer
import com.yaz.calculator.ui.component.SettingsListDetail
import com.yaz.calculator.ui.component.SettingsSection
import com.yaz.calculator.ui.component.SettingsSectionTitle
import com.yaz.calculator.ui.component.SettingsSwitchTile
import com.yaz.calculator.ui.component.SettingsTile
import com.yaz.calculator.ui.component.SettingsTileGrid
import com.yaz.calculator.ui.component.ZoneAlertDialog
import com.yaz.calculator.ui.component.rememberHaptics
import com.yaz.calculator.ui.icon.AppIcons
import com.yaz.calculator.ui.theme.TEXT_SCALES
import com.yaz.calculator.ui.theme.textScaleLabel
import com.yaz.calculator.ui.theme.textScaleOf
import org.koin.androidx.compose.koinViewModel

private enum class OpenDialog { NONE, THEME, TEXT_SIZE, UPDATES, ANGLE, CLEAR }

/** The groups of settings: folded one under another on a phone, a list and the open one's page on a wide window. */
private val CALCULATOR = SettingsSection("calculator", "Calculator", AppIcons.Calculate)
private val PRIVACY = SettingsSection("privacy", "Privacy", AppIcons.Lock)
private val APPEARANCE = SettingsSection("appearance", "Appearance", AppIcons.Palette)
private val ABOUT = SettingsSection("about", "About", AppIcons.Info)
private val SECTIONS = listOf(CALCULATOR, PRIVACY, APPEARANCE, ABOUT)

/**
 * A section's tiles: the switches first, then what opens something. About alone starts with Guide, then the update
 * source switch. A tile that another setting shows or hides (Pure black, Updates) comes late, so the ones before it
 * never move under the finger; the version stays last.
 * https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/main/java/com/yaz/contacts/feature/settings/SettingsScreen.kt#sectionTiles
 */
private fun sectionTiles(
    which: SettingsSection,
    tiles: Map<SettingsSection, List<SettingsSwitchTile>>,
    actions: Map<SettingsSection, List<SettingsActionTile>>
): List<SettingsTile> {
    val all =
        if (which == ABOUT) actions[which].orEmpty().take(1) + tiles[which].orEmpty() + actions[which].orEmpty().drop(1)
        else tiles[which].orEmpty() + actions[which].orEmpty()
    return all.sortedBy { if (it.id == "version") 3 else if (it.id == "black" || it.id == "updates") 2 else 1 }
}

/**
 * Settings as tiles, the page of Contacts with our tiles: the title bare and pinned, every setting a tile with its
 * value, the sections side by side on a wide window and folded on a phone, no back arrow, Android's Back leaves.
 * https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/main/java/com/yaz/contacts/feature/settings/SettingsScreen.kt#SettingsScreen
 * not ported: canLock, setScreenLock, lockAfter (platform: no app lock)
 * not ported: accounts, savedIn, shown, sortLabel, open (platform: no contacts here)
 */
@Composable
fun SettingsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = koinViewModel()) {
    val settings by viewModel.settings.collectAsState()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val haptics = rememberHaptics()
    var dialog by rememberSaveable { mutableStateOf(OpenDialog.NONE) }
    var sectionId by rememberSaveable { mutableStateOf(CALCULATOR.id) }
    val section = SECTIONS.first { it.id == sectionId }
    // On a phone every section starts folded; the one open stays open across a turn of the screen.
    var openId by rememberSaveable { mutableStateOf("") }
    val openSection = SECTIONS.firstOrNull { it.id == openId }
    // The page's scroll, held here so a drag on the header drives it.
    val compactScroll = rememberScrollState()
    val detailScroll = rememberSaveable(sectionId, saver = androidx.compose.foundation.ScrollState.Saver) {
        androidx.compose.foundation.ScrollState(0)
    }

    // Store can be installed while the app is away, so both are read again when the app comes back.
    var present by remember { mutableStateOf(StoreLink.present(context)) }
    var own by remember { mutableStateOf(StoreLink.selfUpdates(context)) }
    DisposableEffect(Unit) {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                present = StoreLink.present(context)
                own = StoreLink.selfUpdates(context)
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val angles = if (settings.degrees) "Degrees" else "Radians"
    val sample = NumberStyle.of(LocalConfiguration.current.locales[0], true).show("1234567.89")
    // Seven taps on the version, as on Android's own: the keys fall.
    var taps by remember { mutableStateOf(0 to 0L) }

    // Each tile a name and one short fact, no sentence and no final period.
    val tiles: Map<SettingsSection, List<SettingsSwitchTile>> = mapOf(
        CALCULATOR to listOf(
            SettingsSwitchTile(
                id = "grouping", name = "Digit grouping", title = "Digit grouping", icon = AppIcons.More,
                summary = sample,
                checked = settings.grouping, onChange = viewModel::setGrouping
            ),
            SettingsSwitchTile(
                id = "fractions", name = "Exact fractions", title = "Exact fractions", icon = AppIcons.Scale,
                summary = "3/4 = 0.75",
                checked = settings.exactFractions, onChange = viewModel::setExactFractions
            ),
            SettingsSwitchTile(
                id = "history", name = "Keep history", title = "Keep history", icon = AppIcons.History,
                summary = "Past calculations",
                checked = settings.keepHistory, onChange = viewModel::setKeepHistory
            )
        ),
        PRIVACY to listOf(
            SettingsSwitchTile(
                id = "recents", name = "Hide in recent apps", title = "Hide in recent apps", icon = AppIcons.Hidden,
                summary = "Blank preview in recent apps",
                checked = settings.hideInRecents, onChange = viewModel::setHideInRecents
            )
        ),
        APPEARANCE to listOf(
            SettingsSwitchTile(
                id = "black", name = "Pure black", title = "Pure black", icon = AppIcons.Night,
                summary = "Deeper blacks at night",
                // Only at night: the Light theme hides it.
                checked = settings.pureBlack, enabled = settings.themeMode != ThemeMode.LIGHT,
                onChange = viewModel::setPureBlack
            ),
            SettingsSwitchTile(
                id = "glass", name = "Glass effects", title = "Glass effects", icon = AppIcons.AutoAwesome,
                summary = "Liquid glass panes",
                checked = settings.glass, onChange = viewModel::setGlass
            ),
            // FlorisBoard's one-handed side as a switch: on, the thumb's buttons sit on the left (AppSurface).
            // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
            // not ported: ImeUi's keyboard, IME window and OneHandedPanel (platform: an app, no keyboard)
            SettingsSwitchTile(
                id = "leftHanded", name = "Left-handed", title = "Left-handed", icon = ImageVector.vectorResource(R.drawable.ic_swipe_left),
                summary = "Buttons on the left",
                checked = settings.oneHandedMode == OneHandedMode.START, onChange = viewModel::setLeftHanded
            )
        ),
        ABOUT to listOf(
            // Without Store the app always updates itself: the tile is not drawn, the Updates choice says how.
            SettingsSwitchTile(
                id = "self", name = "Update by itself", title = "Update by itself", icon = AppIcons.Update,
                summary = when {
                    !present -> "Store is not installed"
                    !own -> "Store updates this app"
                    else -> "Turn off to let Store update Calculator"
                },
                checked = !present || own, enabled = present,
                onChange = { on ->
                    StoreLink.setSelfUpdates(context, on)
                    own = on
                }
            )
        )
    )

    // What opens a choice or a link: tiles of the same grid, the value as the second line.
    val actions: Map<SettingsSection, List<SettingsActionTile>> = mapOf(
        CALCULATOR to listOf(
            SettingsActionTile(
                id = "angles", name = "Angles", title = "Angles", icon = AppIcons.Angle,
                value = angles, summary = angles,
                onClick = { dialog = OpenDialog.ANGLE }
            ),
            SettingsActionTile(
                id = "clear", name = "Clear history", title = "Clear history", icon = AppIcons.Delete,
                value = "Every calculation", summary = "Every calculation",
                onClick = { dialog = OpenDialog.CLEAR }
            )
        ),
        APPEARANCE to listOf(
            SettingsActionTile(
                id = "theme", name = "Theme", title = "Theme", icon = AppIcons.Brightness,
                value = themeLabel(settings.themeMode), summary = themeLabel(settings.themeMode),
                onClick = { dialog = OpenDialog.THEME }
            ),
            SettingsActionTile(
                id = "textSize", name = "Text size", title = "Text size", icon = AppIcons.FormatSize,
                value = textScaleLabel(textScaleOf(settings.textScale)),
                summary = textScaleLabel(textScaleOf(settings.textScale)),
                onClick = { dialog = OpenDialog.TEXT_SIZE }
            )
        ),
        ABOUT to listOfNotNull(
            SettingsActionTile(
                id = "guide", name = "Guide", title = "Guide", icon = AppIcons.Play,
                value = "See again", summary = "See again",
                onClick = {
                    viewModel.replayGuide()
                    onBack()
                }
            ),
            // Only while the app updates itself (no Store, or "Update by itself" on): with Store it does nothing.
            if (!present || own) SettingsActionTile(
                id = "updates", name = "Updates", title = "Updates", icon = AppIcons.Update,
                value = updatesLabel(settings.updates), summary = updatesLabel(settings.updates),
                onClick = { dialog = OpenDialog.UPDATES }
            ) else null,
            SettingsActionTile(
                id = "arithmetic", name = "Exact arithmetic", title = "Exact arithmetic", icon = AppIcons.Calculate,
                value = "AOSP, Apache 2.0",
                summary = "crcalc and ExactCalculator, Android Open Source Project and LineageOS, Apache License 2.0",
                onClick = { uriHandler.openUri("https://github.com/LineageOS/android_packages_apps_ExactCalculator") }
            ),
            SettingsActionTile(
                id = "algebra", name = "Computer algebra", title = "Computer algebra", icon = AppIcons.Functions,
                value = "Giac, GMP, MPFR",
                summary = "Giac by Bernard Parisse, Université Grenoble Alpes, GPL-3.0, with GMP and MPFR, LGPL-3.0",
                onClick = { uriHandler.openUri("https://github.com/geogebra/giac") }
            ),
            SettingsActionTile(
                id = "rates", name = "Exchange rates", title = "Exchange rates", icon = AppIcons.Currency,
                value = "Public domain",
                summary = "exchange-api by Fawaz Ahmed, public domain",
                onClick = { uriHandler.openUri("https://github.com/fawazahmed0/exchange-api") }
            ),
            SettingsActionTile(
                id = "source", name = "Source code", title = "Source code", icon = AppIcons.Code,
                value = "GitHub, GPL-3.0",
                summary = "github.com/213YaZ786/Calculator, GPL-3.0",
                onClick = { uriHandler.openUri("https://github.com/213YaZ786/Calculator") }
            ),
            SettingsActionTile(
                id = "version", name = "Calculator", title = "Calculator ${BuildConfig.VERSION_NAME}", icon = AppIcons.Info,
                value = BuildConfig.VERSION_NAME, summary = "",
                onClick = {
                    val now = System.currentTimeMillis()
                    val count = if (now - taps.second < 1_500) taps.first + 1 else 1
                    taps = count to now
                    if (count >= 7) {
                        taps = 0 to 0L
                        haptics.done()
                        Eggs.dropKeys()
                        onBack()
                    }
                }
            )
        )
    )

    // One section's page: its name, then its tiles: the switches first, then what opens something.
    val page: @Composable ColumnScope.(SettingsSection) -> Unit = { which ->
        SettingsSectionTitle(which.title)
        val list: List<SettingsTile> = sectionTiles(which, tiles, actions)
        if (list.isNotEmpty()) SettingsTileGrid(list)
    }

    // The window decides: a list and a page side by side from Medium up, folded sections on a phone upright.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = WidthClass.of(maxWidth) != WidthClass.COMPACT
        CompositionLocalProvider(LocalReadableInset provides if (wide) 0.dp else LocalReadableInset.current) {
            FloatingFrame(
                bottom = 0.dp,
                scroll = if (wide) detailScroll else compactScroll,
                softEdge = true,
                top = { FloatingTop("Settings") }
            ) { padding ->
                // FloatingTop's 8 dp under its row are half of the 16: the header counts for 8 dp less.
                val underRow = (padding.calculateTopPadding() - 8.dp).coerceAtLeast(0.dp)
                if (wide) {
                    SettingsListDetail(
                        // SettingsListDetail adds its own 24 dp: 8 dp less again gives the 16.
                        padding = PaddingValues(top = (underRow - 8.dp).coerceAtLeast(0.dp)),
                        sections = SECTIONS,
                        section = section,
                        onSection = { sectionId = it.id },
                        detailScroll = detailScroll,
                        detail = { page(section) }
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(compactScroll)
                            .padding(horizontal = LocalReadableInset.current)
                    ) {
                        SettingsHeaderSpacer(PaddingValues(top = underRow))
                        Spacer(Modifier.height(16.dp))
                        SettingsFoldedSections(SECTIONS, open = openSection, onOpen = { openId = it?.id.orEmpty() }) { which ->
                            val list: List<SettingsTile> = sectionTiles(which, tiles, actions)
                            if (list.isNotEmpty()) SettingsTileGrid(list)
                        }
                        Spacer(Modifier.height(24.dp))
                        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                    }
                }
            }
        }
    }

    when (dialog) {
        OpenDialog.THEME -> ChoiceDialog(
            title = "Theme",
            options = ThemeMode.entries.map { it to themeLabel(it) },
            selected = settings.themeMode,
            onPick = viewModel::setTheme,
            onDismiss = { dialog = OpenDialog.NONE }
        )
        OpenDialog.TEXT_SIZE -> ChoiceDialog(
            title = "Text size",
            options = TEXT_SCALES.map { it to textScaleLabel(it) },
            selected = textScaleOf(settings.textScale),
            onPick = viewModel::setTextScale,
            onDismiss = { dialog = OpenDialog.NONE }
        )
        OpenDialog.ANGLE -> ChoiceDialog(
            title = "Angles",
            options = listOf(true to "Degrees", false to "Radians"),
            selected = settings.degrees,
            onPick = viewModel::setDegrees,
            onDismiss = { dialog = OpenDialog.NONE }
        )
        OpenDialog.UPDATES -> ChoiceDialog(
            title = "Updates",
            options = UpdateMode.entries.map { it to updatesLabel(it) },
            selected = settings.updates,
            onPick = { mode ->
                viewModel.setUpdates(mode)
                // Installing needs Android's leave, asked when chosen.
                if (mode == UpdateMode.INSTALL && !Updates.canInstall(context)) Updates.allowInstalls(context)
            },
            onDismiss = { dialog = OpenDialog.NONE }
        )
        OpenDialog.CLEAR -> ClearHistoryDialog(viewModel::clearHistory) { dialog = OpenDialog.NONE }
        OpenDialog.NONE -> Unit
    }
}

/** The confirmation before the history is cleared, the same from Settings and from a history line. */
// https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/favorites/FavoritesScreen.kt#ClearFrequentsDialog
@Composable
internal fun ClearHistoryDialog(clearHistory: () -> Unit, onDismissRequest: () -> Unit) {
    val haptics = rememberHaptics()
    val okListener = {
        onDismissRequest()
        clearHistory()
        haptics.done()
    }
    ZoneAlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text("Clear the history?") },
        confirmButton = { BoldButton(filled = true, onClick = okListener) { Text("Clear", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { QuietButton(onClick = onDismissRequest) { Text("Cancel") } },
        refuseObscuredTaps = true
    )
}

private fun themeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> "Same as the system"
    ThemeMode.LIGHT -> "Light"
    ThemeMode.DARK -> "Dark"
}

// The tile's value and the dialog's choices: "Install" fits a tile.
// https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/main/java/com/yaz/contacts/feature/settings/SettingsScreen.kt#updatesLabel
private fun updatesLabel(mode: UpdateMode): String = when (mode) {
    UpdateMode.OFF -> "Off"
    UpdateMode.NOTIFY -> "Notify me"
    UpdateMode.INSTALL -> "Install"
}
