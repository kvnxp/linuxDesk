package com.droiddeck.launcher.session

import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import java.io.File

object SessionTerminal {
    private data class Launch(
        val command: Array<String>,
        val hostEnvironment: Array<String>,
        val workingDirectory: String,
        val generation: Int,
    )

    @Volatile private var launch: Launch? = null

    private class Kept(val session: TerminalSession, val generation: Int)

    private val lock = Any()
    private val keptSessions = HashMap<Int, Kept>()

    fun isPrepared(): Boolean = launch != null && SessionState.running

    fun prepare(
        command: List<String>,
        hostEnvironment: Array<String>,
        workingDirectory: File,
        generation: Int,
    ) {
        launch = Launch(command.toTypedArray(), hostEnvironment.copyOf(), workingDirectory.path, generation)
    }

    fun create(client: TerminalSessionClient): TerminalSession? = create(0, client)

    fun create(id: Int, client: TerminalSessionClient): TerminalSession? {
        val current = launch ?: return null
        if (!SessionState.running) return null
        synchronized(lock) {
            keptSessions[id]?.takeIf { it.generation == current.generation && it.session.isRunning }?.let { existing ->
                existing.session.updateTerminalSessionClient(client)
                return existing.session
            }
            keptSessions.remove(id)
        }
        return TerminalSession(
            current.command.first(), current.workingDirectory, current.command,
            current.hostEnvironment, 3000, client,
        ).also {
            it.mSessionName = if (id == 0) "DroidDeck Linux shell" else "DroidDeck Linux shell ${id + 1}"
            synchronized(lock) { keptSessions[id] = Kept(it, current.generation) }
        }
    }

    fun reuse(client: TerminalSessionClient): TerminalSession? = reuse(0, client)

    fun reuse(id: Int, client: TerminalSessionClient): TerminalSession? {
        synchronized(lock) {
            val current = keptSessions[id] ?: return null
            if (current.generation != launch?.generation || !current.session.isRunning) {
                keptSessions.remove(id)
                return null
            }
            current.session.updateTerminalSessionClient(client)
            return current.session
        }
    }

    fun keep(session: TerminalSession) = keep(0, session)

    fun keep(id: Int, session: TerminalSession) {
        val generation = launch?.generation ?: return
        synchronized(lock) { keptSessions[id] = Kept(session, generation) }
    }

    fun release(session: TerminalSession?) {
        if (session == null) return
        synchronized(lock) {
            val ids = keptSessions.entries.filter { it.value.session === session }.map { it.key }
            ids.forEach { keptSessions.remove(it) }
        }
    }

    fun clear(generation: Int? = null) {
        val current = launch ?: return
        if (generation != null && current.generation != generation) return
        launch = null
        val sessions = synchronized(lock) {
            val all = keptSessions.values.map { it.session }
            keptSessions.clear()
            all
        }
        sessions.forEach { it.takeIf { s -> s.isRunning && s.pid > 0 }?.finishIfRunning() }
    }

    /** Ends this generation's terminal without killing its shells, and returns the primary shell's pid if it still runs. */
    fun detach(generation: Int): Int? {
        val current = launch ?: return null
        if (current.generation != generation) return null
        launch = null
        val sessions = synchronized(lock) {
            val all = keptSessions.values.map { it.session }
            keptSessions.clear()
            all
        }
        return (sessions.firstOrNull { it.isRunning && it.pid > 0 })?.pid
    }
}
