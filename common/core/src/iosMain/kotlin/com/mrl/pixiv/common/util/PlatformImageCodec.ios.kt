@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.mrl.pixiv.common.util

import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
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
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextAddLineToPoint
import platform.CoreGraphics.CGContextBeginPath
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGContextMoveToPoint
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextSetLineCap
import platform.CoreGraphics.CGContextSetLineJoin
import platform.CoreGraphics.CGContextSetLineWidth
import platform.CoreGraphics.CGContextSetRGBFillColor
import platform.CoreGraphics.CGContextSetRGBStrokeColor
import platform.CoreGraphics.CGContextStrokePath
import platform.CoreGraphics.CGContextStrokeRect
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGLineCap
import platform.CoreGraphics.CGLineJoin
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Big
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSMutableData
import platform.Foundation.create
import platform.ImageIO.CGImageDestinationAddImage
import platform.ImageIO.CGImageDestinationCreateWithData
import platform.ImageIO.CGImageDestinationFinalize
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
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
                    val rectBottomUp = CGRectMake(left, height.toDouble() - bottom, right - left, bottom - top)
                    CGContextStrokeRect(ctx, rectBottomUp)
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
