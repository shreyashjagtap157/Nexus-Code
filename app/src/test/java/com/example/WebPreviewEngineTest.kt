package com.example

import com.example.core.storage.PathGuard
import com.example.core.tools.WebPreviewEngine
import com.example.core.tools.WebPreviewEngine.ResourceResolution
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.StandardCharsets

class WebPreviewEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun resolveRequest_prefersInMemoryLiveBufferOverDiskFile() {
        val root = tempFolder.newFolder("webproj")
        File(root, "index.html").writeText("<h1>Disk Version</h1>")
        File(root, "app.js").writeText("console.log('disk');")
        val guard = PathGuard(root)

        val res = WebPreviewEngine.resolveRequest(
            urlString = "${WebPreviewEngine.PREVIEW_ORIGIN}/index.html",
            guard = guard,
            inMemoryFiles = mapOf("index.html" to "<h1>Live Unsaved Edit</h1>"),
            allowExternalNetwork = false
        )

        assertTrue(res is ResourceResolution.LocalBytes)
        val local = res as ResourceResolution.LocalBytes
        assertEquals("text/html", local.mimeType)
        assertEquals("utf-8", local.encoding)
        assertEquals("<h1>Live Unsaved Edit</h1>", String(local.bytes, StandardCharsets.UTF_8))

        val diskRes = WebPreviewEngine.resolveRequest(
            urlString = "${WebPreviewEngine.PREVIEW_ORIGIN}/app.js",
            guard = guard,
            inMemoryFiles = mapOf("index.html" to "<h1>Live Unsaved Edit</h1>"),
            allowExternalNetwork = false
        )
        assertTrue(diskRes is ResourceResolution.LocalFile)
        assertEquals("application/javascript", (diskRes as ResourceResolution.LocalFile).mimeType)
    }

    @Test
    fun resolveRequest_blocksPathTraversalAndDangerousSchemes() {
        val root = tempFolder.newFolder("sandbox")
        File(root, "index.html").writeText("<html></html>")
        val guard = PathGuard(root)

        val traversal = WebPreviewEngine.resolveRequest(
            urlString = "${WebPreviewEngine.PREVIEW_ORIGIN}/../../secret.txt",
            guard = guard,
            inMemoryFiles = emptyMap()
        )
        assertTrue(traversal is ResourceResolution.Blocked)
        assertEquals(403, (traversal as ResourceResolution.Blocked).statusCode)

        val encodedTraversal = WebPreviewEngine.resolveRequest(
            urlString = "${WebPreviewEngine.PREVIEW_ORIGIN}/%2e%2e/secret.txt",
            guard = guard,
            inMemoryFiles = emptyMap()
        )
        assertTrue(encodedTraversal is ResourceResolution.Blocked)
        assertEquals(403, (encodedTraversal as ResourceResolution.Blocked).statusCode)

        val fileScheme = WebPreviewEngine.resolveRequest(
            urlString = "file:///data/data/com.example/databases/app.db",
            guard = guard,
            inMemoryFiles = emptyMap()
        )
        assertTrue(fileScheme is ResourceResolution.Blocked)
        assertEquals(403, (fileScheme as ResourceResolution.Blocked).statusCode)
    }

    @Test
    fun resolveRequest_enforcesOfflineExternalNetworkPolicy() {
        val root = tempFolder.newFolder("offline")
        val guard = PathGuard(root)
        val externalUrl = "https://cdn.example.com/chart.min.js"

        val blocked = WebPreviewEngine.resolveRequest(
            urlString = externalUrl,
            guard = guard,
            inMemoryFiles = emptyMap(),
            allowExternalNetwork = false
        )
        assertTrue(blocked is ResourceResolution.Blocked)
        assertEquals(externalUrl, (blocked as ResourceResolution.Blocked).blockedExternalUrl)

        val allowed = WebPreviewEngine.resolveRequest(
            urlString = externalUrl,
            guard = guard,
            inMemoryFiles = emptyMap(),
            allowExternalNetwork = true
        )
        assertTrue(allowed is ResourceResolution.PassThrough)
    }

    @Test
    fun discoverHtmlEntries_prioritizesRootIndexAndSkipsIgnoredDirs() {
        val root = tempFolder.newFolder("site")
        File(root, "node_modules/pkg").mkdirs()
        File(root, "node_modules/pkg/index.html").writeText("ignored")
        File(root, "pages").mkdirs()
        File(root, "pages/about.html").writeText("about")
        File(root, "public").mkdirs()
        File(root, "public/index.html").writeText("public")
        File(root, "index.html").writeText("root")

        val guard = PathGuard(root)
        val entries = WebPreviewEngine.discoverHtmlEntries(root, guard)

        assertEquals(listOf("index.html", "public/index.html", "pages/about.html"), entries)
    }

    @Test
    fun buildPreviewEntry_handlesHtmlAndSyntheticHarnesses() {
        val htmlEntry = WebPreviewEngine.buildPreviewEntry(
            selectedHtmlPath = "public/index.html",
            activeFilePath = "src/app.js",
            activeFileContent = null,
            isDarkTheme = true
        )
        assertNotNull(htmlEntry)
        assertEquals("${WebPreviewEngine.PREVIEW_ORIGIN}/public/index.html", htmlEntry!!.virtualUrl)
        assertEquals("HTML Document", htmlEntry.modeLabel)

        val jsModuleEntry = WebPreviewEngine.buildPreviewEntry(
            selectedHtmlPath = null,
            activeFilePath = "src/widget.mjs",
            activeFileContent = "export function init() { console.log('hi'); }",
            isDarkTheme = true
        )
        assertNotNull(jsModuleEntry)
        assertEquals("JS Sandbox", jsModuleEntry!!.modeLabel)
        val wrapperHtml = jsModuleEntry.syntheticEntries.values.single()
        assertTrue(wrapperHtml.contains("""<script type="module" src="/src/widget.mjs"></script>"""))

        val cssEntry = WebPreviewEngine.buildPreviewEntry(
            selectedHtmlPath = null,
            activeFilePath = "styles.css",
            activeFileContent = "body { color: red; }",
            isDarkTheme = false
        )
        assertNotNull(cssEntry)
        assertEquals("CSS Style Preview", cssEntry!!.modeLabel)
        assertTrue(cssEntry.syntheticEntries.values.single().contains("""href="/styles.css""""))

        val nonWebEntry = WebPreviewEngine.buildPreviewEntry(
            selectedHtmlPath = null,
            activeFilePath = "Main.kt",
            activeFileContent = "fun main() {}",
            isDarkTheme = true
        )
        assertNull(nonWebEntry)
    }

    @Test
    fun navigationAndMimeHelpers_workSafely() {
        assertTrue(WebPreviewEngine.isSafeNavigationUrl("${WebPreviewEngine.PREVIEW_ORIGIN}/about.html", allowExternalNetwork = false))
        assertFalse(WebPreviewEngine.isSafeNavigationUrl("https://evil.example.org/phish", allowExternalNetwork = false))
        assertTrue(WebPreviewEngine.isSafeNavigationUrl("https://docs.example.org/", allowExternalNetwork = true))
        assertFalse(WebPreviewEngine.isSafeNavigationUrl("javascript:alert(1)", allowExternalNetwork = true))

        assertEquals("text/html", WebPreviewEngine.mimeTypeForPath("index.HTM"))
        assertEquals("application/javascript", WebPreviewEngine.mimeTypeForPath("app.mjs"))
        assertEquals("image/svg+xml", WebPreviewEngine.mimeTypeForPath("logo.svg"))
        assertEquals("text/css", WebPreviewEngine.mimeTypeForPath("main.css"))
    }

    @Test
    fun parseInspectedElementJson_parsesAttributesStylesAndRejectsMalformed() {
        val raw = """
            {
              "tag": "BUTTON",
              "id": "submit-btn",
              "className": "btn primary",
              "text": "Run Build",
              "domPath": "body > main#app > button#submit-btn",
              "rect": "120x48 @ 16,200",
              "childCount": 2,
              "attributes": { "type": "button", "disabled": "" },
              "styles": { "display": "inline-flex", "color": "rgb(255, 255, 255)" }
            }
        """.trimIndent()

        val parsed = WebPreviewEngine.parseInspectedElementJson(raw)
        assertNotNull(parsed)
        assertEquals("button", parsed!!.tag)
        assertEquals("submit-btn", parsed.idAttr)
        assertEquals("btn primary", parsed.classList)
        assertEquals("120x48 @ 16,200", parsed.rectSummary)
        assertEquals(2, parsed.childCount)
        assertTrue(parsed.attributes.any { it.first == "type" && it.second == "button" })
        assertTrue(parsed.computedStyles.any { it.first == "display" && it.second == "inline-flex" })

        assertNull(WebPreviewEngine.parseInspectedElementJson("not json"))
        assertNull(WebPreviewEngine.parseInspectedElementJson("""{"id": "missing-tag"}"""))
    }

    @Test
    fun parseDomTreeJson_andFormatByteCount_workCorrectly() {
        val rawTree = """
            [
              {"depth": 0, "tag": "BODY", "id": "", "className": "theme-dark", "childCount": 1, "selector": "body:nth-of-type(1)"},
              {"depth": 1, "tag": "MAIN", "id": "app", "className": "shell", "childCount": 3, "selector": "#app"}
            ]
        """.trimIndent()
        val nodes = WebPreviewEngine.parseDomTreeJson(rawTree)
        assertEquals(2, nodes.size)
        assertEquals("body", nodes[0].tag)
        assertEquals("#app", nodes[1].selector)
        assertEquals(3, nodes[1].childCount)

        assertTrue(WebPreviewEngine.parseDomTreeJson("invalid").isEmpty())
        assertEquals("512 B", WebPreviewEngine.formatByteCount(512))
        assertEquals("2.0 KB", WebPreviewEngine.formatByteCount(2048))
        assertEquals("—", WebPreviewEngine.formatByteCount(-1))
        assertTrue(WebPreviewEngine.buildInspectModeScript(true).contains(WebPreviewEngine.INSPECT_CHANNEL_PREFIX))
        assertTrue(WebPreviewEngine.buildDomTreeSnapshotScript().contains(WebPreviewEngine.DOM_TREE_CHANNEL_PREFIX))
    }
}
