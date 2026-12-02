package com.smartfocusai.app

import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

data class GuruWebSource(
    val title: String,
    val url: String
)

data class GuruWebSearchResponse(
    val contextText: String,
    val sources: List<GuruWebSource>
)

private const val TAVILY_SEARCH_ENDPOINT = "https://api.tavily.com/search"
private const val TAVILY_MAX_RESULTS = 5
private const val TAVILY_MAX_SNIPPET_CHARS = 700

fun searchGuruWeb(
    apiKey: String,
    query: String,
    maxResults: Int = TAVILY_MAX_RESULTS
): Result<GuruWebSearchResponse> {
    var connection: HttpURLConnection? = null

    return try {
        val cleanKey = apiKey.trim()
            .removeSurrounding("\"")
            .removeSurrounding("'")
            .filterNot { it.isWhitespace() }

        val cleanQuery = query.trim()

        if (cleanKey.isBlank()) {
            throw Exception("Web Search API Key खाली है। Settings में Tavily API Key डालें।")
        }

        if (cleanQuery.isBlank()) {
            throw Exception("Web Search के लिए सवाल खाली है।")
        }

        connection = URL(TAVILY_SEARCH_ENDPOINT).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        connection.doOutput = true

        connection.setRequestProperty(
            "Content-Type",
            "application/json; charset=UTF-8"
        )
        connection.setRequestProperty(
            "Authorization",
            "Bearer $cleanKey"
        )

        val payload = JSONObject()
            .put("query", cleanQuery.take(400))
            .put("search_depth", "basic")
            .put("max_results", maxResults.coerceIn(1, 8))
            .put("include_answer", false)
            .put("include_raw_content", false)

        connection.outputStream.use { output ->
            output.write(payload.toString().toByteArray(Charsets.UTF_8))
        }

        val responseCode = connection.responseCode
        val responseBody = if (responseCode in 200..299) {
            connection.inputStream
                .bufferedReader()
                .use { it.readText() }
        } else {
            connection.errorStream
                ?.bufferedReader()
                ?.use { it.readText() }
                ?: "HTTP Error $responseCode"
        }

        if (responseCode !in 200..299) {
            val rawError = try {
                val errObj = JSONObject(responseBody)
                errObj.optJSONObject("detail")?.optString("error")
                    ?.takeIf { it.isNotBlank() }
                    ?: errObj.optString("detail")
                        .takeIf { it.isNotBlank() }
                    ?: errObj.optString("error")
                        .takeIf { it.isNotBlank() }
                    ?: errObj.optString("message")
                        .ifBlank { "Web Search असफल रहा।" }
            } catch (_: Exception) {
                "Web Search असफल रहा।"
            }

            val safeError = rawError.replace(cleanKey, "[HIDDEN]")
            throw Exception("Web Search Error ($responseCode): $safeError")
        }

        val root = JSONObject(responseBody)
        val resultsArray = root.optJSONArray("results") ?: JSONArray()

        val sources = mutableListOf<GuruWebSource>()
        val contextBuilder = StringBuilder()

        for (i in 0 until resultsArray.length()) {
            val item = resultsArray.optJSONObject(i) ?: continue
            val url = item.optString("url").trim()
            if (url.isBlank()) continue

            val title = item.optString("title")
                .trim()
                .ifBlank { url }

            val content = item.optString("content")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(TAVILY_MAX_SNIPPET_CHARS)

            if (sources.none { it.url == url }) {
                sources.add(GuruWebSource(title = title, url = url))
            }

            contextBuilder.append("[${sources.size}] $title\n")
            contextBuilder.append("URL: $url\n")
            if (content.isNotBlank()) {
                contextBuilder.append("Summary: $content\n")
            }
            contextBuilder.append("\n")
        }

        Result.success(
            GuruWebSearchResponse(
                contextText = contextBuilder.toString().trim(),
                sources = sources
            )
        )
    } catch (e: Exception) {
        val cleanKey = apiKey.trim()
        val msg = (e.message ?: "Web Search में समस्या आई।")
            .let { if (cleanKey.isNotBlank()) it.replace(cleanKey, "[HIDDEN]") else it }
        Result.failure(Exception(msg))
    } finally {
        connection?.disconnect()
    }
}
