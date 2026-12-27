package com.example.core.storage

import java.io.File

enum class WorkspaceTemplate(val id: String, val label: String, val description: String) {
    BLANK("blank", "Blank Project", "Empty workspace with README.md, ANVIL.md rules, and .gitignore."),
    KOTLIN("kotlin", "Kotlin CLI", "Gradle-style Kotlin project with Main.kt, domain class, and test file."),
    PYTHON("python", "Python App", "Python package with main.py, helpers.py, tests, and pyproject.toml."),
    WEB_TS("web_ts", "TypeScript / Web", "Modern TypeScript + HTML/CSS starter with tsconfig.json.")
}

object WorkspaceTemplates {
    fun populate(root: File, template: WorkspaceTemplate, projectName: String) {
        root.mkdirs()
        File(root, ".gitignore").writeText("build/\n.gradle/\nnode_modules/\n__pycache__/\n*.log\n.anvil_trash/\n")
        File(root, "ANVIL.md").writeText(
            """
            # Project Instructions ($projectName)

            - Keep edits minimal, well-structured, and easy to review.
            - Explain trade-offs before making large refactors.
            - Preserve existing code style and formatting conventions.
            """.trimIndent() + "\n"
        )
        when (template) {
            WorkspaceTemplate.BLANK -> {
                File(root, "README.md").writeText("# $projectName\n\nCreated with Anvil Code.\n")
            }
            WorkspaceTemplate.KOTLIN -> {
                File(root, "src/main/kotlin").mkdirs()
                File(root, "src/test/kotlin").mkdirs()
                File(root, "README.md").writeText("# $projectName\n\nKotlin starter workspace.\n")
                File(root, "src/main/kotlin/Main.kt").writeText(
                    """
                    package app

                    fun main() {
                        val svc = GreetingService()
                        println(svc.format("Developer"))
                    }

                    class GreetingService {
                        fun format(name: String): String = "Hello, ${'$'}{name.trim().ifEmpty { "World" }}!"
                    }
                    """.trimIndent() + "\n"
                )
                File(root, "src/test/kotlin/GreetingServiceTest.kt").writeText(
                    """
                    package app

                    fun verifyGreeting() {
                        check(GreetingService().format("Anvil") == "Hello, Anvil!")
                    }
                    """.trimIndent() + "\n"
                )
            }
            WorkspaceTemplate.PYTHON -> {
                File(root, "app").mkdirs()
                File(root, "tests").mkdirs()
                File(root, "README.md").writeText("# $projectName\n\nPython starter workspace.\n")
                File(root, "pyproject.toml").writeText("[project]\nname = \"${projectName.lowercase().replace(' ', '-')}\"\nversion = \"0.1.0\"\n")
                File(root, "app/__init__.py").writeText("")
                File(root, "app/main.py").writeText(
                    """
                    def greet(name: str) -> str:
                        cleaned = name.strip() or "world"
                        return f"Hello, {cleaned}!"


                    if __name__ == "__main__":
                        print(greet("Anvil Code"))
                    """.trimIndent() + "\n"
                )
                File(root, "tests/test_main.py").writeText(
                    """
                    from app.main import greet


                    def test_greet():
                        assert greet("Ada") == "Hello, Ada!"
                        assert greet("  ") == "Hello, world!"
                    """.trimIndent() + "\n"
                )
            }
            WorkspaceTemplate.WEB_TS -> {
                File(root, "src").mkdirs()
                File(root, "README.md").writeText("# $projectName\n\nTypeScript web starter workspace.\n")
                File(root, "package.json").writeText(
                    """
                    {
                      "name": "${projectName.lowercase().replace(' ', '-')}",
                      "version": "1.0.0",
                      "type": "module",
                      "scripts": {
                        "dev": "vite",
                        "build": "tsc && vite build"
                      }
                    }
                    """.trimIndent() + "\n"
                )
                File(root, "tsconfig.json").writeText(
                    """
                    {
                      "compilerOptions": {
                        "target": "ES2022",
                        "module": "ESNext",
                        "strict": true
                      }
                    }
                    """.trimIndent() + "\n"
                )
                File(root, "src/index.ts").writeText(
                    """
                    export function formatBanner(title: string): string {
                      return `[${'$'}{title.trim().toUpperCase()}] ready`;
                    }
                    """.trimIndent() + "\n"
                )
            }
        }
    }
}
