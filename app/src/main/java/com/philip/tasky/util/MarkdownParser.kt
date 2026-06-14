package com.philip.tasky.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object MarkdownParser {

    fun parse(text: String): AnnotatedString {
        return buildAnnotatedString {
            val lines = text.split("\n")
            lines.forEachIndexed { lineIndex, line ->
                var currentLine = line
                var isHeader = false
                var headerLevel = 0

                // Parse headers
                if (currentLine.startsWith("#")) {
                    val hashes = currentLine.takeWhile { it == '#' }
                    if (hashes.length in 1..6 && currentLine.substring(hashes.length).startsWith(" ")) {
                        isHeader = true
                        headerLevel = hashes.length
                        currentLine = currentLine.substring(hashes.length + 1)
                    }
                }

                // Parse lists (bullet points)
                val isBullet = (currentLine.startsWith("- ") || currentLine.startsWith("* ")) && !currentLine.startsWith("**")
                if (isBullet) {
                    append("  • ")
                    currentLine = currentLine.substring(2)
                }

                if (isHeader) {
                    val fontSize = when (headerLevel) {
                        1 -> 20.sp
                        2 -> 18.sp
                        3 -> 16.sp
                        else -> 14.sp
                    }
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = fontSize))
                }

                // Parse inline formatting (bold, italic, inline code)
                var index = 0
                val len = currentLine.length
                while (index < len) {
                    // Bold: **bold text**
                    if (index + 1 < len && currentLine[index] == '*' && currentLine[index + 1] == '*') {
                        val next = currentLine.indexOf("**", index + 2)
                        if (next != -1) {
                            pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                            append(currentLine.substring(index + 2, next))
                            pop()
                            index = next + 2
                            continue
                        }
                    }

                    // Italic: *italic text*
                    if (currentLine[index] == '*') {
                        val next = currentLine.indexOf('*', index + 1)
                        if (next != -1) {
                            pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                            append(currentLine.substring(index + 1, next))
                            pop()
                            index = next + 1
                            continue
                        }
                    }

                    // Monospace Code: `inline code`
                    if (currentLine[index] == '`') {
                        val next = currentLine.indexOf('`', index + 1)
                        if (next != -1) {
                            pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color.LightGray.copy(alpha = 0.3f)))
                            append(currentLine.substring(index + 1, next))
                            pop()
                            index = next + 1
                            continue
                        }
                    }

                    append(currentLine[index])
                    index++
                }

                if (isHeader) {
                    pop()
                }

                if (lineIndex < lines.size - 1) {
                    append("\n")
                }
            }
        }
    }
}
