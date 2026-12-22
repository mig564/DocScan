package it.example.docscan.data

/**
 * Le informazioni di un JPEG che servono per inserirlo così com'è in un PDF:
 * dimensioni, numero di canali, tipo di compressione e orientamento EXIF.
 *
 * Legge solo l'intestazione, senza decodificare l'immagine.
 *
 * @property components 1 per il grigio, 3 per il colore, 4 per il CMYK
 * @property pdfCompatible vero se il PDF lo può contenere senza ricomprimerlo,
 *   cioè se è in grigio o a colori con compressione di base, estesa o
 *   progressiva (le sole che il filtro DCTDecode conosce)
 * @property orientation il valore EXIF; 1 vuol dire dritto, gli altri chiedono
 *   una rotazione che il PDF non applicherebbe
 */
data class JpegInfo(
    val width: Int,
    val height: Int,
    val components: Int,
    val pdfCompatible: Boolean,
    val orientation: Int,
) {
    companion object {
        /** L'intestazione di [bytes], o null se non è un JPEG leggibile. */
        fun read(bytes: ByteArray): JpegInfo? = runCatching { parse(bytes) }.getOrNull()

        /**
         * Scorre i segmenti del JPEG uno dopo l'altro. Dal segmento EXIF prende
         * l'orientamento, dal primo SOF dimensioni e canali, e lì si ferma perché
         * il resto non serve.
         *
         * @return le informazioni, o null se i segmenti non sono in ordine o
         *   manca il SOF
         */
        private fun parse(bytes: ByteArray): JpegInfo? {
            if (bytes.size < 4 || u8(bytes, 0) != 0xFF || u8(bytes, 1) != 0xD8) return null
            var orientation = 1
            var at = 2
            while (at + 4 <= bytes.size) {
                if (u8(bytes, at) != 0xFF) return null
                val marker = u8(bytes, at + 1)
                // Byte di riempimento e marcatori senza lunghezza.
                if (marker == 0xFF) {
                    at++
                    continue
                }
                if (marker == 0x01 || marker in 0xD0..0xD7) {
                    at += 2
                    continue
                }
                val length = u16(bytes, at + 2, bigEndian = true)
                if (length < 2 || at + 2 + length > bytes.size) return null
                val segment = at + 4
                when {
                    marker == 0xE1 -> exifOrientation(bytes, segment, length - 2)?.let { orientation = it }
                    isStartOfFrame(marker) -> {
                        if (length < 8) return null
                        return JpegInfo(
                            width = u16(bytes, segment + 3, bigEndian = true),
                            height = u16(bytes, segment + 1, bigEndian = true),
                            components = u8(bytes, segment + 5),
                            pdfCompatible = marker in 0xC0..0xC2 && u8(bytes, segment + 5) in setOf(1, 3),
                            orientation = orientation,
                        )
                    }
                    // Inizio dei dati compressi senza una dimensione: non è un JPEG valido.
                    marker == 0xDA -> return null
                }
                at += 2 + length
            }
            return null
        }

        /**
         * Vero se [marker] apre un SOF, il segmento con le dimensioni
         * dell'immagine. Sono i codici da C0 a CF, tranne le tabelle (C4, CC) e
         * il riservato C8.
         */
        private fun isStartOfFrame(marker: Int) = marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC

        /**
         * Cerca l'orientamento in un segmento EXIF. Controlla la firma "Exif",
         * legge in che ordine sono scritti i byte e scorre le voci della prima
         * tabella fino al tag 0x0112.
         *
         * @param start inizio del segmento in [bytes]
         * @param length lunghezza del segmento
         * @return il valore del tag, di norma da 1 a 8, o null se non c'è
         */
        private fun exifOrientation(bytes: ByteArray, start: Int, length: Int): Int? {
            val end = start + length
            if (length < 14) return null
            val exif = byteArrayOf(0x45, 0x78, 0x69, 0x66, 0, 0)
            if (exif.indices.any { bytes[start + it] != exif[it] }) return null
            val tiff = start + 6
            val bigEndian = when {
                u8(bytes, tiff) == 0x4D && u8(bytes, tiff + 1) == 0x4D -> true
                u8(bytes, tiff) == 0x49 && u8(bytes, tiff + 1) == 0x49 -> false
                else -> return null
            }
            val ifd = tiff + u32(bytes, tiff + 4, bigEndian)
            if (ifd + 2 > end) return null
            val entries = u16(bytes, ifd, bigEndian)
            for (i in 0 until entries) {
                val entry = ifd + 2 + i * 12
                if (entry + 12 > end) return null
                if (u16(bytes, entry, bigEndian) == 0x0112) return u16(bytes, entry + 8, bigEndian)
            }
            return null
        }

        /** Il byte in posizione [i] come numero da 0 a 255. */
        private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF

        /**
         * Il numero di due byte che comincia in [i].
         *
         * @param bigEndian vero se il byte più significativo viene per primo
         */
        private fun u16(b: ByteArray, i: Int, bigEndian: Boolean) =
            if (bigEndian) (u8(b, i) shl 8) or u8(b, i + 1) else (u8(b, i + 1) shl 8) or u8(b, i)

        /**
         * Il numero di quattro byte che comincia in [i], con lo stesso ordine di
         * [u16].
         */
        private fun u32(b: ByteArray, i: Int, bigEndian: Boolean) =
            if (bigEndian) (u16(b, i, true) shl 16) or u16(b, i + 2, true)
            else (u16(b, i + 2, false) shl 16) or u16(b, i, false)
    }
}
