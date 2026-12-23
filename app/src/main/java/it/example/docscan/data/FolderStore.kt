package it.example.docscan.data

import it.example.docscan.R
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString

/** L'elenco delle cartelle: lettura, recupero se il file è rovinato, e modifiche. */
class FolderStore(private val files: ArchiveFiles) {

    companion object {
        // Nome e id scritti su disco, in italiano perché sono già dentro gli
        // archivi degli utenti.
        private const val FOLDERS_FILE = "folders.enc"
        const val UNSORTED_ID = "da-ordinare"
    }

    /**
     * Elenco delle cartelle letto da disco o ricostruito.
     *
     * @property writable falso se l'elenco è ricostruito e il file su disco non
     *   va sovrascritto (vedi [read])
     */
    class FolderList(val folders: List<Folder>, val writable: Boolean)

    /**
     * Elenco delle cartelle. Richiede il lock.
     *
     * Se il file manca o non si legge, l'elenco si ricostruisce dalle cartelle
     * predefinite e da quelle a cui puntano i documenti. Se però anche alcuni
     * documenti non si leggono (il Keystore può non rispondere per qualche
     * istante), l'elenco sarebbe incompleto: resta in memoria e il file su disco
     * non si tocca.
     */
    suspend fun read(): FolderList = withContext(Dispatchers.IO) {
        val exists = files.store.exists(FOLDERS_FILE)
        if (exists) {
            val stored = runCatching {
                files.json.decodeFromString<List<Folder>>(String(files.store.read(FOLDERS_FILE)))
            }.getOrNull()
            if (stored != null) return@withContext FolderList(stored.sortedBy { it.order }, writable = true)
        }
        val archive = files.loadArchive()
        val rebuilt = ArchiveRules.recoverFolders(archive.records.map { it.folderId }, ::recoveredName)
        // Serve anche la chiave dell'archivio sbloccata, altrimenti il file
        // illeggibile finirebbe da parte senza un elenco nuovo al suo posto.
        val safe = archive.unreadable.isEmpty() && files.store.isUnlocked() &&
            (!exists || files.store.preserve(FOLDERS_FILE, "illeggibile-${System.currentTimeMillis()}") != null)
        if (safe) runCatchingCancellable { write(rebuilt) }
        FolderList(rebuilt, writable = safe)
    }

    /**
     * L'elenco da modificare. Richiede il lock.
     *
     * @throws IOException se l'elenco è ricostruito ma non salvato: scriverlo
     *   perderebbe delle cartelle
     */
    private suspend fun readWritable(): List<Folder> {
        val read = read()
        if (!read.writable) throw IOException("$FOLDERS_FILE unreadable, folder changes refused")
        return read.folders
    }

    private fun recoveredName(n: Int): String = files.strings().getString(R.string.folder_recovered, n)

    /** Salva l'elenco rinumerando le posizioni. Richiede il lock. */
    private suspend fun write(folders: List<Folder>) = withContext(Dispatchers.IO) {
        val normalized = folders.mapIndexed { i, f -> f.copy(order = i) }
        files.store.write(FOLDERS_FILE, files.json.encodeToString(normalized).toByteArray())
    }

    private fun nameTaken(name: String, folders: List<Folder>, exceptId: String? = null): Boolean =
        ArchiveRules.folderNameTaken(name, folders, exceptId, ::displayName)

    private fun displayName(folder: Folder): String =
        folderNameRes(folder.nameKey)?.let { files.strings().getString(it) } ?: folder.name

    /** Crea una cartella in fondo all'elenco. Null se il nome è vuoto o già in uso. */
    suspend fun add(name: String): List<Folder>? = files.lock.withLock {
        val clean = name.trim()
        val current = readWritable()
        if (clean.isBlank() || nameTaken(clean, current)) return@withLock null
        val next = current + Folder(UUID.randomUUID().toString(), clean, current.size)
        write(next)
        next
    }

    /**
     * Elimina la cartella e sposta i suoi documenti in "Da ordinare", che per
     * questo non si può eliminare: in quel caso restituisce null.
     */
    suspend fun delete(folderId: String): List<Folder>? = files.lock.withLock {
        if (folderId == UNSORTED_ID) return@withLock null

        val current = readWritable()
        val all = files.records()
        val taken = ArchiveRules.takenTitles(all, UNSORTED_ID).toMutableSet()
        all.filter { it.folderId == folderId }.forEach { record ->
            val title = ArchiveRules.uniqueTitle(files.fileTitle(record.title), taken)
            taken += title.lowercase()
            files.writeRecord(record.copy(folderId = UNSORTED_ID, title = title))
        }
        val next = current.filterNot { it.id == folderId }
        write(next)
        next
    }

    /** Null se il nome è vuoto o già usato da un'altra cartella. */
    suspend fun rename(folderId: String, newName: String): List<Folder>? = files.lock.withLock {
        val clean = newName.trim()
        val current = readWritable()
        if (clean.isBlank() || nameTaken(clean, current, exceptId = folderId)) return@withLock null
        // La chiave si azzera: il nome adesso è dell'utente e non si traduce più.
        val next = current.map {
            if (it.id == folderId) it.copy(name = clean, nameKey = null) else it
        }
        write(next)
        next
    }

    /** Sposta una cartella di un posto: [delta] vale -1 per salire, 1 per scendere. */
    suspend fun move(folderId: String, delta: Int): List<Folder> = files.lock.withLock {
        val current = readWritable().toMutableList()
        val i = current.indexOfFirst { it.id == folderId }
        val target = i + delta
        if (i < 0 || target !in current.indices) return@withLock current
        current.add(target, current.removeAt(i))
        write(current)
        current
    }

    /**
     * L'elenco [stored] con in più le cartelle che mancano ma a cui puntano dei
     * documenti, salvato se è cambiato. Richiede il lock.
     */
    suspend fun withMissing(stored: FolderList, records: List<DocumentRecord>): List<Folder> {
        if (!stored.writable) return stored.folders
        val repaired = ArchiveRules.withMissingFolders(stored.folders, records.map { it.folderId }, ::recoveredName)
        if (repaired !== stored.folders) runCatchingCancellable { write(repaired) }
        return repaired
    }
}
