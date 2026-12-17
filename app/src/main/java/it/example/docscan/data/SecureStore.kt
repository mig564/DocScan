package it.example.docscan.data

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

/**
 * Archivio locale cifrato, con lo schema di Signal.
 *
 * Nell'Android Keystore, su hardware dedicato dove il dispositivo lo supporta,
 * vive una chiave AES-256 non esportabile. Quella chiave cifra solo la chiave
 * dell'archivio: 32 byte casuali, scritti in [ARCHIVE_KEY_FILE] e in una
 * seconda copia. All'avvio il Keystore la decifra una volta, e da lì i file si
 * cifrano nel processo dell'app con [ArchiveCipher], senza passare dal
 * Keystore per ogni file: è centinaia di volte più veloce, e senza il
 * Keystore di questo telefono i file restano illeggibili come prima.
 *
 * I file scritti prima, cifrati direttamente con la chiave del Keystore, si
 * leggono ancora, come Signal fa con i suoi allegati vecchi: si riconoscono
 * dall'intestazione e si riscrivono nel formato nuovo alla prossima scrittura.
 * Quel formato non lega il nome al contenuto, quindi per loro lo scambio di
 * file non si scopre; per questo i metadati si portano al formato nuovo già
 * al primo avvio (DocumentRepository.upgradeMetadata).
 *
 * Niente androidx.security:security-crypto: fermo da anni, la 1.1 non è mai
 * uscita da alpha, e qui bastano poche decine di righe.
 *
 * I file stanno in filesDir: nessun permesso, privati all'app, rimossi con la
 * disinstallazione.
 */
class SecureStore(private val context: Context) {

    companion object {
        private const val KEY_ALIAS = "docscan_master_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_SIZE = 12
        private const val TAG_BITS = 128
        private const val DIR = "archivio"
        /** Suffisso delle scritture in corso: un file così non è mai un dato valido. */
        private const val TMP_SUFFIX = ".tmp"

        /** Chiave dell'archivio cifrata dal Keystore. Il punto iniziale la tiene fuori da [list]. */
        private const val ARCHIVE_KEY_FILE = ".chiave"
        private const val ARCHIVE_KEY_COPY = ".chiave.copia"
        private const val KEY_FILE_PREFIX = ".chiave"

        /** Inizio del file della chiave dell'archivio: "DSK1". */
        private val KEY_FILE_MAGIC = byteArrayOf(0x44, 0x53, 0x4B, 0x31)

        /** Dati autenticati della chiave dell'archivio: la legano al suo ruolo. */
        private val KEY_FILE_AAD = "docscan-archive-key".toByteArray()

        /** Vero dopo la pulizia dei .tmp di questo processo. */
        private var tmpSwept = false

        /**
         * Chiave dell'archivio, sbloccata una volta per processo. Condivisa
         * fra tutte le istanze, come l'archivio su disco.
         */
        @Volatile
        private var archiveKey: ByteArray? = null
        private val archiveKeyLock = Any()
    }

    private val dir: File
        get() = File(context.filesDir, DIR).apply { mkdirs() }

    init {
        // Un .tmp rimasto è una scrittura interrotta da un crash: il file vero
        // non è stato toccato, quindi il .tmp si butta. Una sola volta per
        // processo, al primo SecureStore: un secondo (per esempio di una
        // seconda Activity) cancellerebbe le scritture in corso del primo.
        synchronized(SecureStore::class.java) {
            if (!tmpSwept) {
                dir.listFiles { f -> f.name.endsWith(TMP_SUFFIX) }?.forEach { it.delete() }
                tmpSwept = true
            }
        }
    }

    /**
     * Chiave del Keystore, risolta una volta sola per istanza.
     *
     * Interrogare l'Android Keystore costa una chiamata Binder. Qui c'è solo un
     * riferimento opaco: la chiave non lascia il Keystore.
     */
    private val keystoreKey: SecretKey by lazy {
        getOrCreateKeystoreKey().also { if (Timing.enabled) Timing.log("chiave: ${securityLevel(it)}") }
    }

    /** Dove vive la chiave: StrongBox, TEE o software. Solo per le misure dei tempi. */
    @Suppress("DEPRECATION")
    private fun securityLevel(key: SecretKey): String = runCatching {
        val info = SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore")
            .getKeySpec(key, KeyInfo::class.java) as KeyInfo
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            when (info.securityLevel) {
                KeyProperties.SECURITY_LEVEL_STRONGBOX -> "StrongBox"
                KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> "TEE"
                KeyProperties.SECURITY_LEVEL_SOFTWARE -> "software"
                else -> "livello ${info.securityLevel}"
            }
        } else if (info.isInsideSecureHardware) "hardware" else "software"
    }.getOrDefault("sconosciuto")

    /**
     * La prende dal Keystore, o la genera al primo avvio.
     *
     * La chiave non esce mai dal Keystore. Si cifra e decifra passandogli i dati,
     * non recuperandola, quindi un archivio copiato su un altro telefono resta
     * illeggibile. È il comportamento voluto, non un limite.
     */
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

    /** La chiave dell'archivio, sbloccata al primo uso del processo. */
    private fun archiveKey(): ByteArray {
        archiveKey?.let { return it }
        synchronized(archiveKeyLock) {
            archiveKey?.let { return it }
            val start = System.nanoTime()
            return loadOrCreateArchiveKey().also {
                archiveKey = it
                Timing.log("chiave dell'archivio sbloccata: ${Timing.ms(start)} ms")
            }
        }
    }

    /**
     * Legge la chiave dell'archivio dal file o dalla sua copia; la crea solo
     * se non c'è nessuno dei due.
     *
     * Le due copie hanno lo stesso contenuto, scritto una volta sola: se una
     * si rovina si rifà dall'altra. Se ci sono ma nessuna si decifra, per
     * esempio perché il Keystore per un momento non risponde, si solleva un
     * errore e non si crea una chiave nuova: sostituirla renderebbe illeggibile
     * per sempre tutto ciò che è stato cifrato con quella vecchia.
     *
     * @throws IOException se la chiave c'è ma non si legge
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
            // Una copia mancante o diversa si rifà subito: se aspettasse il
            // giorno in cui si rovina anche il file principale, non ci sarebbe
            // più niente da cui rifarla.
            val copyBytes = copy.takeIf { it.exists() }?.let { runCatching { it.readBytes() }.getOrNull() }
            if (copyBytes?.contentEquals(mainBytes) != true) runCatching { writeAtomically(copy, mainBytes!!) }
            return key
        }
        val copyBytes = copy.takeIf { it.exists() }?.let { runCatching { it.readBytes() }.getOrNull() }
        unseal(copyBytes)?.let { key ->
            // La copia si legge con lo stesso Keystore: il file principale è
            // davvero rovinato, e lo si rifà uguale alla copia.
            runCatching { writeAtomically(main, copyBytes!!) }
            return key
        }
        throw IOException("Archive key unreadable")
    }

    /** Cifra la chiave dell'archivio con la chiave del Keystore. */
    private fun seal(archiveKey: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, keystoreKey)
            updateAAD(KEY_FILE_AAD)
        }
        return KEY_FILE_MAGIC + cipher.iv + cipher.doFinal(archiveKey)
    }

    /** La chiave dell'archivio da [sealed], o null se manca, è rovinato o il Keystore non lo apre. */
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
     * Cifra [plain] e lo scrive in [fileName], nel formato di [ArchiveCipher].
     *
     * La scrittura è atomica: si scrive tutto in un file temporaneo, lo si
     * forza su disco e poi lo si rinomina sopra quello vero. Un crash a metà
     * lascia intatto il file precedente.
     *
     * @return il file scritto, dentro filesDir/archivio
     * @throws java.io.IOException se il file non si può sostituire o la chiave
     *   dell'archivio non si legge
     */
    fun write(fileName: String, plain: ByteArray): File {
        val encryptStart = System.nanoTime()
        val encrypted = ArchiveCipher.encrypt(archiveKey(), fileName, plain)
        val encryptMs = Timing.ms(encryptStart)
        val diskStart = System.nanoTime()
        val out = File(dir, fileName)
        writeAtomically(out, encrypted)
        if (Timing.enabled) {
            // Il tipo di file, non il nome: il nome contiene l'id del documento.
            Timing.log(
                "  scrittura ${fileName.substringAfter('.')} ${Timing.size(plain.size.toLong())}: " +
                    "cifratura $encryptMs ms, disco ${Timing.ms(diskStart)} ms",
            )
        }
        return out
    }

    /**
     * Scrive [bytes] in [out] passando da un file temporaneo forzato su disco.
     * rename() sullo stesso file system sostituisce il file in un colpo solo.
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

    /**
     * Legge [fileName] e lo decifra, nel formato nuovo o in quello precedente.
     *
     * Un file del formato precedente comincia con un IV casuale, che per caso
     * può somigliare all'intestazione nuova: se il formato nuovo non si
     * decifra, si prova anche quello vecchio prima di arrendersi.
     *
     * @throws IllegalArgumentException se il file è troncato
     * @throws javax.crypto.AEADBadTagException se il contenuto è stato alterato:
     *         GCM se ne accorge, e a quel punto non c'è nulla da recuperare
     */
    fun read(fileName: String): ByteArray {
        val bytes = File(dir, fileName).readBytes()
        if (!ArchiveCipher.hasHeader(bytes)) return readLegacy(fileName, bytes)
        val key = archiveKey()
        val start = System.nanoTime()
        val plain = try {
            ArchiveCipher.decrypt(key, fileName, bytes)
        } catch (e: Exception) {
            runCatching { readLegacy(fileName, bytes) }.getOrElse { throw e }
        }
        if (Timing.enabled) {
            val ms = Timing.ms(start)
            if (!firstDecryptLogged) {
                firstDecryptLogged = true
                Timing.log("  prima decifratura del processo: $ms ms")
                val providersStart = System.nanoTime()
                val providers = runCatching { ArchiveCipher.providers() }.getOrElse { "sconosciuti: ${it.javaClass.simpleName}" }
                Timing.log("  $providers (${Timing.ms(providersStart)} ms)")
            } else if (ms > 20) {
                Timing.log("  lettura lenta ${fileName.substringAfter('.')} ${Timing.size(bytes.size.toLong())}: $ms ms")
            }
        }
        return plain
    }

    /** Vero dopo la prima decifratura del processo, che si misura a parte. */
    @Volatile
    private var firstDecryptLogged = false

    /** File del formato precedente: IV di 12 byte e testo cifrato con la chiave del Keystore. */
    private fun readLegacy(fileName: String, bytes: ByteArray): ByteArray {
        require(bytes.size > IV_SIZE) { "File cifrato corrotto o troncato: $fileName" }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, keystoreKey, GCMParameterSpec(TAG_BITS, bytes.copyOfRange(0, IV_SIZE)))
        }
        return cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE)
    }

    /**
     * Vero se la chiave dell'archivio si sblocca, cioè se le scritture possono
     * riuscire. Al primo uso la sblocca.
     */
    fun isUnlocked(): Boolean = runCatching { archiveKey() }.isSuccess

    /** Vero se [fileName] è già nel formato nuovo. Legge tutto il file: va usato solo per quelli piccoli. */
    fun isCurrentFormat(fileName: String): Boolean =
        runCatching { ArchiveCipher.hasHeader(File(dir, fileName).readBytes()) }.getOrDefault(false)

    /** Vero se [fileName] esiste. Non dice nulla sul contenuto: anche un file corrotto esiste. */
    fun exists(fileName: String): Boolean = File(dir, fileName).exists()

    /**
     * Dimensione del file cifrato, o null se non c'è. Supera il contenuto in
     * chiaro solo di intestazione e tag, poche decine di byte.
     */
    fun size(fileName: String): Long? = File(dir, fileName).takeIf { it.exists() }?.length()

    /**
     * Nomi dei file nell'archivio, in ordine alfabetico. Le scritture in corso
     * e la chiave dell'archivio non contano.
     */
    fun list(): List<String> =
        dir.listFiles()?.map { it.name }
            ?.filterNot { it.endsWith(TMP_SUFFIX) || it.startsWith(KEY_FILE_PREFIX) }
            ?.sorted() ?: emptyList()

    /**
     * Mette da parte [fileName] con un suffisso, invece di sovrascriverlo.
     *
     * Per un file che non si decifra: il motivo può essere passeggero (il
     * Keystore non risponde) e il contenuto ancora buono. Sovrascriverlo lo
     * perderebbe per sempre; così resta recuperabile a mano.
     *
     * @return il nome della copia, o null se non è stato possibile
     */
    fun preserve(fileName: String, suffix: String): String? {
        val target = "$fileName.$suffix"
        return if (File(dir, fileName).renameTo(File(dir, target))) target else null
    }

    /** Cancella [fileName]. @return false se non c'era. */
    fun delete(fileName: String): Boolean = File(dir, fileName).delete()
}
