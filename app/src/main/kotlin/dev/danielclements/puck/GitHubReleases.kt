package dev.danielclements.puck

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection

/**
 * Asks GitHub's public releases API what has been published. Only called when
 * the user taps "Check for updates" (see PRIVACY.md).
 */
object GitHubReleases {

    private const val API = "https://api.github.com/repos/iamclements/puck/releases"

    /** The tag of the latest production release; pre-releases never count. */
    suspend fun latestTag(): String = JSONObject(get("$API/latest")).getString("tag_name")

    /** Tags of the most recent releases, pre-releases included. */
    suspend fun recentTags(): List<String> {
        val releases = JSONArray(get("$API?per_page=30"))
        return List(releases.length()) { releases.getJSONObject(it).getString("tag_name") }
    }

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        // The phone may be on a Wi-Fi network with no route to the internet.
        val connection = LocalNetwork.internetConnection(url)
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            connection.setRequestProperty("User-Agent", "Puck")
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IOException("GitHub answered $code")
            connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            connection.disconnect()
        }
    }
}
