package com.trader.salesmanager.util.pdf.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import androidx.core.graphics.withClip
import androidx.core.graphics.withRotation
import androidx.core.graphics.withTranslation
import com.trader.salesmanager.util.pdf.design.PdfTextStyle
import kotlin.math.min

private class AndroidPdfImage(val bitmap: Bitmap) : PdfImage {
    override val width get() = bitmap.width
    override val height get() = bitmap.height
}

/** The bitmap must stay valid until the document is written. */
fun Bitmap.asPdfImage(): PdfImage = AndroidPdfImage(this)

private class AndroidPdfTextLayout(val layout: StaticLayout) : PdfTextLayout {
    override val height get() = layout.height
}

/** Measures with [StaticLayout]. */
class AndroidPdfTextMeasurer : PdfTextMeasurer {
    private val painter = PdfTextPainter()

    override fun layout(
        text: String, width: Float, style: PdfTextStyle, color: Int, alignment: PdfAlignment, maxLines: Int
    ): PdfTextLayout {
        val platformAlignment = when (alignment) {
            PdfAlignment.START -> Layout.Alignment.ALIGN_NORMAL
            PdfAlignment.CENTER -> Layout.Alignment.ALIGN_CENTER
            PdfAlignment.END -> Layout.Alignment.ALIGN_OPPOSITE
        }
        return AndroidPdfTextLayout(painter.layout(text, width, style, color, platformAlignment, maxLines))
    }

    override fun width(text: String, style: PdfTextStyle): Float = painter.paint(style, 0).measureText(text)
}

/** Draws on any Android canvas: a PdfDocument page or a bitmap. */
class AndroidPdfCanvas(private val canvas: Canvas) : PdfCanvas {
    private val paints = PdfPaints()

    private fun PdfPaint.platform() = strokeWidth?.let { paints.stroke(color, it) } ?: paints.fill(color)

    override fun drawColor(color: Int) = canvas.drawColor(color)

    override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: PdfPaint) =
        canvas.drawRect(left, top, right, bottom, paint.platform())

    override fun drawRoundRect(left: Float, top: Float, right: Float, bottom: Float, radius: Float, paint: PdfPaint) =
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint.platform())

    override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: PdfPaint) =
        canvas.drawCircle(cx, cy, radius, paint.platform())

    override fun drawLine(x1: Float, y1: Float, x2: Float, y2: Float, paint: PdfPaint) =
        canvas.drawLine(x1, y1, x2, y2, paint.platform())

    override fun drawCircleImage(image: PdfImage, cx: Float, cy: Float, radius: Float, clipRadius: Float) {
        val side = min(image.width, image.height)
        val source = Rect((image.width - side) / 2, (image.height - side) / 2, (image.width + side) / 2, (image.height + side) / 2)
        canvas.withClip(Path().apply { addCircle(cx, cy, clipRadius, Path.Direction.CW) }) {
            drawBitmap((image as AndroidPdfImage).bitmap, source, RectF(cx - radius, cy - radius, cx + radius, cy + radius), null)
        }
    }

    override fun drawText(layout: PdfTextLayout, left: Float, top: Float) =
        canvas.withTranslation(left, top) { (layout as AndroidPdfTextLayout).layout.draw(this) }

    override fun rotated(degrees: Float, px: Float, py: Float, draw: (PdfCanvas) -> Unit) =
        canvas.withRotation(degrees, px, py) { draw(this@AndroidPdfCanvas) }
}
