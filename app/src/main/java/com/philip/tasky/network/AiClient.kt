package com.philip.tasky.network

import com.philip.tasky.model.Message
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AiClient {

    suspend fun getAiResponse(
        provider: String,
        apiKey: String,
        baseUrl: String,
        modelName: String,
        systemPrompt: String,
        promptText: String,
        history: List<Message> = emptyList()
    ): String = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext "Error: API Key is not configured by the Admin."
        }

        try {
            val urlString = if (provider == "gemini") {
                val model = if (modelName.isBlank()) "gemini-3.1-flash-lite" else modelName
                "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
            } else {
                // OpenAI or Custom OpenAI-compatible
                val base = if (provider == "openai") {
                    "https://api.openai.com/v1"
                } else {
                    baseUrl.trim()
                }
                
                if (base.endsWith("/chat/completions") || base.endsWith("/completions")) {
                    base
                } else {
                    val separator = if (base.endsWith("/")) "" else "/"
                    base + separator + "chat/completions"
                }
            }

            val url = URL(urlString)
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            if (provider != "gemini") {
                conn.setRequestProperty("Authorization", "Bearer $apiKey")
            }
            conn.doOutput = true
            conn.connectTimeout = 15000
            conn.readTimeout = 15000

            // Build request body
            val requestBody = if (provider == "gemini") {
                val bodyBuilder = StringBuilder()
                bodyBuilder.append("{")
                if (systemPrompt.isNotBlank()) {
                    bodyBuilder.append("\"systemInstruction\":{\"parts\":[{\"text\":\"${escapeJson(systemPrompt)}\"}]},")
                }
                bodyBuilder.append("\"contents\":[")
                var hasContent = false
                val recentHistory = history.takeLast(4)
                recentHistory.forEach { msg ->
                    val role = if (msg.senderId == "ai") "model" else "user"
                    if (hasContent) bodyBuilder.append(",")
                    bodyBuilder.append("{\"role\":\"$role\",\"parts\":[{\"text\":\"${escapeJson(msg.content)}\"}]}")
                    hasContent = true
                }
                if (hasContent) bodyBuilder.append(",")
                bodyBuilder.append("{\"role\":\"user\",\"parts\":[{\"text\":\"${escapeJson(promptText)}\"}]}")
                bodyBuilder.append("]")
                bodyBuilder.append("}")
                bodyBuilder.toString()
            } else {
                val model = if (modelName.isBlank()) "gpt-4o-mini" else modelName
                val messagesBuilder = StringBuilder()
                var hasMsg = false
                if (systemPrompt.isNotBlank()) {
                    messagesBuilder.append("{\"role\":\"system\",\"content\":\"${escapeJson(systemPrompt)}\"}")
                    hasMsg = true
                }
                val recentHistory = history.takeLast(4)
                recentHistory.forEach { msg ->
                    val role = if (msg.senderId == "ai") "assistant" else "user"
                    if (hasMsg) messagesBuilder.append(",")
                    messagesBuilder.append("{\"role\":\"$role\",\"content\":\"${escapeJson(msg.content)}\"}")
                    hasMsg = true
                }
                if (hasMsg) messagesBuilder.append(",")
                messagesBuilder.append("{\"role\":\"user\",\"content\":\"${escapeJson(promptText)}\"}")
                "{\"model\":\"$model\",\"messages\":[$messagesBuilder]}"
            }

            // Write Body
            val writer = OutputStreamWriter(conn.outputStream)
            writer.write(requestBody)
            writer.flush()
            writer.close()

            val responseCode = conn.responseCode
            if (responseCode == HttpURLConnection.HTTP_OK) {
                val reader = BufferedReader(InputStreamReader(conn.inputStream))
                val response = StringBuilder()
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    response.append(line)
                }
                reader.close()

                val responseString = response.toString()
                if (provider == "gemini") {
                    parseGeminiContent(responseString)
                } else {
                    parseOpenAiContent(responseString)
                }
            } else {
                val errorStream = conn.errorStream ?: conn.inputStream
                val errorReader = BufferedReader(InputStreamReader(errorStream))
                val errorResponse = StringBuilder()
                var line: String?
                while (errorReader.readLine().also { line = it } != null) {
                    errorResponse.append(line)
                }
                errorReader.close()
                "API Error (Status $responseCode): ${errorResponse.take(150)}..."
            }
        } catch (e: Exception) {
            "Network Exception: ${e.localizedMessage ?: "Failed to connect to AI server."}"
        }
    }

    suspend fun generateImage(
        provider: String,
        apiKey: String,
        prompt: String
    ): String = withContext(Dispatchers.IO) {
        if (provider == "openai" && apiKey.isNotBlank()) {
            try {
                val url = URL("https://api.openai.com/v1/images/generations")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("Authorization", "Bearer $apiKey")
                conn.doOutput = true
                conn.connectTimeout = 15000
                conn.readTimeout = 15000

                val requestBody = "{\"prompt\":\"${escapeJson(prompt)}\",\"n\":1,\"size\":\"512x512\"}"
                val writer = OutputStreamWriter(conn.outputStream)
                writer.write(requestBody)
                writer.flush()
                writer.close()

                val responseCode = conn.responseCode
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    val reader = BufferedReader(InputStreamReader(conn.inputStream))
                    val response = StringBuilder()
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        response.append(line)
                    }
                    reader.close()

                    val responseString = response.toString()
                    val urlKey = "\"url\":"
                    val urlIndex = responseString.indexOf(urlKey)
                    if (urlIndex != -1) {
                        val startSearch = urlIndex + urlKey.length
                        val quoteStart = responseString.indexOf("\"", startSearch)
                        if (quoteStart != -1) {
                            val startIndex = quoteStart + 1
                            var endIndex = startIndex
                            while (endIndex < responseString.length && responseString[endIndex] != '\"') {
                                endIndex++
                            }
                            val imageUrlEscaped = responseString.substring(startIndex, endIndex)
                            return@withContext unescapeJson(imageUrlEscaped)
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        // Fallback or Gemini/Custom default to Pollinations AI
        try {
            val encodedPrompt = java.net.URLEncoder.encode(prompt, "UTF-8").replace("+", "%20")
            return@withContext "https://image.pollinations.ai/prompt/$encodedPrompt?width=512&height=512&nologo=true"
        } catch (e: Exception) {
            "Error: Image generation failed."
        }
    }

    private fun parseOpenAiContent(jsonResponse: String): String {
        try {
            val contentKey = "\"content\":"
            val contentIndex = jsonResponse.indexOf(contentKey)
            if (contentIndex == -1) return "Error parsing response content."
            
            val startSearch = contentIndex + contentKey.length
            val quoteStart = jsonResponse.indexOf("\"", startSearch)
            if (quoteStart == -1) return "Error parsing response starting quote."

            val startIndex = quoteStart + 1
            var endIndex = startIndex
            
            while (endIndex < jsonResponse.length) {
                if (jsonResponse[endIndex] == '\"') {
                    var backslashCount = 0
                    var i = endIndex - 1
                    while (i >= 0 && jsonResponse[i] == '\\') {
                        backslashCount++
                        i--
                    }
                    if (backslashCount % 2 == 0) {
                        break
                    }
                }
                endIndex++
            }
            
            val contentEscaped = jsonResponse.substring(startIndex, endIndex)
            return unescapeJson(contentEscaped)
        } catch (e: Exception) {
            return "Parsing Exception: ${e.localizedMessage}"
        }
    }

    private fun parseGeminiContent(jsonResponse: String): String {
        try {
            val candidatesIndex = jsonResponse.indexOf("\"candidates\"")
            if (candidatesIndex == -1) return "Error: 'candidates' not found in Gemini response."
            
            val partsIndex = jsonResponse.indexOf("\"parts\"", candidatesIndex)
            if (partsIndex == -1) return "Error: 'parts' not found in Gemini response."
            
            val textKey = "\"text\":"
            val textIndex = jsonResponse.indexOf(textKey, partsIndex)
            if (textIndex == -1) return "Error parsing Gemini response text."
            
            val startSearch = textIndex + textKey.length
            val quoteStart = jsonResponse.indexOf("\"", startSearch)
            if (quoteStart == -1) return "Error parsing response starting quote."
            
            val startIndex = quoteStart + 1
            var endIndex = startIndex
            
            while (endIndex < jsonResponse.length) {
                if (jsonResponse[endIndex] == '\"') {
                    var backslashCount = 0
                    var i = endIndex - 1
                    while (i >= 0 && jsonResponse[i] == '\\') {
                        backslashCount++
                        i--
                    }
                    if (backslashCount % 2 == 0) {
                        break
                    }
                }
                endIndex++
            }
            
            val contentEscaped = jsonResponse.substring(startIndex, endIndex)
            return unescapeJson(contentEscaped)
        } catch (e: Exception) {
            return "Parsing Exception: ${e.localizedMessage}"
        }
    }

    private fun escapeJson(text: String): String {
        return text.replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
    }

    private fun unescapeJson(text: String): String {
        return text.replace("\\n", "\n")
            .replace("\\r", "\r")
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
            .replace("\\t", "\t")
    }
}
