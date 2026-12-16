package com.docuon.reader.epub

object ChapterGrouper {
    fun group(
        spine: List<SpineItem>,
        toc: List<TocEntry>,
        untitled: (Int) -> String = { "Phần $it" },
        prologue: String = "Mở đầu",
    ): List<Chapter> {
        if (spine.isEmpty()) return emptyList()

        val spineIndexByHref = spine.mapIndexed { index, item -> item.href to index }.toMap()

        // Map each TOC entry to its spine index, keeping only the first TOC entry per spine index.
        val firstTocBySpineIndex = linkedMapOf<Int, TocEntry>()
        for (entry in toc) {
            val idx = spineIndexByHref[entry.href] ?: continue
            firstTocBySpineIndex.putIfAbsent(idx, entry)
        }

        if (firstTocBySpineIndex.isEmpty()) {
            return spine.mapIndexed { i, item ->
                Chapter(
                    title = untitled(i + 1),
                    spineItems = listOf(item.href),
                    depth = 0,
                )
            }
        }

        val sortedStarts = firstTocBySpineIndex.entries.sortedBy { it.key }
        val chapters = mutableListOf<Chapter>()

        val firstStart = sortedStarts.first().key
        if (firstStart > 0) {
            chapters += Chapter(
                title = prologue,
                spineItems = spine.subList(0, firstStart).map { it.href },
                depth = 0,
            )
        }

        for (i in sortedStarts.indices) {
            val (startIdx, entry) = sortedStarts[i]
            val endIdx = if (i + 1 < sortedStarts.size) sortedStarts[i + 1].key else spine.size
            if (startIdx < endIdx) {
                chapters += Chapter(
                    title = entry.title.ifBlank { untitled(chapters.size + 1) },
                    spineItems = spine.subList(startIdx, endIdx).map { it.href },
                    depth = entry.depth,
                )
            }
        }

        return chapters
    }
}
