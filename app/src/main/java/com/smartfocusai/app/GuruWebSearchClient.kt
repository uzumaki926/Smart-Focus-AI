package com.smartfocusai.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class GuruWebSource(
    val title: String,
    val snippet: String,
    val url: String
)

data class GuruWebSearchResponse(
    val contextText: String,
    val sources: List<GuruWebSource>,
    val providerLabel: String
)

private const val TAVILY_SEARCH_ENDPOINT = "https://api.tavily.com/search"
private const val TAVILY_MAX_RESULTS = 6
private const val TAVILY_MAX_SNIPPET_CHARS = 700

fun searchGuruWeb(
    apiKey: String,
    query: String,
    maxResults: Int = TAVILY_MAX_RESULTS
): Result<GuruWebSearchResponse> {
    val cleanKey = normalizeSecretKey(apiKey)
    val cleanQuery = query.trim()

    if (cleanQuery.isBlank()) {
        return Result.failure(Exception("Please enter a search query."))
    }

    if (cleanKey.isBlank()) {
        return searchDuckDuckGoInstant(cleanQuery, maxResults)
    }

    var connection: HttpURLConnection? = null
    return try {
        connection = URL(TAVILY_SEARCH_ENDPOINT).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        connection.setRequestProperty("Authorization", "Bearer $cleanKey")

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
            connection.inputStream.bufferedReader().use { it.readText() }
        } else {
            connection.errorStream?.bufferedReader()?.use { it.readText() }
                ?: "HTTP Error $responseCode"
        }

        if (responseCode !in 200..299) {
            val rawError = parseTavilyError(responseBody, responseCode)
            throw Exception("Tavily Search Error ($responseCode): ${redactSecret(rawError, cleanKey)}")
        }

        Result.success(parseTavilyResults(responseBody))
    } catch (e: Exception) {
        val msg = redactSecret(e.message ?: "Web search failed.", cleanKey)
        Result.failure(Exception(msg))
    } finally {
        connection?.disconnect()
    }
}

internal fun parseTavilyError(responseBody: String, responseCode: Int): String {
    return try {
        val errObj = JSONObject(responseBody)
        errObj.optJSONObject("detail")?.optString("error")?.takeIf { it.isNotBlank() }
            ?: errObj.optString("detail").takeIf { it.isNotBlank() }
            ?: errObj.optString("error").takeIf { it.isNotBlank() }
            ?: errObj.optString("message").ifBlank { "HTTP Error $responseCode" }
    } catch (_: Exception) {
        "HTTP Error $responseCode"
    }
}

internal fun parseTavilyResults(responseBody: String): GuruWebSearchResponse {
    val root = JSONObject(responseBody)
    val resultsArray = root.optJSONArray("results") ?: JSONArray()

    val sources = mutableListOf<GuruWebSource>()
    val seenUrls = HashSet<String>()
    val contextBuilder = StringBuilder()

    for (i in 0 until resultsArray.length()) {
        val item = resultsArray.optJSONObject(i) ?: continue
        val url = item.optString("url").trim()
        if (url.isBlank() || !isSafeExternalWebUrl(url) || !seenUrls.add(url)) continue

        val title = item.optString("title").trim().ifBlank { url }
        val snippet = item.optString("content")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(TAVILY_MAX_SNIPPET_CHARS)

        sources.add(
            GuruWebSource(
                title = title,
                snippet = snippet.ifBlank { title },
                url = url
            )
        )

        contextBuilder.append("[${sources.size}] $title\n")
        contextBuilder.append("URL: $url\n")
        if (snippet.isNotBlank()) {
            contextBuilder.append("Summary: $snippet\n")
        }
        contextBuilder.append("\n")
    }

    return GuruWebSearchResponse(
        contextText = contextBuilder.toString().trim(),
        sources = sources,
        providerLabel = "Tavily Web Search"
    )
}

internal fun parseDuckDuckGoResponse(
    body: String,
    query: String,
    maxResults: Int
): GuruWebSearchResponse {
    val encoded = URLEncoder.encode(query, "UTF-8")
    val json = JSONObject(body)
    val sources = mutableListOf<GuruWebSource>()
    val seenUrls = HashSet<String>()
    val sb = StringBuilder()
    val limit = maxResults.coerceIn(1, 8)

    val abstractText = json.optString("AbstractText").trim()
    val abstractUrl = json.optString("AbstractURL").trim()
    val heading = json.optString("Heading").trim().ifBlank { query }

    if (abstractText.isNotBlank()) {
        val fallbackUrl = "https://duckduckgo.com/?q=$encoded"
        val resolvedUrl = abstractUrl.takeIf { isSafeExternalWebUrl(it) } ?: fallbackUrl
        val snippet = abstractText.take(TAVILY_MAX_SNIPPET_CHARS)
        seenUrls.add(resolvedUrl)
        sources.add(GuruWebSource(title = heading, snippet = snippet, url = resolvedUrl))
        sb.append("[1] $heading\nURL: $resolvedUrl\nSummary: $snippet\n\n")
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
                val firstUrl = item.optString("FirstURL").trim()
                if (text.isBlank()) continue
                val fallbackUrl = "https://duckduckgo.com/?q=$encoded"
                val resolvedUrl = firstUrl.takeIf { isSafeExternalWebUrl(it) } ?: fallbackUrl
                if (!seenUrls.add(resolvedUrl)) continue

                val title = text.substringBefore(" - ").trim().ifBlank { text }
                val snippet = text.take(TAVILY_MAX_SNIPPET_CHARS)
                sources.add(GuruWebSource(title = title, snippet = snippet, url = resolvedUrl))
                sb.append("[${sources.size}] $title\nURL: $resolvedUrl\nSummary: $snippet\n\n")
            }
        }
    }

    addTopics(json.optJSONArray("RelatedTopics"))

    return GuruWebSearchResponse(
        contextText = sb.toString().trim(),
        sources = sources,
        providerLabel = "DuckDuckGo Instant Answers"
    )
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
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        connection.setRequestProperty("User-Agent", "SmartFocusAI/1.2")

        val code = connection.responseCode
        if (code !in 200..299) {
            throw Exception("Public search returned HTTP $code.")
        }

        val body = connection.inputStream.bufferedReader().use { it.readText() }
        Result.success(parseDuckDuckGoResponse(body, query, maxResults))
    } catch (e: Exception) {
        Result.failure(Exception(e.message ?: "Public web search failed."))
    } finally {
        connection?.disconnect()
    }
}
