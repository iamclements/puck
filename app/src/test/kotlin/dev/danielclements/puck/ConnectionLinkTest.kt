package dev.danielclements.puck

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionLinkTest {

    private class Connection(val number: Int) {
        var closed = false
    }

    private fun withLink(
        block: suspend CoroutineScope.(ConnectionLink<Connection>) -> Unit,
    ) = runBlocking {
        val owner = kotlinx.coroutines.Job(coroutineContext.job)
        val link = ConnectionLink<Connection>(CoroutineScope(coroutineContext + owner)) { it.closed = true }
        withTimeout(5_000) { block(link) }
        owner.cancelAndJoin()
    }

    @Test
    fun `commands run in the order they were sent, even when an earlier one is slow`() = withLink { link ->
        val ran = mutableListOf<String>()
        val done = CompletableDeferred<Unit>()
        link.submit { delay(50); ran += "down" }
        link.submit { ran += "up"; done.complete(Unit) }
        done.await()
        assertEquals(listOf("down", "up"), ran)
    }

    @Test
    fun `commands failing together reopen the connection once`() = withLink { link ->
        var opened = 0
        val opener: suspend () -> Connection = { delay(20); Connection(++opened) }
        val first = link.open(opener)

        val results = List(3) { async { link.reopen(first, opener) } }.awaitAll()

        assertEquals(2, opened)
        results.forEach { assertSame(link.current, it) }
        assertTrue(first.closed)
    }

    @Test
    fun `a connection that finishes after reset is closed, not adopted`() = withLink { link ->
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val late = Connection(1)
        val attempt = link.launch {
            link.open {
                started.complete(Unit)
                // Stands in for a blocking connect, which cannot be interrupted.
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { gate.await() }
                late
            }
        }
        started.await()
        link.reset()
        gate.complete(Unit)
        attempt.join()

        assertNull(link.current)
        assertTrue(late.closed)
    }

    @Test
    fun `reset closes the connection and forgets queued commands`() = withLink { link ->
        val connection = link.open { Connection(1) }
        val blocker = CompletableDeferred<Unit>()
        val running = CompletableDeferred<Unit>()
        var staleRan = false
        link.submit { running.complete(Unit); blocker.await() }
        link.submit { staleRan = true }
        running.await()

        link.reset()

        val fresh = CompletableDeferred<Unit>()
        link.submit { fresh.complete(Unit) }
        fresh.await()
        assertTrue(connection.closed)
        assertEquals(false, staleRan)
    }

    @Test
    fun `dropping pending commands leaves the running one and later ones alone`() = withLink { link ->
        val ran = mutableListOf<String>()
        val done = CompletableDeferred<Unit>()
        val queued = CompletableDeferred<Unit>()
        link.submit {
            queued.await()
            link.dropPending()
            ran += "running"
        }
        link.submit { ran += "dropped" }
        queued.complete(Unit)
        delay(50)
        link.submit { ran += "later"; done.complete(Unit) }
        done.await()
        assertEquals(listOf("running", "later"), ran)
    }
}
