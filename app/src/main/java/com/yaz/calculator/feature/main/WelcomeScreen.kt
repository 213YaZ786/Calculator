package com.yaz.calculator.feature.main

import android.Manifest
import android.app.NotificationManager
import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yaz.calculator.CalculatorTile
import com.yaz.calculator.R
import com.yaz.calculator.core.update.StoreLink
import com.yaz.calculator.core.update.Updates
import com.yaz.calculator.data.settings.SettingsStore
import com.yaz.calculator.ui.component.LoadingMark
import com.yaz.calculator.ui.component.OneHandedMode
import com.yaz.calculator.ui.component.PageGutter
import com.yaz.calculator.ui.component.SetupTile
import com.yaz.calculator.ui.component.SetupTileGrid
import com.yaz.calculator.ui.component.StartCookie
import com.yaz.calculator.ui.icon.AppIcons
import org.koin.compose.koinInject

/**
 * The few choices worth making, the best one already set, as tiles: each is read from the system again each time the
 * screen comes back, and turns done by itself. Steps: Angles, the Quick Settings tile (API 33), updates (only without
 * Store: notifications, then installs), Left-handed.
 * https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/main/java/com/yaz/contacts/feature/main/WelcomeScreen.kt#rememberSetupTiles
 * not ported: setup, contactsAllowed, contactsRefused (platform: no permission needed)
 */
@Composable
internal fun rememberSetupTiles(): List<SetupTile> {
    val context = LocalContext.current
    val resources = LocalResources.current
    var checks by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        checks++
        onPauseOrDispose { }
    }
    val canInstall = remember(checks) { Updates.canInstall(context) }
    val notificationsAllowed = remember(checks) { context.getSystemService(NotificationManager::class.java).areNotificationsEnabled() }
    // When Store installs the app's updates, the app asks nothing about them.
    val viaStore = remember(checks) { StoreLink.viaStore(context) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { checks++ }
    var tileAdded by rememberSaveable { mutableStateOf(false) }

    val store: SettingsStore = koinInject()
    val settings by store.settings.collectAsState()
    val oneHandedMode = settings.oneHandedMode

    return listOfNotNull(
        SetupTile(
            id = "angles", name = "Angles", title = "Angles", icon = AppIcons.Angle,
            state = if (settings.degrees) "Degrees" else "Radians",
            summary = "Sine, cosine and tangent",
            done = true, required = false,
            onClick = { store.update { it.copy(degrees = !it.degrees) } }
        ),
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) SetupTile(
            id = "tile", name = "Quick Settings", title = "Quick Settings", icon = AppIcons.Calculate,
            state = if (tileAdded) "Added" else "Not added",
            summary = "Calculator's tile",
            done = tileAdded, required = false,
            onClick = {
                val bar = context.getSystemService(StatusBarManager::class.java)
                bar.requestAddTileService(
                    ComponentName(context, CalculatorTile::class.java),
                    resources.getString(R.string.app_name),
                    Icon.createWithResource(context, R.drawable.ic_tile),
                    ContextCompat.getMainExecutor(context)
                ) { result ->
                    tileAdded = result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                        result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                }
            }
        ) else null,
        if (!viaStore) SetupTile(
            id = "updates", name = "Updates", title = "Updates", icon = AppIcons.Update,
            state = if (canInstall && notificationsAllowed) "Allowed" else "Not allowed",
            summary = "New versions from GitHub",
            done = canInstall && notificationsAllowed, required = false,
            onClick = {
                if (!notificationsAllowed) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                else if (!canInstall) Updates.allowInstalls(context)
            }
        ) else null,
        SetupTile(
            id = "leftHanded", name = "Left-handed", title = "Left-handed", icon = ImageVector.vectorResource(R.drawable.ic_swipe_left),
            state = if (oneHandedMode == OneHandedMode.START) "On" else "Off",
            summary = "Buttons on the left",
            done = oneHandedMode == OneHandedMode.START, required = false,
            onClick = {
                store.update { it.copy(oneHandedMode = if (it.oneHandedMode == OneHandedMode.START) OneHandedMode.END else OneHandedMode.START) }
            }
        )
    )
}

/**
 * The guide: the running mark, one line saying what the app is, the tiles, then the round Start (Done when reopened
 * from Settings), never waiting. [onStart] gets the button's centre in the window, where the app opens from.
 * https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/main/java/com/yaz/contacts/feature/main/WelcomeScreen.kt#WelcomeScreen
 * not ported: asked, LaunchedEffect (platform: no permission needed)
 */
@Composable
fun WelcomeScreen(reopened: Boolean = false, onStart: (origin: Offset) -> Unit) {
    WelcomeContent(rememberSetupTiles(), reopened, onStart)
}

/**
 * What the guide draws from the tiles it is given: the mark, one line, the tiles, Start, as one block centred in the
 * window.
 * https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/main/java/com/yaz/contacts/feature/main/WelcomeScreen.kt#WelcomeContent
 */
@Composable
internal fun WelcomeContent(tiles: List<SetupTile>, reopened: Boolean, onStart: (origin: Offset) -> Unit) {
    val steps = tiles
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen = maxHeight
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .widthIn(max = 720.dp).fillMaxWidth().heightIn(min = screen)
                    .windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 8.dp)
            ) {
                LoadingMark(size = 160.dp)
                Spacer(Modifier.height(16.dp))
                Text(
                    "Exact calculator, converter and sheets",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = PageGutter)
                )
                Spacer(Modifier.height(24.dp))
                SetupTileGrid(steps)
                Spacer(Modifier.height(40.dp))
                StartCookie(description = if (reopened) "Done" else "Start", onClick = onStart)
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }
    }
}
