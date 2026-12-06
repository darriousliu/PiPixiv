package com.mrl.pixiv.common.repository

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

class NovelTranslationProgressTracker(
    chunkSourceLengths: List<Int>,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    val totalSourceChars = chunkSourceLengths.sum()

    private val lock = SynchronizedObject()
    private val chunks = chunkSourceLengths.map(::Chunk)
    private val _progressChars = MutableStateFlow(0)
    val progressChars: StateFlow<Int> = _progressChars.asStateFlow()

    fun onDelta(index: Int, textLength: Int) = updateChunk(index) {
        translatedLength += textLength
    }

    fun onReasoning(index: Int) = updateChunk(index) {
        val startedAt = reasoningStartedAt
        if (startedAt == null) {
            reasoningStartedAt = timeSource.markNow()
        } else {
            reasoningTime = startedAt.elapsedNow()
        }
    }

    fun onReset(index: Int) = updateChunk(index) {
        translatedLength = 0
        reasoningStartedAt = null
        reasoningTime = Duration.ZERO
    }

    fun onCompleted(index: Int) = updateChunk(index) {
        completed = true
    }

    fun onDraftHit(index: Int) = onCompleted(index)

    private inline fun updateChunk(index: Int, update: Chunk.() -> Unit) {
        synchronized(lock) {
            val chunk = chunks[index]
            if (chunk.completed) return
            chunk.update()
            val current = chunks.sumOf { it.progress() }.toInt()
            _progressChars.value = maxOf(_progressChars.value, current)
        }
    }

    private class Chunk(private val sourceLength: Int) {
        var translatedLength = 0L
        var reasoningStartedAt: TimeMark? = null
        var reasoningTime = Duration.ZERO
        var completed = false

        fun progress(): Double {
            val source = sourceLength.toDouble()
            if (completed || sourceLength == 0) return source
            val translated = 0.8 * source * translatedLength / (translatedLength + source)
            val reasoning = 0.1 * source * (reasoningTime / (reasoningTime + 60.seconds))
            return translated + reasoning
        }
    }
}
