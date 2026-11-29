package dev.danielclements.puck

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IdlePolicyTest {

    private fun idle(
        foreground: Boolean = false,
        onRemote: Boolean = true,
        playing: Boolean = false,
        awaitingText: Boolean = false,
    ) = IdlePolicy.isIdle(foreground, onRemote, playing, awaitingText)

    @Test
    fun `off screen with nothing going on is idle`() = assertTrue(idle())

    @Test
    fun `anything in use is not idle`() {
        assertFalse(idle(foreground = true))
        assertFalse(idle(onRemote = false))
        assertFalse(idle(playing = true))
        assertFalse(idle(awaitingText = true))
    }
}
