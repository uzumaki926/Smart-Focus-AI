package com.smartfocusai.app

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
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
    val cleanKey = apiKey.trim()
        .removeSurrounding("\"")
        .removeSurrounding("'")
        .filterNot { it.isWhitespace() }

    val cleanQuery = query.trim()

    if (cleanQuery.isBlank()) {
        return Result.failure(Exception("Web Search के लिए सवाल खाली है।"))
    }

    if (cleanKey.isBlank()) {
        return searchDuckDuckGoInstant(cleanQuery, maxResults)
    }

    var connection: HttpURLConnection? = null

    return try {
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
        val msg = (e.message ?: "Web Search में समस्या आई।")
            .replace(cleanKey, "[HIDDEN]")
        Result.failure(Exception(msg))
    } finally {
        connection?.disconnect()
    }
}

private fun searchDuckDuckGoInstant(
    query: String,
    maxResults: Int
): Result<GuruWebSearchResponse> {
    var connection: HttpURLConnection? = null
    return try {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val endpoint = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
        connection = URL(endpoint).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 15000
        connection.readTimeout = 20000
        connection.setRequestProperty("User-Agent", "SmartFocusAI/1.0")

        val code = connection.responseCode
        if (code !in 200..299) {
            throw Exception("Web Search HTTP $code")
        }

        val body = connection.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        val sources = mutableListOf<GuruWebSource>()
        val sb = StringBuilder()
        val limit = maxResults.coerceIn(1, 8)

        val abstractText = json.optString("AbstractText").trim()
        val abstractUrl = json.optString("AbstractURL").trim()
        val heading = json.optString("Heading").trim().ifBlank { query }

        if (abstractText.isNotBlank()) {
            sources.add(GuruWebSource(title = heading, url = abstractUrl.ifBlank { "https://duckduckgo.com/?q=$encoded" }))
            sb.append("[1] $heading\n")
            if (abstractUrl.isNotBlank()) sb.append("URL: $abstractUrl\n")
            sb.append("Summary: ${abstractText.take(TAVILY_MAX_SNIPPET_CHARS)}\n\n")
        }

        fun addTopics(arr: JSONArray?) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                if (sources.size >= limit) break
                val item = arr.optJSONObject(i) ?: continue
                if (item.has("Topics")) {
                    addTopics(item.optJSONArray("Topics"))
                } else {
                    val text = item.optString("Text").trim()
                    val url = item.optString("FirstURL").trim()
                    if (text.isNotBlank()) {
                        val title = text.substringBefore(" - ").trim().ifBlank { text }
                        sources.add(
                            GuruWebSource(
                                title = title,
                                url = url.ifBlank { "https://duckduckgo.com/?q=$encoded" }
                            )
                        )
                        sb.append("[${sources.size}] $title\n")
                        if (url.isNotBlank()) sb.append("URL: $url\n")
                        sb.append("Summary: ${text.take(TAVILY_MAX_SNIPPET_CHARS)}\n\n")
                    }
                }
            }
        }

        addTopics(json.optJSONArray("RelatedTopics"))

        Result.success(
            GuruWebSearchResponse(
                contextText = sb.toString().trim(),
                sources = sources
            )
        )
    } catch (e: Exception) {
        Result.failure(e)
    } finally {
        connection?.disconnect()
    }
}
