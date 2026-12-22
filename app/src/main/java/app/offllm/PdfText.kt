package app.offllm

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.IOException

internal fun extractPdfText(bytes: ByteArray, context: Context): String {
    PDFBoxResourceLoader.init(context.applicationContext)
    PDDocument.load(bytes).use { doc ->
        if (doc.numberOfPages > 250) throw IOException("PDF exceeds 250 pages; split it first.")
        if (doc.isEncrypted) throw IOException("Encrypted PDFs are not supported.")
        val out = StringBuilder()
        val stripper = PDFTextStripper()
        stripper.sortByPosition = true
        for (page in 1..doc.numberOfPages) {
            stripper.startPage = page
            stripper.endPage = page
            val text = stripper.getText(doc).trim()
            if (text.isNotEmpty()) {
                if (out.length + text.length > VaultLimits.MAX_DOCUMENT_BYTES) throw IOException("Extracted PDF exceeds 2 MB.")
                out.append("# Page ").append(page).append('\n').append(text).append("\n\n")
            }
        }
        if (out.isBlank()) throw IOException("No extractable PDF text. Scanned pages require OCR (not included).")
        return out.toString()
    }
}
