package com.uniscan.app

import java.io.File
import java.io.OutputStream

/**
 * Writes a PDF whose pages are JPEG images embedded byte for byte (DCTDecode), so the PDF keeps
 * exactly the resolution and quality of the scanned page files. Nothing is downscaled or
 * re-compressed, and the file stays about as small as the JPEGs themselves.
 */
object JpegPdfWriter {
    /** Page width in PDF points (A4 width). The height follows the image's aspect ratio. */
    private const val PAGE_WIDTH = 595.0

    class JpegInfo(val width: Int, val height: Int, val components: Int)

    /**
     * Reads width, height and colour components from a JPEG's SOF marker, or returns null if the
     * bytes are not a JPEG this writer can embed.
     */
    fun readJpegInfo(data: ByteArray): JpegInfo? {
        if (data.size < 4 || (data[0].toInt() and 0xFF) != 0xFF || (data[1].toInt() and 0xFF) != 0xD8) return null
        var i = 2
        while (i + 3 < data.size) {
            if ((data[i].toInt() and 0xFF) != 0xFF) return null
            val marker = data[i + 1].toInt() and 0xFF
            if (marker == 0xFF) { i++; continue }
            if (marker == 0xD8 || marker == 0x01 || marker in 0xD0..0xD7) { i += 2; continue }
            if (marker == 0xD9 || marker == 0xDA) return null
            val length = ((data[i + 2].toInt() and 0xFF) shl 8) or (data[i + 3].toInt() and 0xFF)
            val isSof = marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC
            if (isSof && i + 9 < data.size) {
                val height = ((data[i + 5].toInt() and 0xFF) shl 8) or (data[i + 6].toInt() and 0xFF)
                val width = ((data[i + 7].toInt() and 0xFF) shl 8) or (data[i + 8].toInt() and 0xFF)
                val components = data[i + 9].toInt() and 0xFF
                return if (width > 0 && height > 0 && components in setOf(1, 3, 4)) JpegInfo(width, height, components) else null
            }
            i += 2 + length
        }
        return null
    }

    /**
     * Writes [pages] (JPEG bytes, already validated with [readJpegInfo]) as one PDF to [out].
     */
    fun write(pages: List<Pair<ByteArray, JpegInfo>>, out: OutputStream) {
        // Streams straight to [out] (pages can be large) while counting bytes for the xref table.
        val buffer = CountingStream(java.io.BufferedOutputStream(out, 64 * 1024))
        val offsets = ArrayList<Int>()
        fun ascii(s: String) = buffer.write(s.toByteArray(Charsets.ISO_8859_1))
        fun startObject(): Int {
            offsets += buffer.count
            val id = offsets.size
            ascii("$id 0 obj\n")
            return id
        }
        fun num(v: Double): String = String.format(java.util.Locale.US, "%.2f", v)

        ascii("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n")
        // Object 1 = catalog, 2 = page tree; each page then uses 3 objects (page, contents, image).
        val pageIds = pages.indices.map { 3 + it * 3 }

        startObject()
        ascii("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        startObject()
        ascii("<< /Type /Pages /Count ${pages.size} /Kids [${pageIds.joinToString(" ") { "$it 0 R" }}] >>\nendobj\n")

        pages.forEachIndexed { index, (bytes, info) ->
            val pageId = pageIds[index]
            val width = PAGE_WIDTH
            val height = (PAGE_WIDTH * info.height / info.width).coerceAtLeast(1.0)
            val content = "q ${num(width)} 0 0 ${num(height)} 0 0 cm /Im0 Do Q\n".toByteArray(Charsets.ISO_8859_1)
            val colorSpace = when (info.components) { 1 -> "/DeviceGray"; 4 -> "/DeviceCMYK"; else -> "/DeviceRGB" }
            // Adobe-style CMYK JPEGs are stored inverted.
            val decode = if (info.components == 4) " /Decode [1 0 1 0 1 0 1 0]" else ""

            startObject()
            ascii("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${num(width)} ${num(height)}] " +
                "/Resources << /XObject << /Im0 ${pageId + 2} 0 R >> >> /Contents ${pageId + 1} 0 R >>\nendobj\n")
            startObject()
            ascii("<< /Length ${content.size} >>\nstream\n")
            buffer.write(content)
            ascii("\nendstream\nendobj\n")
            startObject()
            ascii("<< /Type /XObject /Subtype /Image /Width ${info.width} /Height ${info.height} " +
                "/ColorSpace $colorSpace /BitsPerComponent 8$decode /Filter /DCTDecode /Length ${bytes.size} >>\nstream\n")
            buffer.write(bytes)
            ascii("\nendstream\nendobj\n")
        }

        val xref = buffer.count
        ascii("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { ascii(String.format(java.util.Locale.US, "%010d 00000 n \n", it)) }
        ascii("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        buffer.flush()
    }

    private class CountingStream(private val out: OutputStream) : OutputStream() {
        var count = 0
            private set
        override fun write(b: Int) { out.write(b); count++ }
        override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); count += len }
        override fun flush() = out.flush()
    }

    /**
     * Builds a PDF from page image files. Pages that are not embeddable JPEGs are passed to
     * [reencode], which returns high-quality JPEG bytes for them (or null to skip the page).
     * Returns the number of pages written.
     */
    fun writeFiles(files: List<File>, target: File, reencode: (File) -> ByteArray?): Int {
        val pages = files.mapNotNull { file ->
            val raw = runCatching { file.readBytes() }.getOrNull()
            val info = raw?.let { readJpegInfo(it) }
            if (raw != null && info != null) raw to info
            else reencode(file)?.let { bytes -> readJpegInfo(bytes)?.let { bytes to it } }
        }
        if (pages.isEmpty()) return 0
        val temp = File(target.parentFile, target.name + ".tmp")
        temp.outputStream().use { write(pages, it) }
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
        return pages.size
    }
}
