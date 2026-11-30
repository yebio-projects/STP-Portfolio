package utils

fun debouncedAction(
    cooldownMillis: Long = 120L,
    action: () -> Unit
): () -> Unit {
    var lastRunAtMillis = 0L
    return {
        val now = System.currentTimeMillis()
        if (now - lastRunAtMillis >= cooldownMillis) {
            lastRunAtMillis = now
            action()
        }
    }
}
