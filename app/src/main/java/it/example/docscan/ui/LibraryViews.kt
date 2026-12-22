package it.example.docscan.ui

import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentRecord
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class GroupKind { TODAY, THIS_WEEK, MONTH, RESULTS }

/**
 * Un gruppo dell'elenco iniziale.
 *
 * @property monthStartMs inizio del mese per [GroupKind.MONTH], zero per gli altri
 */
data class DocumentGroup(val kind: GroupKind, val docs: List<DocumentRecord>, val monthStartMs: Long = 0L) {
    val key: String get() = "$kind-$monthStartMs"
}

/**
 * I documenti dal più recente, divisi in oggi, questa settimana e un gruppo per
 * mese. Con una ricerca c'è un solo gruppo di risultati. Nessun gruppo è vuoto.
 *
 * @param locale decide in che giorno comincia la settimana
 */
fun LibraryUi.documentGroups(
    nowMs: Long,
    locale: Locale,
    zone: TimeZone = TimeZone.getDefault(),
): List<DocumentGroup> {
    val newestFirst = ArchiveRules.search(records, query).sortedByDescending { it.createdAtEpochMs }
    if (newestFirst.isEmpty()) return emptyList()
    if (query.isNotBlank()) return listOf(DocumentGroup(GroupKind.RESULTS, newestFirst))

    val today = Calendar.getInstance(zone, locale).apply {
        timeInMillis = nowMs
        toMidnight()
    }
    val week = (today.clone() as Calendar).apply {
        add(Calendar.DAY_OF_MONTH, -((get(Calendar.DAY_OF_WEEK) - firstDayOfWeek + 7) % 7))
    }
    val month = Calendar.getInstance(zone, locale)
    return newestFirst
        .groupBy { doc ->
            when {
                doc.createdAtEpochMs >= today.timeInMillis -> GroupKind.TODAY to 0L
                doc.createdAtEpochMs >= week.timeInMillis -> GroupKind.THIS_WEEK to 0L
                else -> {
                    month.timeInMillis = doc.createdAtEpochMs
                    month.set(Calendar.DAY_OF_MONTH, 1)
                    month.toMidnight()
                    GroupKind.MONTH to month.timeInMillis
                }
            }
        }
        .map { (group, docs) -> DocumentGroup(group.first, docs, group.second) }
}

private fun Calendar.toMidnight() {
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}

/** Documenti della cartella aperta, ordinati senza distinguere maiuscole. */
fun LibraryUi.folderDocuments(): List<DocumentRecord> {
    val folder = openFolder ?: return emptyList()
    val docs = records.filter { it.folderId == folder.id }
    val sorted = when (sortField) {
        SortField.NAME -> docs.sortedBy { it.title.lowercase() }
        SortField.MODIFIED -> docs.sortedBy { it.modifiedAtEpochMs }
    }
    return if (sortAscending) sorted else sorted.reversed()
}
