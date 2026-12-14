@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.mrl.pixiv.common.util

import kotlinx.cinterop.DoubleVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readValue
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFAttributedStringCreate
import platform.CoreFoundation.CFBooleanRef
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFNumberGetValue
import platform.CoreFoundation.CFNumberRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFBooleanFalse
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFNumberFloat64Type
import platform.CoreFoundation.kCFNumberSInt32Type
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreGraphics.CGAffineTransformIdentity
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorCreate
import platform.CoreGraphics.CGColorRelease
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextAddLineToPoint
import platform.CoreGraphics.CGContextAddPath
import platform.CoreGraphics.CGContextBeginPath
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextFillPath
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGContextMoveToPoint
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextSetLineCap
import platform.CoreGraphics.CGContextSetLineJoin
import platform.CoreGraphics.CGContextSetLineWidth
import platform.CoreGraphics.CGContextSetRGBFillColor
import platform.CoreGraphics.CGContextSetRGBStrokeColor
import platform.CoreGraphics.CGContextSetTextMatrix
import platform.CoreGraphics.CGContextSetTextPosition
import platform.CoreGraphics.CGContextStrokePath
import platform.CoreGraphics.CGContextStrokeRect
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageCreateWithImageInRect
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGLineCap
import platform.CoreGraphics.CGLineJoin
import platform.CoreGraphics.CGPathCreateWithRoundedRect
import platform.CoreGraphics.CGPathRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Big
import platform.CoreText.CTFontCreateUIFontForLanguage
import platform.CoreText.CTLineCreateWithAttributedString
import platform.CoreText.CTLineDraw
import platform.CoreText.CTLineGetTypographicBounds
import platform.CoreText.kCTFontAttributeName
import platform.CoreText.kCTFontUIFontSystem
import platform.CoreText.kCTForegroundColorAttributeName
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSMutableData
import platform.Foundation.create
import platform.ImageIO.CGImageDestinationAddImage
import platform.ImageIO.CGImageDestinationCreateWithData
import platform.ImageIO.CGImageDestinationFinalize
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateImageAtIndex
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.kCGImageDestinationLossyCompressionQuality
import platform.ImageIO.kCGImagePropertyOrientation
import platform.ImageIO.kCGImagePropertyPixelHeight
import platform.ImageIO.kCGImagePropertyPixelWidth
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceShouldCacheImmediately
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize
import platform.posix.memcpy

/**
 * iOS 原生图片编解码实现。
 *
 * 使用 ImageIO `CGImageSourceCreateThumbnailAtIndex` 直接按目标长边解码缩略图，
 * 避免先将高分辨率原图全量解码为 RGBA 位图触发系统 Jetsam 内存终止。
 */
actual object DefaultPlatformImageCodec : PlatformImageCodec {
    override fun readDimensions(imageBytes: ByteArray): ImageDimensions? {
        if (imageBytes.isEmpty()) return null
        val nsData = imageBytes.toNSData()
        val cfData = CFBridgingRetain(nsData) ?: return null
        try {
            val source = CGImageSourceCreateWithData(cfData.reinterpret(), null) ?: return null
            try {
                val props = CGImageSourceCopyPropertiesAtIndex(source, 0u, null) ?: return null
                try {
                    val rawW = props.readInt(kCGImagePropertyPixelWidth) ?: return null
                    val rawH = props.readInt(kCGImagePropertyPixelHeight) ?: return null
                    if (rawW <= 0 || rawH <= 0) return null
                    val orientation = props.readInt(kCGImagePropertyOrientation) ?: 1
                    // EXIF 方向 5..8 表示旋转 90°/270°，逻辑宽高互换。
                    return if (orientation in 5..8) {
                        ImageDimensions(width = rawH, height = rawW)
                    } else {
                        ImageDimensions(width = rawW, height = rawH)
                    }
                } finally {
                    CFRelease(props)
                }
            } finally {
                CFRelease(source)
            }
        } finally {
            CFRelease(cfData)
        }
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
        val target = computeScaledDimensions(original.width, original.height, maxLongSide)
        val thumb = decodeThumbnail(imageBytes, maxOf(target.width, target.height))
        try {
            val width = CGImageGetWidth(thumb).toInt()
            val height = CGImageGetHeight(thumb).toInt()
            val encodedImage = if (somBoxes.isEmpty()) {
                encodeCgImage(thumb, uti = "public.jpeg", quality = jpegQuality.coerceIn(40, 100) / 100.0)
            } else {
                renderImageWithSomBoxes(thumb, width, height, somBoxes, jpegQuality)
            }
            return EncodedVlmImage(
                jpegBytes = encodedImage,
                base64 = encodedImage.encodeBase64String(),
                encodedWidth = width,
                encodedHeight = height,
                originalWidth = original.width,
                originalHeight = original.height,
            )
        } finally {
            CGImageRelease(thumb)
        }
    }

    override fun decodeDownsampledRgba(
        imageBytes: ByteArray,
        maxLongSide: Int,
    ): RgbaImage {
        val original = requireNotNull(readDimensions(imageBytes)) {
            "Unable to decode image bounds."
        }
        val target = computeScaledDimensions(original.width, original.height, maxLongSide)
        val thumb = decodeThumbnail(imageBytes, maxOf(target.width, target.height))
        try {
            val width = CGImageGetWidth(thumb).toInt().coerceAtLeast(1)
            val height = CGImageGetHeight(thumb).toInt().coerceAtLeast(1)
            val bytesPerRow = width * 4
            val colorSpace = requireNotNull(CGColorSpaceCreateDeviceRGB()) { "Failed to create RGB color space." }
            try {
                memScoped {
                    val raw = allocArray<UByteVar>(bytesPerRow * height)
                    val bitmapInfo = CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value or kCGBitmapByteOrder32Big
                    val ctx = requireNotNull(
                        CGBitmapContextCreate(
                            data = raw,
                            width = width.toULong(),
                            height = height.toULong(),
                            bitsPerComponent = 8u,
                            bytesPerRow = bytesPerRow.toULong(),
                            space = colorSpace,
                            bitmapInfo = bitmapInfo,
                        )
                    ) { "Failed to create bitmap context." }
                    try {
                        CGContextDrawImage(ctx, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), thumb)
                    } finally {
                        CGContextRelease(ctx)
                    }
                    val pixels = IntArray(width * height)
                    for (i in pixels.indices) {
                        val base = i * 4
                        val r = raw[base].toInt() and 0xFF
                        val g = raw[base + 1].toInt() and 0xFF
                        val b = raw[base + 2].toInt() and 0xFF
                        val a = raw[base + 3].toInt() and 0xFF
                        pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    }
                    return RgbaImage(width = width, height = height, argbPixels = pixels)
                }
            } finally {
                CGColorSpaceRelease(colorSpace)
            }
        } finally {
            CGImageRelease(thumb)
        }
    }

    override fun createProbeImageJpeg(): ByteArray {
        val width = ProbeGlyphStrokes.PROBE_WIDTH
        val height = ProbeGlyphStrokes.PROBE_HEIGHT
        val colorSpace = requireNotNull(CGColorSpaceCreateDeviceRGB()) { "Failed to create RGB color space." }
        try {
            val bitmapInfo = CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value or kCGBitmapByteOrder32Big
            val ctx = requireNotNull(
                CGBitmapContextCreate(
                    data = null,
                    width = width.toULong(),
                    height = height.toULong(),
                    bitsPerComponent = 8u,
                    bytesPerRow = (width * 4).toULong(),
                    space = colorSpace,
                    bitmapInfo = bitmapInfo,
                )
            ) { "Failed to create probe bitmap context." }
            try {
                // CoreGraphics 原点位于左下角，绘制时将像素 Y 坐标翻转到顶左下坐标。
                CGContextSetRGBFillColor(ctx, 1.0, 1.0, 1.0, 1.0)
                CGContextFillRect(ctx, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()))

                CGContextSetRGBStrokeColor(ctx, 0.0, 0.0, 0.0, 1.0)
                CGContextSetLineWidth(ctx, 7.0)
                CGContextSetLineCap(ctx, CGLineCap.kCGLineCapRound)
                CGContextSetLineJoin(ctx, CGLineJoin.kCGLineJoinRound)

                val boxW = (ProbeGlyphStrokes.BOX_RIGHT - ProbeGlyphStrokes.BOX_LEFT).toDouble()
                val boxH = (ProbeGlyphStrokes.BOX_BOTTOM - ProbeGlyphStrokes.BOX_TOP).toDouble()
                val cellW = boxW / ProbeGlyphStrokes.targetDigits.size
                ProbeGlyphStrokes.targetDigits.forEachIndexed { digitIndex, polylines ->
                    val originX = ProbeGlyphStrokes.BOX_LEFT + digitIndex * cellW
                    val originY = ProbeGlyphStrokes.BOX_TOP.toDouble()
                    polylines.forEach { polyline ->
                        if (polyline.size < 2) return@forEach
                        CGContextBeginPath(ctx)
                        polyline.forEachIndexed { idx, (nx, ny) ->
                            val px = originX + nx * cellW
                            val pyTopDown = originY + ny * boxH
                            val pyBottomUp = height.toDouble() - pyTopDown
                            if (idx == 0) {
                                CGContextMoveToPoint(ctx, px, pyBottomUp)
                            } else {
                                CGContextAddLineToPoint(ctx, px, pyBottomUp)
                            }
                        }
                        CGContextStrokePath(ctx)
                    }
                }
                val cgImage = requireNotNull(CGBitmapContextCreateImage(ctx)) {
                    "Failed to create probe CGImage."
                }
                try {
                    return encodeCgImage(cgImage, uti = "public.jpeg", quality = 0.90)
                } finally {
                    CGImageRelease(cgImage)
                }
            } finally {
                CGContextRelease(ctx)
            }
        } finally {
            CGColorSpaceRelease(colorSpace)
        }
    }

    override fun encodePng(image: RgbaImage): ByteArray {
        val width = image.width
        val height = image.height
        val bytesPerRow = width * 4
        val colorSpace = requireNotNull(CGColorSpaceCreateDeviceRGB()) { "Failed to create RGB color space." }
        try {
            memScoped {
                val raw = allocArray<UByteVar>(bytesPerRow * height)
                for (i in image.argbPixels.indices) {
                    val argb = image.argbPixels[i]
                    val a = (argb ushr 24) and 0xFF
                    val r = (argb ushr 16) and 0xFF
                    val g = (argb ushr 8) and 0xFF
                    val b = argb and 0xFF
                    val base = i * 4
                    raw[base] = ((r * a + 127) / 255).toUByte()
                    raw[base + 1] = ((g * a + 127) / 255).toUByte()
                    raw[base + 2] = ((b * a + 127) / 255).toUByte()
                    raw[base + 3] = a.toUByte()
                }
                val bitmapInfo = CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value or kCGBitmapByteOrder32Big
                val ctx = requireNotNull(
                    CGBitmapContextCreate(
                        data = raw,
                        width = width.toULong(),
                        height = height.toULong(),
                        bitsPerComponent = 8u,
                        bytesPerRow = bytesPerRow.toULong(),
                        space = colorSpace,
                        bitmapInfo = bitmapInfo,
                    )
                ) { "Failed to create PNG bitmap context." }
                try {
                    val cgImage = requireNotNull(CGBitmapContextCreateImage(ctx)) {
                        "Failed to create PNG CGImage."
                    }
                    try {
                        return encodeCgImage(cgImage, uti = "public.png", quality = null)
                    } finally {
                        CGImageRelease(cgImage)
                    }
                } finally {
                    CGContextRelease(ctx)
                }
            }
        } finally {
            CGColorSpaceRelease(colorSpace)
        }
    }

    override fun cropVerticalSlice(
        imageBytes: ByteArray,
        topPx: Int,
        sliceHeightPx: Int,
        maxLongSide: Int,
        jpegQuality: Int,
    ): ByteArray {
        val nsData = imageBytes.toNSData()
        val cfData = requireNotNull(CFBridgingRetain(nsData)) { "Failed to retain slice NSData." }
        try {
            val source = requireNotNull(CGImageSourceCreateWithData(cfData.reinterpret(), null)) {
                "Unsupported image format for slice."
            }
            try {
                val fullImage = requireNotNull(CGImageSourceCreateImageAtIndex(source, 0u, null)) {
                    "Unable to decode source image for slice."
                }
                try {
                    val imgW = CGImageGetWidth(fullImage).toInt().coerceAtLeast(1)
                    val imgH = CGImageGetHeight(fullImage).toInt().coerceAtLeast(1)
                    val safeTop = topPx.coerceIn(0, (imgH - 1).coerceAtLeast(0))
                    val safeH = sliceHeightPx.coerceIn(1, imgH - safeTop)
                    val cropped = requireNotNull(
                        CGImageCreateWithImageInRect(
                            fullImage,
                            CGRectMake(0.0, safeTop.toDouble(), imgW.toDouble(), safeH.toDouble()),
                        )
                    ) { "Unable to crop vertical slice." }
                    try {
                        val target = computeScaledDimensions(imgW, safeH, maxLongSide)
                        val quality = jpegQuality.coerceIn(40, 100) / 100.0
                        if (target.width == imgW && target.height == safeH) {
                            return encodeCgImage(cropped, uti = "public.jpeg", quality = quality)
                        }
                        val colorSpace = requireNotNull(CGColorSpaceCreateDeviceRGB()) {
                            "Failed to create RGB color space."
                        }
                        try {
                            val bitmapInfo = CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value or kCGBitmapByteOrder32Big
                            val ctx = requireNotNull(
                                CGBitmapContextCreate(
                                    data = null,
                                    width = target.width.toULong(),
                                    height = target.height.toULong(),
                                    bitsPerComponent = 8u,
                                    bytesPerRow = (target.width * 4).toULong(),
                                    space = colorSpace,
                                    bitmapInfo = bitmapInfo,
                                )
                            ) { "Failed to create slice bitmap context." }
                            try {
                                CGContextDrawImage(
                                    ctx,
                                    CGRectMake(0.0, 0.0, target.width.toDouble(), target.height.toDouble()),
                                    cropped,
                                )
                                val scaled = requireNotNull(CGBitmapContextCreateImage(ctx)) {
                                    "Failed to create scaled slice image."
                                }
                                try {
                                    return encodeCgImage(scaled, uti = "public.jpeg", quality = quality)
                                } finally {
                                    CGImageRelease(scaled)
                                }
                            } finally {
                                CGContextRelease(ctx)
                            }
                        } finally {
                            CGColorSpaceRelease(colorSpace)
                        }
                    } finally {
                        CGImageRelease(cropped)
                    }
                } finally {
                    CGImageRelease(fullImage)
                }
            } finally {
                CFRelease(source)
            }
        } finally {
            CFRelease(cfData)
        }
    }

    override fun bakeMangaTranslationPng(
        imageBytes: ByteArray,
        blocks: List<MangaBakeOverlayBlock>,
    ): ByteArray {
        val original = requireNotNull(readDimensions(imageBytes)) {
            "Unable to decode full-resolution manga image bounds."
        }
        val fullImage = decodeFullResolutionUpright(imageBytes, original)
        try {
            val width = CGImageGetWidth(fullImage).toInt().coerceAtLeast(1)
            val height = CGImageGetHeight(fullImage).toInt().coerceAtLeast(1)
            val colorSpace = requireNotNull(CGColorSpaceCreateDeviceRGB()) { "Failed to create RGB color space." }
            try {
                val bitmapInfo = CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value or kCGBitmapByteOrder32Big
                val ctx = requireNotNull(
                    CGBitmapContextCreate(
                        data = null,
                        width = width.toULong(),
                        height = height.toULong(),
                        bitsPerComponent = 8u,
                        bytesPerRow = (width * 4).toULong(),
                        space = colorSpace,
                        bitmapInfo = bitmapInfo,
                    )
                ) { "Failed to create manga bake bitmap context." }
                try {
                    CGContextDrawImage(ctx, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), fullImage)
                    if (blocks.isNotEmpty()) {
                        drawMangaBakeBlocksOnIos(ctx, colorSpace, width, height, blocks)
                    }
                    val rendered = requireNotNull(CGBitmapContextCreateImage(ctx)) {
                        "Failed to snapshot baked manga CGImage."
                    }
                    try {
                        return encodeCgImage(rendered, uti = "public.png", quality = null)
                    } finally {
                        CGImageRelease(rendered)
                    }
                } finally {
                    CGContextRelease(ctx)
                }
            } finally {
                CGColorSpaceRelease(colorSpace)
            }
        } finally {
            CGImageRelease(fullImage)
        }
    }

    private fun decodeFullResolutionUpright(imageBytes: ByteArray, original: ImageDimensions): CGImageRef {
        val nsData = imageBytes.toNSData()
        val cfData = requireNotNull(CFBridgingRetain(nsData)) { "Failed to retain NSData." }
        try {
            val source = requireNotNull(CGImageSourceCreateWithData(cfData.reinterpret(), null)) {
                "Unsupported image format."
            }
            try {
                val props = CGImageSourceCopyPropertiesAtIndex(source, 0u, null)
                val orientation = if (props != null) {
                    try {
                        props.readInt(kCGImagePropertyOrientation) ?: 1
                    } finally {
                        CFRelease(props)
                    }
                } else {
                    1
                }
                if (orientation == 1) {
                    return requireNotNull(CGImageSourceCreateImageAtIndex(source, 0u, null)) {
                        "Unable to decode full-resolution CGImage."
                    }
                }
            } finally {
                CFRelease(source)
            }
        } finally {
            CFRelease(cfData)
        }
        // 非正向 EXIF 旋转图通过 ImageIO 缩略图管线按原图最大边长直接旋转扶正且不降分辨率。
        return decodeThumbnail(imageBytes, maxOf(original.width, original.height))
    }

    private fun drawMangaBakeBlocksOnIos(
        ctx: platform.CoreGraphics.CGContextRef,
        colorSpace: platform.CoreGraphics.CGColorSpaceRef,
        width: Int,
        height: Int,
        blocks: List<MangaBakeOverlayBlock>,
    ) {
        val imgW = width.toDouble()
        val imgH = height.toDouble()
        val scaleBase = minOf(imgW, imgH) / 1000.0
        val minCorner = (4.0 * scaleBase).coerceAtLeast(4.0)
        val maxCorner = (16.0 * scaleBase).coerceAtLeast(12.0)
        val minPad = (3.0 * scaleBase).coerceAtLeast(3.0)
        val borderWidth = (1.5 * scaleBase).coerceAtLeast(1.2)

        CGContextSetTextMatrix(ctx, CGAffineTransformIdentity.readValue())

        for (block in blocks) {
            val text = block.translatedText.trim()
            if (text.isEmpty()) continue
            val left = block.left.coerceIn(0f, 1f) * imgW
            val top = block.top.coerceIn(0f, 1f) * imgH
            val right = block.right.coerceIn(0f, 1f) * imgW
            val bottom = block.bottom.coerceIn(0f, 1f) * imgH
            val boxW = right - left
            val boxH = bottom - top
            if (boxW < 8.0 || boxH < 8.0) continue

            val corner = (minOf(boxW, boxH) * 0.18).coerceIn(minCorner, maxCorner)
            val rectBottomUp = CGRectMake(left, imgH - bottom, boxW, boxH)
            val roundedPath = CGPathCreateWithRoundedRect(rectBottomUp, corner, corner, null)
            if (roundedPath != null) {
                try {
                    val (bgA, bgR, bgG, bgB) = argbToComponents(block.backgroundArgb)
                    CGContextSetRGBFillColor(ctx, bgR, bgG, bgB, bgA)
                    CGContextAddPath(ctx, roundedPath)
                    CGContextFillPath(ctx)
                    if (block.drawScrimBorder) {
                        CGContextSetRGBStrokeColor(ctx, 0.5, 0.5, 0.5, 0.38)
                        CGContextSetLineWidth(ctx, borderWidth)
                        CGContextAddPath(ctx, roundedPath)
                        CGContextStrokePath(ctx)
                    }
                } finally {
                    CGPathRelease(roundedPath)
                }
            }

            val padX = (boxW * 0.08).coerceAtLeast(minPad)
            val padY = (boxH * 0.08).coerceAtLeast(minPad)
            val availW = (boxW - padX * 2.0).coerceAtLeast(4.0)
            val availH = (boxH - padY * 2.0).coerceAtLeast(4.0)

            val layout = computeAdaptiveMangaBakeTextLayout(
                rawText = text,
                maxWidthPx = availW.toFloat(),
                maxHeightPx = availH.toFloat(),
            ) { segment, fontSizePx ->
                measureCoreTextWidth(segment, fontSizePx.toDouble()).toFloat()
            }
            if (layout.lines.isEmpty()) continue

            val font = CTFontCreateUIFontForLanguage(kCTFontUIFontSystem, layout.fontSizePx.toDouble(), null)
                ?: continue
            val (txA, txR, txG, txB) = argbToComponents(block.textArgb)
            val fgColor = memScoped {
                val comps = allocArray<DoubleVar>(4)
                comps[0] = txR
                comps[1] = txG
                comps[2] = txB
                comps[3] = txA
                CGColorCreate(colorSpace, comps)
            }
            try {
                if (fgColor == null) continue
                val totalTextH = layout.lines.size * layout.lineHeightPx.toDouble()
                val startTop = top + (boxH - totalTextH) * 0.5
                layout.lines.forEachIndexed { lineIdx, lineText ->
                    val attrs = CFDictionaryCreateMutable(
                        kCFAllocatorDefault,
                        2,
                        kCFTypeDictionaryKeyCallBacks.ptr,
                        kCFTypeDictionaryValueCallBacks.ptr,
                    ) ?: return@forEachIndexed
                    val cfText = CFStringCreateWithCString(kCFAllocatorDefault, lineText, kCFStringEncodingUTF8)
                    try {
                        if (cfText == null) return@forEachIndexed
                        CFDictionaryAddValue(attrs, kCTFontAttributeName, font)
                        CFDictionaryAddValue(attrs, kCTForegroundColorAttributeName, fgColor)
                        val attrStr = CFAttributedStringCreate(kCFAllocatorDefault, cfText, attrs) ?: return@forEachIndexed
                        try {
                            val ctLine = CTLineCreateWithAttributedString(attrStr) ?: return@forEachIndexed
                            try {
                                memScoped {
                                    val ascent = alloc<DoubleVar>()
                                    val descent = alloc<DoubleVar>()
                                    val leading = alloc<DoubleVar>()
                                    val lineW = CTLineGetTypographicBounds(ctLine, ascent.ptr, descent.ptr, leading.ptr)
                                    val drawX = left + (boxW - lineW) * 0.5
                                    val lineTopDown = startTop + lineIdx * layout.lineHeightPx.toDouble()
                                    val glyphH = ascent.value + descent.value
                                    val baselineTopDown = lineTopDown + (layout.lineHeightPx.toDouble() - glyphH) * 0.5 + ascent.value
                                    val baselineBottomUp = imgH - baselineTopDown
                                    CGContextSetTextPosition(ctx, drawX, baselineBottomUp)
                                    CTLineDraw(ctLine, ctx)
                                }
                            } finally {
                                CFRelease(ctLine)
                            }
                        } finally {
                            CFRelease(attrStr)
                        }
                    } finally {
                        if (cfText != null) CFRelease(cfText)
                        CFRelease(attrs)
                    }
                }
            } finally {
                if (fgColor != null) CGColorRelease(fgColor)
                CFRelease(font)
            }
        }
    }

    private fun measureCoreTextWidth(
        text: String,
        fontSize: Double,
    ): Double {
        val font = CTFontCreateUIFontForLanguage(kCTFontUIFontSystem, fontSize, null) ?: return 0.0
        val cfText = CFStringCreateWithCString(kCFAllocatorDefault, text, kCFStringEncodingUTF8)
        val attrs = CFDictionaryCreateMutable(
            kCFAllocatorDefault,
            1,
            kCFTypeDictionaryKeyCallBacks.ptr,
            kCFTypeDictionaryValueCallBacks.ptr,
        )
        try {
            if (cfText == null || attrs == null) return 0.0
            CFDictionaryAddValue(attrs, kCTFontAttributeName, font)
            val attrStr = CFAttributedStringCreate(kCFAllocatorDefault, cfText, attrs) ?: return 0.0
            try {
                val ctLine = CTLineCreateWithAttributedString(attrStr) ?: return 0.0
                try {
                    return CTLineGetTypographicBounds(ctLine, null, null, null)
                } finally {
                    CFRelease(ctLine)
                }
            } finally {
                CFRelease(attrStr)
            }
        } finally {
            if (attrs != null) CFRelease(attrs)
            if (cfText != null) CFRelease(cfText)
            CFRelease(font)
        }
    }

    private fun argbToComponents(argb: Int): DoubleArray = doubleArrayOf(
        ((argb ushr 24) and 0xFF) / 255.0,
        ((argb ushr 16) and 0xFF) / 255.0,
        ((argb ushr 8) and 0xFF) / 255.0,
        (argb and 0xFF) / 255.0,
    )

    private fun decodeThumbnail(imageBytes: ByteArray, maxPixelSize: Int): CGImageRef {
        val nsData = imageBytes.toNSData()
        val cfData = requireNotNull(CFBridgingRetain(nsData)) { "Failed to retain image NSData." }
        try {
            val source = requireNotNull(CGImageSourceCreateWithData(cfData.reinterpret(), null)) {
                "Unsupported image format."
            }
            try {
                val options = CFDictionaryCreateMutable(
                    kCFAllocatorDefault,
                    4,
                    kCFTypeDictionaryKeyCallBacks.ptr,
                    kCFTypeDictionaryValueCallBacks.ptr,
                ) ?: error("Failed to allocate ImageIO options dictionary.")
                val maxSizeNumber = memScoped {
                    val v = alloc<kotlinx.cinterop.IntVar>()
                    v.value = maxPixelSize.coerceAtLeast(1)
                    CFNumberCreate(kCFAllocatorDefault, kCFNumberSInt32Type, v.ptr)
                } ?: error("Failed to create maxPixelSize CFNumber.")
                try {
                    CFDictionaryAddValue(options, kCGImageSourceCreateThumbnailFromImageAlways, kCFBooleanTrue)
                    CFDictionaryAddValue(options, kCGImageSourceCreateThumbnailWithTransform, kCFBooleanTrue)
                    CFDictionaryAddValue(options, kCGImageSourceShouldCacheImmediately, kCFBooleanFalse)
                    CFDictionaryAddValue(options, kCGImageSourceThumbnailMaxPixelSize, maxSizeNumber)
                    return requireNotNull(CGImageSourceCreateThumbnailAtIndex(source, 0u, options)) {
                        "Unable to decode downsampled thumbnail."
                    }
                } finally {
                    CFRelease(maxSizeNumber)
                    CFRelease(options)
                }
            } finally {
                CFRelease(source)
            }
        } finally {
            CFRelease(cfData)
        }
    }

    private fun renderImageWithSomBoxes(
        source: CGImageRef,
        width: Int,
        height: Int,
        somBoxes: List<SomAnnotationBox>,
        jpegQuality: Int,
    ): ByteArray {
        val colorSpace = requireNotNull(CGColorSpaceCreateDeviceRGB()) { "Failed to create RGB color space." }
        try {
            val bitmapInfo = CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value or kCGBitmapByteOrder32Big
            val ctx = requireNotNull(
                CGBitmapContextCreate(
                    data = null,
                    width = width.toULong(),
                    height = height.toULong(),
                    bitsPerComponent = 8u,
                    bytesPerRow = (width * 4).toULong(),
                    space = colorSpace,
                    bitmapInfo = bitmapInfo,
                )
            ) { "Failed to create SoM bitmap context." }
            try {
                CGContextDrawImage(ctx, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), source)
                CGContextSetRGBStrokeColor(ctx, 220.0 / 255.0, 38.0 / 255.0, 38.0 / 255.0, 1.0)
                val strokeWidth = (minOf(width, height) * 0.004).coerceIn(2.0, 5.0)
                CGContextSetLineWidth(ctx, strokeWidth)
                somBoxes.forEach { box ->
                    val left = box.left.coerceIn(0f, 1f) * width.toDouble()
                    val right = box.right.coerceIn(0f, 1f) * width.toDouble()
                    val top = box.top.coerceIn(0f, 1f) * height.toDouble()
                    val bottom = box.bottom.coerceIn(0f, 1f) * height.toDouble()
                    if (right - left <= 1.0 || bottom - top <= 1.0) return@forEach
                    CGContextSetRGBStrokeColor(ctx, 220.0 / 255.0, 38.0 / 255.0, 38.0 / 255.0, 1.0)
                    CGContextSetLineWidth(ctx, strokeWidth)
                    val rectBottomUp = CGRectMake(left, height.toDouble() - bottom, right - left, bottom - top)
                    CGContextStrokeRect(ctx, rectBottomUp)

                    // 左上角绘制红底白字矢量编号角标，确保 VLM 在 iOS 端也能准确识别每个 SoM 框 ID。
                    val label = box.id.toString()
                    val digitW = (minOf(width, height) * 0.014).coerceIn(10.0, 18.0)
                    val digitH = digitW * 1.35
                    val pad = 4.0
                    val badgeW = label.length * digitW + pad * 2
                    val badgeH = digitH + pad * 2
                    val badgeTopDownY = (top - badgeH).coerceAtLeast(0.0)
                    val badgeBottomUpY = height.toDouble() - badgeTopDownY - badgeH
                    CGContextSetRGBFillColor(ctx, 220.0 / 255.0, 38.0 / 255.0, 38.0 / 255.0, 1.0)
                    CGContextFillRect(ctx, CGRectMake(left, badgeBottomUpY, badgeW, badgeH))

                    CGContextSetRGBStrokeColor(ctx, 1.0, 1.0, 1.0, 1.0)
                    CGContextSetLineWidth(ctx, (digitW * 0.18).coerceAtLeast(1.8))
                    CGContextSetLineCap(ctx, CGLineCap.kCGLineCapRound)
                    CGContextSetLineJoin(ctx, CGLineJoin.kCGLineJoinRound)
                    label.forEachIndexed { digitIdx, ch ->
                        val cellLeft = left + pad + digitIdx * digitW
                        val cellTop = badgeTopDownY + pad
                        ProbeGlyphStrokes.strokesForDigit(ch).forEach { polyline ->
                            if (polyline.size < 2) return@forEach
                            CGContextBeginPath(ctx)
                            polyline.forEachIndexed { ptIdx, (nx, ny) ->
                                val px = cellLeft + nx * digitW
                                val py = height.toDouble() - (cellTop + ny * digitH)
                                if (ptIdx == 0) CGContextMoveToPoint(ctx, px, py)
                                else CGContextAddLineToPoint(ctx, px, py)
                            }
                            CGContextStrokePath(ctx)
                        }
                    }
                }
                val cgImage = requireNotNull(CGBitmapContextCreateImage(ctx)) {
                    "Failed to snapshot SoM CGImage."
                }
                try {
                    return encodeCgImage(cgImage, uti = "public.jpeg", quality = jpegQuality.coerceIn(40, 100) / 100.0)
                } finally {
                    CGImageRelease(cgImage)
                }
            } finally {
                CGContextRelease(ctx)
            }
        } finally {
            CGColorSpaceRelease(colorSpace)
        }
    }

    private fun encodeCgImage(
        image: CGImageRef,
        uti: String,
        quality: Double?,
    ): ByteArray {
        val outputData = NSMutableData()
        val cfOutput = requireNotNull(CFBridgingRetain(outputData)) { "Failed to retain output NSMutableData." }
        val cfUti = requireNotNull(CFStringCreateWithCString(kCFAllocatorDefault, uti, kCFStringEncodingUTF8)) {
            "Failed to create UTI CFString."
        }
        try {
            val destination = requireNotNull(CGImageDestinationCreateWithData(cfOutput.reinterpret(), cfUti, 1u, null)) {
                "Failed to create CGImageDestination for $uti."
            }
            try {
                if (quality != null) {
                    val options = CFDictionaryCreateMutable(
                        kCFAllocatorDefault,
                        1,
                        kCFTypeDictionaryKeyCallBacks.ptr,
                        kCFTypeDictionaryValueCallBacks.ptr,
                    )
                    val qualityNumber = memScoped {
                        val q = alloc<kotlinx.cinterop.DoubleVar>()
                        q.value = quality
                        CFNumberCreate(kCFAllocatorDefault, kCFNumberFloat64Type, q.ptr)
                    }
                    try {
                        if (options != null && qualityNumber != null) {
                            CFDictionaryAddValue(options, kCGImageDestinationLossyCompressionQuality, qualityNumber)
                            CGImageDestinationAddImage(destination, image, options)
                        } else {
                            CGImageDestinationAddImage(destination, image, null)
                        }
                    } finally {
                        if (qualityNumber != null) CFRelease(qualityNumber)
                        if (options != null) CFRelease(options)
                    }
                } else {
                    CGImageDestinationAddImage(destination, image, null)
                }
                check(CGImageDestinationFinalize(destination)) { "Failed to finalize $uti image." }
            } finally {
                CFRelease(destination)
            }
        } finally {
            CFRelease(cfUti)
            CFRelease(cfOutput)
        }
        return outputData.toByteArray()
    }

    private fun CFDictionaryRef.readInt(key: kotlinx.cinterop.CPointer<*>?): Int? {
        if (key == null) return null
        val raw = CFDictionaryGetValue(this, key) ?: return null
        val number: CFNumberRef = raw.reinterpret()
        return memScoped {
            val out = alloc<kotlinx.cinterop.IntVar>()
            if (CFNumberGetValue(number, kCFNumberSInt32Type, out.ptr)) out.value else null
        }
    }

    private fun ByteArray.toNSData(): NSData {
        if (isEmpty()) return NSData()
        return usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
        }
    }

    private fun NSData.toByteArray(): ByteArray {
        val len = length.toInt()
        if (len <= 0) return ByteArray(0)
        val result = ByteArray(len)
        val src = bytes ?: return ByteArray(0)
        result.usePinned { pinned ->
            memcpy(pinned.addressOf(0), src, length)
        }
        return result
    }
}
