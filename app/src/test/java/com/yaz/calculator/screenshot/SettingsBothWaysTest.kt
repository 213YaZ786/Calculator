package com.yaz.calculator.screenshot

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import java.security.MessageDigest
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowApplicationPackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSigningInfo
import androidx.activity.compose.setContent
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.TextUnit
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.calculator.BuildConfig
import com.yaz.calculator.core.update.StoreLink
import com.yaz.calculator.data.settings.Settings
import com.yaz.calculator.data.settings.SettingsStore
import com.yaz.calculator.data.settings.ThemeMode
import com.yaz.calculator.feature.calc.Eggs
import com.yaz.calculator.ui.component.OneHandedMode
import com.yaz.calculator.ui.glass.GlassLook
import com.yaz.calculator.ui.glass.LocalGlass
import com.yaz.calculator.ui.theme.AppSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Every setting of the calculator turned one way, then the other: each switch tapped on its tile and read back from the
 * store, both glass looks, and the effects of the appearance read where the app draws them.
 * https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/SettingsBothWaysTest.kt#SettingsBothWaysTest
 * not ported: allowContacts, list, top, lastNameFirst, sortOrder, shownAccounts, onlyWithNumbers, trashDays, defaultAccount, editor (platform: no contacts here)
 * not ported: closeTheLock, allowUnlock, appLockOpen, locked, lock, lockAfterSeconds (platform: no app lock)
 * not ported: RecentsActivity, setRecentsScreenshotEnabled, hideInRecents (platform: MainActivity applies it itself)
 */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36], shadows = [SettingsBothWaysTest.SigningShadow::class])
class SettingsBothWaysTest : ScreenshotBase() {

    // Robolectric 4.18 has no hasSigningCertificate: its own, from its main branch, so that Store is looked up for real.
    @Implements(className = "android.app.ApplicationPackageManager", isInAndroidSdk = false)
    class SigningShadow : ShadowApplicationPackageManager() {
        // https://raw.githubusercontent.com/robolectric/robolectric/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowApplicationPackageManager.java#hasSigningCertificate
        @Implementation
        protected fun hasSigningCertificate(packageName: String, certificate: ByteArray, type: Int): Boolean {
            return try {
                val info = getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                info != null && hasCertificate(info, certificate, type)
            } catch (e: PackageManager.NameNotFoundException) {
                false
            }
        }

        // https://raw.githubusercontent.com/robolectric/robolectric/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowApplicationPackageManager.java#hasCertificate
        private fun hasCertificate(packageInfo: PackageInfo, certificate: ByteArray, type: Int): Boolean {
            val signingInfo = packageInfo.signingInfo
            val certificates: Array<Signature>? =
                if (signingInfo != null && signingInfo.apkContentsSigners != null && signingInfo.apkContentsSigners.isNotEmpty()) {
                    if (signingInfo.hasMultipleSigners()) null else signingInfo.signingCertificateHistory
                } else {
                    // Fall back to signatures, as checkSignatures does.
                    packageInfo.signatures?.takeIf { it.size == 1 }
                }
            if (certificates == null) return false
            for (signature in certificates) {
                var bytes = signature.toByteArray()
                if (type == PackageManager.CERT_INPUT_SHA256) {
                    bytes = MessageDigest.getInstance("SHA-256").digest(bytes)
                } else if (type != PackageManager.CERT_INPUT_RAW_X509) {
                    return false
                }
                if (bytes.contentEquals(certificate)) return true
            }
            return false
        }
    }

    private fun store(): SettingsStore = GlobalContext.get().get()

    private fun change(transform: (Settings) -> Settings) {
        store().update(transform)
        compose.waitForIdle()
    }

    private fun shows(description: String): Boolean =
        compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()

    private fun tap(description: String) {
        compose.onNodeWithContentDescription(description).performScrollTo().performClick()
        rest()
    }

    private fun settings(section: String, glass: Boolean = true) {
        show(Seeds.used.copy(settings = Seeds.settings.copy(glass = glass))) {
            compose.onNodeWithContentDescription("Settings").performClick()
            rest()
            compose.onNodeWithText(section).performScrollTo().performClick()
            rest()
        }
    }

    // The tile tapped one way, then back, the store read after each tap, in both glass looks.
    private fun bothWays(section: String, tile: String, read: (Settings) -> Boolean) {
        listOf(true, false).forEach { glass ->
            settings(section, glass)
            val was = read(store().current)
            tap(tile)
            assertEquals("$tile, glass $glass", !was, read(store().current))
            tap(tile)
            assertEquals("$tile, glass $glass", was, read(store().current))
        }
    }

    @Test
    fun grouping() = bothWays("Calculator", "Digit grouping") { it.grouping }

    @Test
    fun exactFractions() = bothWays("Calculator", "Exact fractions") { it.exactFractions }

    @Test
    fun keepHistory() = bothWays("Calculator", "Keep history") { it.keepHistory }

    @Test
    fun recents() = bothWays("Privacy", "Hide in recent apps") { it.hideInRecents }

    @Test
    fun pureBlackTile() = bothWays("Appearance", "Pure black") { it.pureBlack }

    @Test
    fun glassTile() = bothWays("Appearance", "Glass effects") { it.glass }

    @Test
    fun leftHanded() = bothWays("Appearance", "Left-handed") { it.oneHandedMode == OneHandedMode.START }

    // Left-handed, the main page's two round actions change sides.
    @Test
    fun leftHandedMovesTheActions() {
        show(Seeds.used)
        fun left(description: String) = compose.onNodeWithContentDescription(description).getBoundsInRoot().left
        assertTrue(left("History") < left("Settings"))
        change { it.copy(oneHandedMode = OneHandedMode.START) }
        assertTrue(left("Settings") < left("History"))
    }

    private class Seen(var scheme: ColorScheme? = null, var glass: GlassLook? = null, var body: TextUnit = TextUnit.Unspecified)

    // The app's own frame, AppSurface, as MainActivity draws every window in it: what it hands the screens.
    private fun surface(): Seen {
        val seen = Seen()
        show(Seeds.quiet)
        compose.activity.setContent {
            with(compose.activity) {
                AppSurface {
                    val scheme = MaterialTheme.colorScheme
                    val glass = LocalGlass.current
                    val body = MaterialTheme.typography.bodyLarge.fontSize
                    SideEffect {
                        seen.scheme = scheme
                        seen.glass = glass
                        seen.body = body
                    }
                }
            }
        }
        compose.waitForIdle()
        return seen
    }

    // Light gives a light ground, Dark a dark one, whatever the system.
    @Test
    fun themeMode() {
        val seen = surface()
        change { it.copy(themeMode = ThemeMode.LIGHT) }
        assertTrue(seen.scheme!!.background.luminance() > 0.5f)
        change { it.copy(themeMode = ThemeMode.DARK) }
        assertTrue(seen.scheme!!.background.luminance() < 0.5f)
    }

    // At night the ground turns black, and back; by day it changes nothing.
    @Test
    fun pureBlack() {
        val seen = surface()
        change { it.copy(themeMode = ThemeMode.DARK, pureBlack = true) }
        assertEquals(Color.Black, seen.scheme!!.background)
        change { it.copy(pureBlack = false) }
        assertNotEquals(Color.Black, seen.scheme!!.background)
        change { it.copy(themeMode = ThemeMode.LIGHT, pureBlack = true) }
        assertNotEquals(Color.Black, seen.scheme!!.background)
    }

    // Off: no glass look reaches the controls; on: back.
    @Test
    fun glass() {
        val seen = surface()
        change { it.copy(glass = false) }
        assertNull(seen.glass)
        change { it.copy(glass = true) }
        assertNotNull(seen.glass)
    }

    // Every text style grows by the step chosen, and comes back.
    @Test
    fun textScale() {
        val seen = surface()
        change { it.copy(textScale = 1f) }
        val normal = seen.body.value
        change { it.copy(textScale = 1.3f) }
        assertEquals(normal * 1.3f, seen.body.value, 0.01f)
        change { it.copy(textScale = 1f) }
        assertEquals(normal, seen.body.value, 0.01f)
    }

    // Seven taps on the version: the keys fall and Settings leaves. Six do nothing.
    @Test
    fun sevenTaps() {
        settings("About")
        val before = Eggs.fellAt
        val version = "Calculator ${BuildConfig.VERSION_NAME}"
        repeat(6) { tap(version) }
        assertEquals(before, Eggs.fellAt)
        assertTrue(shows(version))
        tap(version)
        assertNotEquals(0L, Eggs.fellAt)
        assertFalse(shows(version))
        assertTrue(shows("Settings"))
    }

    // Without Store the app updates itself: Updates is there, "Update by itself" is not.
    @Test
    fun updatesWithoutStore() {
        settings("About")
        assertTrue(shows("Updates"))
        assertFalse(shows("Update by itself"))
    }

    // Store installed, ours: it updates the app until "Update by itself" is on.
    @Test
    fun updatesWithStore() {
        val context = compose.activity.applicationContext
        val packages = shadowOf(context.packageManager)
        val key = arrayOf(Signature("0a0b"))
        val signed = Shadow.newInstanceOf(SigningInfo::class.java).also { Shadow.extract<ShadowSigningInfo>(it).setSignatures(key) }
        packages.getInternalMutablePackageInfo(context.packageName).apply {
            signatures = key
            signingInfo = signed
        }
        packages.installPackage(PackageInfo().apply {
            packageName = "com.yaz.store.debug"
            signatures = key
            signingInfo = signed
        })
        shadowOf(compose.activity.application).grantPermissions("com.yaz.store.debug.permission.DOOR")
        assertTrue(StoreLink.present(context))
        settings("About")
        assertFalse(shows("Updates"))
        tap("Update by itself")
        assertTrue(StoreLink.selfUpdates(context))
        assertTrue(shows("Updates"))
        tap("Update by itself")
        assertFalse(StoreLink.selfUpdates(context))
        assertFalse(shows("Updates"))
    }

    // The guide's tiles switch at a tap; Settings > Guide opens it again, its button Done.
    @Test
    fun guide() {
        show(Seed(settings = Seeds.settings.copy(welcomeSeen = false)))
        assertTrue(shows("Start"))
        val degrees = store().current.degrees
        tap("Angles")
        assertEquals(!degrees, store().current.degrees)
        tap("Left-handed")
        assertEquals(OneHandedMode.START, store().current.oneHandedMode)
        tap("Start")
        assertTrue(store().current.welcomeSeen)
        assertFalse(shows("Start"))
        compose.onNodeWithContentDescription("Settings").performClick()
        rest()
        compose.onNodeWithText("About").performScrollTo().performClick()
        rest()
        tap("Guide")
        assertTrue(shows("Done"))
        tap("Done")
        assertFalse(shows("Done"))
        assertTrue(store().current.welcomeSeen)
    }
}
