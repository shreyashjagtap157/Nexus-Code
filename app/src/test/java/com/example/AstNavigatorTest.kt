package com.example

import com.example.enterprise.AstSymbolIndexer
import com.example.enterprise.SymbolKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AstNavigatorTest {

    @Test
    fun buildAstTree_nestsFunctionsInsideEnclosingClass() {
        val code = """
            import kotlin.math.abs

            class Calculator {
                fun add(a: Int, b: Int): Int {
                    return a + b
                }

                private fun helper(x: Int): Int {
                    return abs(x)
                }
            }

            fun topLevel(): Boolean {
                return true
            }
        """.trimIndent()

        val flat = AstSymbolIndexer.parseSymbols(code, "Calculator.kt")
        val tree = AstSymbolIndexer.buildAstTree(flat)

        val classNode = tree.find { it.symbol.name == "Calculator" && it.symbol.kind == SymbolKind.CLASS }
        assertNotNull(classNode)
        val childNames = classNode?.children?.map { it.symbol.name }.orEmpty()
        assertEquals(listOf("add", "helper"), childNames)

        val topFn = tree.find { it.symbol.name == "topLevel" }
        assertNotNull(topFn)
        assertTrue(topFn?.children.isNullOrEmpty())
    }

    @Test
    fun renameSymbol_replacesIdentifiersAndSkipsStringsAndComments() {
        val code = """
            // computeTotal should not change in comment
            fun computeTotal(x: Int): Int {
                val label = "computeTotal"
                val computeTotalSuffix = x + 1
                return computeTotalSuffix + x
            }
            val result = computeTotal(4)
        """.trimIndent()

        val res = AstSymbolIndexer.renameSymbol(code, "computeTotal", "sumValues")
        assertEquals(2, res.occurrencesReplaced)
        assertTrue(res.updatedContent.contains("// computeTotal should not change in comment"))
        assertTrue(res.updatedContent.contains("val label = \"computeTotal\""))
        assertTrue(res.updatedContent.contains("val computeTotalSuffix = x + 1"))
        assertTrue(res.updatedContent.contains("fun sumValues(x: Int): Int"))
        assertTrue(res.updatedContent.contains("val result = sumValues(4)"))
    }

    @Test
    fun insertDocStub_addsIndentedKdocAndPythonDocstring() {
        val ktCode = """
            class Demo {
                fun greet(name: String): String {
                    return "hi"
                }
            }
        """.trimIndent()
        val ktSym = AstSymbolIndexer.parseSymbols(ktCode, "Demo.kt").first { it.name == "greet" }
        val ktUpdated = AstSymbolIndexer.insertDocStub(ktCode, ktSym, "Demo.kt")
        assertTrue(ktUpdated.contains("    /**"))
        assertTrue(ktUpdated.contains("     * Summary for greet."))
        assertTrue(ktUpdated.contains("     * @return String result."))

        val pyCode = """
            def compute(x):
                return x * 2
        """.trimIndent()
        val pySym = AstSymbolIndexer.parseSymbols(pyCode, "demo.py").first { it.name == "compute" }
        val pyUpdated = AstSymbolIndexer.insertDocStub(pyCode, pySym, "demo.py")
        assertTrue(pyUpdated.contains("    \"\"\"Document compute.\"\"\""))
    }

    @Test
    fun toggleVisibility_flipsPrivateModifierInKotlin() {
        val code = "fun runTask() {}"
        val sym = AstSymbolIndexer.parseSymbols(code, "Task.kt").first { it.name == "runTask" }
        val priv = AstSymbolIndexer.toggleVisibility(code, sym, "Task.kt")
        assertEquals("private fun runTask() {}", priv)

        val symPriv = AstSymbolIndexer.parseSymbols(priv.orEmpty(), "Task.kt").first { it.name == "runTask" }
        val backPublic = AstSymbolIndexer.toggleVisibility(priv.orEmpty(), symPriv, "Task.kt")
        assertEquals("fun runTask() {}", backPublic)
    }

    @Test
    fun isFuzzySubsequence_matchesOrderedCharactersAndRejectsUnordered() {
        assertTrue(com.example.ui.components.isFuzzySubsequence("astn", "AstStructureNavigator"))
        assertTrue(com.example.ui.components.isFuzzySubsequence("", "Anything"))
        assertTrue(!com.example.ui.components.isFuzzySubsequence("xyz", "FilesScreen"))
    }
}
