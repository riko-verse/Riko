package com.rikodev.business.book.android.core.hardware.pdf

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.rikodev.business.book.android.core.hardware.printer.ReceiptBitmapRenderer
import com.rikodev.business.book.android.core.hardware.printer.ReceiptDocument
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Generates crisp Bangla-safe PDF Memos & Steadfast Packing Slips via Android [PdfDocument]
 * for 1-tap sharing over WhatsApp or saving locally (spec §5.5).
 */
@Singleton
class ReceiptPdfGenerator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bitmapRenderer: ReceiptBitmapRenderer,
) {
    suspend fun generatePdfFile(doc: ReceiptDocument): File = withContext(Dispatchers.IO) {
        val bitmap = bitmapRenderer.render(doc, paperMm = 80)
        val pdf = PdfDocument()
        try {
            val margin = 24
            val pageW = bitmap.width + margin * 2
            val pageH = bitmap.height + margin * 2
            val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, 1).create()
            val page = pdf.startPage(pageInfo)
            page.canvas.drawBitmap(
                bitmap,
                null,
                Rect(margin, margin, margin + bitmap.width, margin + bitmap.height),
                Paint(Paint.FILTER_BITMAP_FLAG),
            )
            pdf.finishPage(page)

            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safeName = doc.documentNumber.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val outFile = File(exportDir, "HisabBook_$safeName.pdf")
            FileOutputStream(outFile).use { fos -> pdf.writeTo(fos) }
            outFile
        } finally {
            pdf.close()
        }
    }

    suspend fun buildSharePdfIntent(doc: ReceiptDocument): Intent {
        val file = generatePdfFile(doc)
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Memo #${doc.documentNumber}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
