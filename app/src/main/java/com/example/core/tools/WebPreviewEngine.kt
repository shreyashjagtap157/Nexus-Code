package com.example.core.tools

import com.example.core.storage.PathGuard
import com.example.core.storage.PathSecurityException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Pure-Kotlin request routing, MIME mapping, HTML harness generation, and security
 * boundary enforcement for Anvil Code's embedded HTML/JS live preview pane.
 */
object WebPreviewEngine {

    const val PREVIEW_HOST = "anvil-preview.local"
    const val PREVIEW_ORIGIN = "https://$PREVIEW_HOST"
    const val INSPECT_CHANNEL_PREFIX = "__ANVIL_INSPECT__:"
    const val DOM_TREE_CHANNEL_PREFIX = "__ANVIL_DOM_TREE__:"
    private const val MAX_ASSET_BYTES = 15L * 1024L * 1024L
    private val inspectorJson = Json { ignoreUnknownKeys = true }

    enum class ConsoleLevel(val label: String) {
        LOG("LOG"),
        INFO("INFO"),
        WARN("WARN"),
        ERROR("ERROR")
    }

    enum class InspectorTab(val label: String) {
        CONSOLE("Console"),
        NETWORK("Network"),
        ELEMENTS("Elements")
    }

    enum class ConsoleFilter(val label: String) {
        ALL("All"),
        WARN("Warn+"),
        ERROR("Errors")
    }

    data class ConsoleEntry(
        val id: Long,
        val level: ConsoleLevel,
        val message: String,
        val sourceId: String,
        val lineNumber: Int,
        val timestampMs: Long
    )

    data class NetworkRequestEntry(
        val id: Long,
        val method: String,
        val url: String,
        val displayPath: String,
        val statusCode: Int,
        val statusText: String,
        val mimeType: String,
        val sourceLabel: String,
        val byteCount: Long,
        val durationMs: Long,
        val blockedExternal: Boolean,
        val timestampMs: Long
    )

    data class InspectedElementInfo(
        val tag: String,
        val idAttr: String,
        val classList: String,
        val textPreview: String,
        val domPath: String,
        val rectSummary: String,
        val childCount: Int,
        val attributes: List<Pair<String, String>>,
        val computedStyles: List<Pair<String, String>>
    )

    data class DomTreeNode(
        val depth: Int,
        val tag: String,
        val idAttr: String,
        val classList: String,
        val childCount: Int,
        val selector: String
    )

    enum class PreviewViewport(val label: String, val widthDp: Int?) {
        RESPONSIVE("Fit", null),
        MOBILE("375px", 375),
        TABLET("768px", 768)
    }

    data class PreviewEntry(
        val virtualUrl: String,
        val sourceRelativePath: String,
        val modeLabel: String,
        val syntheticEntries: Map<String, String> = emptyMap()
    )

    sealed class ResourceResolution {
        data class LocalBytes(
            val bytes: ByteArray,
            val mimeType: String,
            val encoding: String?
        ) : ResourceResolution()

        data class LocalFile(
            val file: File,
            val mimeType: String,
            val encoding: String?
        ) : ResourceResolution()

        data class Blocked(
            val statusCode: Int,
            val reason: String,
            val blockedExternalUrl: String? = null
        ) : ResourceResolution()

        data object NotFound : ResourceResolution()
        data object PassThrough : ResourceResolution()
    }

    fun isWebPreviewableFile(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val ext = path.substringAfterLast('.', "").lowercase()
        return ext in setOf("html", "htm", "css", "js", "mjs", "svg")
    }

    fun isHtmlFile(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val ext = path.substringAfterLast('.', "").lowercase()
        return ext == "html" || ext == "htm"
    }

    /**
     * Collects workspace `.html`/`.htm` files cleanly via [PathGuard] respecting ignore rules.
     */
    fun discoverHtmlEntries(workspaceRoot: File?, guard: PathGuard?): List<String> {
        if (workspaceRoot == null || !workspaceRoot.exists() || !workspaceRoot.isDirectory || guard == null) {
            return emptyList()
        }
        val results = mutableListOf<String>()
        val queue = ArrayDeque<File>()
        queue.add(workspaceRoot)
        var visited = 0
        while (queue.isNotEmpty() && visited < 1500) {
            val dir = queue.removeFirst()
            val children = dir.listFiles()?.sortedBy { it.name.lowercase() } ?: continue
            for (child in children) {
                visited++
                val rel = runCatching { guard.relativeToRoot(child) }.getOrNull() ?: continue
                if (guard.isIgnored(rel, isDir = child.isDirectory)) continue
                if (child.isDirectory) {
                    if (!child.name.startsWith(".")) queue.add(child)
                } else if (isHtmlFile(rel)) {
                    results.add(rel)
                }
            }
        }
        return results.sortedWith(
            compareBy<String>(
                {
                    when (it.lowercase()) {
                        "index.html" -> 0
                        "public/index.html", "src/index.html" -> 1
                        else -> 2
                    }
                },
                { it.count { ch -> ch == '/' } },
                { it.lowercase() }
            )
        )
    }

    /**
     * Builds the preview entry point for an open web file or selected workspace HTML page.
     */
    fun buildPreviewEntry(
        selectedHtmlPath: String?,
        activeFilePath: String?,
        activeFileContent: String?,
        isDarkTheme: Boolean
    ): PreviewEntry? {
        val chosenHtml = selectedHtmlPath?.takeIf { isHtmlFile(it) }
        if (chosenHtml != null) {
            val normalized = chosenHtml.trimStart('/')
            return PreviewEntry(
                virtualUrl = "$PREVIEW_ORIGIN/$normalized",
                sourceRelativePath = normalized,
                modeLabel = "HTML Document"
            )
        }

        val active = activeFilePath?.trimStart('/') ?: return null
        val ext = active.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "svg" -> {
                val harnessPath = "__anvil_svg_preview__.html"
                val html = buildSvgHarnessHtml(active, isDarkTheme)
                PreviewEntry(
                    virtualUrl = "$PREVIEW_ORIGIN/$harnessPath",
                    sourceRelativePath = active,
                    modeLabel = "SVG Canvas",
                    syntheticEntries = mapOf(harnessPath to html)
                )
            }
            "css" -> {
                val harnessPath = "__anvil_css_preview__.html"
                val html = buildCssHarnessHtml(active, isDarkTheme)
                PreviewEntry(
                    virtualUrl = "$PREVIEW_ORIGIN/$harnessPath",
                    sourceRelativePath = active,
                    modeLabel = "CSS Style Preview",
                    syntheticEntries = mapOf(harnessPath to html)
                )
            }
            "js", "mjs" -> {
                val harnessPath = "__anvil_js_preview__.html"
                val html = buildJsHarnessHtml(active, activeFileContent.orEmpty(), isDarkTheme)
                PreviewEntry(
                    virtualUrl = "$PREVIEW_ORIGIN/$harnessPath",
                    sourceRelativePath = active,
                    modeLabel = "JS Sandbox",
                    syntheticEntries = mapOf(harnessPath to html)
                )
            }
            else -> null
        }
    }

    fun resolveRequest(
        urlString: String,
        guard: PathGuard?,
        inMemoryFiles: Map<String, String>,
        syntheticEntries: Map<String, String> = emptyMap(),
        allowExternalNetwork: Boolean = false
    ): ResourceResolution {
        val uri = runCatching { URI(urlString) }.getOrNull()
            ?: return ResourceResolution.Blocked(400, "Malformed URL")

        val scheme = uri.scheme?.lowercase().orEmpty()
        when (scheme) {
            "data", "blob" -> return ResourceResolution.PassThrough
            "http", "https" -> Unit
            else -> return ResourceResolution.Blocked(403, "Blocked unsupported scheme: $scheme")
        }

        val host = uri.host?.lowercase().orEmpty()
        if (host != PREVIEW_HOST) {
            return if (allowExternalNetwork) {
                ResourceResolution.PassThrough
            } else {
                ResourceResolution.Blocked(
                    statusCode = 403,
                    reason = "Blocked external network request in offline sandbox",
                    blockedExternalUrl = urlString
                )
            }
        }

        val rawPath = uri.rawPath.orEmpty()
        val decodedPath = runCatching {
            URLDecoder.decode(rawPath, StandardCharsets.UTF_8.name())
        }.getOrDefault(rawPath)

        val relPath = decodedPath.trimStart('/').ifEmpty { "index.html" }

        // Serve synthetic sandbox wrapper HTML first if requested
        syntheticEntries[relPath]?.let { html ->
            return ResourceResolution.LocalBytes(
                bytes = html.toByteArray(StandardCharsets.UTF_8),
                mimeType = "text/html",
                encoding = "utf-8"
            )
        }

        if (guard == null) {
            return ResourceResolution.NotFound
        }

        // Canonical PathGuard check prevents traversal (..), null bytes, and escaping symlinks
        val resolvedFile = try {
            guard.resolve(relPath, allowRoot = false)
        } catch (e: PathSecurityException) {
            return ResourceResolution.Blocked(403, e.message ?: "Blocked path outside workspace")
        } catch (_: SecurityException) {
            return ResourceResolution.Blocked(403, "Blocked path outside workspace")
        }

        val canonicalRel = runCatching { guard.relativeToRoot(resolvedFile) }.getOrDefault(relPath)

        // Live in-memory editor buffers override files on disk so unsaved edits reflect immediately
        val liveBuffer = inMemoryFiles[canonicalRel] ?: inMemoryFiles[relPath]
        if (liveBuffer != null) {
            val mime = mimeTypeForPath(canonicalRel)
            return ResourceResolution.LocalBytes(
                bytes = liveBuffer.toByteArray(StandardCharsets.UTF_8),
                mimeType = mime,
                encoding = "utf-8"
            )
        }

        if (!resolvedFile.exists() || !resolvedFile.isFile) {
            return ResourceResolution.NotFound
        }
        if (resolvedFile.length() > MAX_ASSET_BYTES) {
            return ResourceResolution.Blocked(413, "Workspace asset exceeds 15 MB preview limit")
        }

        val mime = mimeTypeForPath(canonicalRel)
        return ResourceResolution.LocalFile(
            file = resolvedFile,
            mimeType = mime,
            encoding = if (isTextMime(mime)) "utf-8" else null
        )
    }

    fun isSafeNavigationUrl(urlString: String, allowExternalNetwork: Boolean): Boolean {
        val uri = runCatching { URI(urlString) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.lowercase().orEmpty()
        return host == PREVIEW_HOST || allowExternalNetwork
    }

    fun mimeTypeForPath(path: String): String {
        return when (path.substringAfterLast('.', "").lowercase()) {
            "html", "htm" -> "text/html"
            "css" -> "text/css"
            "js", "mjs", "cjs" -> "application/javascript"
            "json", "jsonc", "map" -> "application/json"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "ico" -> "image/x-icon"
            "woff" -> "font/woff"
            "woff2" -> "font/woff2"
            "ttf" -> "font/ttf"
            "otf" -> "font/otf"
            "xml" -> "application/xml"
            "wasm" -> "application/wasm"
            "txt", "md", "csv" -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    fun isTextMime(mime: String): Boolean =
        mime.startsWith("text/") ||
            mime == "application/javascript" ||
            mime == "application/json" ||
            mime == "application/xml" ||
            mime == "image/svg+xml"

    private fun escapeHtml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun buildSvgHarnessHtml(relativePath: String, isDark: Boolean): String {
        val bg = if (isDark) "#0b1120" else "#f8fafc"
        val fg = if (isDark) "#e2e8f0" else "#0f172a"
        val gridA = if (isDark) "#141d31" else "#e2e8f0"
        val escapedPath = escapeHtml(relativePath)
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <style>
                * { box-sizing: border-box; }
                body {
                  margin: 0; min-height: 100vh; padding: 20px;
                  display: flex; flex-direction: column; align-items: center; justify-content: center;
                  font-family: system-ui, -apple-system, sans-serif;
                  background-color: $bg; color: $fg;
                  background-image: radial-gradient($gridA 1px, transparent 1px);
                  background-size: 16px 16px;
                }
                .card {
                  max-width: 100%; padding: 20px; border-radius: 14px;
                  border: 1px solid rgba(148, 163, 184, 0.3);
                  background: ${if (isDark) "rgba(15, 23, 42, 0.88)" else "rgba(255, 255, 255, 0.92)"};
                  text-align: center;
                }
                img { max-width: 100%; max-height: 65vh; display: block; margin: 0 auto 12px; }
                code { font-size: 12px; opacity: 0.8; }
              </style>
            </head>
            <body>
              <div class="card">
                <img src="/$escapedPath" alt="$escapedPath" />
                <code>$escapedPath</code>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildCssHarnessHtml(relativePath: String, isDark: Boolean): String {
        val bg = if (isDark) "#0f172a" else "#ffffff"
        val fg = if (isDark) "#e2e8f0" else "#0f172a"
        val escapedPath = escapeHtml(relativePath)
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <style>
                .anvil-fallback { font-family: system-ui, sans-serif; padding: 18px; background: $bg; color: $fg; }
              </style>
              <link rel="stylesheet" href="/$escapedPath" />
            </head>
            <body class="anvil-fallback">
              <main id="app" class="container">
                <header>
                  <h1>Stylesheet Preview</h1>
                  <p>Testing live rules from <code>$escapedPath</code></p>
                </header>
                <section class="card">
                  <h2>Interactive Elements</h2>
                  <p>Paragraph text, <a href="#preview">sample link</a>, and inline <code>code()</code>.</p>
                  <button class="btn primary" type="button" onclick="console.log('Button clicked')">Primary Button</button>
                  <button class="btn secondary" type="button" onclick="console.log('Secondary clicked')">Secondary</button>
                </section>
                <ul class="list">
                  <li>Item One</li>
                  <li>Item Two</li>
                  <li>Item Three</li>
                </ul>
              </main>
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildJsHarnessHtml(relativePath: String, content: String, isDark: Boolean): String {
        val bg = if (isDark) "#0b1120" else "#f8fafc"
        val fg = if (isDark) "#e2e8f0" else "#0f172a"
        val border = if (isDark) "#1e293b" else "#cbd5e1"
        val escapedPath = escapeHtml(relativePath)
        val looksLikeModule = Regex("""\b(import|export)\b""").containsMatchIn(content)
        val scriptTag = if (looksLikeModule) {
            """<script type="module" src="/$escapedPath"></script>"""
        } else {
            """<script src="/$escapedPath"></script>"""
        }
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <style>
                body {
                  margin: 0; padding: 16px;
                  font-family: system-ui, -apple-system, sans-serif;
                  background: $bg; color: $fg;
                }
                .badge {
                  display: inline-block; padding: 3px 8px; border-radius: 6px;
                  border: 1px solid $border; font-size: 11px; margin-bottom: 10px; opacity: 0.8;
                }
                #app, #root {
                  min-height: 120px; padding: 12px; border-radius: 10px;
                  border: 1px dashed $border;
                }
              </style>
            </head>
            <body>
              <div class="badge">JS Sandbox • $escapedPath</div>
              <div id="app"></div>
              <div id="root"></div>
              $scriptTag
            </body>
            </html>
        """.trimIndent()
    }

    fun formatByteCount(bytes: Long): String {
        if (bytes < 0L) return "—"
        if (bytes < 1024L) return "${bytes} B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format(java.util.Locale.US, "%.2f MB", mb)
    }

    fun parseInspectedElementJson(rawJson: String): InspectedElementInfo? {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{")) return null
        return runCatching {
            val obj = inspectorJson.parseToJsonElement(trimmed).jsonObject
            val tag = obj.str("tag")?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
            val attrs = obj["attributes"]?.let { el ->
                if (el is JsonObject) {
                    el.entries.take(32).map { (k, v) -> k.take(48) to v.asScalarString().take(160) }
                } else emptyList()
            }.orEmpty()
            val styles = obj["styles"]?.let { el ->
                if (el is JsonObject) {
                    el.entries.take(24).map { (k, v) -> k.take(48) to v.asScalarString().take(120) }
                } else emptyList()
            }.orEmpty()
            InspectedElementInfo(
                tag = tag,
                idAttr = obj.str("id").orEmpty().take(80),
                classList = obj.str("className").orEmpty().take(140),
                textPreview = obj.str("text").orEmpty().take(180),
                domPath = obj.str("domPath").orEmpty().take(240),
                rectSummary = obj.str("rect").orEmpty().take(80),
                childCount = (obj["childCount"] as? JsonPrimitive)?.intOrNull?.coerceAtLeast(0) ?: 0,
                attributes = attrs,
                computedStyles = styles
            )
        }.getOrNull()
    }

    fun parseDomTreeJson(rawJson: String): List<DomTreeNode> {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("[")) return emptyList()
        return runCatching {
            val arr = inspectorJson.parseToJsonElement(trimmed) as? JsonArray ?: return emptyList()
            arr.take(80).mapNotNull { item ->
                val obj = item as? JsonObject ?: return@mapNotNull null
                val tag = obj.str("tag")?.lowercase()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val selector = obj.str("selector")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                DomTreeNode(
                    depth = ((obj["depth"] as? JsonPrimitive)?.intOrNull ?: 0).coerceIn(0, 12),
                    tag = tag,
                    idAttr = obj.str("id").orEmpty().take(60),
                    classList = obj.str("className").orEmpty().take(80),
                    childCount = ((obj["childCount"] as? JsonPrimitive)?.intOrNull ?: 0).coerceAtLeast(0),
                    selector = selector.take(240)
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString || it.content != "null" }?.content

    private fun kotlinx.serialization.json.JsonElement.asScalarString(): String =
        runCatching { this.jsonPrimitive.content }.getOrDefault(this.toString())

    private val INSPECT_HELPER_JS = """
        window.__anvilBuildInspectPayload = function(el) {
          if (!el || el.nodeType !== 1) return null;
          var r = el.getBoundingClientRect();
          var cs = window.getComputedStyle(el);
          var path = [];
          var cur = el;
          while (cur && cur.nodeType === 1 && path.length < 6) {
            var seg = cur.tagName.toLowerCase();
            if (cur.id) { seg += '#' + cur.id; }
            else if (cur.classList && cur.classList.length > 0) { seg += '.' + cur.classList[0]; }
            path.unshift(seg);
            cur = cur.parentElement;
          }
          var attrs = {};
          for (var i = 0; i < el.attributes.length && i < 28; i++) {
            var a = el.attributes[i];
            attrs[a.name] = a.value;
          }
          var styleKeys = ['display','position','width','height','color','backgroundColor','fontSize','fontFamily','margin','padding','borderRadius','flexDirection','gap','zIndex'];
          var styles = {};
          for (var j = 0; j < styleKeys.length; j++) {
            var k = styleKeys[j];
            styles[k] = cs[k] || '';
          }
          var txt = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim().slice(0, 160);
          return {
            tag: el.tagName.toLowerCase(),
            id: el.id || '',
            className: (typeof el.className === 'string' ? el.className : '').trim(),
            text: txt,
            domPath: path.join(' > '),
            rect: Math.round(r.width) + 'x' + Math.round(r.height) + ' @ ' + Math.round(r.left) + ',' + Math.round(r.top),
            childCount: el.children ? el.children.length : 0,
            attributes: attrs,
            styles: styles
          };
        };
        window.__anvilHighlightEl = function(el) {
          var box = document.getElementById('__anvil-inspect-overlay__');
          if (!box) {
            box = document.createElement('div');
            box.id = '__anvil-inspect-overlay__';
            box.style.cssText = 'position:fixed;pointer-events:none;z-index:2147483647;border:2px solid #38bdf8;background:rgba(56,189,248,0.16);border-radius:3px;transition:all 80ms ease;';
            (document.body || document.documentElement).appendChild(box);
          }
          if (!el) { box.style.display = 'none'; return; }
          var r = el.getBoundingClientRect();
          box.style.display = 'block';
          box.style.left = r.left + 'px';
          box.style.top = r.top + 'px';
          box.style.width = Math.max(2, r.width) + 'px';
          box.style.height = Math.max(2, r.height) + 'px';
        };
    """.trimIndent()

    fun buildInspectModeScript(enabled: Boolean): String {
        return if (enabled) {
            """
            (function() {
              $INSPECT_HELPER_JS
              if (!window.__anvilInspectorHandler) {
                window.__anvilInspectorHandler = function(ev) {
                  if (!window.__anvilInspectorActive) return;
                  var el = ev.target;
                  if (!el || el.id === '__anvil-inspect-overlay__') return;
                  ev.preventDefault();
                  ev.stopPropagation();
                  window.__anvilHighlightEl(el);
                  var payload = window.__anvilBuildInspectPayload(el);
                  if (payload) { console.debug('$INSPECT_CHANNEL_PREFIX' + JSON.stringify(payload)); }
                };
                document.addEventListener('click', window.__anvilInspectorHandler, true);
              }
              window.__anvilInspectorActive = true;
            })();
            """.trimIndent()
        } else {
            """
            (function() {
              window.__anvilInspectorActive = false;
              var box = document.getElementById('__anvil-inspect-overlay__');
              if (box && box.parentNode) { box.parentNode.removeChild(box); }
            })();
            """.trimIndent()
        }
    }

    fun buildDomTreeSnapshotScript(): String = """
        (function() {
          $INSPECT_HELPER_JS
          var nodes = [];
          function buildSel(el) {
            var parts = [];
            var cur = el;
            while (cur && cur.nodeType === 1 && cur.tagName !== 'HTML') {
              var tag = cur.tagName.toLowerCase();
              if (cur.id && /^[a-zA-Z][\w-]*$/.test(cur.id)) {
                parts.unshift('#' + cur.id);
                break;
              }
              var idx = 1;
              var sib = cur.previousElementSibling;
              while (sib) { if (sib.tagName === cur.tagName) idx++; sib = sib.previousElementSibling; }
              parts.unshift(tag + ':nth-of-type(' + idx + ')');
              cur = cur.parentElement;
            }
            return parts.join(' > ') || 'body';
          }
          function walk(el, depth) {
            if (!el || el.nodeType !== 1 || nodes.length >= 75 || depth > 8) return;
            if (el.id === '__anvil-inspect-overlay__') return;
            nodes.push({
              depth: depth,
              tag: el.tagName.toLowerCase(),
              id: el.id || '',
              className: (typeof el.className === 'string' ? el.className : '').trim(),
              childCount: el.children ? el.children.length : 0,
              selector: buildSel(el)
            });
            for (var i = 0; i < el.children.length && nodes.length < 75; i++) {
              walk(el.children[i], depth + 1);
            }
          }
          if (document.body) { walk(document.body, 0); }
          console.debug('$DOM_TREE_CHANNEL_PREFIX' + JSON.stringify(nodes));
        })();
    """.trimIndent()

    fun buildInspectSelectorScript(selector: String): String {
        val quoted = kotlinx.serialization.json.Json.encodeToString(
            kotlinx.serialization.serializer<String>(),
            selector
        )
        return """
            (function() {
              $INSPECT_HELPER_JS
              var el = document.querySelector($quoted);
              if (!el) return;
              window.__anvilHighlightEl(el);
              var payload = window.__anvilBuildInspectPayload(el);
              if (payload) { console.debug('$INSPECT_CHANNEL_PREFIX' + JSON.stringify(payload)); }
            })();
        """.trimIndent()
    }
}
