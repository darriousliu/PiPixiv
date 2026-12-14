package com.mrl.pixiv.common.util

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format
import kotlinx.datetime.format.Padding
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

fun currentTimeMillis() = Clock.System.now().toEpochMilliseconds()

/** 返回当前本地时区的 HH:mm 时间文本，用于阅读器沉浸状态栏展示。 */
fun currentLocalHourMinute(): String {
    val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
    val hour = now.hour.toString().padStart(2, '0')
    val minute = now.minute.toString().padStart(2, '0')
    return "$hour:$minute"
}


fun convertUtcStringToLocalDate(utcString: String): String =
    Instant.parse(utcString).toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()

/** 将毫秒时间戳格式化为当前本地时区的 YYYY-MM-DD 日期文本。 */
fun formatLocalDate(epochMillis: Long): String =
    Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()

fun convertUtcStringToLocalDateTime(utcString: String): String {
    val currentTimeZone = TimeZone.currentSystemDefault()
    val instant = Instant.parse(utcString)
    val localDateTime = instant.toLocalDateTime(currentTimeZone)
    val formatter = LocalDateTime.Format {
        year()
        char('-')
        monthNumber()
        char('-')
        day(padding = Padding.ZERO)
        char(' ')
        hour()
        char(':')
        minute()
    }
    return localDateTime.format(formatter)
}