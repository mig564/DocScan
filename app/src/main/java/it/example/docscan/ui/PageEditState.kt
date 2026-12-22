package it.example.docscan.ui

import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.PageEntry

/**
 * Modifica delle pagine di un documento, tutta in memoria finché non si
 * preme "Fatto". Ogni operazione restituisce un nuovo stato, oppure lo stesso
 * stato se non è permessa.
 *
 * Per le carte (fronte e retro su un foglio) si può solo rifare una facciata,
 * senza eliminare, ruotare o riordinare.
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

    /**
     * Vero se c'è qualcosa da salvare: pagine, ordine o rotazioni sono diversi da
     * [original].
     */
    val isDirty: Boolean get() = entries != original

    /** Vero se si può eliminare: non è una carta, c'è una selezione e resta almeno una pagina. */
    val canDelete: Boolean get() = !isCard && selected.isNotEmpty() && selected.size < entries.size

    /** Vero se è selezionata una sola pagina, l'unico caso in cui si può rifare. */
    val canRetake: Boolean get() = selected.size == 1

    /** Vero se le pagine selezionate si possono spostare. */
    val canReorder: Boolean get() = !isCard && selected.isNotEmpty()

    /** Vero se le pagine selezionate si possono ruotare. */
    val canRotate: Boolean get() = !isCard && selected.isNotEmpty()

    /**
     * Seleziona la pagina [index], o toglie la selezione.
     *
     * @return lo stato con la nuova selezione
     */
    fun toggle(index: Int): PageEditState {
        if (index !in entries.indices) return this
        return copy(selected = if (index in selected) selected - index else selected + index)
    }

    /**
     * Ruota ogni pagina selezionata di un quarto di giro in senso orario.
     *
     * @return lo stato con le nuove rotazioni; la selezione resta
     */
    fun rotateSelected(): PageEditState {
        if (!canRotate) return this
        return copy(
            entries = entries.mapIndexed { i, e -> if (i in selected) e.rotated() else e },
        )
    }

    /**
     * Sposta di una posizione tutte le pagine selezionate, a sinistra con
     * [delta] negativo. Se una è già al bordo non si muove nulla.
     *
     * @param delta conta solo il segno: ogni chiamata sposta di un posto
     * @return lo stato con il nuovo ordine; la selezione segue le pagine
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
     * Trascinamento: porta la pagina [from] in posizione [to], e la selezione la
     * segue.
     *
     * Con le pagine A B C D, portare la 0 in posizione 2 dà B C A D.
     *
     * @return lo stato con il nuovo ordine
     */
    fun moveTo(from: Int, to: Int): PageEditState {
        if (isCard || from !in entries.indices || to !in entries.indices || from == to) return this
        val list = entries.toMutableList()
        list.add(to, list.removeAt(from))
        // La pagina spostata va in [to] e quelle in mezzo scalano di una posizione.
        /** Nuova posizione della pagina che prima era in [i]. */
        fun newIndex(i: Int) = when {
            i == from -> to
            from < to && i in (from + 1)..to -> i - 1
            to < from && i in to until from -> i + 1
            else -> i
        }
        return copy(entries = list, selected = selected.map(::newIndex).toSet())
    }

    /**
     * Toglie le pagine selezionate.
     *
     * @return lo stato senza quelle pagine e con la selezione vuota
     */
    fun removeSelected(): PageEditState {
        if (!canDelete) return this
        return copy(entries = entries.filterIndexed { i, _ -> i !in selected }, selected = emptySet())
    }

    /**
     * Pagine nuove dallo scanner, in fondo.
     *
     * @param paths percorsi dei file nella cache dello scanner
     * @return lo stato con le pagine aggiunte
     */
    fun append(paths: List<String>): PageEditState {
        if (isCard || paths.isEmpty()) return this
        return copy(entries = entries + paths.map { PageEntry.Fresh(it) })
    }

    /**
     * "Rifai": la pagina [index] diventa quella appena scattata.
     *
     * @param path percorso del nuovo file nella cache dello scanner
     * @return lo stato con la pagina sostituita, senza rotazione
     */
    fun replace(index: Int, path: String): PageEditState {
        if (index !in entries.indices) return this
        return copy(entries = entries.toMutableList().also { it[index] = PageEntry.Fresh(path) })
    }

    companion object {
        /** Stato iniziale: le pagine di [record] come sono, nessuna selezionata. */
        fun of(record: DocumentRecord): PageEditState {
            val entries = record.pageFiles.map { PageEntry.Existing(it) }
            return PageEditState(entries, emptySet(), record.isSheet, entries)
        }
    }
}
