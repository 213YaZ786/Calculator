package com.yaz.calculator

import java.io.File
import java.util.Properties
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

// Read in the merged manifest the unit tests run on, named by the Android Gradle plugin in
// com/android/tools/test_config.properties (android_merged_manifest): what the application declares, Store's door, and
// what each component opens to other apps.
// https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/ManifestTest.kt#ManifestTest
class ManifestTest {

    private val android = "http://schemas.android.com/apk/res/android"

    private fun merged(): Element {
        val props = Properties()
        val stream = javaClass.classLoader!!.getResourceAsStream("com/android/tools/test_config.properties")
        assertNotNull("test_config.properties missing", stream)
        stream!!.use { props.load(it) }
        val file = File(props.getProperty("android_merged_manifest"))
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(file).documentElement
    }

    private fun Element.attr(name: String): String = getAttributeNS(android, name)

    private fun Element.all(tag: String): List<Element> {
        val nodes = getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private fun application(): Element = merged().all("application").single()

    private fun component(tag: String, name: String): Element = application().all(tag).single { it.attr("name") == name }

    private fun actions(component: Element): Set<String> = component.all("action").map { it.attr("name") }.toSet()

    @Test
    fun `the application enforces intent filters and keeps memtag sync`() {
        val application = application()
        assertEquals("enforceIntentFilter", application.attr("intentMatchingFlags"))
        assertEquals("sync", application.attr("memtagMode"))
    }

    // Predictive back off (the user, 2026-12-04), the opt-out of https://developer.android.com/guide/navigation/custom-back/predictive-back-gesture#opt-predictive
    @Test
    fun `the application turns predictive back off`() {
        assertEquals("false", application().attr("enableOnBackInvokedCallback"))
    }

    @Test
    fun `Store's door is asked for`() {
        val names = merged().all("uses-permission").map { it.attr("name") }
        assertTrue("com.yaz.store.permission.DOOR" in names)
    }

    // The debug Store's door stands behind its own permission, or a debug build never reaches it (StoreLink's header).
    @Test
    fun `the debug Store's door is asked for in a debug build`() {
        val names = merged().all("uses-permission").map { it.attr("name") }
        assertTrue("com.yaz.store.debug.permission.DOOR" in names)
    }

    // The unit tests run on the debug build, whose manifest adds the debug Store (src/debug/AndroidManifest.xml).
    @Test
    fun `Store and the debug Store are seen`() {
        val packages = merged().all("queries").flatMap { it.all("package") }.map { it.attr("name") }.toSet()
        assertTrue("com.yaz.store" in packages)
        assertTrue("com.yaz.store.debug" in packages)
    }

    // Nothing else of ours is open: a new exported component is written here, or this turns red.
    @Test
    fun `only three components of the app are open to others`() {
        val open = listOf("activity", "activity-alias", "service", "receiver", "provider")
            .flatMap { application().all(it) }
            .filter { it.attr("exported") == "true" && it.attr("name").startsWith("com.yaz.calculator") }
            .map { it.attr("name") }.toSet()
        assertEquals(
            setOf(
                "com.yaz.calculator.MainActivity",
                "com.yaz.calculator.processtext.ProcessTextActivity",
                "com.yaz.calculator.CalculatorTile",
                "com.yaz.calculator.DebugUpdateReceiver"
            ),
            open
        )
        assertEquals("android.permission.DUMP", component("receiver", "com.yaz.calculator.DebugUpdateReceiver").attr("permission"))
    }

    @Test
    fun `the main page is the launcher's and the calculator's`() {
        val main = component("activity", "com.yaz.calculator.MainActivity")
        assertEquals(setOf("android.intent.action.MAIN"), actions(main))
        assertEquals(
            setOf("android.intent.category.LAUNCHER", "android.intent.category.APP_CALCULATOR"),
            main.all("category").map { it.attr("name") }.toSet()
        )
    }

    // The selected text alone: nothing shared (SEND), its own task, never in the recents.
    @Test
    fun `the panel takes the selected text and nothing else`() {
        val panel = component("activity", "com.yaz.calculator.processtext.ProcessTextActivity")
        assertEquals("true", panel.attr("exported"))
        assertEquals(setOf("android.intent.action.PROCESS_TEXT", "android.intent.action.PROCESS_TEXT_READONLY"), actions(panel))
        assertEquals(setOf("android.intent.category.DEFAULT"), panel.all("category").map { it.attr("name") }.toSet())
        assertEquals(listOf("text/plain"), panel.all("data").map { it.attr("mimeType") })
        assertTrue(panel.hasAttributeNS(android, "taskAffinity"))
        assertEquals("", panel.attr("taskAffinity"))
        assertEquals("true", panel.attr("excludeFromRecents"))
    }

    @Test
    fun `the tile keeps its filter behind the system's permission`() {
        val tile = component("service", "com.yaz.calculator.CalculatorTile")
        assertEquals("true", tile.attr("exported"))
        assertEquals(setOf("android.service.quicksettings.action.QS_TILE"), actions(tile))
        assertEquals("android.permission.BIND_QUICK_SETTINGS_TILE", tile.attr("permission"))
    }

    @Test
    fun `the update notice and Giac are closed to other apps`() {
        val updated = component("receiver", "com.yaz.calculator.core.update.UpdatedReceiver")
        assertEquals("false", updated.attr("exported"))
        assertEquals(setOf("android.intent.action.MY_PACKAGE_REPLACED"), actions(updated))
        val giac = component("service", "com.yaz.calculator.engine.giac.GiacService")
        assertEquals("false", giac.attr("exported"))
        assertEquals("true", giac.attr("isolatedProcess"))
        assertEquals(emptySet<String>(), actions(giac))
    }
}
