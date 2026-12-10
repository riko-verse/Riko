package com.rikodev.business.book.android.core.hardware.printer

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.rikodev.business.book.android.R
import com.rikodev.business.book.android.core.common.Money
import com.rikodev.business.book.android.core.common.Qty
import com.rikodev.business.book.android.core.common.TimeFmt
import com.rikodev.business.book.android.core.security.SecretVault
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class ReceiptLineItem(
    val name: String,
    val qty: Double,
    val unitPricePoisha: Long,
    val lineTotalPoisha: Long,
)

data class ReceiptDocument(
    val shopName: String,
    val shopPhone: String,
    val shopAddress: String,
    val documentNumber: String,
    val createdAtMs: Long,
    val customerName: String,
    val customerPhone: String,
    val customerAddress: String = "",
    val items: List<ReceiptLineItem>,
    val subtotalPoisha: Long,
    val discountPoisha: Long = 0,
    val totalPoisha: Long,
    val paidPoisha: Long,
    val dueOrCodPoisha: Long,
    val isCourierSlip: Boolean = false,
    /** Steadfast consignment_id or tracking_code rendered as crisp QR + Code-128 barcode. */
    val consignmentOrQrPayload: String? = null,
    /** Free plan includes subtle watermark; Premium/RikoOwner prints clean shop branding (spec §8). */
    val showFreeWatermark: Boolean = true,
)

data class PairedPrinterInfo(
    val name: String,
    val macAddress: String,
)

/**
 * Pure ESC/POS Raster Bit Image (`GS v 0`) encoder (spec §5.5).
 * 58mm printers = 384 dots wide (48 bytes/row); 80mm printers = 576 dots wide (72 bytes/row).
 * Slices tall receipts into 256-row bands so budget printer buffers never overflow.
 */
object EscPosRasterEncoder {
    const val WIDTH_58MM_PX = 384
    const val WIDTH_80MM_PX = 576
    private const val BAND_HEIGHT = 256

    fun widthPxForPaper(mm: Int): Int = if (mm == 80) WIDTH_80MM_PX else WIDTH_58MM_PX

    fun encodeBitmapToGsV0(bitmap: Bitmap): ByteArray {
        val width = bitmap.width
        val height = bitmap.height
        val widthBytes = (width + 7) / 8
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        // Floyd-Steinberg 1-bit dithering for crisp Bangla glyph edges & QR codes
        val lum = FloatArray(width * height) { idx ->
            val c = pixels[idx]
            val a = (c ushr 24) and 0xFF
            if (a < 128) 255f
            else {
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                0.299f * r + 0.587f * g + 0.114f * b
            }
        }
        for (y in 0 until height) {
            for (x in 0 until width) {
                val i = y * width + x
                val oldVal = lum[i]
                val newVal = if (oldVal < 140f) 0f else 255f
                lum[i] = newVal
                val err = oldVal - newVal
                if (x + 1 < width) lum[i + 1] += err * (7f / 16f)
                if (y + 1 < height) {
                    if (x > 0) lum[(y + 1) * width + (x - 1)] += err * (3f / 16f)
                    lum[(y + 1) * width + x] += err * (5f / 16f)
                    if (x + 1 < width) lum[(y + 1) * width + (x + 1)] += err * (1f / 16f)
                }
            }
        }

        val out = ByteArrayOutputStream()
        // ESC @ (Initialize printer)
        out.write(byteArrayOf(0x1B, 0x40))
        // ESC a 1 (Center alignment)
        out.write(byteArrayOf(0x1B, 0x61, 0x01))

        var yStart = 0
        while (yStart < height) {
            val sliceH = (height - yStart).coerceAtMost(BAND_HEIGHT)
            // GS v 0 m xL xH yL yH d1..dk
            out.write(
                byteArrayOf(
                    0x1D,
                    0x76,
                    0x30,
                    0x00,
                    (widthBytes and 0xFF).toByte(),
                    ((widthBytes ushr 8) and 0xFF).toByte(),
                    (sliceH and 0xFF).toByte(),
                    ((sliceH ushr 8) and 0xFF).toByte(),
                ),
            )
            for (y in yStart until (yStart + sliceH)) {
                for (bx in 0 until widthBytes) {
                    var byteVal = 0
                    for (bit in 0 until 8) {
                        val px = bx * 8 + bit
                        if (px < width && lum[y * width + px] < 128f) {
                            byteVal = byteVal or (1 shl (7 - bit))
                        }
                    }
                    out.write(byteVal)
                }
            }
            yStart += sliceH
        }

        // Feed 4 lines (ESC d 4) + Partial Cut (GS V 66 0)
        out.write(byteArrayOf(0x1B, 0x64, 0x04))
        out.write(byteArrayOf(0x1D, 0x56, 0x42, 0x00))
        return out.toByteArray()
    }
}

/**
 * Renders a complete Bangla-safe receipt or Steadfast packing slip onto an Android [Bitmap]
 * using our bundled Hind Siliguri & Inter fonts + ZXing QR code (spec §5.5).
 */
@Singleton
class ReceiptBitmapRenderer @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun render(doc: ReceiptDocument, paperMm: Int = 58): Bitmap {
        val widthPx = EscPosRasterEncoder.widthPxForPaper(paperMm)
        val pad = if (paperMm == 80) 24f else 14f
        val contentWidth = (widthPx - pad * 2).toInt()

        val banglaRegular = runCatching { ResourcesCompat.getFont(context, R.font.hind_siliguri_regular) }.getOrNull() ?: Typeface.SANS_SERIF
        val banglaBold = runCatching { ResourcesCompat.getFont(context, R.font.hind_siliguri_bold) }.getOrNull() ?: Typeface.DEFAULT_BOLD
        val numericBold = runCatching { ResourcesCompat.getFont(context, R.font.inter_semibold) }.getOrNull() ?: Typeface.MONOSPACE

        val titleSize = if (paperMm == 80) 32f else 25f
        val bodySize = if (paperMm == 80) 22f else 18f
        val smallSize = if (paperMm == 80) 19f else 15f

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = banglaBold
            textSize = titleSize
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = banglaRegular
            textSize = bodySize
        }
        val boldBodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = banglaBold
            textSize = bodySize
        }
        val numPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = numericBold
            textSize = bodySize
        }
        val smallPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = banglaRegular
            textSize = smallSize
        }
        val dashPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 2f
            pathEffect = DashPathEffect(floatArrayOf(6f, 4f), 0f)
        }

        // Two-pass draw: first record draw ops & compute exact height, then allocate Bitmap & draw.
        val ops = mutableListOf<(Canvas) -> Unit>()
        var y = 16f

        fun addCenteredText(text: String, paint: TextPaint) {
            if (text.isBlank()) return
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .build()
            val top = y
            ops += { canvas ->
                canvas.save()
                canvas.translate(pad, top)
                layout.draw(canvas)
                canvas.restore()
            }
            y += layout.height + 4f
        }

        fun addLeftText(text: String, paint: TextPaint) {
            if (text.isBlank()) return
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .build()
            val top = y
            ops += { canvas ->
                canvas.save()
                canvas.translate(pad, top)
                layout.draw(canvas)
                canvas.restore()
            }
            y += layout.height + 4f
        }

        fun addKeyValue(left: String, right: String, leftPaint: TextPaint = bodyPaint, rightPaint: TextPaint = numPaint) {
            val rightW = rightPaint.measureText(right).toInt() + 8
            val leftMaxW = (contentWidth - rightW).coerceAtLeast(80)
            val leftLayout = StaticLayout.Builder.obtain(left, 0, left.length, leftPaint, leftMaxW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .build()
            val top = y
            ops += { canvas ->
                canvas.save()
                canvas.translate(pad, top)
                leftLayout.draw(canvas)
                canvas.restore()
                val rx = widthPx - pad - rightPaint.measureText(right)
                canvas.drawText(right, rx, top - rightPaint.ascent(), rightPaint)
            }
            y += maxOf(leftLayout.height.toFloat(), rightPaint.descent() - rightPaint.ascent()) + 5f
        }

        fun addDivider() {
            y += 6f
            val lineY = y
            ops += { canvas -> canvas.drawLine(pad, lineY, widthPx - pad, lineY, dashPaint) }
            y += 10f
        }

        // Header
        addCenteredText(doc.shopName.ifBlank { "হিসাব বুক" }, titlePaint)
        if (doc.shopPhone.isNotBlank()) addCenteredText(doc.shopPhone, smallPaint)
        if (doc.shopAddress.isNotBlank()) addCenteredText(doc.shopAddress, smallPaint)
        addDivider()

        // Metadata
        addKeyValue(
            left = if (doc.isCourierSlip) "কুরিয়ার ইনভয়েস" else "মেমো নং",
            right = "#${doc.documentNumber}",
            leftPaint = boldBodyPaint,
        )
        addLeftText("তারিখ: ${TimeFmt.dateTime(doc.createdAtMs)}", smallPaint)
        if (doc.customerName.isNotBlank()) addLeftText("ক্রেতা: ${doc.customerName}", boldBodyPaint)
        if (doc.customerPhone.isNotBlank()) addLeftText("মোবাইল: ${doc.customerPhone}", bodyPaint)
        if (doc.customerAddress.isNotBlank()) addLeftText("ঠিকানা: ${doc.customerAddress}", smallPaint)
        addDivider()

        // Line Items
        doc.items.forEach { item ->
            val label = "${item.name} (${Qty.format(item.qty)} × ${Money.plain(item.unitPricePoisha)})"
            addKeyValue(label, Money.format(item.lineTotalPoisha))
        }
        addDivider()

        // Totals
        addKeyValue("সাবটোটাল", Money.format(doc.subtotalPoisha))
        if (doc.discountPoisha > 0) {
            addKeyValue("ডিসকাউন্ট", "-${Money.format(doc.discountPoisha)}")
        }
        addKeyValue("মোট বিল", Money.format(doc.totalPoisha), boldBodyPaint, numPaint)
        addKeyValue(if (doc.isCourierSlip) "অ্যাডভান্স" else "জমা", Money.format(doc.paidPoisha))
        addKeyValue(
            if (doc.isCourierSlip) "COD পাওনা" else "বাকি",
            Money.format(doc.dueOrCodPoisha),
            boldBodyPaint,
            numPaint,
        )

        // QR Code for Steadfast Consignment / Tracking
        val qrContent = doc.consignmentOrQrPayload?.takeIf { it.isNotBlank() }
        if (qrContent != null) {
            addDivider()
            val qrSize = if (paperMm == 80) 200 else 160
            val qrBitmap = generateQrBitmap(qrContent, qrSize)
            if (qrBitmap != null) {
                val top = y + 4f
                val left = (widthPx - qrSize) / 2f
                ops += { canvas -> canvas.drawBitmap(qrBitmap, left, top, null) }
                y += qrSize + 8f
            }
            addCenteredText("CID / ট্র্যাকিং: $qrContent", smallPaint)
        }

        addDivider()
        if (doc.showFreeWatermark) {
            addCenteredText("ধন্যবাদ • Hisab Book দ্বারা প্রস্তুত", smallPaint)
        } else {
            addCenteredText("ধন্যবাদ, আবার আসবেন!", smallPaint)
        }
        y += 20f

        val finalHeight = y.toInt().coerceAtLeast(120)
        val bitmap = Bitmap.createBitmap(widthPx, finalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        ops.forEach { it(canvas) }
        return bitmap
    }

    fun generateQrBitmap(content: String, sizePx: Int): Bitmap? = runCatching {
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 1,
        )
        val matrix = MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx) { idx ->
            val x = idx % sizePx
            val y = idx / sizePx
            if (matrix.get(x, y)) Color.BLACK else Color.WHITE
        }
        Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        }
    }.getOrNull()
}

/**
 * Bluetooth Classic (`BluetoothSocket` SPP) ESC/POS printer driver (spec §5.5).
 */
@Singleton
class ThermalPrinterDriver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val renderer: ReceiptBitmapRenderer,
    private val vault: SecretVault,
) {
    fun hasBluetoothPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @Suppress("MissingPermission")
    fun listPairedPrinters(): List<PairedPrinterInfo> {
        if (!hasBluetoothPermission()) return emptyList()
        val mgr = context.getSystemService(BluetoothManager::class.java) ?: return emptyList()
        val adapter = mgr.adapter ?: return emptyList()
        return runCatching {
            adapter.bondedDevices.orEmpty().map { dev ->
                PairedPrinterInfo(
                    name = dev.name ?: "Bluetooth Printer",
                    macAddress = dev.address,
                )
            }
        }.getOrDefault(emptyList())
    }

    @Suppress("MissingPermission")
    suspend fun printReceipt(doc: ReceiptDocument, overrideMac: String? = null): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!hasBluetoothPermission()) {
                    throw SecurityException("Bluetooth Connect permission required")
                }
                val mac = (overrideMac ?: vault.preferredPrinterMac).trim()
                if (mac.isEmpty()) {
                    throw IllegalStateException("No Bluetooth thermal printer selected")
                }
                val mgr = context.getSystemService(BluetoothManager::class.java)
                    ?: throw IllegalStateException("Bluetooth unavailable")
                val adapter = mgr.adapter ?: throw IllegalStateException("Bluetooth adapter off")
                val device: BluetoothDevice = adapter.getRemoteDevice(mac)

                val bitmap = renderer.render(doc, vault.printerPaperWidthMm)
                val payload = EscPosRasterEncoder.encodeBitmapToGsV0(bitmap)

                val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
                socket.use { sock ->
                    runCatching { adapter.cancelDiscovery() }
                    sock.connect()
                    sock.outputStream.write(payload)
                    sock.outputStream.flush()
                }
            }
        }

    private companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
