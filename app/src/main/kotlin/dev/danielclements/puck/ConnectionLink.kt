package dev.danielclements.puck

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Owns the one live connection and the work that belongs to it.
 *
 * Three rules it exists to keep:
 *  - commands run one at a time, in the order they were sent, so a button
 *    release can never overtake its press;
 *  - only one connection is opened at a time, so several commands failing
 *    together cause one reconnect rather than several that close each other;
 *  - [reset] cancels everything in flight, so a connection that finishes after
 *    the user has left is closed instead of adopted.
 */
class ConnectionLink<C : Any>(
    private val parent: CoroutineScope,
    private val close: (C) -> Unit,
) {
    private inner class Session {
        val job = SupervisorJob(parent.coroutineContext[Job])
        val scope = CoroutineScope(parent.coroutineContext + job)
        val opening = Mutex()
        var commands = Channel<suspend () -> Unit>(Channel.UNLIMITED)

        fun drain() {
            val queue = commands
            scope.launch {
                for (command in queue) command()
            }
        }
    }

    private var session = Session().also { it.drain() }

    @Volatile
    var current: C? = null
        private set

    /** Work that [reset] should cancel, such as a connection attempt. */
    @Synchronized
    fun launch(block: suspend CoroutineScope.() -> Unit): Job = session.scope.launch(block = block)

    /** Queue a command behind every command already sent. */
    @Synchronized
    fun submit(command: suspend () -> Unit) {
        session.commands.trySend(command)
    }

    /**
     * Discard queued commands without disturbing the one running, for when the
     * connection they were meant for could not be brought back.
     */
    @Synchronized
    fun dropPending() {
        while (session.commands.tryReceive().isSuccess) Unit
    }

    /** Close the connection and cancel everything belonging to it. */
    fun reset() {
        val old: Session
        val connection: C?
        synchronized(this) {
            old = session
            connection = current
            current = null
            session = Session().also { it.drain() }
        }
        old.commands.close()
        old.job.cancel()
        connection?.let(close)
    }

    /** Replace the connection with a newly opened one. */
    suspend fun open(opener: suspend () -> C): C {
        val mine = synchronized(this) { session }
        return mine.opening.withLock { openLocked(mine, opener) }
    }

    /**
     * Replace [stale], which has stopped working. If someone else already has,
     * their connection is returned and [opener] is not called.
     */
    suspend fun reopen(stale: C?, opener: suspend () -> C): C {
        val mine = synchronized(this) { session }
        return mine.opening.withLock {
            current?.takeIf { it !== stale } ?: openLocked(mine, opener)
        }
    }

    private suspend fun openLocked(mine: Session, opener: suspend () -> C): C {
        ensureCurrent(mine)
        val previous = synchronized(this) { current.also { current = null } }
        previous?.let(close)

        val opened = opener()
        val adopted = synchronized(this) {
            (mine === session && !mine.job.isCancelled).also { if (it) current = opened }
        }
        if (!adopted) {
            close(opened)
            throw CancellationException("connection no longer wanted")
        }
        return opened
    }

    private suspend fun ensureCurrent(mine: Session) {
        currentCoroutineContext().ensureActive()
        if (synchronized(this) { mine !== session }) {
            throw CancellationException("connection no longer wanted")
        }
    }
}
