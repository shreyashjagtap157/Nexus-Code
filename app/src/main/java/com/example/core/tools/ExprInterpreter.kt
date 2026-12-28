package com.example.core.tools

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure-Kotlin sandboxed recursive-descent expression & statement interpreter.
 * Zero dynamic code loading, zero reflection, zero file/network I/O.
 * Enforces strict step, nesting depth, and output character limits.
 */
class ExprInterpreter(
    private val maxSteps: Int = 10_000,
    private val maxDepth: Int = 32,
    private val maxOutputChars: Int = 8_000
) {
    private val env = linkedMapOf<String, Any?>()

    data class EvalOutcome(
        val value: Any?,
        val formattedValue: String,
        val stdout: List<String>,
        val error: String? = null,
        val stepsUsed: Int = 0
    )

    fun snapshotScope(): Map<String, String> =
        env.entries.associate { (k, v) -> k to formatValue(v) }

    fun resetScope() {
        env.clear()
    }

    fun evaluate(source: String, contextVars: Map<String, Any?> = emptyMap()): EvalOutcome {
        val stdout = mutableListOf<String>()
        var stdoutChars = 0
        var steps = 0

        fun tick() {
            steps++
            if (steps > maxSteps) throw SandboxLimitException("Execution stopped: exceeded step limit ($maxSteps).")
        }

        fun emit(text: String) {
            if (stdoutChars >= maxOutputChars) return
            val remaining = maxOutputChars - stdoutChars
            val chunk = if (text.length > remaining) text.take(remaining) + " [TRUNCATED]" else text
            stdout += chunk
            stdoutChars += chunk.length
        }

        val savedContextKeys = contextVars.keys.filter { it !in env }
        val priorValues = contextVars.keys.filter { it in env }.associateWith { env[it] }
        contextVars.forEach { (k, v) -> env[k] = v }

        return try {
            val tokens = tokenize(source)
            val parser = Parser(tokens, env, ::tick, ::emit, maxDepth)
            val result = parser.parseProgram()
            EvalOutcome(
                value = result,
                formattedValue = formatValue(result),
                stdout = stdout,
                stepsUsed = steps
            )
        } catch (e: SandboxLimitException) {
            EvalOutcome(null, "error", stdout, e.message ?: "Sandbox limit reached", steps)
        } catch (e: IllegalArgumentException) {
            EvalOutcome(null, "error", stdout, e.message ?: "Syntax error", steps)
        } catch (e: Exception) {
            EvalOutcome(null, "error", stdout, e.message ?: "Evaluation error", steps)
        } finally {
            savedContextKeys.forEach { env.remove(it) }
            priorValues.forEach { (k, v) -> env[k] = v }
        }
    }

    private class SandboxLimitException(message: String) : RuntimeException(message)

    private enum class TokenKind {
        NUMBER, STRING, IDENT, OP, LPAREN, RPAREN, LBRACKET, RBRACKET, LBRACE, RBRACE,
        COMMA, COLON, DOT, SEMI, NEWLINE, EOF
    }

    private data class Token(val kind: TokenKind, val text: String, val line: Int)

    private fun tokenize(src: String): List<Token> {
        val out = mutableListOf<Token>()
        var i = 0
        var line = 1
        val n = src.length
        while (i < n) {
            val c = src[i]
            when {
                c == ' ' || c == '\t' || c == '\r' -> i++
                c == '\n' -> {
                    if (out.isNotEmpty() && out.last().kind != TokenKind.NEWLINE) {
                        out += Token(TokenKind.NEWLINE, "\n", line)
                    }
                    line++
                    i++
                }
                c == '/' && i + 1 < n && src[i + 1] == '/' -> {
                    while (i < n && src[i] != '\n') i++
                }
                c == '#' -> {
                    while (i < n && src[i] != '\n') i++
                }
                c == '/' && i + 1 < n && src[i + 1] == '*' -> {
                    i += 2
                    while (i + 1 < n && !(src[i] == '*' && src[i + 1] == '/')) {
                        if (src[i] == '\n') line++
                        i++
                    }
                    i += 2
                }
                c == '"' || c == '\'' -> {
                    val quote = c
                    i++
                    val sb = StringBuilder()
                    while (i < n && src[i] != quote) {
                        if (src[i] == '\\' && i + 1 < n) {
                            i++
                            when (src[i]) {
                                'n' -> sb.append('\n')
                                't' -> sb.append('\t')
                                'r' -> sb.append('\r')
                                '\\' -> sb.append('\\')
                                '"' -> sb.append('"')
                                '\'' -> sb.append('\'')
                                else -> sb.append(src[i])
                            }
                        } else {
                            if (src[i] == '\n') line++
                            sb.append(src[i])
                        }
                        i++
                    }
                    if (i >= n) throw IllegalArgumentException("Unterminated string literal at line $line.")
                    i++
                    out += Token(TokenKind.STRING, sb.toString(), line)
                }
                c.isDigit() -> {
                    val start = i
                    if (c == '0' && i + 1 < n && (src[i + 1] == 'x' || src[i + 1] == 'X')) {
                        i += 2
                        while (i < n && (src[i].isDigit() || src[i] in 'a'..'f' || src[i] in 'A'..'F')) i++
                    } else {
                        while (i < n && (src[i].isDigit() || src[i] == '_' )) i++
                        if (i + 1 < n && src[i] == '.' && src[i + 1].isDigit()) {
                            i++
                            while (i < n && src[i].isDigit()) i++
                        }
                    }
                    out += Token(TokenKind.NUMBER, src.substring(start, i).replace("_", ""), line)
                }
                c.isLetter() || c == '_' || c == '$' -> {
                    val start = i
                    while (i < n && (src[i].isLetterOrDigit() || src[i] == '_' || src[i] == '$')) i++
                    out += Token(TokenKind.IDENT, src.substring(start, i), line)
                }
                c == '(' -> { out += Token(TokenKind.LPAREN, "(", line); i++ }
                c == ')' -> { out += Token(TokenKind.RPAREN, ")", line); i++ }
                c == '[' -> { out += Token(TokenKind.LBRACKET, "[", line); i++ }
                c == ']' -> { out += Token(TokenKind.RBRACKET, "]", line); i++ }
                c == '{' -> { out += Token(TokenKind.LBRACE, "{", line); i++ }
                c == '}' -> { out += Token(TokenKind.RBRACE, "}", line); i++ }
                c == ',' -> { out += Token(TokenKind.COMMA, ",", line); i++ }
                c == ':' -> { out += Token(TokenKind.COLON, ":", line); i++ }
                c == '.' -> { out += Token(TokenKind.DOT, ".", line); i++ }
                c == ';' -> { out += Token(TokenKind.SEMI, ";", line); i++ }
                else -> {
                    val two = if (i + 1 < n) src.substring(i, i + 2) else ""
                    if (two in setOf("==", "!=", "<=", ">=", "&&", "||", "**", "?.")) {
                        out += Token(TokenKind.OP, two, line)
                        i += 2
                    } else if (c in "+-*/%=<>!") {
                        out += Token(TokenKind.OP, c.toString(), line)
                        i++
                    } else {
                        throw IllegalArgumentException("Unexpected character '$c' at line $line.")
                    }
                }
            }
        }
        out += Token(TokenKind.EOF, "", line)
        return out
    }

    private class Parser(
        private val tokens: List<Token>,
        private val env: MutableMap<String, Any?>,
        private val tick: () -> Unit,
        private val emit: (String) -> Unit,
        private val maxDepth: Int
    ) {
        private var pos = 0
        private var depth = 0

        private fun peek(offset: Int = 0): Token =
            tokens.getOrElse(pos + offset) { tokens.last() }

        private fun advance(): Token {
            val t = peek()
            if (pos < tokens.lastIndex) pos++
            return t
        }

        private fun skipSeparators() {
            while (peek().kind == TokenKind.NEWLINE || peek().kind == TokenKind.SEMI) advance()
        }

        private fun expect(kind: TokenKind, msg: String): Token {
            val t = peek()
            if (t.kind != kind) throw IllegalArgumentException("$msg (found '${t.text}' at line ${t.line})")
            return advance()
        }

        fun parseProgram(): Any? {
            var last: Any? = null
            skipSeparators()
            while (peek().kind != TokenKind.EOF) {
                tick()
                last = parseStatement()
                skipSeparators()
            }
            return last
        }

        private fun parseStatement(): Any? {
            val t = peek()
            // val/var/let x = expr
            if (t.kind == TokenKind.IDENT && t.text in setOf("val", "var", "let", "const")) {
                advance()
                val name = expect(TokenKind.IDENT, "Expected variable name").text
                if (peek().kind == TokenKind.COLON) {
                    advance() // skip optional simple type annotation
                    if (peek().kind == TokenKind.IDENT) advance()
                }
                val eq = expect(TokenKind.OP, "Expected '=' after '$name'")
                if (eq.text != "=") throw IllegalArgumentException("Expected '=' after '$name'")
                val value = parseExpr()
                env[name] = value
                return value
            }
            // reassignment x = expr
            if (t.kind == TokenKind.IDENT && peek(1).kind == TokenKind.OP && peek(1).text == "=") {
                val name = advance().text
                advance()
                val value = parseExpr()
                env[name] = value
                return value
            }
            // repeat (n) { stmt... } or while loop omitted for safety; keep pure functional + bounded for
            return parseExpr()
        }

        private fun parseExpr(): Any? {
            depth++
            if (depth > maxDepth) throw SandboxLimitException("Exceeded max expression nesting depth ($maxDepth).")
            return try {
                if (peek().kind == TokenKind.IDENT && peek().text == "if") parseIf()
                else parseOr()
            } finally {
                depth--
            }
        }

        private fun parseIf(): Any? {
            advance() // 'if'
            expect(TokenKind.LPAREN, "Expected '(' after if")
            val cond = parseExpr()
            expect(TokenKind.RPAREN, "Expected ')' after condition")
            skipSeparators()
            val thenVal = if (toTruthy(cond)) parseBranch() else skipBranch()
            skipSeparators()
            val hasElse = peek().kind == TokenKind.IDENT && peek().text == "else"
            return if (hasElse) {
                advance()
                skipSeparators()
                if (toTruthy(cond)) {
                    skipBranch()
                    thenVal
                } else {
                    parseBranch()
                }
            } else {
                thenVal
            }
        }

        private fun parseBranch(): Any? {
            if (peek().kind == TokenKind.LBRACE) {
                advance()
                skipSeparators()
                var last: Any? = null
                while (peek().kind != TokenKind.RBRACE && peek().kind != TokenKind.EOF) {
                    tick()
                    last = parseStatement()
                    skipSeparators()
                }
                expect(TokenKind.RBRACE, "Expected '}'")
                return last
            }
            return parseExpr()
        }

        private fun skipBranch(): Any? {
            if (peek().kind == TokenKind.LBRACE) {
                var braces = 1
                advance()
                while (braces > 0 && peek().kind != TokenKind.EOF) {
                    when (advance().kind) {
                        TokenKind.LBRACE -> braces++
                        TokenKind.RBRACE -> braces--
                        else -> Unit
                    }
                }
            } else {
                var parens = 0
                while (peek().kind != TokenKind.EOF) {
                    val k = peek().kind
                    if (k == TokenKind.LPAREN || k == TokenKind.LBRACKET) parens++
                    else if (k == TokenKind.RPAREN || k == TokenKind.RBRACKET) {
                        if (parens == 0) break
                        parens--
                    } else if (parens == 0 && (k == TokenKind.NEWLINE || k == TokenKind.SEMI || (k == TokenKind.IDENT && peek().text == "else"))) {
                        break
                    }
                    advance()
                }
            }
            return null
        }

        private fun parseOr(): Any? {
            var left = parseAnd()
            while (peek().kind == TokenKind.OP && peek().text == "||") {
                advance()
                val right = parseAnd()
                left = toTruthy(left) || toTruthy(right)
            }
            return left
        }

        private fun parseAnd(): Any? {
            var left = parseEq()
            while (peek().kind == TokenKind.OP && peek().text == "&&") {
                advance()
                val right = parseEq()
                left = toTruthy(left) && toTruthy(right)
            }
            return left
        }

        private fun parseEq(): Any? {
            var left = parseRel()
            while (peek().kind == TokenKind.OP && (peek().text == "==" || peek().text == "!=")) {
                val op = advance().text
                val right = parseRel()
                val eq = valuesEqual(left, right)
                left = if (op == "==") eq else !eq
            }
            return left
        }

        private fun parseRel(): Any? {
            var left = parseAdd()
            while (peek().kind == TokenKind.OP && peek().text in setOf("<", "<=", ">", ">=")) {
                val op = advance().text
                val right = parseAdd()
                val cmp = compareValues(left, right)
                left = when (op) {
                    "<" -> cmp < 0
                    "<=" -> cmp <= 0
                    ">" -> cmp > 0
                    else -> cmp >= 0
                }
            }
            return left
        }

        private fun parseAdd(): Any? {
            var left = parseMul()
            while (peek().kind == TokenKind.OP && (peek().text == "+" || peek().text == "-")) {
                val op = advance().text
                val right = parseMul()
                tick()
                left = if (op == "+") addValues(left, right) else subValues(left, right)
            }
            return left
        }

        private fun parseMul(): Any? {
            var left = parsePow()
            while (peek().kind == TokenKind.OP && peek().text in setOf("*", "/", "%")) {
                val op = advance().text
                val right = parsePow()
                tick()
                left = when (op) {
                    "*" -> mulValues(left, right)
                    "/" -> {
                        val denom = toDouble(right)
                        if (denom == 0.0) throw IllegalArgumentException("Division by zero.")
                        toDouble(left) / denom
                    }
                    else -> {
                        val denom = toDouble(right)
                        if (denom == 0.0) throw IllegalArgumentException("Modulo by zero.")
                        toDouble(left) % denom
                    }
                }
            }
            return left
        }

        private fun parsePow(): Any? {
            val base = parseUnary()
            return if (peek().kind == TokenKind.OP && peek().text == "**") {
                advance()
                val exp = parsePow()
                tick()
                toDouble(base).pow(toDouble(exp))
            } else base
        }

        private fun parseUnary(): Any? {
            if (peek().kind == TokenKind.OP) {
                when (peek().text) {
                    "-" -> { advance(); return -toDouble(parseUnary()) }
                    "+" -> { advance(); return toDouble(parseUnary()) }
                    "!" -> { advance(); return !toTruthy(parseUnary()) }
                }
            }
            return parsePostfix()
        }

        private fun parsePostfix(): Any? {
            var value = parsePrimary()
            while (true) {
                tick()
                when {
                    peek().kind == TokenKind.LBRACKET -> {
                        advance()
                        val idx = parseExpr()
                        expect(TokenKind.RBRACKET, "Expected ']'")
                        value = indexInto(value, idx)
                    }
                    peek().kind == TokenKind.DOT || (peek().kind == TokenKind.OP && peek().text == "?.") -> {
                        val safe = advance().text == "?."
                        val member = expect(TokenKind.IDENT, "Expected property or method name").text
                        if (safe && value == null) {
                            if (peek().kind == TokenKind.LPAREN) skipCallArgs()
                            value = null
                        } else if (peek().kind == TokenKind.LPAREN) {
                            val args = parseArgs()
                            value = invokeMember(value, member, args)
                        } else {
                            value = getProperty(value, member)
                        }
                    }
                    else -> break
                }
            }
            return value
        }

        private fun skipCallArgs() {
            advance() // '('
            var p = 1
            while (p > 0 && peek().kind != TokenKind.EOF) {
                when (advance().kind) {
                    TokenKind.LPAREN -> p++
                    TokenKind.RPAREN -> p--
                    else -> Unit
                }
            }
        }

        private fun parsePrimary(): Any? {
            val t = peek()
            return when (t.kind) {
                TokenKind.NUMBER -> {
                    advance()
                    if (t.text.startsWith("0x", ignoreCase = true)) {
                        t.text.substring(2).toLong(16).toDouble()
                    } else if (t.text.contains('.')) {
                        t.text.toDouble()
                    } else {
                        t.text.toLongOrNull()?.let { l -> if (l in Int.MIN_VALUE..Int.MAX_VALUE) l.toInt() else l }
                            ?: t.text.toDouble()
                    }
                }
                TokenKind.STRING -> { advance(); t.text }
                TokenKind.LPAREN -> {
                    advance()
                    val v = parseExpr()
                    expect(TokenKind.RPAREN, "Expected ')'")
                    v
                }
                TokenKind.LBRACKET -> {
                    advance()
                    val list = mutableListOf<Any?>()
                    skipSeparators()
                    while (peek().kind != TokenKind.RBRACKET && peek().kind != TokenKind.EOF) {
                        list += parseExpr()
                        skipSeparators()
                        if (peek().kind == TokenKind.COMMA) { advance(); skipSeparators() }
                        else break
                    }
                    expect(TokenKind.RBRACKET, "Expected ']'")
                    list
                }
                TokenKind.LBRACE -> {
                    advance()
                    val map = linkedMapOf<String, Any?>()
                    skipSeparators()
                    while (peek().kind != TokenKind.RBRACE && peek().kind != TokenKind.EOF) {
                        val keyTok = advance()
                        if (keyTok.kind != TokenKind.STRING && keyTok.kind != TokenKind.IDENT) {
                            throw IllegalArgumentException("Expected map key at line ${keyTok.line}")
                        }
                        expect(TokenKind.COLON, "Expected ':' after map key '${keyTok.text}'")
                        map[keyTok.text] = parseExpr()
                        skipSeparators()
                        if (peek().kind == TokenKind.COMMA) { advance(); skipSeparators() }
                        else break
                    }
                    expect(TokenKind.RBRACE, "Expected '}'")
                    map
                }
                TokenKind.IDENT -> {
                    advance()
                    when (t.text) {
                        "true" -> true
                        "false" -> false
                        "null", "None", "undefined" -> null
                        "PI" -> Math.PI
                        "E" -> Math.E
                        else -> {
                            if (peek().kind == TokenKind.LPAREN) {
                                val args = parseArgs()
                                invokeBuiltin(t.text, args)
                            } else {
                                if (t.text in env) env[t.text]
                                else throw IllegalArgumentException("Unknown identifier '${t.text}' at line ${t.line}.")
                            }
                        }
                    }
                }
                else -> throw IllegalArgumentException("Unexpected token '${t.text}' at line ${t.line}.")
            }
        }

        private fun parseArgs(): List<Any?> {
            expect(TokenKind.LPAREN, "Expected '('")
            val args = mutableListOf<Any?>()
            skipSeparators()
            while (peek().kind != TokenKind.RPAREN && peek().kind != TokenKind.EOF) {
                args += parseExpr()
                skipSeparators()
                if (peek().kind == TokenKind.COMMA) { advance(); skipSeparators() }
                else break
            }
            expect(TokenKind.RPAREN, "Expected ')'")
            return args
        }

        private fun invokeBuiltin(name: String, args: List<Any?>): Any? = when (name) {
            "print", "println" -> {
                val line = args.joinToString(" ") { formatRaw(it) }
                emit(line)
                null
            }
            "sqrt" -> sqrt(toDouble(args.requireArg(0, name)))
            "abs" -> abs(toDouble(args.requireArg(0, name)))
            "round" -> round(toDouble(args.requireArg(0, name))).toLong()
            "floor" -> floor(toDouble(args.requireArg(0, name)))
            "ceil" -> ceil(toDouble(args.requireArg(0, name)))
            "sin" -> sin(toDouble(args.requireArg(0, name)))
            "cos" -> cos(toDouble(args.requireArg(0, name)))
            "tan" -> tan(toDouble(args.requireArg(0, name)))
            "log", "ln" -> ln(toDouble(args.requireArg(0, name)))
            "exp" -> exp(toDouble(args.requireArg(0, name)))
            "pow" -> toDouble(args.requireArg(0, name)).pow(toDouble(args.requireArg(1, name)))
            "min" -> {
                val nums = flattenNumbers(args)
                nums.minOrNull() ?: throw IllegalArgumentException("min() requires at least 1 number.")
            }
            "max" -> {
                val nums = flattenNumbers(args)
                nums.maxOrNull() ?: throw IllegalArgumentException("max() requires at least 1 number.")
            }
            "sum" -> flattenNumbers(args).sum()
            "avg", "mean" -> {
                val nums = flattenNumbers(args)
                if (nums.isEmpty()) 0.0 else nums.average()
            }
            "len", "size", "count" -> when (val v = args.requireArg(0, name)) {
                is String -> v.length
                is List<*> -> v.size
                is Map<*, *> -> v.size
                else -> throw IllegalArgumentException("len() unsupported for ${v?.let { it::class.simpleName } ?: "null"}.")
            }
            "range" -> {
                val start = toDouble(args.requireArg(0, name)).toInt()
                val end = toDouble(args.requireArg(1, name)).toInt()
                val step = if (args.size >= 3) toDouble(args[2]).toInt().coerceAtLeast(1) else 1
                if (abs(end - start) / step > 500) throw SandboxLimitException("range() capped at 500 elements.")
                if (start <= end) (start until end step step).toList()
                else (start downTo end + 1 step step).toList()
            }
            "sort", "sorted" -> {
                val list = (args.requireArg(0, name) as? List<*>)
                    ?: throw IllegalArgumentException("sort() expects a list.")
                list.sortedWith { a, b -> compareValues(a, b) }
            }
            "reverse", "reversed" -> when (val v = args.requireArg(0, name)) {
                is String -> v.reversed()
                is List<*> -> v.reversed()
                else -> throw IllegalArgumentException("reverse() expects string or list.")
            }
            "unique", "distinct" -> {
                val list = (args.requireArg(0, name) as? List<*>)
                    ?: throw IllegalArgumentException("unique() expects a list.")
                list.distinct()
            }
            "keys" -> {
                val m = (args.requireArg(0, name) as? Map<*, *>)
                    ?: throw IllegalArgumentException("keys() expects a map.")
                m.keys.toList()
            }
            "values" -> {
                val m = (args.requireArg(0, name) as? Map<*, *>)
                    ?: throw IllegalArgumentException("values() expects a map.")
                m.values.toList()
            }
            "typeof" -> when (args.getOrNull(0)) {
                null -> "null"
                is Boolean -> "Boolean"
                is Int, is Long -> "Int"
                is Double -> "Double"
                is String -> "String"
                is List<*> -> "List"
                is Map<*, *> -> "Map"
                else -> "Object"
            }
            "toString" -> formatRaw(args.getOrNull(0))
            "toInt" -> toDouble(args.requireArg(0, name)).toInt()
            "toDouble" -> toDouble(args.requireArg(0, name))
            else -> throw IllegalArgumentException("Unknown function '$name()'. Built-ins: print, println, sqrt, abs, pow, min, max, sum, avg, round, floor, ceil, sin, cos, tan, log, exp, len, range, sort, reverse, unique, keys, values, typeof.")
        }

        private fun getProperty(target: Any?, member: String): Any? = when {
            target is Map<*, *> -> target[member]
            target is String && member == "length" -> target.length
            target is List<*> && member == "size" -> target.size
            target is List<*> && member == "length" -> target.size
            target is List<*> && member == "first" -> target.firstOrNull()
            target is List<*> && member == "last" -> target.lastOrNull()
            target is List<*> && member == "isEmpty" -> target.isEmpty()
            target is String && member == "isEmpty" -> target.isEmpty()
            else -> throw IllegalArgumentException("Unknown property '.$member'.")
        }

        private fun invokeMember(target: Any?, member: String, args: List<Any?>): Any? = when (target) {
            is String -> when (member) {
                "uppercase", "toUpperCase" -> target.uppercase()
                "lowercase", "toLowerCase" -> target.lowercase()
                "trim" -> target.trim()
                "reversed" -> target.reversed()
                "length" -> target.length
                "split" -> target.split(formatRaw(args.requireArg(0, "split")))
                "contains" -> target.contains(formatRaw(args.requireArg(0, "contains")))
                "startsWith" -> target.startsWith(formatRaw(args.requireArg(0, "startsWith")))
                "endsWith" -> target.endsWith(formatRaw(args.requireArg(0, "endsWith")))
                "replace" -> target.replace(formatRaw(args.requireArg(0, "replace")), formatRaw(args.requireArg(1, "replace")))
                "take" -> target.take(toDouble(args.requireArg(0, "take")).toInt().coerceAtLeast(0))
                "drop" -> target.drop(toDouble(args.requireArg(0, "drop")).toInt().coerceAtLeast(0))
                "lines" -> target.lines()
                else -> throw IllegalArgumentException("Unknown String method '.$member()'.")
            }
            is List<*> -> when (member) {
                "size", "length" -> target.size
                "first" -> target.firstOrNull()
                "last" -> target.lastOrNull()
                "reversed" -> target.reversed()
                "distinct" -> target.distinct()
                "sorted" -> target.sortedWith { a, b -> compareValues(a, b) }
                "sum" -> target.sumOf { toDouble(it) }
                "average", "avg" -> if (target.isEmpty()) 0.0 else target.map { toDouble(it) }.average()
                "min" -> target.minByOrNull { toDouble(it) }
                "max" -> target.maxByOrNull { toDouble(it) }
                "take" -> target.take(toDouble(args.requireArg(0, "take")).toInt().coerceAtLeast(0))
                "drop" -> target.drop(toDouble(args.requireArg(0, "drop")).toInt().coerceAtLeast(0))
                "contains" -> target.any { valuesEqual(it, args.requireArg(0, "contains")) }
                "joinToString" -> target.joinToString(args.getOrNull(0)?.let { formatRaw(it) } ?: ", ") { formatRaw(it) }
                else -> throw IllegalArgumentException("Unknown List method '.$member()'.")
            }
            is Map<*, *> -> when (member) {
                "keys" -> target.keys.toList()
                "values" -> target.values.toList()
                "size" -> target.size
                "get" -> target[args.requireArg(0, "get")]
                "containsKey" -> target.containsKey(args.requireArg(0, "containsKey"))
                else -> throw IllegalArgumentException("Unknown Map method '.$member()'.")
            }
            else -> throw IllegalArgumentException("Cannot call '.$member()' on ${formatRaw(target)}.")
        }

        private fun indexInto(target: Any?, idx: Any?): Any? = when (target) {
            is List<*> -> {
                val i = toDouble(idx).toInt()
                target.getOrNull(if (i < 0) target.size + i else i)
            }
            is String -> {
                val i = toDouble(idx).toInt()
                val resolved = if (i < 0) target.length + i else i
                target.getOrNull(resolved)?.toString()
            }
            is Map<*, *> -> target[idx] ?: target[formatRaw(idx)]
            else -> throw IllegalArgumentException("Indexing is not supported on ${formatRaw(target)}.")
        }

        private fun addValues(a: Any?, b: Any?): Any =
            if (a is String || b is String) formatRaw(a) + formatRaw(b)
            else if (a is List<*> && b is List<*>) a + b
            else if ((a is Int || a is Long) && (b is Int || b is Long)) (a as Number).toLong() + (b as Number).toLong()
            else toDouble(a) + toDouble(b)

        private fun subValues(a: Any?, b: Any?): Any =
            if ((a is Int || a is Long) && (b is Int || b is Long)) (a as Number).toLong() - (b as Number).toLong()
            else toDouble(a) - toDouble(b)

        private fun mulValues(a: Any?, b: Any?): Any =
            if (a is String && b is Number) a.repeat(b.toInt().coerceIn(0, 200))
            else if ((a is Int || a is Long) && (b is Int || b is Long)) (a as Number).toLong() * (b as Number).toLong()
            else toDouble(a) * toDouble(b)

        private fun valuesEqual(a: Any?, b: Any?): Boolean = when {
            a is Number && b is Number -> a.toDouble() == b.toDouble()
            else -> a == b
        }

        private fun compareValues(a: Any?, b: Any?): Int = when {
            a is Number && b is Number -> a.toDouble().compareTo(b.toDouble())
            a is String && b is String -> a.compareTo(b)
            else -> formatRaw(a).compareTo(formatRaw(b))
        }

        private fun flattenNumbers(args: List<Any?>): List<Double> {
            val out = mutableListOf<Double>()
            for (a in args) {
                if (a is List<*>) a.forEach { out += toDouble(it) }
                else out += toDouble(a)
            }
            return out
        }

        private fun toDouble(v: Any?): Double = when (v) {
            is Number -> v.toDouble()
            is String -> v.toDoubleOrNull() ?: throw IllegalArgumentException("Expected number, got \"$v\".")
            is Boolean -> if (v) 1.0 else 0.0
            else -> throw IllegalArgumentException("Expected number, got ${formatRaw(v)}.")
        }

        private fun toTruthy(v: Any?): Boolean = when (v) {
            null -> false
            is Boolean -> v
            is Number -> v.toDouble() != 0.0
            is String -> v.isNotEmpty()
            is List<*> -> v.isNotEmpty()
            is Map<*, *> -> v.isNotEmpty()
            else -> true
        }

        private fun List<Any?>.requireArg(index: Int, fn: String): Any? {
            if (index >= size) throw IllegalArgumentException("$fn() missing argument #${index + 1}.")
            return this[index]
        }
    }

    companion object {
        fun formatRaw(v: Any?): String = when (v) {
            null -> "null"
            is Double -> if (v % 1.0 == 0.0 && abs(v) < 1e15) v.toLong().toString() else v.toString()
            is List<*> -> v.joinToString(", ", "[", "]") { formatValue(it) }
            is Map<*, *> -> v.entries.joinToString(", ", "{", "}") { (k, vl) -> "$k: ${formatValue(vl)}" }
            else -> v.toString()
        }

        fun formatValue(v: Any?): String = when (v) {
            is String -> "\"$v\""
            else -> formatRaw(v)
        }
    }
}
