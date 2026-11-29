package dev.atvremote.protocol

import dev.atvremote.protocol.airplay.AirPlayConnection
import java.io.IOException
import java.net.ServerSocket
import java.net.SocketTimeoutException
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking

class AirPlayConnectionTest {

    /** A server that accepts, optionally sends [reply], then says nothing more. */
    private fun against(reply: String?, block: suspend (AirPlayConnection) -> Unit) {
        ServerSocket(0).use { server ->
            val accepted = thread {
                runCatching {
                    server.accept().use { socket ->
                        reply?.let { socket.getOutputStream().write(it.toByteArray()) }
                        socket.getOutputStream().flush()
                        Thread.sleep(1_000)
                    }
                }
            }
            runBlocking {
                val connection = AirPlayConnection("127.0.0.1", server.localPort)
                connection.connect(readTimeoutMs = 200)
                try {
                    block(connection)
                } finally {
                    connection.close()
                }
            }
            accepted.join()
        }
    }

    @Test
    fun `a TV that stops answering times out instead of hanging`() = against(reply = null) {
        assertFailsWith<SocketTimeoutException> { it.post("/pair-setup") }
        Unit
    }

    @Test
    fun `an enormous Content-Length is refused`() =
        against("HTTP/1.1 200 OK\r\nContent-Length: 2000000000\r\n\r\n") {
            assertFailsWith<IOException> { it.post("/pair-setup") }
            Unit
        }
}
