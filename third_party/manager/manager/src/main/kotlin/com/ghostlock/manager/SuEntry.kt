package com.ghostlock.manager

/** One installed package with the state of its KernelSU profile. */
data class SuEntry(
    val packageName: String,
    val label: String,
    val uid: Int,
    val allowSu: Boolean,
) {
    /** Sort: granted first, then by label. */
    companion object {
        val order: Comparator<SuEntry> = compareByDescending<SuEntry> { it.allowSu }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label }
    }
}
