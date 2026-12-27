package com.jpishimwe.syncplayer.util

/**
 * This string as the literal part of a SQL `LIKE ... ESCAPE '\'` pattern, so that `%`, `_` and `\`
 * match only themselves. The backslash is escaped first, or it would double the other two's.
 */
fun String.escapedForLike(): String =
    replace("""\""", """\\""")
        .replace("%", """\%""")
        .replace("_", """\_""")
