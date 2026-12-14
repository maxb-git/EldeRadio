package com.elderadio.app.media

/**
 * Sorts strings naturally so "Chapter 2.mp3" comes before "Chapter 10.mp3".
 */
object NaturalSortComparator : Comparator<String> {
    private val chunkRegex = Regex("(\\d+|\\D+)")

    override fun compare(a: String?, b: String?): Int {
        if (a == b) return 0
        if (a == null) return -1
        if (b == null) return 1

        val aChunks = chunkRegex.findAll(a).map { it.value }.toList()
        val bChunks = chunkRegex.findAll(b).map { it.value }.toList()
        val limit = minOf(aChunks.size, bChunks.size)

        for (i in 0 until limit) {
            val ac = aChunks[i]
            val bc = bChunks[i]
            val aIsNum = ac.first().isDigit()
            val bIsNum = bc.first().isDigit()
            val cmp = if (aIsNum && bIsNum) {
                val aBig = ac.toBigIntegerOrNull()
                val bBig = bc.toBigIntegerOrNull()
                if (aBig != null && bBig != null) {
                    val numCmp = aBig.compareTo(bBig)
                    if (numCmp != 0) numCmp else ac.length.compareTo(bc.length)
                } else {
                    ac.compareTo(bc, ignoreCase = true)
                }
            } else {
                ac.compareTo(bc, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return aChunks.size.compareTo(bChunks.size)
    }
}
