package com.mrl.pixiv.common.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

actual object DefaultPlatformImageCodec : PlatformImageCodec {
    override fun readDimensions(imageBytes: ByteArray): ImageDimensions? {
        if (imageBytes.isEmpty()) return null
        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        return ImageDimensions(options.outWidth, options.outHeight)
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
        val decoded = decodeDownsampledBitmap(imageBytes, original, maxLongSide)
        var working = decoded
        try {
            if (somBoxes.isNotEmpty()) {
                val mutable = if (working.isMutable && working.config == Bitmap.Config.ARGB_8888) {
                    working
                } else {
                    working.copy(Bitmap.Config.ARGB_8888, true).also {
                        if (working !== it) working.recycle()
                        working = it
                    }
                }
                drawSomBoxes(mutable, somBoxes)
            }
            val output = ByteArrayOutputStream()
            val quality = jpegQuality.coerceIn(40, 100)
            check(working.compress(Bitmap.CompressFormat.JPEG, quality, output)) {
                "Failed to compress VLM JPEG image."
            }
            val bytes = output.toByteArray()
            return EncodedVlmImage(
                jpegBytes = bytes,
                base64 = bytes.encodeBase64String(),
                encodedWidth = working.width,
                encodedHeight = working.height,
                originalWidth = original.width,
                originalHeight = original.height,
            )
        } finally {
            if (!working.isRecycled) working.recycle()
        }
    }

    override fun decodeDownsampledRgba(
        imageBytes: ByteArray,
        maxLongSide: Int,
    ): RgbaImage {
        val original = requireNotNull(readDimensions(imageBytes)) {
            "Unable to decode image bounds."
        }
        val bitmap = decodeDownsampledBitmap(imageBytes, original, maxLongSide)
        try {
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            return RgbaImage(width = width, height = height, argbPixels = pixels)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    override fun createProbeImageJpeg(): ByteArray {
        val bitmap = Bitmap.createBitmap(
            ProbeGlyphStrokes.PROBE_WIDTH,
            ProbeGlyphStrokes.PROBE_HEIGHT,
            Bitmap.Config.ARGB_8888,
        )
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)

            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = 7f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val boxW = (ProbeGlyphStrokes.BOX_RIGHT - ProbeGlyphStrokes.BOX_LEFT).toFloat()
            val boxH = (ProbeGlyphStrokes.BOX_BOTTOM - ProbeGlyphStrokes.BOX_TOP).toFloat()
            val cellW = boxW / ProbeGlyphStrokes.targetDigits.size
            ProbeGlyphStrokes.targetDigits.forEachIndexed { digitIndex, polylines ->
                val originX = ProbeGlyphStrokes.BOX_LEFT + digitIndex * cellW
                val originY = ProbeGlyphStrokes.BOX_TOP.toFloat()
                polylines.forEach { polyline ->
                    if (polyline.size < 2) return@forEach
                    val path = Path()
                    polyline.forEachIndexed { idx, (nx, ny) ->
                        val px = originX + nx * cellW
                        val py = originY + ny * boxH
                        if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    canvas.drawPath(path, strokePaint)
                }
            }

            val out = ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)) {
                "Failed to encode vision probe JPEG."
            }
            return out.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    override fun encodePng(image: RgbaImage): ByteArray {
        val bitmap = Bitmap.createBitmap(
            image.argbPixels,
            image.width,
            image.height,
            Bitmap.Config.ARGB_8888,
        )
        try {
            val out = ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                "Failed to encode PNG image."
            }
            return out.toByteArray()
        } finally {
            bitmap.recycle()
        }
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
        val safeBottom = (safeTop + sliceHeightPx.coerceAtLeast(1)).coerceAtMost(original.height)
        val regionHeight = (safeBottom - safeTop).coerceAtLeast(1)
        val target = computeScaledDimensions(original.width, regionHeight, maxLongSide)
        var inSampleSize = 1
        while (original.width / (inSampleSize * 2) >= target.width &&
            regionHeight / (inSampleSize * 2) >= target.height
        ) {
            inSampleSize *= 2
        }
        val regionRect = Rect(0, safeTop, original.width, safeBottom)
        val options = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        // 优先用 BitmapRegionDecoder 只解码当前竖向切片区域，避免超长条漫全图解码触发内存峰值。
        val rawSlice = runCatching {
            val decoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                BitmapRegionDecoder.newInstance(ByteArrayInputStream(imageBytes))
            } else {
                @Suppress("DEPRECATION")
                BitmapRegionDecoder.newInstance(imageBytes, 0, imageBytes.size, false)
            }
            if (decoder != null) {
                try {
                    decoder.decodeRegion(regionRect, options)
                } finally {
                    decoder.recycle()
                }
            } else {
                null
            }
        }.getOrNull() ?: run {
            val full = requireNotNull(BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, options)) {
                "Unable to decode fallback bitmap for vertical slice."
            }
            try {
                val scaledTop = (safeTop / inSampleSize).coerceIn(0, (full.height - 1).coerceAtLeast(0))
                val scaledH = (regionHeight / inSampleSize).coerceIn(1, full.height - scaledTop)
                Bitmap.createBitmap(full, 0, scaledTop, full.width, scaledH)
            } finally {
                if (!full.isRecycled) full.recycle()
            }
        }
        var working = rawSlice
        try {
            if (working.width != target.width || working.height != target.height) {
                val scaled = Bitmap.createScaledBitmap(working, target.width, target.height, true)
                if (scaled !== working) {
                    working.recycle()
                    working = scaled
                }
            }
            val out = ByteArrayOutputStream()
            val quality = jpegQuality.coerceIn(40, 100)
            check(working.compress(Bitmap.CompressFormat.JPEG, quality, out)) {
                "Failed to compress manga vertical slice JPEG."
            }
            return out.toByteArray()
        } finally {
            if (!working.isRecycled) working.recycle()
        }
    }

    override fun bakeMangaTranslationPng(
        imageBytes: ByteArray,
        blocks: List<MangaBakeOverlayBlock>,
    ): ByteArray {
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
        }
        val decoded = requireNotNull(
            BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, options)
        ) { "Unable to decode full-resolution manga image." }
        var working = decoded
        try {
            if (!working.isMutable || working.config != Bitmap.Config.ARGB_8888) {
                working = working.copy(Bitmap.Config.ARGB_8888, true).also {
                    if (decoded !== it && !decoded.isRecycled) decoded.recycle()
                }
            }
            if (blocks.isNotEmpty()) {
                drawMangaBakeBlocks(working, blocks)
            }
            val out = ByteArrayOutputStream()
            check(working.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                "Failed to encode baked manga PNG."
            }
            return out.toByteArray()
        } finally {
            if (!working.isRecycled) working.recycle()
        }
    }

    private fun drawMangaBakeBlocks(bitmap: Bitmap, blocks: List<MangaBakeOverlayBlock>) {
        val canvas = Canvas(bitmap)
        val imgW = bitmap.width.toFloat()
        val imgH = bitmap.height.toFloat()
        val scaleBase = minOf(imgW, imgH) / 1000f
        val minCorner = (4f * scaleBase).coerceAtLeast(4f)
        val maxCorner = (16f * scaleBase).coerceAtLeast(12f)
        val minPad = (3f * scaleBase).coerceAtLeast(3f)
        val borderWidth = (1.5f * scaleBase).coerceAtLeast(1.2f)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = borderWidth
            color = Color.argb(96, 128, 128, 128)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            isSubpixelText = true
        }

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

            val rect = RectF(left, top, right, bottom)
            val corner = (minOf(boxW, boxH) * 0.18f).coerceIn(minCorner, maxCorner)
            fillPaint.color = block.backgroundArgb
            canvas.drawRoundRect(rect, corner, corner, fillPaint)
            if (block.drawScrimBorder) {
                canvas.drawRoundRect(rect, corner, corner, borderPaint)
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
                textPaint.textSize = fontSizePx
                textPaint.measureText(segment)
            }
            if (layout.lines.isEmpty()) continue

            textPaint.textSize = layout.fontSizePx
            textPaint.color = block.textArgb
            val fm = textPaint.fontMetrics
            val totalTextH = layout.lines.size * layout.lineHeightPx
            val startTop = top + (boxH - totalTextH) * 0.5f
            val centerX = left + boxW * 0.5f
            val baselineOffset = (layout.lineHeightPx - (fm.descent - fm.ascent)) * 0.5f - fm.ascent

            layout.lines.forEachIndexed { lineIdx, line ->
                val baselineY = startTop + lineIdx * layout.lineHeightPx + baselineOffset
                canvas.drawText(line, centerX, baselineY, textPaint)
            }
        }
    }

    private fun decodeDownsampledBitmap(
        imageBytes: ByteArray,
        original: ImageDimensions,
        maxLongSide: Int,
    ): Bitmap {
        val target = computeScaledDimensions(original.width, original.height, maxLongSide)
        var inSampleSize = 1
        while (original.width / (inSampleSize * 2) >= target.width &&
            original.height / (inSampleSize * 2) >= target.height
        ) {
            inSampleSize *= 2
        }
        val options = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val sampled = requireNotNull(
            BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, options)
        ) { "Unable to decode bitmap." }
        if (sampled.width == target.width && sampled.height == target.height) {
            return sampled
        }
        val scaled = Bitmap.createScaledBitmap(sampled, target.width, target.height, true)
        if (scaled !== sampled) {
            sampled.recycle()
        }
        return scaled
    }

    private fun drawSomBoxes(bitmap: Bitmap, somBoxes: List<SomAnnotationBox>) {
        val canvas = Canvas(bitmap)
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val strokeWidth = (minOf(w, h) * 0.004f).coerceIn(2f, 5f)
        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(220, 38, 38)
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
        }
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(220, 38, 38)
            style = Paint.Style.FILL
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (minOf(w, h) * 0.024f).coerceIn(14f, 28f)
            isFakeBoldText = true
        }
        somBoxes.forEach { box ->
            val rect = RectF(
                box.left.coerceIn(0f, 1f) * w,
                box.top.coerceIn(0f, 1f) * h,
                box.right.coerceIn(0f, 1f) * w,
                box.bottom.coerceIn(0f, 1f) * h,
            )
            if (rect.width() <= 1f || rect.height() <= 1f) return@forEach
            canvas.drawRect(rect, boxPaint)
            val label = box.id.toString()
            val labelW = textPaint.measureText(label) + 12f
            val labelH = textPaint.textSize + 8f
            val badgeRect = RectF(
                rect.left.coerceIn(0f, (w - labelW).coerceAtLeast(0f)),
                (rect.top - labelH).coerceAtLeast(0f),
                (rect.left + labelW).coerceAtMost(w),
                (rect.top - labelH).coerceAtLeast(0f) + labelH,
            )
            canvas.drawRect(badgeRect, badgePaint)
            canvas.drawText(label, badgeRect.left + 6f, badgeRect.bottom - 6f, textPaint)
        }
    }
}
