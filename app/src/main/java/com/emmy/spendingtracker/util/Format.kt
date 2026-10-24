package com.emmy.spendingtracker.util

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

object Fmt {
    private val nf = NumberFormat.getIntegerInstance(Locale.US)
    private val dateTimeFmt = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.US)
    private val dateFmt = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.US)
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
    private val shortMonthFmt = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)

    fun money(v: Long): String = (if (v < 0) "-" else "") + "FRw" + nf.format(abs(v))
    fun number(v: Long): String = nf.format(v)
    fun signed(v: Long, income: Boolean) = (if (income) "+" else "-") + "FRw" + nf.format(abs(v))

    fun local(ms: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault())
    fun yearMonth(ms: Long): YearMonth = YearMonth.from(local(ms))

    fun dateTime(ms: Long): String = local(ms).format(dateTimeFmt)
    fun date(ms: Long): String = local(ms).format(dateFmt)
    fun time(ms: Long): String = local(ms).format(timeFmt)
    fun month(ym: YearMonth): String = ym.format(monthFmt)
    fun shortMonth(ym: YearMonth): String = ym.format(shortMonthFmt)
}
