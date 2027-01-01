package io.github.kusl.freetv.log

private val url = Regex("""\b(https?)://([^\s/?#"'<>]+)([^\s"'<>]*)""", RegexOption.IGNORE_CASE)

internal fun redactUrls(text: String): String = url.replace(text) { match ->
    val (scheme, authority, path) = match.destructured
    val host = authority.substringAfterLast('@')
    if (path.isEmpty() || path == "/") "$scheme://$host" else "$scheme://$host/…"
}
