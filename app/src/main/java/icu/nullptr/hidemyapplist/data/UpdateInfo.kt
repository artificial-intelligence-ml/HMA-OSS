package icu.nullptr.hidemyapplist.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

data class UpdateInfo(
    val versionName: String,
    val content: String,
    val downloadUrl: String,
)

suspend fun fetchLatestUpdate(): UpdateInfo? = withContext(Dispatchers.IO) {
    val connection = runCatching {
        (URI.create(AppConstants.UPDATE_CHECK_URL).toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 5_000
        }
    }.getOrNull() ?: return@withContext null

    try {
        if (connection.responseCode !in 200..299) return@withContext null
        val jsonText = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val json = JSONObject(jsonText)
        val tagName = json.optString("tag_name")
        val downloadUrl = json.optString("html_url")
        if (tagName.isBlank() || downloadUrl.isBlank()) return@withContext null

        UpdateInfo(
            versionName = tagName,
            content = json.optString("body"),
            downloadUrl = downloadUrl,
        )
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        null
    } finally {
        connection.disconnect()
    }
}
