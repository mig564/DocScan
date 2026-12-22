package it.example.docscan.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Archivio locale cifrato.
 *
 * L'Android Keystore custodisce una chiave non esportabile, che cifra soltanto la
 * chiave dell'archivio: 32 byte casuali salvati in [ARCHIVE_KEY_FILE] e in una
 * copia. All'avvio si decifra una volta, poi [ArchiveCipher] cifra i file dentro il
 * processo, molto più in fretta che chiamando il Keystore per ogni file.
 *
 * Senza il Keystore di questo telefono i file restano illeggibili.
 */
class SecureStore(private val context: Context) {

    companion object {
        private const val KEY_ALIAS = "docscan_master_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_SIZE = 12
        private const val TAG_BITS = 128
        private const val DIR = "archivio"
        /** Suffisso di una scrittura in corso: un file con questo nome non contiene mai dati validi. */
        private const val TMP_SUFFIX = ".tmp"

        /** Chiave dell'archivio cifrata dal Keystore. Il punto iniziale la esclude da [list]. */
        private const val ARCHIVE_KEY_FILE = ".chiave"
        private const val ARCHIVE_KEY_COPY = ".chiave.copia"
        private const val KEY_FILE_PREFIX = ".chiave"

        /** Primi byte del file della chiave dell'archivio: "DSK1". */
        private val KEY_FILE_MAGIC = byteArrayOf(0x44, 0x53, 0x4B, 0x31)

        private val KEY_FILE_AAD = "docscan-archive-key".toByteArray()

        private var tmpSwept = false

        /**
         * Chiave dell'archivio, sbloccata una volta per processo e condivisa
         * da tutte le istanze, come l'archivio su disco.
         */
        @Volatile
        private var archiveKey: ByteArray? = null
        private val archiveKeyLock = Any()
    }

    private val dir: File
        get() = File(context.filesDir, DIR).apply { mkdirs() }

    init {
        // Un .tmp rimasto viene da una scrittura interrotta da un crash. Il
        // file vero non è stato toccato, quindi il .tmp si cancella. Succede
        // una volta per processo, alla prima istanza: una seconda istanza (di
        // un'altra Activity, per esempio) cancellerebbe le scritture ancora in
        // corso della prima.
        synchronized(SecureStore::class.java) {
            if (!tmpSwept) {
                dir.listFiles { f -> f.name.endsWith(TMP_SUFFIX) }?.forEach { it.delete() }
                tmpSwept = true
            }
        }
    }

    private val keystoreKey: SecretKey by lazy {
        getOrCreateKeystoreKey()
    }

    /** Prende la chiave dal Keystore, o la genera al primo avvio. */
    private fun getOrCreateKeystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()

        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec) }
            .generateKey()
    }

    /** La chiave dell'archivio, sbloccata la prima volta che serve. */
    private fun archiveKey(): ByteArray {
        archiveKey?.let { return it }
        synchronized(archiveKeyLock) {
            archiveKey?.let { return it }
            return loadOrCreateArchiveKey().also { archiveKey = it }
        }
    }

    /**
     * Legge la chiave dell'archivio dal file o dalla copia. La crea solo se mancano
     * entrambi.
     *
     * Se ci sono ma nessuno si decifra (il Keystore può non rispondere per qualche
     * istante) la funzione solleva un errore e non crea una chiave nuova, perché
     * tutto ciò che è cifrato con quella attuale diventerebbe illeggibile per
     * sempre.
     */
    private fun loadOrCreateArchiveKey(): ByteArray {
        val main = File(dir, ARCHIVE_KEY_FILE)
        val copy = File(dir, ARCHIVE_KEY_COPY)

        if (!main.exists() && !copy.exists()) {
            val key = ArchiveCipher.newArchiveKey()
            val sealed = seal(key)
            writeAtomically(main, sealed)
            writeAtomically(copy, sealed)
            return key
        }

        val mainBytes = main.takeIf { it.exists() }?.let { runCatching { it.readBytes() }.getOrNull() }
        unseal(mainBytes)?.let { key ->
            // La copia mancante o diversa si rifà subito. Aspettando, il giorno
            // in cui si rovina anche il file principale non resterebbe niente
            // da cui ricostruirla.
            val copyBytes = copy.takeIf { it.exists() }?.let { runCatching { it.readBytes() }.getOrNull() }
            if (copyBytes?.contentEquals(mainBytes) != true) runCatching { writeAtomically(copy, mainBytes!!) }
            return key
        }
        val copyBytes = copy.takeIf { it.exists() }?.let { runCatching { it.readBytes() }.getOrNull() }
        unseal(copyBytes)?.let { key ->
            // Lo stesso Keystore apre la copia, quindi è il file principale a
            // essere rovinato: si riscrive uguale alla copia.
            runCatching { writeAtomically(main, copyBytes!!) }
            return key
        }
        throw IOException("Archive key unreadable")
    }

    /** Contenuto del file della chiave: [KEY_FILE_MAGIC], IV, chiave cifrata e tag. */
    private fun seal(archiveKey: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, keystoreKey)
            updateAAD(KEY_FILE_AAD)
        }
        return KEY_FILE_MAGIC + cipher.iv + cipher.doFinal(archiveKey)
    }

    /** La chiave dell'archivio contenuta in [sealed]; null se manca, è rovinata o il Keystore non la apre. */
    private fun unseal(sealed: ByteArray?): ByteArray? = runCatching {
        requireNotNull(sealed)
        require(sealed.size > KEY_FILE_MAGIC.size + IV_SIZE)
        require(KEY_FILE_MAGIC.indices.all { sealed[it] == KEY_FILE_MAGIC[it] })
        val iv = sealed.copyOfRange(KEY_FILE_MAGIC.size, KEY_FILE_MAGIC.size + IV_SIZE)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, keystoreKey, GCMParameterSpec(TAG_BITS, iv))
            updateAAD(KEY_FILE_AAD)
        }
        val offset = KEY_FILE_MAGIC.size + IV_SIZE
        cipher.doFinal(sealed, offset, sealed.size - offset)
            .also { require(it.size == ArchiveCipher.KEY_SIZE) }
    }.getOrNull()

    /**
     * Cifra [plain] e lo scrive in [fileName] in modo atomico: se l'app si ferma a
     * metà, il file di prima resta intatto.
     */
    fun write(fileName: String, plain: ByteArray): File {
        val encrypted = ArchiveCipher.encrypt(archiveKey(), fileName, plain)
        val out = File(dir, fileName)
        writeAtomically(out, encrypted)
        return out
    }

    /**
     * Passa da un file temporaneo forzato su disco e poi rinominato: rename()
     * sostituisce il file in un solo passo.
     */
    private fun writeAtomically(out: File, bytes: ByteArray) {
        val tmp = File(out.parentFile, out.name + TMP_SUFFIX)
        try {
            FileOutputStream(tmp).use { stream ->
                stream.write(bytes)
                stream.fd.sync()
            }
            if (!tmp.renameTo(out)) throw IOException("Cannot replace ${out.name}")
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
    }

    /** Legge e decifra [fileName]. Fallisce se il file manca, è troncato o è stato alterato. */
    fun read(fileName: String): ByteArray =
        ArchiveCipher.decrypt(archiveKey(), fileName, File(dir, fileName).readBytes())

    /** Vero se la chiave dell'archivio si sblocca, cioè se una scrittura può riuscire. */
    fun isUnlocked(): Boolean = runCatching { archiveKey() }.isSuccess

    fun exists(fileName: String): Boolean = File(dir, fileName).exists()

    /** Dimensione del file cifrato, o null se non c'è. */
    fun size(fileName: String): Long? = File(dir, fileName).takeIf { it.exists() }?.length()

    /**
     * Nomi dei file nell'archivio, in ordine alfabetico, escluse le scritture
     * in corso e la chiave dell'archivio.
     */
    fun list(): List<String> =
        dir.listFiles()?.map { it.name }
            ?.filterNot { it.endsWith(TMP_SUFFIX) || it.startsWith(KEY_FILE_PREFIX) }
            ?.sorted() ?: emptyList()

    /**
     * Rinomina un file che non si decifra invece di sovrascriverlo: la causa può
     * essere momentanea e il contenuto ancora buono. Null se la rinomina non
     * riesce.
     */
    fun preserve(fileName: String, suffix: String): String? {
        val target = "$fileName.$suffix"
        return if (File(dir, fileName).renameTo(File(dir, target))) target else null
    }

    fun delete(fileName: String): Boolean = File(dir, fileName).delete()
}
