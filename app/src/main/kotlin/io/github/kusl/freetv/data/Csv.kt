package io.github.kusl.freetv.data

internal object Csv {
    fun write(rows: List<List<String>>): String = rows.joinToString("") { row ->
        row.joinToString(",", postfix = "\n") { "\"${it.replace("\"", "\"\"")}\"" }
    }

    fun read(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var index = if (text.startsWith('\uFEFF')) 1 else 0

        fun endField() {
            row += field.toString()
            field.clear()
        }

        fun endRow() {
            endField()
            if (row.any(String::isNotBlank)) rows += row
            row = mutableListOf()
        }

        while (index < text.length) {
            val char = text[index]
            val next = text.getOrNull(index + 1)
            when {
                quoted && char == '"' && next == '"' -> {
                    field.append('"')
                    index++
                }
                quoted && char == '"' -> quoted = false
                quoted -> field.append(char)
                char == '"' && field.isEmpty() -> quoted = true
                char == ',' -> endField()
                char == '\n' -> endRow()
                char == '\r' -> {
                    endRow()
                    if (next == '\n') index++
                }
                else -> field.append(char)
            }
            index++
        }
        require(!quoted) { "Unclosed CSV field" }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }
}
