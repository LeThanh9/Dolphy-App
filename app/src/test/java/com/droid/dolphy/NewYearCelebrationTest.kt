package com.droid.dolphy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class NewYearCelebrationTest {

    @Test
    fun nextJanFirstMidnightMillis_targetsJan1MidnightNextYear() {
        val dec7 = Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.DECEMBER, 7, 22, 15, 30)
        }.timeInMillis

        val targetMillis = NewYearCelebration.nextJanFirstMidnightMillis(dec7)
        val target = Calendar.getInstance().apply { timeInMillis = targetMillis }

        assertEquals(2027, target.get(Calendar.YEAR))
        assertEquals(Calendar.JANUARY, target.get(Calendar.MONTH))
        assertEquals(1, target.get(Calendar.DAY_OF_MONTH))
        assertEquals(0, target.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, target.get(Calendar.MINUTE))
        assertEquals(0, target.get(Calendar.SECOND))
        assertEquals(0, target.get(Calendar.MILLISECOND))
    }

    @Test
    fun isJanFirstToday_matchesOnlyJanuaryFirst() {
        val jan1 = Calendar.getInstance().apply {
            clear()
            set(2027, Calendar.JANUARY, 1, 0, 0, 1)
        }.timeInMillis
        val dec31 = Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.DECEMBER, 31, 23, 59, 59)
        }.timeInMillis

        assertTrue(NewYearCelebration.isJanFirstToday(jan1))
        assertFalse(NewYearCelebration.isJanFirstToday(dec31))
    }
}
