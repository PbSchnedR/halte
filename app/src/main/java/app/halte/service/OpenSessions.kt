package app.halte.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Guarded apps the user chose to open anyway. A session lasts as long as they stay in the app:
 * going home ends it at once, a detour through another app (a call, the camera, a link) ends it
 * after [DETOUR_MS]. No session = the next time the app shows up, it gets a pause.
 * In memory only: a process restart simply means the app is paused again.
 */
object OpenSessions {
    data class Session(
        val openedAt: Long,
        /** When to interrupt, or null for never. */
        val interruptAt: Long?,
        /** Since when another app is in front, or null while the user is in the app. */
        val leftAt: Long? = null,
    )

    private val sessions = MutableStateFlow<Map<String, Session>>(emptyMap())
    val active: StateFlow<Map<String, Session>> = sessions.asStateFlow()

    /** Until when a stray event from an app that was just left must not be taken for an opening. */
    @Volatile var quietUntil = 0L
        private set

    /** [openedAt] is kept when the user continues after an interruption, to tell them the total time. */
    fun start(pkg: String, interruptMinutes: Int, openedAt: Long = now()) = sessions.update {
        val interruptAt = if (interruptMinutes > 0) now() + interruptMinutes * 60_000L else null
        it + (pkg to Session(openedAt, interruptAt))
    }

    /** The app is in front again. False when it has no session, or was left for too long. */
    fun resume(pkg: String): Boolean {
        val session = sessions.value[pkg] ?: return false
        if (session.expired()) {
            end(pkg)
            return false
        }
        if (session.leftAt != null) sessions.update { it + (pkg to session.copy(leftAt = null)) }
        return true
    }

    /** Something other than [current] is in front. */
    fun leaveAllBut(current: String?) = sessions.update { all ->
        all.mapValues { (pkg, s) -> if (pkg == current || s.leftAt != null) s else s.copy(leftAt = now()) }
    }

    fun dropExpired() = sessions.update { all -> all.filterValues { !it.expired() } }

    fun end(pkg: String) = sessions.update { it - pkg }

    fun endAll() = sessions.update { emptyMap() }

    fun quiet() {
        quietUntil = now() + 1_000
    }

    private fun Session.expired() = leftAt != null && now() - leftAt > DETOUR_MS

    private fun now() = System.currentTimeMillis()

    private const val DETOUR_MS = 60_000L
}
