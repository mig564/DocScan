package it.example.docscan.ui

import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.PageEntry

/**
 * Modifica delle pagine di un documento, tutta in memoria finché non si
 * preme "Fatto". Ogni operazione restituisce un nuovo stato; quelle non
 * permesse lo restituiscono invariato.
 *
 * Per le carte (fronte e retro su un foglio) si può solo rifare una facciata:
 * niente eliminazioni, rotazioni né riordino.
 *
 * @param selected indici selezionati in [entries]
 * @param original le pagine com'erano all'apertura, per sapere se è cambiato qualcosa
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

    /** Fuori dalle carte, si elimina se c'è una selezione e resta almeno una pagina. */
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
     * Sposta di una posizione tutte le pagine selezionate, a sinistra con
     * [delta] negativo. Se una è già al bordo non si muove nulla.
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

    /** Trascinamento: porta la pagina [from] in posizione [to], e la selezione la segue. */
    fun moveTo(from: Int, to: Int): PageEditState {
        if (isCard || from !in entries.indices || to !in entries.indices || from == to) return this
        val list = entries.toMutableList()
        list.add(to, list.removeAt(from))
        // Dove finisce ogni pagina: quella spostata va in [to], quelle in mezzo scalano di uno.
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

    /** Pagine nuove dallo scanner, in fondo. */
    fun append(paths: List<String>): PageEditState {
        if (isCard || paths.isEmpty()) return this
        return copy(entries = entries + paths.map { PageEntry.Fresh(it) })
    }

    /** "Rifai": la pagina [index] diventa quella appena scattata. */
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
