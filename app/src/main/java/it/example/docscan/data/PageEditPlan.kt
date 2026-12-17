package it.example.docscan.data

/**
 * Quali file usa, crea e sostituisce una modifica delle pagine, deciso prima
 * di scrivere qualcosa: il diario ([EditJournal]) deve elencarli.
 *
 * Una pagina rimasta intatta tiene il suo file; una ruotata o nuova ne ha uno
 * nuovo, con [stamp] nel nome perché non coincida mai con uno esistente. Il
 * PDF è sempre nuovo, così il diario ha sempre un file che dice se i metadati
 * sono già quelli nuovi.
 *
 * @param finalFiles file delle pagine, nell'ordine nuovo
 * @param newFiles file che la modifica crea: pagine e PDF
 * @param oldFiles file che la modifica sostituisce: pagine tolte o rifatte e PDF
 * @param textSource per ogni pagina, l'indice di prima da cui riprendere il
 *   testo letto, o null se va riletta
 */
data class PageEditPlan(
    val finalFiles: List<String>,
    val newPdf: String,
    val newFiles: List<String>,
    val oldFiles: List<String>,
    val textSource: List<Int?>,
) {
    companion object {
        /**
         * @param readAll vero se le posizioni del testo salvate mancano: allora
         *   si rileggono tutte le pagine
         */
        fun of(before: DocumentRecord, entries: List<PageEntry>, stamp: Long, readAll: Boolean): PageEditPlan {
            val id = before.id
            val finalFiles = entries.mapIndexed { i, e ->
                if (e is PageEntry.Existing && e.isUntouched) e.file else "$id.p${stamp}_$i.enc"
            }
            val newPdf = "$id.pdf$stamp.enc"
            val textSource = entries.map { e ->
                if (!readAll && e is PageEntry.Existing && e.isUntouched) {
                    before.pageFiles.indexOf(e.file).takeIf { it >= 0 }
                } else {
                    null
                }
            }
            return PageEditPlan(
                finalFiles = finalFiles,
                newPdf = newPdf,
                newFiles = finalFiles.filter { it !in before.pageFiles } + newPdf,
                oldFiles = before.pageFiles.filter { it !in finalFiles } + listOfNotNull(before.pdfFile),
                textSource = textSource,
            )
        }
    }
}
