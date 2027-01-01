package io.github.kusl.freetv.playlist

data class ChannelLabel(
    val title: String,
    val resolution: String?,
    val geoBlocked: Boolean,
    val notAlwaysOn: Boolean,
)

private val resolutionPattern = Regex("""\((\d{3,4}[pi]|[248]K)\)""", RegexOption.IGNORE_CASE)
private val geoBlockedPattern = Regex("""\[Geo-blocked]|Ⓖ""", RegexOption.IGNORE_CASE)
private val notAlwaysOnPattern = Regex("""\[Not 24/7]""", RegexOption.IGNORE_CASE)
private val markerPattern = Regex("""[ⓈⓎ]""")
private val spacePattern = Regex("""\s+""")

internal fun channelLabel(name: String): ChannelLabel {
    val title = listOf(resolutionPattern, geoBlockedPattern, notAlwaysOnPattern, markerPattern)
        .fold(name) { text, pattern -> pattern.replace(text, "") }
        .replace(spacePattern, " ")
        .trim()
    return ChannelLabel(
        title = title.ifEmpty { name },
        resolution = resolutionPattern.find(name)?.groupValues?.get(1),
        geoBlocked = geoBlockedPattern.containsMatchIn(name),
        notAlwaysOn = notAlwaysOnPattern.containsMatchIn(name),
    )
}
