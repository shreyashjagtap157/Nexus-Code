package com.example

import com.example.core.agent.AiUnitTestGeneratorEngine
import com.example.core.agent.TestFrameworkOption
import com.example.core.model.TokenUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiUnitTestGeneratorEngineTest {

    @Test
    fun `extractKotlinClasses detects multiple classes package and methods`() {
        val source = """
            package com.example.billing

            class PriceCalculator(private val taxRate: Double) {
                fun calculateSubtotal(items: List<Double>): Double {
                    return items.sum()
                }

                fun calculateTotal(items: List<Double>): Double {
                    return calculateSubtotal(items) * (1.0 + taxRate)
                }
            }

            object DiscountRules {
                fun applyCoupon(total: Double, percent: Int): Double {
                    return total * (1.0 - percent / 100.0)
                }
            }
        """.trimIndent()

        val candidates = AiUnitTestGeneratorEngine.extractKotlinClasses(source, "src/main/java/com/example/billing/PriceCalculator.kt")
        assertEquals(2, candidates.size)

        val calc = candidates[0]
        assertEquals("PriceCalculator", calc.name)
        assertEquals("class", calc.kind)
        assertEquals("com.example.billing", calc.packageName)
        assertTrue(calc.methodNames.containsAll(listOf("calculateSubtotal", "calculateTotal")))
        assertTrue(calc.startLine >= 3)
        assertTrue(calc.endLine > calc.startLine)
        assertTrue(calc.sourceSlice.contains("fun calculateTotal"))

        val rules = candidates[1]
        assertEquals("DiscountRules", rules.name)
        assertEquals("object", rules.kind)
        assertTrue(rules.methodNames.contains("applyCoupon"))
    }

    @Test
    fun `suggestTestFilePath maps main java kotlin and fallback directories accurately`() {
        assertEquals(
            "app/src/test/java/com/example/RepoTest.kt",
            AiUnitTestGeneratorEngine.suggestTestFilePath(
                "app/src/main/java/com/example/Repo.kt",
                "RepoTest"
            )
        )
        assertEquals(
            "core/src/test/kotlin/net/app/ServiceTest.kt",
            AiUnitTestGeneratorEngine.suggestTestFilePath(
                "core/src/main/kotlin/net/app/Service.kt",
                "ServiceTest.kt"
            )
        )
        assertEquals(
            "utils/test/HelperTest.kt",
            AiUnitTestGeneratorEngine.suggestTestFilePath(
                "utils/Helper.kt",
                "HelperTest"
            )
        )
        assertEquals(
            "src/test/java/StandaloneTest.kt",
            AiUnitTestGeneratorEngine.suggestTestFilePath(
                "Standalone.kt",
                "StandaloneTest"
            )
        )
    }

    @Test
    fun `buildSystemPrompt reflects framework options and toggles`() {
        val prompt = AiUnitTestGeneratorEngine.buildSystemPrompt(
            filePath = "app/src/main/java/com/example/AuthService.kt",
            targetClassName = "AuthService",
            packageName = "com.example",
            suggestedTestPath = "app/src/test/java/com/example/AuthServiceTest.kt",
            framework = TestFrameworkOption.JUNIT5_COROUTINES,
            includeEdgeCases = true,
            includeMockBuilders = true,
            customInstructions = "Focus on token expiry"
        )

        assertTrue(prompt.contains("JUnit 5 + Coroutines"))
        assertTrue(prompt.contains("Preserve package `com.example`."))
        assertTrue(prompt.contains("boundary inputs"))
        assertTrue(prompt.contains("reusable mock data builders"))
        assertTrue(prompt.contains("Focus on token expiry"))
        assertTrue(prompt.contains("\"testCode\""))
        assertTrue(prompt.contains("\"mockDataCode\""))
    }

    @Test
    fun `parseGeneratedSuiteResponse parses fenced JSON with mock data and covered cases`() {
        val rawResponse = """
            Here is your generated suite:
            ```json
            {
              "testClassName": "OrderServiceTest",
              "targetTestPath": "src/test/java/com/example/OrderServiceTest.kt",
              "packageName": "com.example",
              "summary": "Covers checkout totals and fake repository fixtures.",
              "coveredCases": [
                "Calculates tax on non-empty cart",
                "Throws IllegalArgumentException on negative price"
              ],
              "mockDataCode": "object OrderFixtures {\n    fun sampleOrder() = Order(id = \"1\", total = 42.0)\n}",
              "testCode": "package com.example\n\nimport org.junit.Test\n\nclass OrderServiceTest {\n    @Test fun testTotal() {}\n}"
            }
            ```
        """.trimIndent()

        val usage = TokenUsage(inputTokens = 120, outputTokens = 340)
        val suite = AiUnitTestGeneratorEngine.parseGeneratedSuiteResponse(
            rawText = rawResponse,
            sourceFilePath = "src/main/java/com/example/OrderService.kt",
            targetClassName = "OrderService",
            usage = usage
        )

        assertEquals("OrderServiceTest", suite.testClassName)
        assertEquals("src/test/java/com/example/OrderServiceTest.kt", suite.targetTestPath)
        assertEquals("com.example", suite.packageName)
        assertEquals(2, suite.coveredCases.size)
        assertTrue(suite.mockDataCode.contains("object OrderFixtures"))
        assertTrue(suite.testCode.contains("class OrderServiceTest"))
        assertEquals(usage, suite.usage)
    }

    @Test
    fun `parseGeneratedSuiteResponse falls back to fenced kotlin code block`() {
        val rawResponse = """
            ```kotlin
            package com.example.calc

            import org.junit.Test
            import org.junit.Assert.assertEquals

            class CalcTest {
                @Test
                fun addsNumbers() {
                    assertEquals(4, 2 + 2)
                }
            }
            ```
        """.trimIndent()

        val suite = AiUnitTestGeneratorEngine.parseGeneratedSuiteResponse(
            rawText = rawResponse,
            sourceFilePath = "src/main/java/com/example/calc/Calc.kt",
            targetClassName = "Calc",
            usage = TokenUsage()
        )

        assertEquals("CalcTest", suite.testClassName)
        assertEquals("src/test/java/com/example/calc/CalcTest.kt", suite.targetTestPath)
        assertEquals("com.example.calc", suite.packageName)
        assertTrue(suite.testCode.contains("fun addsNumbers()"))
    }
}
