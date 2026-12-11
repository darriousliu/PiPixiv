package com.mrl.pixiv.common.util

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

actual object DefaultPlatformImageCodec : PlatformImageCodec {
    override fun readDimensions(imageBytes: ByteArray): ImageDimensions? {
        if (imageBytes.isEmpty()) return null
        return runCatching {
            ImageIO.createImageInputStream(ByteArrayInputStream(imageBytes)).use { stream ->
                val readers = ImageIO.getImageReaders(stream)
                if (!readers.hasNext()) return@use null
                val reader = readers.next()
                try {
                    reader.setInput(stream, true, true)
                    val width = reader.getWidth(0)
                    val height = reader.getHeight(0)
                    if (width > 0 && height > 0) ImageDimensions(width, height) else null
                } finally {
                    reader.dispose()
                }
            }
        }.getOrNull()
    }

    override fun prepareForVlm(
        imageBytes: ByteArray,
        maxLongSide: Int,
        jpegQuality: Int,
        somBoxes: List<SomAnnotationBox>,
    ): EncodedVlmImage {
        val original = requireNotNull(readDimensions(imageBytes)) {
            "Unable to decode image bounds."
        }
        val scaled = decodeDownsampledBufferedImage(
            imageBytes = imageBytes,
            original = original,
            maxLongSide = maxLongSide,
            targetType = BufferedImage.TYPE_INT_RGB,
        )
        if (somBoxes.isNotEmpty()) {
            drawSomBoxes(scaled, somBoxes)
        }
        val jpegBytes = encodeJpeg(scaled, jpegQuality)
        return EncodedVlmImage(
            jpegBytes = jpegBytes,
            base64 = jpegBytes.encodeBase64String(),
            encodedWidth = scaled.width,
            encodedHeight = scaled.height,
            originalWidth = original.width,
            originalHeight = original.height,
        )
    }

    override fun decodeDownsampledRgba(
        imageBytes: ByteArray,
        maxLongSide: Int,
    ): RgbaImage {
        val original = requireNotNull(readDimensions(imageBytes)) {
            "Unable to decode image bounds."
        }
        val scaled = decodeDownsampledBufferedImage(
            imageBytes = imageBytes,
            original = original,
            maxLongSide = maxLongSide,
            targetType = BufferedImage.TYPE_INT_ARGB,
        )
        val pixels = IntArray(scaled.width * scaled.height)
        scaled.getRGB(0, 0, scaled.width, scaled.height, pixels, 0, scaled.width)
        return RgbaImage(width = scaled.width, height = scaled.height, argbPixels = pixels)
    }

    override fun createProbeImageJpeg(): ByteArray {
        val image = BufferedImage(
            ProbeGlyphStrokes.PROBE_WIDTH,
            ProbeGlyphStrokes.PROBE_HEIGHT,
            BufferedImage.TYPE_INT_RGB,
        )
        val g = image.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.color = Color.WHITE
            g.fillRect(0, 0, image.width, image.height)

            g.color = Color.BLACK
            g.stroke = BasicStroke(7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            val boxW = (ProbeGlyphStrokes.BOX_RIGHT - ProbeGlyphStrokes.BOX_LEFT).toFloat()
            val boxH = (ProbeGlyphStrokes.BOX_BOTTOM - ProbeGlyphStrokes.BOX_TOP).toFloat()
            val cellW = boxW / ProbeGlyphStrokes.targetDigits.size
            ProbeGlyphStrokes.targetDigits.forEachIndexed { digitIndex, polylines ->
                val originX = ProbeGlyphStrokes.BOX_LEFT + digitIndex * cellW
                val originY = ProbeGlyphStrokes.BOX_TOP.toFloat()
                polylines.forEach { polyline ->
                    if (polyline.size < 2) return@forEach
                    val path = Path2D.Float()
                    polyline.forEachIndexed { idx, (nx, ny) ->
                        val px = originX + nx * cellW
                        val py = originY + ny * boxH
                        if (idx == 0) path.moveTo(px.toDouble(), py.toDouble())
                        else path.lineTo(px.toDouble(), py.toDouble())
                    }
                    g.draw(path)
                }
            }
        } finally {
            g.dispose()
        }
        return encodeJpeg(image, quality = 90)
    }

    override fun encodePng(image: RgbaImage): ByteArray {
        val buffered = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_ARGB)
        buffered.setRGB(0, 0, image.width, image.height, image.argbPixels, 0, image.width)
        val out = ByteArrayOutputStream()
        check(ImageIO.write(buffered, "png", out)) { "Failed to encode PNG image." }
        return out.toByteArray()
    }

    override fun cropVerticalSlice(
        imageBytes: ByteArray,
        topPx: Int,
        sliceHeightPx: Int,
        maxLongSide: Int,
        jpegQuality: Int,
    ): ByteArray {
        val original = requireNotNull(readDimensions(imageBytes)) {
            "Unable to decode image bounds."
        }
        val safeTop = topPx.coerceIn(0, (original.height - 1).coerceAtLeast(0))
        val safeHeight = sliceHeightPx.coerceIn(1, original.height - safeTop)
        val target = computeScaledDimensions(original.width, safeHeight, maxLongSide)
        val source = ImageIO.createImageInputStream(ByteArrayInputStream(imageBytes)).use { stream ->
            val readers = ImageIO.getImageReaders(stream)
            require(readers.hasNext()) { "Unsupported image format." }
            val reader = readers.next()
            try {
                reader.setInput(stream, true, true)
                val param = reader.defaultReadParam
                param.sourceRegion = Rectangle(0, safeTop, original.width, safeHeight)
                val subsample = maxOf(original.width / target.width, safeHeight / target.height)
                    .coerceAtLeast(1)
                if (subsample > 1) {
                    param.setSourceSubsampling(subsample, subsample, 0, 0)
                }
                reader.read(0, param)
            } finally {
                reader.dispose()
            }
        } ?: throw IllegalArgumentException("Unable to decode manga vertical slice.")

        val output = BufferedImage(target.width, target.height, BufferedImage.TYPE_INT_RGB)
        val g = output.createGraphics()
        try {
            g.color = Color.WHITE
            g.fillRect(0, 0, target.width, target.height)
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.drawImage(source, 0, 0, target.width, target.height, null)
        } finally {
            g.dispose()
        }
        return encodeJpeg(output, jpegQuality)
    }

    override fun bakeMangaTranslationPng(
        imageBytes: ByteArray,
        blocks: List<MangaBakeOverlayBlock>,
    ): ByteArray {
        val source = ImageIO.read(ByteArrayInputStream(imageBytes))
            ?: throw IllegalArgumentException("Unable to decode full-resolution manga image.")
        val width = source.width
        val height = source.height
        val canvas = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val g = canvas.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.drawImage(source, 0, 0, width, height, null)

            if (blocks.isNotEmpty()) {
                val imgW = width.toFloat()
                val imgH = height.toFloat()
                val scaleBase = minOf(imgW, imgH) / 1000f
                val minCorner = (4f * scaleBase).coerceAtLeast(4f)
                val maxCorner = (16f * scaleBase).coerceAtLeast(12f)
                val minPad = (3f * scaleBase).coerceAtLeast(3f)
                val borderWidth = (1.5f * scaleBase).coerceAtLeast(1.2f)

                for (block in blocks) {
                    val text = block.translatedText.trim()
                    if (text.isEmpty()) continue
                    val left = block.left.coerceIn(0f, 1f) * imgW
                    val top = block.top.coerceIn(0f, 1f) * imgH
                    val right = block.right.coerceIn(0f, 1f) * imgW
                    val bottom = block.bottom.coerceIn(0f, 1f) * imgH
                    val boxW = right - left
                    val boxH = bottom - top
                    if (boxW < 8f || boxH < 8f) continue

                    val corner = (minOf(boxW, boxH) * 0.18f).coerceIn(minCorner, maxCorner)
                    val shape = RoundRectangle2D.Float(left, top, boxW, boxH, corner * 2f, corner * 2f)
                    g.color = Color(block.backgroundArgb, true)
                    g.fill(shape)
                    if (block.drawScrimBorder) {
                        g.color = Color(128, 128, 128, 96)
                        g.stroke = BasicStroke(borderWidth)
                        g.draw(shape)
                    }

                    val padX = (boxW * 0.08f).coerceAtLeast(minPad)
                    val padY = (boxH * 0.08f).coerceAtLeast(minPad)
                    val availW = (boxW - padX * 2f).coerceAtLeast(4f)
                    val availH = (boxH - padY * 2f).coerceAtLeast(4f)

                    val layout = computeAdaptiveMangaBakeTextLayout(
                        rawText = text,
                        maxWidthPx = availW,
                        maxHeightPx = availH,
                    ) { segment, fontSizePx ->
                        val font = Font(Font.SANS_SERIF, Font.PLAIN, fontSizePx.toInt().coerceAtLeast(1))
                            .deriveFont(fontSizePx)
                        g.getFontMetrics(font).stringWidth(segment).toFloat()
                    }
                    if (layout.lines.isEmpty()) continue

                    val font = Font(Font.SANS_SERIF, Font.PLAIN, layout.fontSizePx.toInt().coerceAtLeast(1))
                        .deriveFont(layout.fontSizePx)
                    g.font = font
                    g.color = Color(block.textArgb, true)
                    val fm = g.fontMetrics
                    val totalTextH = layout.lines.size * layout.lineHeightPx
                    val startTop = top + (boxH - totalTextH) * 0.5f
                    val baselineOffset = (layout.lineHeightPx - (fm.ascent + fm.descent)) * 0.5f + fm.ascent

                    layout.lines.forEachIndexed { lineIdx, line ->
                        val lineW = fm.stringWidth(line).toFloat()
                        val drawX = left + (boxW - lineW) * 0.5f
                        val drawY = startTop + lineIdx * layout.lineHeightPx + baselineOffset
                        g.drawString(line, drawX, drawY)
                    }
                }
            }
        } finally {
            g.dispose()
        }
        val out = ByteArrayOutputStream()
        check(ImageIO.write(canvas, "png", out)) { "Failed to encode baked manga PNG." }
        return out.toByteArray()
    }

    private fun decodeDownsampledBufferedImage(
        imageBytes: ByteArray,
        original: ImageDimensions,
        maxLongSide: Int,
        targetType: Int,
    ): BufferedImage {
        val target = computeScaledDimensions(original.width, original.height, maxLongSide)
        val source = ImageIO.createImageInputStream(ByteArrayInputStream(imageBytes)).use { stream ->
            val readers = ImageIO.getImageReaders(stream)
            require(readers.hasNext()) { "Unsupported image format." }
            val reader = readers.next()
            try {
                reader.setInput(stream, true, true)
                val param = reader.defaultReadParam
                val subsample = maxOf(original.width / target.width, original.height / target.height)
                    .coerceAtLeast(1)
                if (subsample > 1) {
                    param.setSourceSubsampling(subsample, subsample, 0, 0)
                }
                reader.read(0, param)
            } finally {
                reader.dispose()
            }
        } ?: throw IllegalArgumentException("Unable to decode image.")

        val output = BufferedImage(target.width, target.height, targetType)
        val g = output.createGraphics()
        try {
            if (targetType == BufferedImage.TYPE_INT_RGB) {
                g.color = Color.WHITE
                g.fillRect(0, 0, target.width, target.height)
            }
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.drawImage(source, 0, 0, target.width, target.height, null)
        } finally {
            g.dispose()
        }
        return output
    }

    private fun drawSomBoxes(image: BufferedImage, somBoxes: List<SomAnnotationBox>) {
        val g = image.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            val w = image.width.toFloat()
            val h = image.height.toFloat()
            val strokeW = (minOf(w, h) * 0.004f).coerceIn(2f, 5f)
            val fontSize = (minOf(w, h) * 0.024f).toInt().coerceIn(14, 28)
            g.font = Font(Font.SANS_SERIF, Font.BOLD, fontSize)
            val metrics = g.fontMetrics
            somBoxes.forEach { box ->
                val x = (box.left.coerceIn(0f, 1f) * w).toInt()
                val y = (box.top.coerceIn(0f, 1f) * h).toInt()
                val bw = ((box.right.coerceIn(0f, 1f) - box.left.coerceIn(0f, 1f)) * w).toInt()
                val bh = ((box.bottom.coerceIn(0f, 1f) - box.top.coerceIn(0f, 1f)) * h).toInt()
                if (bw <= 1 || bh <= 1) return@forEach
                g.color = Color(220, 38, 38)
                g.stroke = BasicStroke(strokeW)
                g.drawRect(x, y, bw, bh)

                val label = box.id.toString()
                val labelW = metrics.stringWidth(label) + 12
                val labelH = metrics.height + 4
                val bx = x.coerceIn(0, (image.width - labelW).coerceAtLeast(0))
                val by = (y - labelH).coerceAtLeast(0)
                g.fillRect(bx, by, labelW, labelH)
                g.color = Color.WHITE
                g.drawString(label, bx + 6, by + metrics.ascent + 2)
            }
        } finally {
            g.dispose()
        }
    }

    private fun encodeJpeg(image: BufferedImage, quality: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val writers = ImageIO.getImageWritersByFormatName("jpeg")
        check(writers.hasNext()) { "No JPEG writer available." }
        val writer = writers.next()
        try {
            ImageIO.createImageOutputStream(out).use { ios ->
                writer.output = ios
                val param = writer.defaultWriteParam
                if (param.canWriteCompressed()) {
                    param.compressionMode = ImageWriteParam.MODE_EXPLICIT
                    param.compressionQuality = (quality.coerceIn(40, 100) / 100f)
                }
                writer.write(null, IIOImage(image, null, null), param)
            }
        } finally {
            writer.dispose()
        }
        return out.toByteArray()
    }
}
