package it.example.docscan.data

/**
 * Una pagina nella modifica: già salvata, oppure appena scattata con lo
 * scanner. [quarterTurns] è sempre tra 0 e 3.
 */
sealed interface PageEntry {
    val quarterTurns: Int

    /** Da dove si legge la pagina: nome nell'archivio o percorso nella cache. */
    val source: String

    /**
     * La stessa pagina girata di un altro quarto di giro in senso orario.
     *
     * Dopo tre quarti di giro torna a zero.
     */
    fun rotated(): PageEntry

    /** Pagina dell'archivio, con la rotazione da applicare in quarti di giro orari. */
    data class Existing(val file: String, override val quarterTurns: Int = 0) : PageEntry {
        init {
            require(quarterTurns in 0..3) { "quarterTurns $quarterTurns" }
        }

        override val source: String get() = file

        /** Vero se la pagina resta com'è: stesso file, niente da riscrivere né rileggere. */
        val isUntouched: Boolean get() = quarterTurns == 0

        override fun rotated() = copy(quarterTurns = (quarterTurns + 1) % 4)
    }

    /** Pagina nuova, ancora in chiaro nella cache dello scanner. */
    data class Fresh(val path: String, override val quarterTurns: Int = 0) : PageEntry {
        init {
            require(quarterTurns in 0..3) { "quarterTurns $quarterTurns" }
        }

        override val source: String get() = path

        override fun rotated() = copy(quarterTurns = (quarterTurns + 1) % 4)
    }
}
