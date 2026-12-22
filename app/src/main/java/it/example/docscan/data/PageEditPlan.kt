package it.example.docscan.data

/**
 * I file che una modifica delle pagine usa, crea e sostituisce. Si decidono
 * prima di scrivere qualsiasi cosa, perché il diario ([EditJournal]) li deve
 * elencare.
 *
 * Una pagina intatta tiene il suo file. Una ruotata o nuova ne riceve uno
 * nuovo, con [stamp] nel nome perché non coincida con nessun file esistente.
 * Anche il PDF è sempre nuovo: così il diario ha sempre almeno un file da cui
 * capire se i metadati sono già stati aggiornati.
 *
 * @param finalFiles file delle pagine, nell'ordine nuovo
 * @param newFiles file che la modifica crea: pagine e PDF
 * @param oldFiles file che la modifica sostituisce: pagine tolte o rifatte e PDF
 * @param textSource per ogni pagina, la sua posizione prima della modifica,
 *   da cui riprendere il testo letto; null se la pagina va riletta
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
         * @param readAll vero se manca il file con le posizioni del testo; in
         *
         * Confronta le pagine di [before] con quelle volute e decide i nomi dei
         * file.
         *
         * @param readAll vero se manca il file con le posizioni del testo; in
         *   quel caso si rileggono tutte le pagine
         * @param entries le pagine nell'ordine finale
         * @param stamp istante della modifica in millisecondi, usato nei nomi dei
         *   file nuovi
         * @return il piano; qui non si scrive e non si cancella niente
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
