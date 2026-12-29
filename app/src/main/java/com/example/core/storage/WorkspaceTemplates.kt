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
                File(root, "README.md").writeText("# $projectName\n\nCreated with Nexus Code.\n")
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
                        print(greet("Nexus Code"))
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
                File(root, "README.md").writeText("# $projectName\n\nTypeScript & HTML/JS web starter workspace.\n")
                File(root, "index.html").writeText(
                    """
                    <!doctype html>
                    <html lang="en">
                    <head>
                      <meta charset="utf-8" />
                      <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                      <title>$projectName</title>
                      <link rel="stylesheet" href="styles.css" />
                    </head>
                    <body>
                      <main class="shell">
                        <h1>$projectName</h1>
                        <p id="status">Ready for live preview.</p>
                        <button id="test-btn" type="button">Test Interaction</button>
                      </main>
                      <script type="module" src="src/app.js"></script>
                    </body>
                    </html>
                    """.trimIndent() + "\n"
                )
                File(root, "styles.css").writeText(
                    """
                    body {
                      margin: 0;
                      padding: 24px;
                      font-family: system-ui, -apple-system, sans-serif;
                      background: #0b1120;
                      color: #e2e8f0;
                    }
                    .shell {
                      max-width: 540px;
                      margin: 0 auto;
                      padding: 20px;
                      border-radius: 14px;
                      background: #111c34;
                      border: 1px solid #263554;
                    }
                    button {
                      padding: 10px 16px;
                      border-radius: 8px;
                      border: 0;
                      background: #38bdf8;
                      color: #082f49;
                      font-weight: 700;
                    }
                    """.trimIndent() + "\n"
                )
                File(root, "src/app.js").writeText(
                    """
                    let clicks = 0;
                    const status = document.getElementById("status");
                    document.getElementById("test-btn")?.addEventListener("click", () => {
                      clicks += 1;
                      if (status) status.textContent = `Interactive check passed (${'$'}{clicks})`;
                      console.log("Web app click:", clicks);
                    });
                    """.trimIndent() + "\n"
                )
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
