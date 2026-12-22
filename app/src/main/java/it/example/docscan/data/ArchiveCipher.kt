package it.example.docscan.data

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Formato dei file dell'archivio.
 *
 * Ogni file è cifrato con AES-256-GCM e una chiave propria, ricavata con
 * HMAC-SHA256 da quella dell'archivio e da 32 byte casuali scritti in testa al
 * file.
 *
 * Il nome fa parte dei dati autenticati: un file rinominato o messo al posto di un
 * altro non si decifra.
 *
 * Su disco: [MAGIC], 32 byte di sale, 12 byte di IV, testo cifrato, tag GCM.
 */
object ArchiveCipher {

    const val KEY_SIZE = 32

    /** Primi byte di ogni file: "DSA2". Sono scritti nei file esistenti e non si cambiano. */
    private val MAGIC = byteArrayOf(0x44, 0x53, 0x41, 0x32)
    private const val SALT_SIZE = 32
    private const val IV_SIZE = 12
    private const val TAG_BITS = 128
    private const val TAG_SIZE = TAG_BITS / 8
    private val HEADER_SIZE = MAGIC.size + SALT_SIZE + IV_SIZE

    /**
     * Tiene le chiavi dei file separate da ogni altro uso della chiave
     * dell'archivio. Entra nel calcolo di ogni chiave: cambiarlo renderebbe
     * illeggibili tutti i file.
     */
    private val KEY_INFO = "docscan-file-key-v2".toByteArray()

    private val random = SecureRandom()

    fun newArchiveKey(): ByteArray = ByteArray(KEY_SIZE).also(random::nextBytes)

    /** Vero se [data] è lungo abbastanza e comincia con [MAGIC]. Non garantisce che si decifri. */
    private fun hasHeader(data: ByteArray): Boolean =
        data.size >= HEADER_SIZE + TAG_SIZE && MAGIC.indices.all { data[it] == MAGIC[it] }

    /**
     * Cifra [plain] per il file [fileName]: con un altro nome non si decifra. Sale
     * e IV sono nuovi a ogni chiamata.
     */
    fun encrypt(archiveKey: ByteArray, fileName: String, plain: ByteArray): ByteArray {
        val salt = ByteArray(SALT_SIZE).also(random::nextBytes)
        val iv = ByteArray(IV_SIZE).also(random::nextBytes)
        val cipher = cipher(Cipher.ENCRYPT_MODE, archiveKey, salt, iv, fileName)
        // Un solo array per tutto il file, così un PDF di molti MB non si copia due volte.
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
     * @return il contenuto in chiaro, uguale a quello passato a [encrypt]
     * @throws IllegalArgumentException se [data] è troppo corto o non comincia con [MAGIC]
     * @throws javax.crypto.AEADBadTagException se il contenuto è alterato, se la
     *   chiave è un'altra o se il file viene da un altro nome
     */
    fun decrypt(archiveKey: ByteArray, fileName: String, data: ByteArray): ByteArray {
        require(hasHeader(data)) { "Not an archive file: $fileName" }
        var at = MAGIC.size
        val salt = data.copyOfRange(at, at + SALT_SIZE).also { at += SALT_SIZE }
        val iv = data.copyOfRange(at, at + IV_SIZE).also { at += IV_SIZE }
        val cipher = cipher(Cipher.DECRYPT_MODE, archiveKey, salt, iv, fileName)
        return cipher.doFinal(data, at, data.size - at)
    }

    /**
     * Prepara AES-256-GCM con la chiave del singolo file e lega al cifrato [MAGIC]
     * e il nome del file.
     */
    private fun cipher(mode: Int, archiveKey: ByteArray, salt: ByteArray, iv: ByteArray, fileName: String): Cipher {
        require(archiveKey.size == KEY_SIZE) { "Archive key must be $KEY_SIZE bytes" }
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(fileKey(archiveKey, salt), "AES"), GCMParameterSpec(TAG_BITS, iv))
            updateAAD(MAGIC + fileName.toByteArray(Charsets.UTF_8))
        }
    }

    /** HMAC-SHA256(chiave dell'archivio, KEY_INFO ‖ sale). */
    private fun fileKey(archiveKey: ByteArray, salt: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(archiveKey, "HmacSHA256"))
            update(KEY_INFO)
            doFinal(salt)
        }
}
