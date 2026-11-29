package com.rikodev.sync.nexmesh.feature.explorer.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight

/**
 * Lightweight, zero-dependency syntax highlighter for mobile code editing.
 * Supports Kotlin, Java, Python, JS/TS, HTML, CSS, JSON, XML, Shell/Bash, C/C++/C#, PHP, SQL, YAML/INI.
 */
object SyntaxHighlighter {
    private val keywords = setOf(
        "fun", "val", "var", "class", "object", "interface", "data", "enum", "sealed", "package",
        "import", "return", "if", "else", "when", "for", "while", "do", "try", "catch", "finally",
        "throw", "true", "false", "null", "private", "public", "protected", "internal", "override",
        "suspend", "async", "await", "def", "from", "as", "with", "lambda", "yield", "pass", "None",
        "True", "False", "function", "const", "let", "export", "default", "new", "this", "super",
        "void", "int", "long", "float", "double", "boolean", "string", "char", "struct", "switch",
        "case", "break", "continue", "select", "where", "insert", "update", "delete", "create",
        "table", "join", "echo", "fi", "then", "done", "esac", "elif", "function", "local"
    )

    private val tokenRegex = Regex(
        """(//[^\n]*|#[^\n]*|/\*[\s\S]*?\*/|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|</?[a-zA-Z0-9:_-]+|\b\d+(?:\.\d+)?\b|\b[a-zA-Z_][a-zA-Z0-9_]*\b|@[a-zA-Z_][a-zA-Z0-9_]*)"""
    )

    fun highlight(code: String, extension: String, isDark: Boolean): AnnotatedString {
        if (extension == "txt" || extension == "log" || extension.isBlank()) {
            return AnnotatedString(code)
        }
        val kwColor = if (isDark) Color(0xFF8FB4FF) else Color(0xFF2855D9)
        val strColor = if (isDark) Color(0xFF7CE8A5) else Color(0xFF0E8A4A)
        val numColor = if (isDark) Color(0xFFFFB86C) else Color(0xFFD06A00)
        val cmtColor = if (isDark) Color(0xFF7A89A8) else Color(0xFF7A879F)
        val tagColor = if (isDark) Color(0xFFFF799F) else Color(0xFFC9285B)
        val annColor = if (isDark) Color(0xFFD699FF) else Color(0xFF8338EC)

        return buildAnnotatedString {
            append(code)
            for (match in tokenRegex.findAll(code)) {
                val tok = match.value
                val style = when {
                    tok.startsWith("//") || tok.startsWith("/*") || (tok.startsWith("#") && extension in setOf("py", "sh", "bash", "yaml", "yml", "toml", "ini", "rb")) ->
                        SpanStyle(color = cmtColor)
                    tok.startsWith("\"") || tok.startsWith("'") ->
                        SpanStyle(color = strColor)
                    tok.startsWith("<") ->
                        SpanStyle(color = tagColor, fontWeight = FontWeight.Medium)
                    tok.startsWith("@") ->
                        SpanStyle(color = annColor)
                    tok[0].isDigit() ->
                        SpanStyle(color = numColor)
                    tok.lowercase() in keywords ->
                        SpanStyle(color = kwColor, fontWeight = FontWeight.SemiBold)
                    else -> null
                }
                if (style != null) {
                    addStyle(style, match.range.first, match.range.last + 1)
                }
            }
        }
    }
}
