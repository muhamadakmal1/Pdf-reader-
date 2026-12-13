package com.example.pdfreader.pdf.annotation

import android.graphics.BitmapFactory
import android.graphics.Color
import com.example.pdfreader.domain.model.EditorToolType
import com.example.pdfreader.domain.model.PdfAnnotationOp
import com.example.pdfreader.utils.AppLogger
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Genuine PDF editing engine that writes vector drawings, highlights, underlines,
 * strikethroughs, text, sticky note annotations, shapes, signatures, images, date stamps,
 * page numbers, watermarks, and page crop boxes directly into PDF content streams via PDFBox.
 */
class PdfEditingEngine {

    suspend fun applyEditsAndSave(
        sourceFile: File,
        destinationFile: File,
        operations: List<PdfAnnotationOp>,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        val tempOut = File(destinationFile.parentFile ?: sourceFile.parentFile, "${destinationFile.name}.edit.tmp")
        try {
            val doc = if (password != null) PDDocument.load(sourceFile, password) else PDDocument.load(sourceFile)
            doc.use { pd ->
                if (pd.isEncrypted) {
                    pd.isAllSecurityToBeRemoved = true
                }
                val pageCount = pd.numberOfPages
                val expandedOps = mutableMapOf<Int, MutableList<PdfAnnotationOp>>()

                for (op in operations) {
                    if (op.toolType == EditorToolType.NONE || op.toolType == EditorToolType.ERASER) continue
                    if (op.applyToAllPages) {
                        for (p in 0 until pageCount) {
                            expandedOps.getOrPut(p) { mutableListOf() }.add(op.copy(pageIndex = p))
                        }
                    } else if (op.pageIndex in 0 until pageCount) {
                        expandedOps.getOrPut(op.pageIndex) { mutableListOf() }.add(op)
                    }
                }

                for ((pageIndex, pageOps) in expandedOps) {
                    currentCoroutineContext().ensureActive()
                    val page = pd.getPage(pageIndex)
                    applyPageOperations(pd, page, pageIndex, pageCount, pageOps)
                }

                currentCoroutineContext().ensureActive()
                pd.save(tempOut)
            }

            if (destinationFile.exists()) {
                destinationFile.delete()
            }
            if (!tempOut.renameTo(destinationFile)) {
                tempOut.copyTo(destinationFile, overwrite = true)
                tempOut.delete()
            }
            Result.success(destinationFile)
        } catch (ce: CancellationException) {
            if (tempOut.exists()) tempOut.delete()
            throw ce
        } catch (e: Throwable) {
            if (tempOut.exists()) tempOut.delete()
            AppLogger.e("PdfEditingEngine", "Failed saving PDF edits", e)
            Result.failure(e)
        }
    }

    private fun applyPageOperations(
        doc: PDDocument,
        page: PDPage,
        pageIndex: Int,
        totalPages: Int,
        ops: List<PdfAnnotationOp>
    ) {
        val cropOps = ops.filter { it.toolType == EditorToolType.CROP }
        val drawOps = ops.filter { it.toolType != EditorToolType.CROP }

        val box = page.cropBox ?: page.mediaBox
        val pageW = box.width
        val pageH = box.height
        val originX = box.lowerLeftX
        val topY = box.upperRightY

        fun toPdfX(nx: Float): Float = originX + nx.coerceIn(0f, 1f) * pageW
        fun toPdfY(ny: Float): Float = topY - ny.coerceIn(0f, 1f) * pageH

        if (drawOps.isNotEmpty()) {
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                for (op in drawOps) {
                    val argb = op.colorArgb.toInt()
                    val r = ((argb ushr 16) and 0xFF) / 255f
                    val g = ((argb ushr 8) and 0xFF) / 255f
                    val b = (argb and 0xFF) / 255f

                    when (op.toolType) {
                        EditorToolType.PEN, EditorToolType.PENCIL, EditorToolType.SIGNATURE -> {
                            if (op.points.size >= 2) {
                                cs.saveGraphicsState()
                                val gs = PDExtendedGraphicsState().apply {
                                    val alpha = if (op.toolType == EditorToolType.PENCIL) 0.65f else op.alpha
                                    strokingAlphaConstant = alpha.coerceIn(0.1f, 1f)
                                }
                                cs.setGraphicsStateParameters(gs)
                                cs.setStrokingColor(r, g, b)
                                cs.setLineWidth(op.strokeWidth.coerceIn(0.8f, 24f))
                                cs.setLineCapStyle(1)
                                cs.setLineJoinStyle(1)
                                cs.moveTo(toPdfX(op.points.first().x), toPdfY(op.points.first().y))
                                for (i in 1 until op.points.size) {
                                    cs.lineTo(toPdfX(op.points[i].x), toPdfY(op.points[i].y))
                                }
                                cs.stroke()
                                cs.restoreGraphicsState()
                            }
                        }

                        EditorToolType.HIGHLIGHT -> {
                            cs.saveGraphicsState()
                            val gs = PDExtendedGraphicsState().apply {
                                nonStrokingAlphaConstant = 0.35f
                                strokingAlphaConstant = 0.35f
                            }
                            cs.setGraphicsStateParameters(gs)
                            if (op.points.size >= 2) {
                                cs.setStrokingColor(r, g, b)
                                cs.setLineWidth((op.strokeWidth * 3.2f).coerceIn(8f, 36f))
                                cs.setLineCapStyle(0)
                                cs.moveTo(toPdfX(op.points.first().x), toPdfY(op.points.first().y))
                                for (i in 1 until op.points.size) {
                                    cs.lineTo(toPdfX(op.points[i].x), toPdfY(op.points[i].y))
                                }
                                cs.stroke()
                            } else {
                                val x1 = min(toPdfX(op.startX), toPdfX(op.endX))
                                val y1 = min(toPdfY(op.startY), toPdfY(op.endY))
                                val w = kotlin.math.abs(toPdfX(op.endX) - toPdfX(op.startX)).coerceAtLeast(18f)
                                val h = kotlin.math.abs(toPdfY(op.endY) - toPdfY(op.startY)).coerceAtLeast(12f)
                                cs.setNonStrokingColor(r, g, b)
                                cs.addRect(x1, y1, w, h)
                                cs.fill()
                            }
                            cs.restoreGraphicsState()
                        }

                        EditorToolType.UNDERLINE, EditorToolType.STRIKETHROUGH -> {
                            cs.saveGraphicsState()
                            cs.setStrokingColor(r, g, b)
                            cs.setLineWidth(op.strokeWidth.coerceIn(1.2f, 6f))
                            val startPt = op.points.firstOrNull()
                            val endPt = op.points.lastOrNull()
                            val x1 = toPdfX(startPt?.x ?: op.startX)
                            val x2 = toPdfX(endPt?.x ?: op.endX)
                            val y = toPdfY(startPt?.y ?: op.startY)
                            cs.moveTo(x1, y)
                            cs.lineTo(x2, y)
                            cs.stroke()
                            cs.restoreGraphicsState()
                        }

                        EditorToolType.TEXT_BOX, EditorToolType.DATE_STAMP -> {
                            val safeText = sanitizePdfText(op.text)
                            if (safeText.isNotEmpty()) {
                                cs.saveGraphicsState()
                                cs.setNonStrokingColor(r, g, b)
                                val fontSize = op.fontSizeSp.coerceIn(8f, 48f)
                                val lines = safeText.split("\n")
                                var curY = toPdfY(op.startY)
                                val startX = toPdfX(op.startX)
                                for (line in lines) {
                                    cs.beginText()
                                    cs.setFont(PDType1Font.HELVETICA_BOLD, fontSize)
                                    cs.newLineAtOffset(startX, curY)
                                    cs.showText(line)
                                    cs.endText()
                                    curY -= fontSize * 1.25f
                                }
                                cs.restoreGraphicsState()
                            }
                        }

                        EditorToolType.PAGE_NUMBERS -> {
                            val label = sanitizePdfText(
                                op.text.ifBlank { "Page ${pageIndex + 1} of $totalPages" }
                                    .replace("{page}", "${pageIndex + 1}")
                                    .replace("{total}", "$totalPages")
                            )
                            cs.saveGraphicsState()
                            cs.setNonStrokingColor(r, g, b)
                            val fontSize = op.fontSizeSp.coerceIn(8f, 24f)
                            val textWidth = PDType1Font.HELVETICA.getStringWidth(label) / 1000f * fontSize
                            val x = originX + (pageW - textWidth) / 2f
                            val y = box.lowerLeftY + 22f
                            cs.beginText()
                            cs.setFont(PDType1Font.HELVETICA, fontSize)
                            cs.newLineAtOffset(x, y)
                            cs.showText(label)
                            cs.endText()
                            cs.restoreGraphicsState()
                        }

                        EditorToolType.WATERMARK -> {
                            val label = sanitizePdfText(op.text.ifBlank { "CONFIDENTIAL" })
                            cs.saveGraphicsState()
                            val gs = PDExtendedGraphicsState().apply {
                                nonStrokingAlphaConstant = op.alpha.coerceIn(0.08f, 0.5f)
                            }
                            cs.setGraphicsStateParameters(gs)
                            cs.setNonStrokingColor(r, g, b)
                            val fontSize = op.fontSizeSp.coerceIn(18f, 72f)
                            val textWidth = PDType1Font.HELVETICA_BOLD.getStringWidth(label) / 1000f * fontSize
                            val cx = originX + pageW / 2f
                            val cy = box.lowerLeftY + pageH / 2f
                            val rad = Math.toRadians(45.0)
                            val m = Matrix.getTranslateInstance(cx, cy)
                            m.concatenate(Matrix.getRotateInstance(rad, 0f, 0f))
                            m.concatenate(Matrix.getTranslateInstance(-textWidth / 2f, -fontSize / 3f))
                            cs.beginText()
                            cs.setFont(PDType1Font.HELVETICA_BOLD, fontSize)
                            cs.setTextMatrix(m)
                            cs.showText(label)
                            cs.endText()
                            cs.restoreGraphicsState()
                        }

                        EditorToolType.STICKY_NOTE -> {
                            val noteText = sanitizePdfText(op.text.ifBlank { "Note" })
                            val px = toPdfX(op.startX)
                            val py = toPdfY(op.startY)
                            // 1) Real PDF sticky note annotation object
                            val annotation = PDAnnotationText().apply {
                                rectangle = PDRectangle(px, py - 24f, 24f, 24f)
                                contents = noteText
                                titlePopup = "PDF Zenith Note"
                                name = PDAnnotationText.NAME_NOTE
                                color = PDColor(floatArrayOf(r, g, b), PDDeviceRGB.INSTANCE)
                            }
                            page.annotations.add(annotation)
                            // 2) Visible badge so all viewers display the sticky note cleanly
                            cs.saveGraphicsState()
                            cs.setNonStrokingColor(r, g, b)
                            cs.addRect(px, py - 20f, 20f, 20f)
                            cs.fill()
                            cs.setStrokingColor(80f / 255f, 60f / 255f, 0f)
                            cs.setLineWidth(1f)
                            cs.addRect(px, py - 20f, 20f, 20f)
                            cs.stroke()
                            cs.restoreGraphicsState()
                        }

                        EditorToolType.SHAPE_RECT -> {
                            cs.saveGraphicsState()
                            cs.setStrokingColor(r, g, b)
                            cs.setLineWidth(op.strokeWidth.coerceIn(1f, 12f))
                            val x1 = min(toPdfX(op.startX), toPdfX(op.endX))
                            val y1 = min(toPdfY(op.startY), toPdfY(op.endY))
                            val w = kotlin.math.abs(toPdfX(op.endX) - toPdfX(op.startX)).coerceAtLeast(8f)
                            val h = kotlin.math.abs(toPdfY(op.endY) - toPdfY(op.startY)).coerceAtLeast(8f)
                            cs.addRect(x1, y1, w, h)
                            cs.stroke()
                            cs.restoreGraphicsState()
                        }

                        EditorToolType.SHAPE_CIRCLE -> {
                            cs.saveGraphicsState()
                            cs.setStrokingColor(r, g, b)
                            cs.setLineWidth(op.strokeWidth.coerceIn(1f, 12f))
                            val x1 = toPdfX(op.startX)
                            val y1 = toPdfY(op.startY)
                            val x2 = toPdfX(op.endX)
                            val y2 = toPdfY(op.endY)
                            val cx = (x1 + x2) / 2f
                            val cy = (y1 + y2) / 2f
                            val rx = (kotlin.math.abs(x2 - x1) / 2f).coerceAtLeast(6f)
                            val ry = (kotlin.math.abs(y2 - y1) / 2f).coerceAtLeast(6f)
                            val k = 0.55228475f
                            cs.moveTo(cx + rx, cy)
                            cs.curveTo(cx + rx, cy + ry * k, cx + rx * k, cy + ry, cx, cy + ry)
                            cs.curveTo(cx - rx * k, cy + ry, cx - rx, cy + ry * k, cx - rx, cy)
                            cs.curveTo(cx - rx, cy - ry * k, cx - rx * k, cy - ry, cx, cy - ry)
                            cs.curveTo(cx + rx * k, cy - ry, cx + rx, cy - ry * k, cx + rx, cy)
                            cs.closePath()
                            cs.stroke()
                            cs.restoreGraphicsState()
                        }

                        EditorToolType.SHAPE_LINE, EditorToolType.SHAPE_ARROW -> {
                            cs.saveGraphicsState()
                            cs.setStrokingColor(r, g, b)
                            cs.setLineWidth(op.strokeWidth.coerceIn(1f, 12f))
                            val x1 = toPdfX(op.startX)
                            val y1 = toPdfY(op.startY)
                            val x2 = toPdfX(op.endX)
                            val y2 = toPdfY(op.endY)
                            cs.moveTo(x1, y1)
                            cs.lineTo(x2, y2)
                            if (op.toolType == EditorToolType.SHAPE_ARROW) {
                                val angle = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
                                val headLen = (op.strokeWidth * 4.5f).coerceIn(10f, 24f)
                                val a1 = angle - Math.toRadians(150.0)
                                val a2 = angle + Math.toRadians(150.0)
                                cs.moveTo(x2, y2)
                                cs.lineTo(x2 + (headLen * cos(a1)).toFloat(), y2 + (headLen * sin(a1)).toFloat())
                                cs.moveTo(x2, y2)
                                cs.lineTo(x2 + (headLen * cos(a2)).toFloat(), y2 + (headLen * sin(a2)).toFloat())
                            }
                            cs.stroke()
                            cs.restoreGraphicsState()
                        }

                        EditorToolType.IMAGE -> {
                            val imgPath = op.imagePath
                            if (!imgPath.isNullOrBlank()) {
                                val imgFile = File(imgPath)
                                if (imgFile.exists()) {
                                    val bmp = BitmapFactory.decodeFile(imgFile.absolutePath)
                                    if (bmp != null) {
                                        val pdImg = if (imgPath.endsWith(".png", true)) {
                                            LosslessFactory.createFromImage(doc, bmp)
                                        } else {
                                            JPEGFactory.createFromImage(doc, bmp, 0.88f)
                                        }
                                        val x1 = min(toPdfX(op.startX), toPdfX(op.endX))
                                        val y1 = min(toPdfY(op.startY), toPdfY(op.endY))
                                        val w = kotlin.math.abs(toPdfX(op.endX) - toPdfX(op.startX)).coerceAtLeast(60f)
                                        val h = kotlin.math.abs(toPdfY(op.endY) - toPdfY(op.startY)).coerceAtLeast(60f)
                                        cs.drawImage(pdImg, x1, y1, w, h)
                                        bmp.recycle()
                                    }
                                }
                            }
                        }

                        else -> Unit
                    }
                }
            }
        }

        // Apply latest crop box if present
        cropOps.lastOrNull()?.let { crop ->
            val left = toPdfX(min(crop.startX, crop.endX))
            val right = toPdfX(kotlin.math.max(crop.startX, crop.endX))
            val bottom = min(toPdfY(crop.startY), toPdfY(crop.endY))
            val top = kotlin.math.max(toPdfY(crop.startY), toPdfY(crop.endY))
            if (right - left > 40f && top - bottom > 40f) {
                page.cropBox = PDRectangle(left, bottom, right - left, top - bottom)
            }
        }
    }

    private fun sanitizePdfText(raw: String): String {
        return raw.map { ch ->
            when {
                ch == '\n' -> '\n'
                ch.code in 32..126 -> ch
                ch == '—' || ch == '–' -> '-'
                ch == '’' || ch == '‘' -> '\''
                ch == '“' || ch == '”' -> '"'
                ch == '•' -> '*'
                else -> ' '
            }
        }.joinToString("").trim()
    }
}
