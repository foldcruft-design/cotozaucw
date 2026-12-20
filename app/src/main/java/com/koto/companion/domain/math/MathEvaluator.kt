package com.koto.companion.domain.math

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

data class MathEvalResult(
    val expression: String,
    val value: Double,
    val formattedValue: String
)

/**
 * Pure-JVM safe recursive-descent mathematical expression evaluator.
 * Zero eval(), zero dynamic code execution, safe handling of division by zero and overflow.
 *
 * Powers:
 * - Direct accurate answers for arithmetic queries so tiny local models (e.g. Qwen3 0.6B) never hallucinate math.
 * - Verification context injected into local/cloud prompts when expressions are detected.
 * - Offline mathematical function plotting (y = f(x)).
 */
object MathEvaluator {

    private val DIRECT_PREFIX_REGEX = Regex(
        """^(?:посчитай|вычисли|реши|сколько\s+будет|сколько\s+равно|найди\s+значение|calculate|compute|eval)\s*[:=\-]?\s*(.+?)\s*[?=.]*$""",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val PERCENT_OF_REGEX = Regex(
        """(\d+(?:[.,]\d+)?)\s*%\s*(?:от|of)\s*(\d+(?:[.,]\d+)?)""",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val EMBEDDED_EXPR_REGEX = Regex(
        """(?<![A-Za-zА-Яа-я_])((?:sqrt|sin|cos|tan|ln|log|log10|log2|abs|exp|\()[\d\s+\-*/%^().,×÷−²³πe]+|[\d]+(?:[.,]\d+)?(?:\s*[+\-*/%^×÷−]\s*[\d(]+(?:[.,]\d+)?(?:[)²³])*)+)(?![A-Za-zА-Яа-я_])""",
        setOf(RegexOption.IGNORE_CASE)
    )

    fun normalizeExpression(raw: String): String {
        return raw
            .replace('×', '*')
            .replace('·', '*')
            .replace('÷', '/')
            .replace('−', '-')
            .replace('–', '-')
            .replace('—', '-')
            .replace("²", "^2")
            .replace("³", "^3")
            .replace("π", "pi")
            .replace("√(", "sqrt(")
            .replace(Regex("√(\\d+(?:[.,]\\d+)?)"), "sqrt($1)")
            .replace(",", ".")
            .trim()
            .trimEnd('=', '?')
            .trim()
    }

    /**
     * Evaluates a numeric expression with optional variable map (e.g. `mapOf("x" to 1.5)` for plotting).
     */
    fun evaluate(rawExpression: String, variables: Map<String, Double> = emptyMap()): Result<Double> {
        val normalized = normalizeExpression(rawExpression)
        if (normalized.isBlank() || normalized.length > 240) {
            return Result.failure(IllegalArgumentException("Выражение пусто или слишком длинное."))
        }
        return runCatching {
            val parser = Parser(normalized, variables)
            val result = parser.parseExpression()
            parser.skipWhitespace()
            if (parser.pos < parser.input.length) {
                throw IllegalArgumentException("Неожиданный символ «${parser.input[parser.pos]}» на позиции ${parser.pos}.")
            }
            if (result.isNaN() || result.isInfinite()) {
                throw ArithmeticException("Неопределённый результат (деление на ноль или переполнение).")
            }
            result
        }
    }

    /**
     * Convenience wrapper for y = f(x) function graph sampling.
     */
    fun evaluateAt(expression: String, x: Double): Double? {
        return evaluate(expression, mapOf("x" to x)).getOrNull()?.takeIf { it.isFinite() }
    }

    fun formatNumber(value: Double): String {
        if (!value.isFinite()) return "не определено"
        if (abs(value) < 1e-12) return "0"
        val rounded = round(value)
        if (abs(value - rounded) < 1e-10 && abs(value) < 1e15) {
            return rounded.toLong().toString()
        }
        val bd = BigDecimal.valueOf(value)
            .round(MathContext(10, RoundingMode.HALF_UP))
            .stripTrailingZeros()
        return if (bd.scale() < 0 && abs(value) < 1e12) {
            bd.setScale(0, RoundingMode.HALF_UP).toPlainString()
        } else {
            val plain = bd.toPlainString()
            if (plain.length <= 16) plain else String.format(Locale.US, "%.6g", value)
        }
    }

    /**
     * Returns an exact result when the user's message is a direct arithmetic query
     * (e.g. "2+2", "сколько будет 15% от 240", "вычисли (12+8)*3/5", "sqrt(144)").
     */
    fun tryEvaluateDirectQuery(userText: String): MathEvalResult? {
        val trimmed = userText.trim()
        if (trimmed.isEmpty() || trimmed.length > 140) return null

        // Handle "15% от 200"
        PERCENT_OF_REGEX.matchEntire(
            trimmed.replace(Regex("^(?:сколько\\s+будет|вычисли|посчитай|найди)\\s+", RegexOption.IGNORE_CASE), "")
                .trimEnd('?', '=', '.')
                .trim()
        )?.let { m ->
            val pct = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            val base = m.groupValues[2].replace(',', '.').toDoubleOrNull() ?: return null
            val value = (pct / 100.0) * base
            return MathEvalResult(
                expression = "${m.groupValues[1]}% от ${m.groupValues[2]}",
                value = value,
                formattedValue = formatNumber(value)
            )
        }

        val candidate = DIRECT_PREFIX_REGEX.matchEntire(trimmed)?.groupValues?.get(1) ?: trimmed
        val clean = normalizeExpression(candidate)
        if (clean.isEmpty()) return null
        // Must contain at least one digit and an operator, function, or power so plain words/numbers aren't hijacked
        val hasDigit = clean.any { it.isDigit() }
        val hasOpOrFn = clean.any { it in "+-*/%^()" } ||
            Regex("""\b(sqrt|sin|cos|tan|ln|log|log10|log2|abs|exp|floor|ceil|round|pi)\b""").containsMatchIn(clean)
        if (!hasDigit || !hasOpOrFn) return null
        // Reject expressions containing letters that are not known functions/constants
        val tokens = Regex("[A-Za-zА-Яа-я]+").findAll(clean).map { it.value.lowercase() }.toList()
        if (tokens.any { it !in KNOWN_WORDS }) return null

        val value = evaluate(clean).getOrNull() ?: return null
        return MathEvalResult(
            expression = candidate.trim().trimEnd('=', '?'),
            value = value,
            formattedValue = formatNumber(value)
        )
    }

    /**
     * Scans a longer prompt for arithmetic expressions so small models receive verified hints.
     */
    fun buildCalculatorHint(userText: String): String? {
        val direct = tryEvaluateDirectQuery(userText)
        if (direct != null) {
            return "Проверенное вычисление встроенного калькулятора: ${direct.expression} = ${direct.formattedValue}. Используй строго это значение."
        }
        val pct = PERCENT_OF_REGEX.find(userText)
        if (pct != null) {
            val p = pct.groupValues[1].replace(',', '.').toDoubleOrNull()
            val b = pct.groupValues[2].replace(',', '.').toDoubleOrNull()
            if (p != null && b != null) {
                val v = (p / 100.0) * b
                return "Проверенное вычисление калькулятора: ${pct.groupValues[1]}% от ${pct.groupValues[2]} = ${formatNumber(v)}."
            }
        }
        val match = EMBEDDED_EXPR_REGEX.find(userText) ?: return null
        val expr = match.value.trim()
        val valRes = evaluate(expr).getOrNull() ?: return null
        return "Проверенное вычисление калькулятора: $expr = ${formatNumber(valRes)}."
    }

    private val KNOWN_WORDS = setOf(
        "sqrt", "abs", "sin", "cos", "tan", "tg", "asin", "acos", "atan",
        "ln", "log", "log10", "log2", "exp", "floor", "ceil", "round",
        "pi", "e"
    )

    private class Parser(
        val input: String,
        private val variables: Map<String, Double>
    ) {
        var pos = 0

        fun skipWhitespace() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }

        private fun eat(ch: Char): Boolean {
            skipWhitespace()
            if (pos < input.length && input[pos] == ch) {
                pos++
                return true
            }
            return false
        }

        fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                x = when {
                    eat('+') -> x + parseTerm()
                    eat('-') -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseUnary()
            while (true) {
                skipWhitespace()
                x = when {
                    eat('*') -> x * parseUnary()
                    eat('/') -> {
                        val d = parseUnary()
                        if (abs(d) == 0.0) throw ArithmeticException("Деление на ноль")
                        x / d
                    }
                    eat('%') -> {
                        val d = parseUnary()
                        if (abs(d) == 0.0) throw ArithmeticException("Деление на ноль")
                        x % d
                    }
                    // Implicit multiplication like 2(x+1) or 2x or 2pi
                    pos < input.length && (input[pos] == '(' || input[pos].isLetter()) -> x * parseUnary()
                    else -> return x
                }
            }
        }

        private fun parseUnary(): Double {
            if (eat('+')) return parseUnary()
            if (eat('-')) return -parseUnary()
            return parsePower()
        }

        private fun parsePower(): Double {
            var x = parsePostfix()
            if (eat('^')) {
                val expVal = parseUnary()
                x = x.pow(expVal)
            }
            return x
        }

        private fun parsePostfix(): Double {
            var x = parsePrimary()
            while (eat('!')) {
                if (x < 0 || x > 170 || abs(x - round(x)) > 1e-9) {
                    throw ArithmeticException("Факториал поддерживается для целых 0..170")
                }
                var acc = 1.0
                for (i in 2..round(x).toInt()) acc *= i
                x = acc
            }
            return x
        }

        private fun parsePrimary(): Double {
            skipWhitespace()
            if (pos >= input.length) throw IllegalArgumentException("Незавершённое выражение")
            val ch = input[pos]

            if (eat('(')) {
                val x = parseExpression()
                if (!eat(')')) throw IllegalArgumentException("Не хватает закрывающей скобки ')'")
                return x
            }

            if (ch.isDigit() || ch == '.') {
                val start = pos
                while (pos < input.length && (input[pos].isDigit() || input[pos] == '.')) pos++
                // Scientific notation e.g. 1.5e-3
                if (pos < input.length && (input[pos] == 'e' || input[pos] == 'E')) {
                    val saved = pos
                    pos++
                    if (pos < input.length && (input[pos] == '+' || input[pos] == '-')) pos++
                    val expStart = pos
                    while (pos < input.length && input[pos].isDigit()) pos++
                    if (pos == expStart) pos = saved
                }
                return input.substring(start, pos).toDouble()
            }

            if (ch.isLetter()) {
                val start = pos
                while (pos < input.length && (input[pos].isLetter() || input[pos].isDigit())) pos++
                val name = input.substring(start, pos).lowercase(Locale.US)
                variables[name]?.let { return it }
                if (name == "pi") return PI
                if (name == "e") return Math.E
                // Check function call
                skipWhitespace()
                if (!eat('(')) throw IllegalArgumentException("Неизвестный идентификатор «$name»")
                val arg = parseExpression()
                if (!eat(')')) throw IllegalArgumentException("Не хватает ')' после $name(")
                return when (name) {
                    "sqrt" -> {
                        if (arg < 0) throw ArithmeticException("Корень из отрицательного числа")
                        sqrt(arg)
                    }
                    "abs" -> abs(arg)
                    "sin" -> sin(arg)
                    "cos" -> cos(arg)
                    "tan", "tg" -> tan(arg)
                    "asin" -> asin(arg)
                    "acos" -> acos(arg)
                    "atan" -> atan(arg)
                    "ln" -> {
                        if (arg <= 0) throw ArithmeticException("ln определён для x > 0")
                        ln(arg)
                    }
                    "log", "log10" -> {
                        if (arg <= 0) throw ArithmeticException("log определён для x > 0")
                        log10(arg)
                    }
                    "log2" -> {
                        if (arg <= 0) throw ArithmeticException("log2 определён для x > 0")
                        ln(arg) / ln(2.0)
                    }
                    "exp" -> exp(arg)
                    "floor" -> floor(arg)
                    "ceil" -> ceil(arg)
                    "round" -> round(arg)
                    else -> throw IllegalArgumentException("Неизвестная функция «$name»")
                }
            }

            throw IllegalArgumentException("Неожиданный символ «$ch»")
        }
    }
}
