package top.ltfan.notdeveloper.configuration

/** Old providers use a table-wide client tracker; newer ones track individual setting names. */
internal fun requiresTableCacheBypass(resultHelperArities: Set<Int>): Boolean =
    2 in resultHelperArities || resultHelperArities.none { it == 5 || it == 6 }
