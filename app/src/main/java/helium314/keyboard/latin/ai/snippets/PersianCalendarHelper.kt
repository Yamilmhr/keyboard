// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.snippets

import java.util.Calendar

object PersianCalendarHelper {
    fun getTodayPersianDate(): String {
        val cal = Calendar.getInstance()
        val gYear = cal.get(Calendar.YEAR)
        val gMonth = cal.get(Calendar.MONTH) + 1
        val gDay = cal.get(Calendar.DAY_OF_MONTH)
        val (pYear, pMonth, pDay) = gregorianToPersian(gYear, gMonth, gDay)
        return String.format("%04d/%02d/%02d", pYear, pMonth, pDay)
    }

    private fun gregorianToPersian(gYear: Int, gMonth: Int, gDay: Int): Triple<Int, Int, Int> {
        val gDaysInMonth = intArrayOf(0, 31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
        val pDaysInMonth = intArrayOf(0, 31, 31, 31, 31, 31, 31, 30, 30, 30, 30, 30, 29)

        val gy = gYear - 1600
        val gm = gMonth - 1
        val gd = gDay - 1

        var gDayNo = 365 * gy + (gy + 3) / 4 - (gy + 99) / 100 + (gy + 399) / 400
        for (i in 0 until gm) {
            gDayNo += gDaysInMonth[i + 1]
        }
        if (gm > 1 && ((gy % 4 == 0 && gy % 100 != 0) || (gy % 400 == 0))) {
            gDayNo++
        }
        gDayNo += gd

        var pDayNo = gDayNo - 79
        val pNp = pDayNo / 12053
        pDayNo %= 12053

        var py = 979 + 33 * pNp + 4 * (pDayNo / 1461)
        pDayNo %= 1461

        if (pDayNo >= 366) {
            py += (pDayNo - 1) / 365
            pDayNo = (pDayNo - 1) % 365
        }

        var pm = 0
        while (pm < 11 && pDayNo >= pDaysInMonth[pm + 1]) {
            pDayNo -= pDaysInMonth[pm + 1]
            pm++
        }
        val pd = pDayNo + 1
        return Triple(py, pm + 1, pd)
    }
}
