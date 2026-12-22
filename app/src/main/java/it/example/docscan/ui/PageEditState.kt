package it.example.docscan.ui

import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.PageEntry

/**
 * Modifica delle pagine, in memoria finché non si preme "Fatto". Un'operazione non
 * permessa restituisce lo stesso stato. Delle carte si può solo rifare una
 * facciata.
 */
data class PageEditState(
    val entries: List<PageEntry>,
    val selected: Set<Int>,
    val isCard: Boolean,
    val original: List<PageEntry>,
) {
    init {
        require(entries.isNotEmpty()) { "no pages" }
        require(selected.all { it in entries.indices }) { "selection out of range" }
    }

    val isDirty: Boolean get() = entries != original

    /** Deve restare almeno una pagina. */
    val canDelete: Boolean get() = !isCard && selected.isNotEmpty() && selected.size < entries.size

    val canRetake: Boolean get() = selected.size == 1

    val canReorder: Boolean get() = !isCard && selected.isNotEmpty()

    val canRotate: Boolean get() = !isCard && selected.isNotEmpty()

    fun toggle(index: Int): PageEditState {
        if (index !in entries.indices) return this
        return copy(selected = if (index in selected) selected - index else selected + index)
    }

    fun rotateSelected(): PageEditState {
        if (!canRotate) return this
        return copy(
            entries = entries.mapIndexed { i, e -> if (i in selected) e.rotated() else e },
        )
    }

    /**
     * Sposta di un posto le pagine selezionate; conta solo il segno di [delta]. Se
     * una è già al bordo non si muove nulla.
     */
    fun moveSelected(delta: Int): PageEditState {
        if (!canReorder || delta == 0) return this
        val step = if (delta < 0) -1 else 1
        if (selected.any { it + step !in entries.indices }) return this
        val list = entries.toMutableList()
        val order = if (step < 0) selected.sorted() else selected.sortedDescending()
        for (i in order) {
            val tmp = list[i + step]
            list[i + step] = list[i]
            list[i] = tmp
        }
        return copy(entries = list, selected = selected.map { it + step }.toSet())
    }

    /**
     * Con le pagine A B C D, portare la 0 in posizione 2 dà B C A D. La selezione
     * segue le pagine.
     */
    fun moveTo(from: Int, to: Int): PageEditState {
        if (isCard || from !in entries.indices || to !in entries.indices || from == to) return this
        val list = entries.toMutableList()
        list.add(to, list.removeAt(from))
        // La pagina spostata va in [to] e quelle in mezzo scalano di una posizione.
        fun newIndex(i: Int) = when {
            i == from -> to
            from < to && i in (from + 1)..to -> i - 1
            to < from && i in to until from -> i + 1
            else -> i
        }
        return copy(entries = list, selected = selected.map(::newIndex).toSet())
    }

    fun removeSelected(): PageEditState {
        if (!canDelete) return this
        return copy(entries = entries.filterIndexed { i, _ -> i !in selected }, selected = emptySet())
    }

    fun append(paths: List<String>): PageEditState {
        if (isCard || paths.isEmpty()) return this
        return copy(entries = entries + paths.map { PageEntry.Fresh(it) })
    }

    fun replace(index: Int, path: String): PageEditState {
        if (index !in entries.indices) return this
        return copy(entries = entries.toMutableList().also { it[index] = PageEntry.Fresh(path) })
    }

    companion object {
        fun of(record: DocumentRecord): PageEditState {
            val entries = record.pageFiles.map { PageEntry.Existing(it) }
            return PageEditState(entries, emptySet(), record.isSheet, entries)
        }
    }
}
