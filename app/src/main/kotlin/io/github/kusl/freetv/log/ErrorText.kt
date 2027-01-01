package io.github.kusl.freetv.log

import java.io.IOException

internal fun describeError(error: Throwable): String {
    val causes = generateSequence(error) { it.cause }.take(MAX_CAUSES).toList()
    val root = causes.last()
    val system = root.javaClass.name.startsWith("android.system.")
    val expected = causes.any { it is IOException } && (system || root !is RuntimeException && root !is Error)
    if (!expected) return "\n" + error.stackTraceToString().trimEnd()
    val reason = root.message?.lineSequence()?.first()?.take(MAX_MESSAGE).orEmpty()
    val outer = if (root === error) "" else "${error.shortName()}, caused by "
    return " - $outer${root.shortName()} $reason".trimEnd()
}

private fun Throwable.shortName() = javaClass.name.substringAfterLast('.').substringAfterLast('$')

private const val MAX_CAUSES = 10
private const val MAX_MESSAGE = 160
