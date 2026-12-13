package com.example.studymind_frontend.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

/**
 * Pure-Compose offline LaTeX math formatter & display block renderer.
 * Supports multi-line `\\` breaks (while keeping single-newline pretty-printed equations on one line),
 * stacked fractions (`\frac`), `\underset`/`\overset`, big operators (`\sum`, `\prod`, `\int`, `\lim`),
 * recursive nested superscripts/subscripts (`N_{\text{cây}}`), Greek letters, and currency guard.
 */
object LatexMathFormatter {

    private val LATEX_SYMBOLS: Map<String, String> = linkedMapOf(
        // Greek lowercase
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ",
        "epsilon" to "ε", "varepsilon" to "ε", "zeta" to "ζ", "eta" to "η",
        "theta" to "θ", "vartheta" to "ϑ", "iota" to "ι", "kappa" to "κ",
        "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ",
        "pi" to "π", "varpi" to "ϖ", "rho" to "ρ", "varrho" to "ϱ",
        "sigma" to "σ", "varsigma" to "ς", "tau" to "τ", "upsilon" to "υ",
        "phi" to "φ", "varphi" to "φ", "chi" to "χ", "psi" to "ψ", "omega" to "ω",
        // Greek uppercase
        "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ",
        "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ", "Upsilon" to "Υ",
        "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
        // Operators & relations
        "times" to "×", "cdot" to "·", "div" to "÷", "pm" to "±", "mp" to "∓",
        "le" to "≤", "leq" to "≤", "ge" to "≥", "geq" to "≥",
        "ne" to "≠", "neq" to "≠", "approx" to "≈", "equiv" to "≡",
        "sim" to "∼", "simeq" to "≃", "cong" to "≅", "propto" to "∝",
        "ll" to "≪", "gg" to "≫",
        "infty" to "∞", "partial" to "∂", "nabla" to "∇",
        "forall" to "∀", "exists" to "∃", "neg" to "¬", "lnot" to "¬",
        "land" to "∧", "lor" to "∨", "wedge" to "∧", "vee" to "∨",
        "in" to "∈", "notin" to "∉", "ni" to "∋",
        "subset" to "⊂", "subseteq" to "⊆", "supset" to "⊃", "supseteq" to "⊇",
        "cup" to "∪", "cap" to "∩", "emptyset" to "∅", "varnothing" to "∅",
        "rightarrow" to "→", "to" to "→", "leftarrow" to "←", "gets" to "←",
        "leftrightarrow" to "↔", "Rightarrow" to "⇒", "implies" to "⇒",
        "Leftarrow" to "⇐", "Leftrightarrow" to "⇔", "iff" to "⇔",
        "mapsto" to "↦", "uparrow" to "↑", "downarrow" to "↓",
        "sum" to "∑", "prod" to "∏", "int" to "∫", "iint" to "∬", "iiint" to "∭", "oint" to "∮",
        "sqrt" to "√", "angle" to "∠", "degree" to "°", "circ" to "∘",
        "perp" to "⊥", "parallel" to "∥", "triangle" to "△",
        "dots" to "…", "ldots" to "…", "cdots" to "⋯", "vdots" to "⋮",
        "hbar" to "ℏ", "ell" to "ℓ", "Re" to "ℜ", "Im" to "ℑ", "aleph" to "ℵ",
        "argmax" to "arg max", "argmin" to "arg min",
        "arg" to "arg", "lim" to "lim", "sin" to "sin", "cos" to "cos", "tan" to "tan", "cot" to "cot",
        "sec" to "sec", "csc" to "csc", "arcsin" to "arcsin", "arccos" to "arccos", "arctan" to "arctan",
        "sinh" to "sinh", "cosh" to "cosh", "tanh" to "tanh",
        "log" to "log", "ln" to "ln", "exp" to "exp", "det" to "det", "dim" to "dim",
        "max" to "max", "min" to "min", "sup" to "sup", "inf" to "inf", "deg" to "deg", "mod" to "mod"
    )

    private val STRIP_WRAPPER_CMDS = setOf(
        "text", "textrm", "textbf", "textit", "mathrm", "mathbf", "mathit",
        "mathsf", "mathtt", "mathcal", "operatorname", "boldsymbol", "bm",
        "hat", "bar", "vec", "tilde", "overline", "underline", "widehat", "widetilde"
    )

    private val BLACKBOARD_MAP = mapOf(
        "R" to "ℝ", "N" to "ℕ", "Z" to "ℤ", "Q" to "ℚ", "C" to "ℂ",
        "E" to "𝔼", "P" to "ℙ", "1" to "𝟙"
    )

    private val UPRIGHT_WORDS = setOf(
        "arg", "max", "min", "lim", "sin", "cos", "tan", "cot", "sec", "csc",
        "arcsin", "arccos", "arctan", "sinh", "cosh", "tanh", "log", "ln",
        "exp", "det", "dim", "sup", "inf", "deg", "mod", "Var", "Cov", "Pr"
    )

    /**
     * Checks whether a `$...$` candidate span is genuinely math rather than currency (e.g. `$100` or `$50.00`).
     */
    fun isLikelyInlineMath(candidate: String): Boolean {
        val trimmed = candidate.trim()
        if (trimmed.isEmpty() || trimmed.contains('\n')) return false
        if (candidate.startsWith(" ") || candidate.endsWith(" ")) return false
        if (PURE_NUMBER_OR_CURRENCY_REGEX.matches(trimmed)) return false
        if (CURRENCY_PROSE_REGEX.matches(trimmed) && trimmed.none { it in MATH_SIGNAL_CHARS }) return false
        return true
    }

    /**
     * Splits a display `$$...$$` block into logical equation lines.
     * In LaTeX, single newlines `\n` are whitespace (used for pretty-printing a single equation),
     * whereas only explicit `\\` starts a new equation line.
     */
    fun splitDisplayEquationLines(latex: String): List<String> {
        val cleaned = latex
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(BEGIN_ENV_REGEX, "")
            .replace(END_ENV_REGEX, "")
            .trim()
        if (cleaned.isEmpty()) return emptyList()

        return cleaned
            .split(EXPLICIT_LINE_BREAK_REGEX)
            .map { segment ->
                segment
                    .replace("&=", " = ")
                    .replace("&", " ")
                    .replace('\n', ' ')
                    .replace(MULTI_SPACE_REGEX, " ")
                    .trim()
            }
            .filter { it.isNotEmpty() }
    }

    /**
     * Converts inline or general LaTeX into a styled [AnnotatedString] with recursive superscripts & subscripts.
     */
    fun formatInlineLatex(
        latex: String,
        baseFontSize: TextUnit = 15.sp,
        mathColor: Color = Color.Unspecified,
        forceUpright: Boolean = false
    ): AnnotatedString = runCatching {
        val normalized = normalizeLatexMacros(latex.trim(), expandFractionsInline = true)
        buildAnnotatedString {
            val mathBaseStyle = SpanStyle(
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Normal,
                color = mathColor
            )
            pushStyle(mathBaseStyle)
            appendScriptAware(
                expr = normalized,
                baseFontSize = baseFontSize,
                depth = 0,
                forceUpright = forceUpright
            )
            pop()
        }
    }.getOrElse { AnnotatedString(latex) }

    /**
     * Parses a single LaTeX display line into visual horizontal tokens so `\frac{num}{den}`,
     * `\underset{below}{main}`, `\overset{above}{main}`, and big operators (`\sum_{i=1}^{N}`)
     * render as crisp stacked mathematical notation.
     */
    fun parseDisplayLineTokens(line: String): List<MathVisualToken> {
        val cleaned = normalizeCosmeticCommands(line.trim())
        if (cleaned.isEmpty()) return emptyList()

        val tokens = mutableListOf<MathVisualToken>()
        val textBuffer = StringBuilder()
        var i = 0

        fun flushText() {
            val content = textBuffer.toString().trim()
            if (content.isNotEmpty()) {
                tokens.add(MathVisualToken.InlineExpr(content))
            }
            textBuffer.setLength(0)
        }

        while (i < cleaned.length) {
            // 1. \frac / \dfrac / \tfrac
            if (startsWithCommand(cleaned, i, "frac") ||
                startsWithCommand(cleaned, i, "dfrac") ||
                startsWithCommand(cleaned, i, "tfrac")
            ) {
                val cmdLen = if (startsWithCommand(cleaned, i, "frac")) 5 else 6
                val first = readBraceGroup(cleaned, i + cmdLen)
                if (first != null) {
                    val second = readBraceGroup(cleaned, first.second)
                    if (second != null) {
                        flushText()
                        tokens.add(
                            MathVisualToken.Fraction(
                                numerator = first.first.trim(),
                                denominator = second.first.trim()
                            )
                        )
                        i = second.second
                        continue
                    }
                }
            }

            // 2. \underset{below}{main} or \overset{above}{main}
            if (startsWithCommand(cleaned, i, "underset") || startsWithCommand(cleaned, i, "overset")) {
                val isUnder = startsWithCommand(cleaned, i, "underset")
                val cmdLen = if (isUnder) 9 else 8
                val scriptArg = readBraceGroup(cleaned, i + cmdLen)
                if (scriptArg != null) {
                    val mainArg = readBraceGroup(cleaned, scriptArg.second)
                    if (mainArg != null) {
                        flushText()
                        tokens.add(
                            MathVisualToken.StackedOperator(
                                main = mainArg.first.trim(),
                                below = if (isUnder) scriptArg.first.trim() else null,
                                above = if (!isUnder) scriptArg.first.trim() else null
                            )
                        )
                        i = mainArg.second
                        continue
                    }
                }
            }

            // 3. Big operators with limits: \sum, \prod, \int, \oint, \lim
            val bigOp = matchBigOperator(cleaned, i)
            if (bigOp != null) {
                val (symbol, isWordOp, afterCmd) = bigOp
                val (lower, upper, nextIdx) = readOptionalSubSupLimits(cleaned, afterCmd)
                if (lower != null || upper != null) {
                    flushText()
                    if (isWordOp) {
                        tokens.add(
                            MathVisualToken.StackedOperator(
                                main = symbol,
                                below = lower,
                                above = upper
                            )
                        )
                    } else {
                        tokens.add(
                            MathVisualToken.BigOperator(
                                symbol = symbol,
                                lower = lower,
                                upper = upper
                            )
                        )
                    }
                    i = nextIdx
                    continue
                }
            }

            // 4. \arg\max_{...} or \arg\min_{...} written without \underset
            val argOp = matchArgMaxMinWithSub(cleaned, i)
            if (argOp != null) {
                flushText()
                tokens.add(
                    MathVisualToken.StackedOperator(
                        main = argOp.first,
                        below = argOp.second,
                        above = null
                    )
                )
                i = argOp.third
                continue
            }

            textBuffer.append(cleaned[i])
            i++
        }
        flushText()
        return tokens
    }

    private fun matchBigOperator(s: String, index: Int): Triple<String, Boolean, Int>? {
        val candidates = listOf(
            Triple("sum", "∑", false),
            Triple("prod", "∏", false),
            Triple("int", "∫", false),
            Triple("oint", "∮", false),
            Triple("lim", "lim", true),
            Triple("argmax", "arg max", true),
            Triple("argmin", "arg min", true)
        )
        for ((cmd, sym, isWord) in candidates) {
            if (startsWithCommand(s, index, cmd)) {
                return Triple(sym, isWord, index + cmd.length + 1)
            }
        }
        return null
    }

    private fun matchArgMaxMinWithSub(s: String, index: Int): Triple<String, String, Int>? {
        if (!startsWithCommand(s, index, "arg")) return null
        var cur = index + 4
        while (cur < s.length && (s[cur] == ' ' || s[cur] == '\\' && s.startsWith("\\,", cur))) {
            cur += if (s[cur] == '\\') 2 else 1
        }
        val opLabel = when {
            startsWithCommand(s, cur, "max") -> {
                cur += 4
                "arg max"
            }
            startsWithCommand(s, cur, "min") -> {
                cur += 4
                "arg min"
            }
            else -> return null
        }
        val (lower, _, nextIdx) = readOptionalSubSupLimits(s, cur)
        return if (lower != null) Triple(opLabel, lower, nextIdx) else null
    }

    private fun readOptionalSubSupLimits(s: String, startIndex: Int): Triple<String?, String?, Int> {
        var idx = startIndex
        var lower: String? = null
        var upper: String? = null

        while (idx < s.length) {
            while (idx < s.length && s[idx] == ' ') idx++
            if (startsWithCommand(s, idx, "limits")) {
                idx += 7
                continue
            }
            if (startsWithCommand(s, idx, "nolimits")) {
                idx += 9
                continue
            }
            if (idx < s.length && s[idx] == '_' && lower == null) {
                val arg = readScriptArgument(s, idx + 1) ?: break
                lower = arg.first.trim()
                idx = arg.second
                continue
            }
            if (idx < s.length && s[idx] == '^' && upper == null) {
                val arg = readScriptArgument(s, idx + 1) ?: break
                upper = arg.first.trim()
                idx = arg.second
                continue
            }
            break
        }
        return Triple(lower, upper, idx)
    }

    private fun readScriptArgument(s: String, startIndex: Int): Pair<String, Int>? {
        var idx = startIndex
        while (idx < s.length && s[idx] == ' ') idx++
        if (idx >= s.length) return null
        if (s[idx] == '{') return readBraceGroup(s, idx)
        if (s[idx] == '\\') {
            var end = idx + 1
            while (end < s.length && s[end].isLetter()) end++
            return s.substring(idx, end) to end
        }
        return s[idx].toString() to (idx + 1)
    }

    private fun startsWithCommand(s: String, index: Int, cmd: String): Boolean {
        val token = "\\$cmd"
        if (!s.startsWith(token, index)) return false
        val after = index + token.length
        return after >= s.length || !s[after].isLetter()
    }

    internal fun normalizeLatexMacros(input: String, expandFractionsInline: Boolean): String {
        var s = normalizeCosmeticCommands(input)

        // Expand \underset{sub}{main} and \overset{sup}{main} inline if they appear in inline math
        var stackGuard = 0
        while ((s.contains("\\underset") || s.contains("\\overset")) && stackGuard < 10) {
            stackGuard++
            val uIdx = s.indexOf("\\underset")
            val oIdx = s.indexOf("\\overset")
            val idx = listOf(uIdx, oIdx).filter { it >= 0 }.minOrNull() ?: break
            val isUnder = idx == uIdx
            val cmdLen = if (isUnder) 9 else 8
            val first = readBraceGroup(s, idx + cmdLen) ?: break
            val second = readBraceGroup(s, first.second) ?: break
            val sep = if (isUnder) "_" else "^"
            val replacement = "${second.first.trim()}$sep{${first.first.trim()}}"
            s = s.substring(0, idx) + replacement + s.substring(second.second)
        }

        // Expand \frac{a}{b} inline when requested
        if (expandFractionsInline) {
            var guard = 0
            while ((s.contains("\\frac") || s.contains("\\dfrac") || s.contains("\\tfrac")) && guard < 12) {
                guard++
                val idx = listOf(s.indexOf("\\dfrac"), s.indexOf("\\tfrac"), s.indexOf("\\frac"))
                    .filter { it >= 0 }
                    .minOrNull() ?: break
                val cmdLen = if (s.startsWith("\\frac", idx)) 5 else 6
                val num = readBraceGroup(s, idx + cmdLen) ?: break
                val den = readBraceGroup(s, num.second) ?: break
                val numStr = formatFractionOperand(num.first.trim())
                val denStr = formatFractionOperand(den.first.trim())
                s = s.substring(0, idx) + "$numStr/$denStr" + s.substring(den.second)
            }
        }

        // Expand \sqrt[n]{x} and \sqrt{x}
        var sqrtGuard = 0
        while (s.contains("\\sqrt") && sqrtGuard < 12) {
            sqrtGuard++
            val idx = s.indexOf("\\sqrt")
            var cursor = idx + 5
            while (cursor < s.length && s[cursor] == ' ') cursor++
            var degree = ""
            if (cursor < s.length && s[cursor] == '[') {
                val closeBracket = s.indexOf(']', cursor + 1)
                if (closeBracket > cursor) {
                    degree = s.substring(cursor + 1, closeBracket).trim()
                    cursor = closeBracket + 1
                }
            }
            val body = readBraceGroup(s, cursor) ?: break
            val inner = body.first.trim()
            val formattedBody = if (inner.length <= 2 && inner.none { it == ' ' || it == '+' || it == '-' }) {
                inner
            } else {
                "($inner)"
            }
            val prefix = if (degree.isNotEmpty()) "${degree}√" else "√"
            s = s.substring(0, idx) + prefix + formattedBody + s.substring(body.second)
        }

        // Expand \mathbb{X}
        s = MATHBB_REGEX.replace(s) { m ->
            val inner = m.groupValues[1].trim()
            BLACKBOARD_MAP[inner] ?: inner
        }

        // Unwrap formatting wrappers like \text{...}, \mathrm{...}, \hat{...}
        var wrapGuard = 0
        while (wrapGuard < 14) {
            wrapGuard++
            val before = s
            for (cmd in STRIP_WRAPPER_CMDS) {
                val token = "\\$cmd"
                var pos = s.indexOf(token)
                while (pos >= 0) {
                    val afterCmd = pos + token.length
                    if (afterCmd < s.length && s[afterCmd].isLetter()) {
                        pos = s.indexOf(token, afterCmd)
                        continue
                    }
                    val grp = readBraceGroup(s, afterCmd)
                    if (grp != null) {
                        val content = grp.first.trim()
                        val replacement = when (cmd) {
                            "vec" -> "${content}⃗"
                            "hat", "widehat" -> "${content}̂"
                            "tilde", "widetilde" -> "${content}̃"
                            "bar", "overline" -> "${content}̄"
                            else -> content
                        }
                        s = s.substring(0, pos) + replacement + s.substring(grp.second)
                        pos = s.indexOf(token, pos + replacement.length)
                    } else {
                        pos = s.indexOf(token, afterCmd)
                    }
                }
            }
            if (s == before) break
        }

        // Normalize adjacent \arg\max -> arg max, \arg\min -> arg min
        s = s
            .replace("\\arg\\max", "arg max")
            .replace("\\arg\\min", "arg min")
            .replace("\\arg \\max", "arg max")
            .replace("\\arg \\min", "arg min")

        // Replace remaining \command tokens with Unicode math glyphs (with spacing around word commands)
        s = LATEX_CMD_REGEX.replace(s) { m ->
            val cmd = m.groupValues[1]
            val glyph = LATEX_SYMBOLS[cmd] ?: return@replace m.value
            val prevChar = if (m.range.first > 0) s[m.range.first - 1] else ' '
            val nextChar = if (m.range.last + 1 < s.length) s[m.range.last + 1] else ' '
            val needsLeadingSpace = glyph.first().isLetter() && prevChar.isLetterOrDigit()
            val needsTrailingSpace = glyph.last().isLetter() && nextChar.isLetter()
            buildString {
                if (needsLeadingSpace) append(' ')
                append(glyph)
                if (needsTrailingSpace) append(' ')
            }
        }

        return s
            .replace("\\{", "{")
            .replace("\\}", "}")
            .replace("\\%", "%")
            .replace("\\$", "$")
            .replace("\\&", "&")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    private fun normalizeCosmeticCommands(input: String): String =
        input
            .replace("\\left", "")
            .replace("\\right", "")
            .replace("\\bigl", "")
            .replace("\\bigr", "")
            .replace("\\Bigl", "")
            .replace("\\Bigr", "")
            .replace("\\displaystyle", "")
            .replace("\\textstyle", "")
            .replace("\\limits", "")
            .replace("\\nolimits", "")
            .replace("\\qquad", "  ")
            .replace("\\quad", " ")
            .replace("\\,", " ")
            .replace("\\;", " ")
            .replace("\\:", " ")
            .replace("\\!", "")
            .replace("\\ ", " ")

    private fun formatFractionOperand(expr: String): String {
        val simple = expr.length <= 3 && !expr.contains(' ') && !expr.contains('+') && !expr.contains('-')
        return if (simple) expr else "($expr)"
    }

    private fun AnnotatedString.Builder.appendScriptAware(
        expr: String,
        baseFontSize: TextUnit,
        depth: Int,
        forceUpright: Boolean
    ) {
        val scriptSize = (baseFontSize.value * if (depth == 0) 0.74f else 0.85f).coerceAtLeast(10f).sp
        var i = 0
        while (i < expr.length) {
            val ch = expr[i]
            if ((ch == '^' || ch == '_') && i + 1 < expr.length) {
                val shift = if (ch == '^') BaselineShift.Superscript else BaselineShift.Subscript
                val nextChar = expr[i + 1]
                val (scriptContent, nextIdx) = if (nextChar == '{') {
                    readBraceGroup(expr, i + 1) ?: (nextChar.toString() to (i + 2))
                } else {
                    nextChar.toString() to (i + 2)
                }
                pushStyle(SpanStyle(baselineShift = shift, fontSize = scriptSize))
                if (depth < 2) {
                    appendScriptAware(
                        expr = scriptContent.trim(),
                        baseFontSize = scriptSize,
                        depth = depth + 1,
                        forceUpright = forceUpright || scriptContent.trim().length > 2
                    )
                } else {
                    append(scriptContent.trim().replace("{", "").replace("}", ""))
                }
                pop()
                i = nextIdx
                continue
            }
            if (ch == '{' || ch == '}') {
                i++
                continue
            }

            // Detect known upright math function words (arg, max, min, sin, cos, log, lim, etc.)
            if (ch.isLetter()) {
                var end = i + 1
                while (end < expr.length && (expr[end].isLetter() || Character.getType(expr[end]) == Character.NON_SPACING_MARK.toInt())) {
                    end++
                }
                val word = expr.substring(i, end)
                val isUpright = forceUpright ||
                    word in UPRIGHT_WORDS ||
                    word.any { it > '\u007F' && it !in GREEK_CHAR_RANGE && Character.getType(it) != Character.NON_SPACING_MARK.toInt() } ||
                    word.length >= 3
                if (isUpright) {
                    append(word)
                } else {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(word)
                    pop()
                }
                i = end
                continue
            }

            append(ch)
            i++
        }
    }

    private fun readBraceGroup(s: String, startIndex: Int): Pair<String, Int>? {
        var idx = startIndex
        while (idx < s.length && s[idx] == ' ') idx++
        if (idx >= s.length || s[idx] != '{') return null
        var depth = 0
        val contentStart = idx + 1
        var i = idx
        while (i < s.length) {
            if (s[i] == '{' && (i == 0 || s[i - 1] != '\\')) {
                depth++
            } else if (s[i] == '}' && (i == 0 || s[i - 1] != '\\')) {
                depth--
                if (depth == 0) {
                    return s.substring(contentStart, i) to (i + 1)
                }
            }
            i++
        }
        return null
    }

    private val GREEK_CHAR_RANGE = '\u0370'..'\u03FF'
    private val PURE_NUMBER_OR_CURRENCY_REGEX = Regex("""^[+-]?\d[\d,.]*[-–—]?$""")
    private val CURRENCY_PROSE_REGEX = Regex("""^\d[\d,.]*\s+[^\s+\-*/=<>^_\\]+.*$""")
    private val MATH_SIGNAL_CHARS = setOf('\\', '^', '_', '=', '<', '>', '+', '*', '/')
    private val MATHBB_REGEX = Regex("""\\mathbb\{([A-Za-z0-9]+)\}""")
    private val LATEX_CMD_REGEX = Regex("""\\([A-Za-z]+)""")
    private val MULTI_SPACE_REGEX = Regex("""[ \t]{2,}""")
    private val EXPLICIT_LINE_BREAK_REGEX = Regex("""\\\\(?:\[[^\]]*\])?""")
    private val BEGIN_ENV_REGEX = Regex("""\\begin\{[^\}]+\}""")
    private val END_ENV_REGEX = Regex("""\\end\{[^\}]+\}""")
}

sealed interface MathVisualToken {
    data class InlineExpr(val rawLatex: String) : MathVisualToken
    data class Fraction(val numerator: String, val denominator: String) : MathVisualToken
    data class StackedOperator(
        val main: String,
        val below: String? = null,
        val above: String? = null
    ) : MathVisualToken
    data class BigOperator(
        val symbol: String,
        val lower: String? = null,
        val upper: String? = null
    ) : MathVisualToken
}

@Suppress("DEPRECATION")
@Composable
fun MathFormulaBlock(
    latex: String,
    modifier: Modifier = Modifier,
    onCopied: (() -> Unit)? = null
) {
    val clipboard = LocalClipboardManager.current
    val spacing = StudyMindThemeDefaults.spacing
    val lines = remember(latex) { LatexMathFormatter.splitDisplayEquationLines(latex) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = spacing.md, end = spacing.xs, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Công thức",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(latex.trim()))
                        onCopied?.invoke()
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Sao chép LaTeX",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = spacing.lg, vertical = spacing.md),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val mathColor = MaterialTheme.colorScheme.onSurface
                lines.forEach { line ->
                    val tokens = remember(line) { LatexMathFormatter.parseDisplayLineTokens(line) }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        tokens.forEach { token ->
                            when (token) {
                                is MathVisualToken.InlineExpr -> {
                                    Text(
                                        text = LatexMathFormatter.formatInlineLatex(
                                            latex = token.rawLatex,
                                            baseFontSize = 17.sp,
                                            mathColor = mathColor
                                        ),
                                        fontSize = 17.sp,
                                        lineHeight = 24.sp
                                    )
                                }

                                is MathVisualToken.Fraction -> {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .width(IntrinsicSize.Max)
                                            .padding(horizontal = 3.dp)
                                    ) {
                                        Text(
                                            text = LatexMathFormatter.formatInlineLatex(
                                                latex = token.numerator,
                                                baseFontSize = 15.sp,
                                                mathColor = mathColor
                                            ),
                                            fontSize = 15.sp,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                        HorizontalDivider(
                                            thickness = 1.2.dp,
                                            color = mathColor.copy(alpha = 0.85f),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Text(
                                            text = LatexMathFormatter.formatInlineLatex(
                                                latex = token.denominator,
                                                baseFontSize = 15.sp,
                                                mathColor = mathColor
                                            ),
                                            fontSize = 15.sp,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }

                                is MathVisualToken.StackedOperator -> {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.padding(horizontal = 2.dp)
                                    ) {
                                        if (!token.above.isNullOrBlank()) {
                                            Text(
                                                text = LatexMathFormatter.formatInlineLatex(
                                                    latex = token.above,
                                                    baseFontSize = 12.sp,
                                                    mathColor = mathColor
                                                ),
                                                fontSize = 12.sp,
                                                lineHeight = 14.sp
                                            )
                                        }
                                        Text(
                                            text = LatexMathFormatter.formatInlineLatex(
                                                latex = token.main,
                                                baseFontSize = 17.sp,
                                                mathColor = mathColor,
                                                forceUpright = true
                                            ),
                                            fontSize = 17.sp,
                                            lineHeight = 20.sp
                                        )
                                        if (!token.below.isNullOrBlank()) {
                                            Text(
                                                text = LatexMathFormatter.formatInlineLatex(
                                                    latex = token.below,
                                                    baseFontSize = 12.sp,
                                                    mathColor = mathColor
                                                ),
                                                fontSize = 12.sp,
                                                lineHeight = 14.sp
                                            )
                                        }
                                    }
                                }

                                is MathVisualToken.BigOperator -> {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.padding(horizontal = 2.dp)
                                    ) {
                                        if (!token.upper.isNullOrBlank()) {
                                            Text(
                                                text = LatexMathFormatter.formatInlineLatex(
                                                    latex = token.upper,
                                                    baseFontSize = 12.sp,
                                                    mathColor = mathColor
                                                ),
                                                fontSize = 12.sp,
                                                lineHeight = 14.sp
                                            )
                                        }
                                        Text(
                                            text = token.symbol,
                                            fontFamily = FontFamily.Serif,
                                            fontSize = 26.sp,
                                            lineHeight = 26.sp,
                                            color = mathColor
                                        )
                                        if (!token.lower.isNullOrBlank()) {
                                            Text(
                                                text = LatexMathFormatter.formatInlineLatex(
                                                    latex = token.lower,
                                                    baseFontSize = 12.sp,
                                                    mathColor = mathColor
                                                ),
                                                fontSize = 12.sp,
                                                lineHeight = 14.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
