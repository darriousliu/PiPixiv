package com.mrl.pixiv.common.repository.manga

/**
 * 漫画本地视觉模型的纯 Kotlin 预处理与后处理编解码工具，与 `native/manga-vision/vision.cpp` 保持逐像素一致。
 */
internal object MangaVisionCodec {
    const val DETECTOR_SIDE = 640
    const val RECOGNITION_SIDE = 224
    const val MAX_SIDE = 2560
    const val MAX_TOKENS = 64
    const val VOCABULARY_SIZE = 6144
    const val MAX_BOXES = 128
    const val DETECTOR_CANDIDATE_COUNT = 300
    const val BOS_TOKEN_ID = 2L
    const val EOS_TOKEN_ID = 3

    /**
     * 对 ARGB 像素缓冲执行裁切与半像素中心对齐双线性缩放，输出 CHW 平面浮点数组。
     *
     * 透明像素先按白底合成，避免透明边缘干扰文字识别；[gray] 为 `false` 时输出 `[0, 1]` 范围 RGB，
     * 为 `true` 时输出 `[-1, 1]` 范围三通道灰度。
     */
    fun resizeImage(
        argbPixels: IntArray,
        width: Int,
        height: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        side: Int,
        gray: Boolean,
    ): FloatArray {
        require(width in 1..MAX_SIDE && height in 1..MAX_SIDE) {
            "Invalid vision image dimensions: ${width}x$height"
        }
        require(argbPixels.size == width * height) {
            "Invalid vision pixel buffer size: expected ${width * height}, got ${argbPixels.size}"
        }
        require(left in 0 until right && right <= width && top in 0 until bottom && bottom <= height) {
            "Invalid vision crop: [$left, $top, $right, $bottom] for ${width}x$height"
        }
        require(side > 0) { "Invalid vision target side: $side" }

        val plane = side * side
        val plane2 = plane * 2
        val output = FloatArray(3 * plane)

        val x0s = IntArray(side)
        val x1s = IntArray(side)
        val fxs = FloatArray(side)
        for (x in 0 until side) {
            val sx = sampleCoordinate(x, left, right, side)
            val x0 = sx.toInt()
            x0s[x] = x0
            x1s[x] = minOf(x0 + 1, right - 1)
            fxs[x] = sx - x0
        }

        for (y in 0 until side) {
            val sy = sampleCoordinate(y, top, bottom, side)
            val y0 = sy.toInt()
            val y1 = minOf(y0 + 1, bottom - 1)
            val fy = sy - y0
            val oneMinusFy = 1f - fy
            val row0 = y0 * width
            val row1 = y1 * width
            val dstRow = y * side

            for (x in 0 until side) {
                val x0 = x0s[x]
                val x1 = x1s[x]
                val fx = fxs[x]
                val oneMinusFx = 1f - fx

                val p00 = argbPixels[row0 + x0]
                val p10 = argbPixels[row0 + x1]
                val p01 = argbPixels[row1 + x0]
                val p11 = argbPixels[row1 + x1]

                val a00 = ((p00 ushr 24) and 0xFF) / 255f
                val a10 = ((p10 ushr 24) and 0xFF) / 255f
                val a01 = ((p01 ushr 24) and 0xFF) / 255f
                val a11 = ((p11 ushr 24) and 0xFF) / 255f

                val r = interpolateChannel(
                    c00 = compositeOnWhite((p00 ushr 16) and 0xFF, a00),
                    c10 = compositeOnWhite((p10 ushr 16) and 0xFF, a10),
                    c01 = compositeOnWhite((p01 ushr 16) and 0xFF, a01),
                    c11 = compositeOnWhite((p11 ushr 16) and 0xFF, a11),
                    fx = fx,
                    oneMinusFx = oneMinusFx,
                    fy = fy,
                    oneMinusFy = oneMinusFy,
                )
                val g = interpolateChannel(
                    c00 = compositeOnWhite((p00 ushr 8) and 0xFF, a00),
                    c10 = compositeOnWhite((p10 ushr 8) and 0xFF, a10),
                    c01 = compositeOnWhite((p01 ushr 8) and 0xFF, a01),
                    c11 = compositeOnWhite((p11 ushr 8) and 0xFF, a11),
                    fx = fx,
                    oneMinusFx = oneMinusFx,
                    fy = fy,
                    oneMinusFy = oneMinusFy,
                )
                val b = interpolateChannel(
                    c00 = compositeOnWhite(p00 and 0xFF, a00),
                    c10 = compositeOnWhite(p10 and 0xFF, a10),
                    c01 = compositeOnWhite(p01 and 0xFF, a01),
                    c11 = compositeOnWhite(p11 and 0xFF, a11),
                    fx = fx,
                    oneMinusFx = oneMinusFx,
                    fy = fy,
                    oneMinusFy = oneMinusFy,
                )

                val index = dstRow + x
                if (gray) {
                    val value = (0.299f * r + 0.587f * g + 0.114f * b) / 127.5f - 1f
                    output[index] = value
                    output[plane + index] = value
                    output[plane2 + index] = value
                } else {
                    output[index] = r / 255f
                    output[plane + index] = g / 255f
                    output[plane2 + index] = b / 255f
                }
            }
        }
        return output
    }

    /**
     * 过滤检测器输出的候选框，仅保留置信度不低于 `0.5` 的文字类别（1 与 2）并归一化至 `[0, 1]`。
     *
     * 返回扁平数组 `[x1, y1, x2, y2, score, ...]`，最多保留 [MAX_BOXES] 组。
     */
    fun filterDetections(
        labels: LongArray,
        boxes: FloatArray,
        scores: FloatArray,
    ): FloatArray {
        require(labels.size == DETECTOR_CANDIDATE_COUNT) {
            "Unexpected labels count: ${labels.size}"
        }
        require(boxes.size == DETECTOR_CANDIDATE_COUNT * 4) {
            "Unexpected boxes count: ${boxes.size}"
        }
        require(scores.size == DETECTOR_CANDIDATE_COUNT) {
            "Unexpected scores count: ${scores.size}"
        }

        val found = FloatArray(MAX_BOXES * 5)
        var size = 0
        for (i in 0 until DETECTOR_CANDIDATE_COUNT) {
            if (size >= MAX_BOXES * 5) break
            val label = labels[i]
            val score = scores[i]
            // 类别 0 是外层气泡，1 和 2 才是气泡内外的文字。
            if ((label != 1L && label != 2L) || !score.isFinite() || score < 0.5f) continue
            val base = i * 4
            val x1 = (boxes[base] / DETECTOR_SIDE).coerceIn(0f, 1f)
            val y1 = (boxes[base + 1] / DETECTOR_SIDE).coerceIn(0f, 1f)
            val x2 = (boxes[base + 2] / DETECTOR_SIDE).coerceIn(0f, 1f)
            val y2 = (boxes[base + 3] / DETECTOR_SIDE).coerceIn(0f, 1f)
            if (!(x2 > x1 && y2 > y1)) continue
            found[size++] = x1
            found[size++] = y1
            found[size++] = x2
            found[size++] = y2
            found[size++] = score
        }
        return found.copyOf(size)
    }

    /**
     * 在词表长度 [VOCABULARY_SIZE] 的解码 logits 中执行 argmax（平局取首个索引）。
     *
     * 若存在 `NaN` 或最大值非有限数，抛出 [IllegalStateException]。
     */
    fun selectBestOcrToken(logits: FloatArray): Int {
        require(logits.size == VOCABULARY_SIZE) {
            "Unexpected OCR logits count: ${logits.size}"
        }
        var bestIndex = 0
        var bestValue = logits[0]
        if (bestValue.isNaN()) throw IllegalStateException("Invalid OCR logits")
        for (i in 1 until logits.size) {
            val value = logits[i]
            if (value.isNaN()) throw IllegalStateException("Invalid OCR logits")
            if (value > bestValue) {
                bestValue = value
                bestIndex = i
            }
        }
        if (!bestValue.isFinite()) throw IllegalStateException("Invalid OCR logits")
        return bestIndex
    }

    private fun sampleCoordinate(position: Int, start: Int, end: Int, side: Int): Float =
        (start + (position + 0.5f) * (end - start) / side - 0.5f)
            .coerceIn(start.toFloat(), (end - 1).toFloat())

    private fun compositeOnWhite(channel: Int, alpha: Float): Float =
        255f + (channel.toFloat() - 255f) * alpha

    private fun interpolateChannel(
        c00: Float,
        c10: Float,
        c01: Float,
        c11: Float,
        fx: Float,
        oneMinusFx: Float,
        fy: Float,
        oneMinusFy: Float,
    ): Float {
        val top = c00 * oneMinusFx + c10 * fx
        val bottom = c01 * oneMinusFx + c11 * fx
        return top * oneMinusFy + bottom * fy
    }
}
