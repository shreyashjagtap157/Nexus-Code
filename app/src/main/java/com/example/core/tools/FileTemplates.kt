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
