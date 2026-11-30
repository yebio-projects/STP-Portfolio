package utils

object PerformanceLog {
    private const val SLOW_THRESHOLD_MS = 50.0

    inline fun <T> measure(label: String, block: () -> T): T {
        val start = System.nanoTime()
        return try {
            block()
        } finally {
            logIfSlow(label, start)
        }
    }

    suspend inline fun <T> measureSuspend(label: String, crossinline block: suspend () -> T): T {
        val start = System.nanoTime()
        return try {
            block()
        } finally {
            logIfSlow(label, start)
        }
    }

    fun logIfSlow(label: String, startNanos: Long) {
        if (!Constants.DEBUG_SIMULATION) return

        val millis = (System.nanoTime() - startNanos) / 1_000_000.0
        if (millis >= SLOW_THRESHOLD_MS) {
            println("[Performance] $label took ${"%.1f".format(millis)} ms")
        }
    }
}
