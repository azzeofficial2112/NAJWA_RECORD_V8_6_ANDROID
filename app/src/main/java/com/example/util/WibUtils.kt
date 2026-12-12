package com.example.util

import java.time.ZonedDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object WibUtils {
    val WIB_ZONE: ZoneId = ZoneId.of("Asia/Jakarta")
    private val ID_LOCALE = Locale("id", "ID")

    private val DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val ISO_WIB_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'+07:00'")
    private val HEADER_DATE_FMT = DateTimeFormatter.ofPattern("EEEE, dd MMM yyyy", ID_LOCALE)
    private val PRINT_DATE_FMT = DateTimeFormatter.ofPattern("EEEE, dd MMMM yyyy", ID_LOCALE)

    fun nowWib(): ZonedDateTime = ZonedDateTime.now(WIB_ZONE)

    fun getTodayWIB(): String = nowWib().format(DATE_FMT)

    fun getCurrentTimeWIB(): String = "${nowWib().format(TIME_FMT)} WIB"

    fun getFullTimestampWIB(): String = "${getTodayWIB()} ${getCurrentTimeWIB()}"

    fun nowWibIso(): String = nowWib().format(ISO_WIB_FMT)

    fun getFormattedHeaderDateWIB(): String = nowWib().format(HEADER_DATE_FMT)

    fun getFormattedPrintDateWIB(): String = "${nowWib().format(PRINT_DATE_FMT)}, ${getCurrentTimeWIB()}"

    fun getWeekOfMonth(dateStr: String): String {
        val clean = dateStr.ifBlank { getTodayWIB() }
        val day = clean.split("-").getOrNull(2)?.toIntOrNull() ?: 1
        return when {
            day <= 7 -> "Minggu 1"
            day <= 14 -> "Minggu 2"
            day <= 21 -> "Minggu 3"
            day <= 28 -> "Minggu 4"
            else -> "Minggu 5"
        }
    }
}
