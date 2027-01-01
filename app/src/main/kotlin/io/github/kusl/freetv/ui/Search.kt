package io.github.kusl.freetv.ui

import java.text.Normalizer
import java.util.Locale

private val diacritics = Regex("""\p{M}+""")

internal fun searchKey(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
    .replace(diacritics, "")
    .lowercase(Locale.ROOT)
    .replace('ł', 'l')
    .replace("œ", "oe")
    .replace("ß", "ss")
    .trim()
