package dev.danielclements.puck

/** When a connected remote that nobody is using should disconnect. */
object IdlePolicy {

    /** How long it has to stay idle first. */
    const val TIMEOUT_MS = 10 * 60 * 1000L

    /**
     * On screen, playing, or waiting for text all count as in use: the media
     * controls and the keyboard prompt are why the connection outlives the app.
     */
    fun isIdle(foreground: Boolean, onRemote: Boolean, playing: Boolean, awaitingText: Boolean): Boolean =
        onRemote && !foreground && !playing && !awaitingText
}
