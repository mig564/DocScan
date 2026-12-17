package it.example.docscan.data

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Formato dei file dell'archivio cifrati con la chiave dell'archivio.
 *
 * Lo schema è quello di Signal per gli allegati: una chiave segreta
 * dell'archivio, protetta dal Keystore e sbloccata una volta per processo, e
 * per ogni file una chiave sua, ricavata con HMAC-SHA256 da quella e da 32
 * byte casuali scritti in testa al file. La cifratura è AES-256-GCM, che si
 * accorge di qualunque byte alterato.
 *
 * Il nome del file entra nei dati autenticati: un file copiato o rinominato al
 * posto di un altro non si decifra, quindi nessuno può scambiare i metadati di
 * due documenti senza che l'app se ne accorga.
 *
 * Su disco: [MAGIC], 32 byte di sale, 12 byte di IV, testo cifrato con il tag
 * GCM in coda.
 *
 * Solo javax.crypto: nessuna API Android, quindi si prova sulla JVM. Le
 * operazioni girano nel processo dell'app con le istruzioni AES del
 * processore, senza passare dal Keystore.
 */
object ArchiveCipher {

    /** Lunghezza della chiave dell'archivio e delle chiavi dei file: AES-256. */
    const val KEY_SIZE = 32

    /** Inizio dei file in questo formato: "DSA2". */
    private val MAGIC = byteArrayOf(0x44, 0x53, 0x41, 0x32)
    private const val SALT_SIZE = 32
    private const val IV_SIZE = 12
    private const val TAG_BITS = 128
    private const val TAG_SIZE = TAG_BITS / 8
    private val HEADER_SIZE = MAGIC.size + SALT_SIZE + IV_SIZE

    /** Separa le chiavi dei file da qualsiasi altro uso della chiave dell'archivio. */
    private val KEY_INFO = "docscan-file-key-v2".toByteArray()

    private val random = SecureRandom()

    /** Una nuova chiave dell'archivio, casuale. */
    fun newArchiveKey(): ByteArray = ByteArray(KEY_SIZE).also(random::nextBytes)

    /** Vero se [data] comincia come un file di questo formato. Non dice che si decifri. */
    fun hasHeader(data: ByteArray): Boolean =
        data.size >= HEADER_SIZE + TAG_SIZE && MAGIC.indices.all { data[it] == MAGIC[it] }

    /** Cifra [plain] come contenuto del file [fileName]. Sale e IV sono nuovi a ogni chiamata. */
    fun encrypt(archiveKey: ByteArray, fileName: String, plain: ByteArray): ByteArray {
        val salt = ByteArray(SALT_SIZE).also(random::nextBytes)
        val iv = ByteArray(IV_SIZE).also(random::nextBytes)
        val cipher = cipher(Cipher.ENCRYPT_MODE, archiveKey, salt, iv, fileName)
        // Un solo array per tutto il file: un PDF di molti MB non si copia due volte.
        val out = ByteArray(HEADER_SIZE + cipher.getOutputSize(plain.size))
        MAGIC.copyInto(out, 0)
        salt.copyInto(out, MAGIC.size)
        iv.copyInto(out, MAGIC.size + SALT_SIZE)
        val written = cipher.doFinal(plain, 0, plain.size, out, HEADER_SIZE)
        return if (HEADER_SIZE + written == out.size) out else out.copyOf(HEADER_SIZE + written)
    }

    /**
     * Decifra [data], letto dal file [fileName].
     *
     * @throws IllegalArgumentException se [data] non è in questo formato
     * @throws javax.crypto.AEADBadTagException se il contenuto è alterato, se la
     *   chiave è un'altra o se il file è arrivato da un altro nome
     */
    fun decrypt(archiveKey: ByteArray, fileName: String, data: ByteArray): ByteArray {
        require(hasHeader(data)) { "Not an archive file: $fileName" }
        var at = MAGIC.size
        val salt = data.copyOfRange(at, at + SALT_SIZE).also { at += SALT_SIZE }
        val iv = data.copyOfRange(at, at + IV_SIZE).also { at += IV_SIZE }
        val cipher = cipher(Cipher.DECRYPT_MODE, archiveKey, salt, iv, fileName)
        return cipher.doFinal(data, at, data.size - at)
    }

    /** Chi fornisce AES-GCM e HMAC su questo dispositivo, per le misure dei tempi. */
    fun providers(): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(ByteArray(KEY_SIZE), "AES"), GCMParameterSpec(TAG_BITS, ByteArray(IV_SIZE)))
        }
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(ByteArray(KEY_SIZE), "HmacSHA256")) }
        return "AES-GCM da ${cipher.provider.name}, HMAC da ${mac.provider.name}"
    }

    private fun cipher(mode: Int, archiveKey: ByteArray, salt: ByteArray, iv: ByteArray, fileName: String): Cipher {
        require(archiveKey.size == KEY_SIZE) { "Archive key must be $KEY_SIZE bytes" }
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(fileKey(archiveKey, salt), "AES"), GCMParameterSpec(TAG_BITS, iv))
            updateAAD(MAGIC + fileName.toByteArray(Charsets.UTF_8))
        }
    }

    /** Chiave del singolo file: HMAC-SHA256(chiave dell'archivio, KEY_INFO ‖ sale). */
    private fun fileKey(archiveKey: ByteArray, salt: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(archiveKey, "HmacSHA256"))
            update(KEY_INFO)
            doFinal(salt)
        }
}
