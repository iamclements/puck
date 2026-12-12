package dev.danielclements.puck

/** Where the update check has got to. */
sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data object UpToDate : UpdateStatus

    /** [version] is what to call it; [url] is its release page. */
    data class Available(val version: String, val url: String) : UpdateStatus
    data object Failed : UpdateStatus
}

/**
 * Decides whether GitHub has a newer build than this one. It only compares:
 * [GitHubReleases] does the asking.
 *
 * The two apps follow different releases. Puck follows `vX.Y.Z`, compared with
 * its version name. Puck Dev follows the `dev-N` pre-releases, where N is its
 * version code.
 */
object UpdateCheck {

    private val releaseTag = Regex("""v(\d{1,6})\.(\d{1,6})\.(\d{1,6})""")
    private val devTag = Regex("""dev-(\d{1,9})""")
    private val version = Regex("""(\d{1,6})\.(\d{1,6})\.(\d{1,6})""")

    /** Stores that update what they installed, and in Play's case require it. */
    private val storeInstallers = setOf(
        "com.android.vending",
        "org.fdroid.fdroid",
        "org.fdroid.basic",
        "org.fdroid.classic",
        "com.machiav3lli.fdroid",
        "com.looker.droidify",
        "com.aurora.adroid",
        "dev.imranr.obtainium",
        "dev.imranr.obtainium.fdroid",
    )

    fun isOfferedFor(installer: String?): Boolean = installer !in storeInstallers

    /** [latestTag] is the latest production release; [installed] is "1.5.0". */
    fun release(latestTag: String, installed: String): UpdateStatus {
        val latest = parts(releaseTag, latestTag) ?: return UpdateStatus.Failed
        val current = parts(version, installed) ?: return UpdateStatus.Failed
        val newer = latest.zip(current).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> a > b } == true
        return if (newer) available(latest.joinToString("."), latestTag) else UpdateStatus.UpToDate
    }

    /** [tags] are recent releases of any kind; [installed] is this dev build's number. */
    fun dev(tags: List<String>, installed: Int): UpdateStatus {
        val latest = tags.mapNotNull { devTag.matchEntire(it)?.groupValues?.get(1)?.toInt() }
            .maxOrNull() ?: return UpdateStatus.Failed
        return if (latest > installed) available("Dev build $latest", "dev-$latest") else UpdateStatus.UpToDate
    }

    // Built from a tag that matched a pattern, never taken from the response,
    // so what GitHub sends cannot point the browser anywhere else.
    private fun available(name: String, tag: String) =
        UpdateStatus.Available(name, "${ProjectLinks.REPO}/releases/tag/$tag")

    private fun parts(pattern: Regex, text: String): List<Int>? =
        pattern.matchEntire(text)?.groupValues?.drop(1)?.map { it.toInt() }
}
