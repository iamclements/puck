package dev.danielclements.puck

/** Marketing names for the model identifiers an Apple TV advertises. */
object AppleTvModels {
    fun friendly(model: String?): String = when (model) {
        "AppleTV5,3" -> "Apple TV HD"
        "AppleTV6,2" -> "Apple TV 4K"
        "AppleTV11,1" -> "Apple TV 4K (2nd gen)"
        "AppleTV14,1" -> "Apple TV 4K (3rd gen)"
        else -> "Apple TV"
    }
}
