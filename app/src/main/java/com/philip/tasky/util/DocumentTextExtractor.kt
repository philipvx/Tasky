package com.philip.tasky.util

import android.content.Context
import android.net.Uri
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.parser.PdfTextExtractor
import java.io.InputStream
import java.util.zip.ZipInputStream

object DocumentTextExtractor {

    fun extractText(context: Context, uri: Uri, mimeType: String?, fileName: String): String {
        var inputStream: InputStream? = null
        return try {
            inputStream = context.contentResolver.openInputStream(uri)
            if (inputStream == null) return "Error: Could not open file input stream."

            val nameLower = fileName.lowercase()
            if (nameLower.endsWith(".docx") || mimeType == "application/vnd.openxmlformats-officedocument.wordprocessingml.document") {
                extractTextFromDocx(inputStream)
            } else if (nameLower.endsWith(".pptx") || mimeType == "application/vnd.openxmlformats-officedocument.presentationml.presentation") {
                extractTextFromPptx(inputStream)
            } else if (nameLower.endsWith(".pdf") || mimeType == "application/pdf") {
                extractTextFromPdf(inputStream)
            } else {
                "Unsupported file type. Please upload a PDF, DOCX, or PPTX file."
            }
        } catch (e: Exception) {
            e.printStackTrace()
            "Error extracting text: ${e.localizedMessage}"
        } finally {
            try {
                inputStream?.close()
            } catch (ex: Exception) {
                ex.printStackTrace()
            }
        }
    }

    private fun extractTextFromDocx(inputStream: InputStream): String {
        val zip = ZipInputStream(inputStream)
        var entry = zip.nextEntry
        var text = ""
        while (entry != null) {
            if (entry.name == "word/document.xml") {
                val xmlContent = zip.bufferedReader().readText()
                val regex = "<w:t.*?>(.*?)</w:t>".toRegex()
                text = regex.findAll(xmlContent).map { it.groupValues[1] }.joinToString(" ")
                break
            }
            entry = zip.nextEntry
        }
        return text.trim()
    }

    private fun extractTextFromPptx(inputStream: InputStream): String {
        val zip = ZipInputStream(inputStream)
        var entry = zip.nextEntry
        val sb = StringBuilder()
        while (entry != null) {
            if (entry.name.startsWith("ppt/slides/slide") && entry.name.endsWith(".xml")) {
                val xmlContent = zip.bufferedReader().readText()
                val regex = "<a:t.*?>(.*?)</a:t>".toRegex()
                val slideText = regex.findAll(xmlContent).map { it.groupValues[1] }.joinToString(" ")
                if (slideText.isNotBlank()) {
                    sb.append(slideText).append("\n")
                }
            }
            entry = zip.nextEntry
        }
        return sb.toString().trim()
    }

    private fun extractTextFromPdf(inputStream: InputStream): String {
        var reader: PdfReader? = null
        return try {
            reader = PdfReader(inputStream)
            val sb = StringBuilder()
            val totalPages = reader.numberOfPages
            for (i in 1..totalPages) {
                val pageText = PdfTextExtractor.getTextFromPage(reader, i)
                if (pageText.isNotBlank()) {
                    sb.append(pageText).append("\n")
                }
            }
            sb.toString().trim()
        } finally {
            try {
                reader?.close()
            } catch (ex: Exception) {
                ex.printStackTrace()
            }
        }
    }
}
