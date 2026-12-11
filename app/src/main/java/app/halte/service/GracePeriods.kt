package app.halte.service

import java.util.concurrent.ConcurrentHashMap

/**
 * Apps the user chose to open anyway, and until when they are let through.
 * Without this, opening the app after the friction screen would trigger the friction screen again.
 * In memory only: a process restart simply means the next opening is intercepted.
 */
object GracePeriods {
    private val until = ConcurrentHashMap<String, Long>()

    fun grant(pkg: String, minutes: Int) {
        until[pkg] = System.currentTimeMillis() + minutes * 60_000L
    }

    fun isActive(pkg: String): Boolean = (until[pkg] ?: 0L) > System.currentTimeMillis()
}
