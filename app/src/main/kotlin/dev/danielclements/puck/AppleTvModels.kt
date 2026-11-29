package dev.danielclements.puck

/**
 * Marketing names for the model identifiers an Apple TV advertises. Only for
 * display: the identifier is what gets stored and put in problem reports.
 */
object AppleTvModels {
    /** What to show for [model], following the "Friendly model names" setting. */
    fun label(model: String?, friendlyNames: Boolean): String =
        if (friendlyNames) friendly(model) else model ?: "Apple TV"

    fun friendly(model: String?): String = when (model) {
        "AppleTV1,1" -> "Apple TV (1st gen)"
        "AppleTV2,1" -> "Apple TV (2nd gen)"
        "AppleTV3,1", "AppleTV3,2" -> "Apple TV (3rd gen)"
        "AppleTV5,3" -> "Apple TV HD"
        "AppleTV6,2" -> "Apple TV 4K (1st gen)"
        "AppleTV11,1" -> "Apple TV 4K (2nd gen)"
        "AppleTV14,1" -> "Apple TV 4K (3rd gen)"
        "AppleTV18,1" -> "Apple TV 4K (4th gen)"
        // An Apple TV newer than this list, or one that sent no model.
        null -> "Apple TV"
        // Anything else (a HomePod, a Mac) must not be called an Apple TV.
        else -> if (model.startsWith("AppleTV")) "Apple TV" else model
    }
}
