package com.example.core.tools

/**
 * Starter file templates used by the Files explorer New File Wizard.
 * Pure Kotlin so it can be verified directly on the JVM.
 */
data class FileTemplate(
    val id: String,
    val label: String,
    val category: String,
    val suggestedPath: String,
    val extension: String,
    val description: String,
    val contentBuilder: (fileNameWithoutExt: String) -> String
) {
    fun buildContent(relativePath: String): String {
        val baseName = relativePath.substringAfterLast('/').substringBeforeLast('.').ifBlank { "NewFile" }
        return contentBuilder(baseName)
    }
}

object FileTemplates {

    val all: List<FileTemplate> = listOf(
        FileTemplate(
            id = "blank",
            label = "Blank File",
            category = "General",
            suggestedPath = "notes.txt",
            extension = "txt",
            description = "Empty text file",
            contentBuilder = { "" }
        ),
        FileTemplate(
            id = "kotlin_class",
            label = "Kotlin Class",
            category = "Kotlin",
            suggestedPath = "src/NewClass.kt",
            extension = "kt",
            description = "Idiomatic Kotlin class stub",
            contentBuilder = { name ->
                """
                |class $name {
                |    fun run() {
                |        println("$name ready")
                |    }
                |}
                |""".trimMargin()
            }
        ),
        FileTemplate(
            id = "kotlin_test",
            label = "Kotlin Unit Test",
            category = "Kotlin",
            suggestedPath = "src/test/NewClassTest.kt",
            extension = "kt",
            description = "JUnit test class skeleton",
            contentBuilder = { name ->
                """
                |import org.junit.Assert.assertTrue
                |import org.junit.Test
                |
                |class $name {
                |    @Test
                |    fun sampleBehavior() {
                |        assertTrue(true)
                |    }
                |}
                |""".trimMargin()
            }
        ),
        FileTemplate(
            id = "java_class",
            label = "Java Class",
            category = "Java",
            suggestedPath = "src/MainHelper.java",
            extension = "java",
            description = "Standard Java public class",
            contentBuilder = { name ->
                """
                |public class $name {
                |    public String greet() {
                |        return "$name ready";
                |    }
                |}
                |""".trimMargin()
            }
        ),
        FileTemplate(
            id = "ts_module",
            label = "TypeScript Module",
            category = "Web",
            suggestedPath = "src/module.ts",
            extension = "ts",
            description = "Typed ES module with exported function",
            contentBuilder = { name ->
                """
                |export interface ${name.replaceFirstChar { it.uppercase() }}Options {
                |  enabled: boolean;
                |}
                |
                |export function create${name.replaceFirstChar { it.uppercase() }}(options: ${name.replaceFirstChar { it.uppercase() }}Options) {
                |  return { ...options, name: "$name" };
                |}
                |""".trimMargin()
            }
        ),
        FileTemplate(
            id = "html_page",
            label = "HTML5 Web App",
            category = "Web",
            suggestedPath = "index.html",
            extension = "html",
            description = "Interactive HTML5 starter page ready for Live Preview",
            contentBuilder = { name ->
                """
                |<!doctype html>
                |<html lang="en">
                |<head>
                |  <meta charset="utf-8" />
                |  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                |  <title>$name</title>
                |  <style>
                |    body { font-family: system-ui, sans-serif; margin: 0; padding: 24px; background: #0f172a; color: #f8fafc; }
                |    .card { max-width: 520px; margin: 0 auto; padding: 20px; border-radius: 14px; background: #1e293b; border: 1px solid #334155; }
                |    button { margin-top: 12px; padding: 10px 16px; border-radius: 8px; border: 0; background: #38bdf8; color: #082f49; font-weight: 700; cursor: pointer; }
                |  </style>
                |</head>
                |<body>
                |  <main class="card">
                |    <h1>$name</h1>
                |    <p id="status">Tap the button to test interactive JavaScript.</p>
                |    <button id="ping" type="button">Run Action</button>
                |  </main>
                |  <script>
                |    let count = 0;
                |    document.getElementById("ping").addEventListener("click", () => {
                |      count += 1;
                |      document.getElementById("status").textContent = `Clicked ${'$'}{count} time(s)`;
                |      console.log("Action count:", count);
                |    });
                |  </script>
                |</body>
                |</html>
                |""".trimMargin()
            }
        ),
        FileTemplate(
            id = "css_stylesheet",
            label = "CSS Stylesheet",
            category = "Web",
            suggestedPath = "styles.css",
            extension = "css",
            description = "Responsive modern CSS variables and layout rules",
            contentBuilder = { name ->
                """
                |/* $name stylesheet */
                |:root {
                |  --bg: #0f172a;
                |  --surface: #1e293b;
                |  --text: #f8fafc;
                |  --accent: #38bdf8;
                |}
                |
                |body {
                |  margin: 0;
                |  background: var(--bg);
                |  color: var(--text);
                |  font-family: system-ui, sans-serif;
                |}
                |
                |.card {
                |  background: var(--surface);
                |  border-radius: 12px;
                |  padding: 16px;
                |}
                |""".trimMargin()
            }
        ),
        FileTemplate(
            id = "js_module",
            label = "JS Script",
            category = "Web",
            suggestedPath = "app.js",
            extension = "js",
            description = "Browser JavaScript module for DOM & console testing",
            contentBuilder = { name ->
                """
                |// $name
                |const app = document.getElementById("app");
                |if (app) {
                |  app.innerHTML = "<h2>$name loaded</h2><p>Edit app.js to see live changes.</p>";
                |}
                |console.log("$name initialized");
                |""".trimMargin()
            }
        ),
        FileTemplate(
            id = "react_tsx",
            label = "React TSX",
            category = "Web",
            suggestedPath = "src/Component.tsx",
            extension = "tsx",
            description = "Typed React functional component",
            contentBuilder = { name ->
                val comp = name.replaceFirstChar { it.uppercase() }
                """
                |import React from "react";
                |
                |export interface ${comp}Props {
                |  title: string;
                |}
                |
                |export function $comp({ title }: ${comp}Props) {
                |  return (
                |    <section>
                |      <h2>{title}</h2>
                |    </section>
                |  );
                |}
                |""".trimMargin()
            }
        ),
        FileTemplate(
            id = "python_script",
            label = "Python Script",
            category = "Python",
            suggestedPath = "scripts/main.py",
            extension = "py",
            description = "Runnable Python 3 script with main guard",
            contentBuilder = { name ->
                """
                |def main() -> None:
                |    print("$name ready")
                |
                |
                |if __name__ == "__main__":
                |    main()
                |""".trimMargin()
            }
        ),
        FileTemplate(
            id = "json_config",
            label = "JSON Config",
            category = "Config",
            suggestedPath = "config.json",
            extension = "json",
            description = "Valid JSON configuration object",
            contentBuilder = { name ->
                """
                |{
                |  "name": "$name",
                |  "version": "1.0.0",
                |  "enabled": true
                |}
                |""".trimMargin()
            }
        ),
        FileTemplate(
            id = "yaml_config",
            label = "YAML Config",
            category = "Config",
            suggestedPath = "config.yaml",
            extension = "yaml",
            description = "Clean YAML configuration template",
            contentBuilder = { name ->
                """
                |name: $name
                |version: "1.0.0"
                |settings:
                |  enabled: true
                |  retries: 3
                |""".trimMargin()
            }
        ),
        FileTemplate(
            id = "markdown_doc",
            label = "Markdown Doc",
            category = "Docs",
            suggestedPath = "DOCS.md",
            extension = "md",
            description = "Structured Markdown guide with checklist",
            contentBuilder = { name ->
                """
                |# $name
                |
                |Brief summary of this document.
                |
                |## Tasks
                |- [x] Draft outline
                |- [ ] Add implementation details
                |
                |## Notes
                |> Keep decisions concise and verifiable.
                |""".trimMargin()
            }
        )
    )

    fun byId(id: String): FileTemplate = all.firstOrNull { it.id == id } ?: all.first()
}
