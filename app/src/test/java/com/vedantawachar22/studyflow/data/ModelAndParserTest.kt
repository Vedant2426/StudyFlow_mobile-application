package com.vedantawachar22.studyflow.data

import com.vedantawachar22.studyflow.alarm.AlarmScheduler
import com.vedantawachar22.studyflow.importer.TimetableTableParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ModelAndParserTest {

    private fun cls(
        subject: String = "Maths",
        days: List<Int> = listOf(1, 3),
        startTime: String = "09:00",
        endTime: String? = "10:00"
    ) = ClassSession(subject = subject, days = days, startTime = startTime, endTime = endTime)

    @Test
    fun `class session validation accepts normal rows`() {
        assertTrue(cls().isValid())
        assertTrue(cls(endTime = null).isValid())
        assertTrue(cls(endTime = "").isValid())
        assertTrue(cls(startTime = "23:59", endTime = null).isValid())
        assertTrue(cls(startTime = "9:00").isValid())
    }

    @Test
    fun `class session validation rejects malformed rows`() {
        assertFalse(cls(subject = "   ").isValid())
        assertFalse(cls(days = emptyList()).isValid())
        assertFalse(cls(days = listOf(0)).isValid())
        assertFalse(cls(days = listOf(8)).isValid())
        assertFalse(cls(startTime = "25:00").isValid())
        assertFalse(cls(startTime = "09:60").isValid())
        assertFalse(cls(endTime = "bad").isValid())
        assertFalse(cls(startTime = "10:00", endTime = "10:00").isValid())
        assertFalse(cls(startTime = "10:00", endTime = "09:30").isValid())
    }

    @Test
    fun `computeNextTriggerMillis handles lead time crossing midnight`() {
        val now = ZonedDateTime.of(LocalDate.of(2026, 12, 28), LocalTime.of(23, 55), ZoneId.of("UTC")) // Monday
        val trigger = AlarmScheduler.computeNextTriggerMillis(
            dayOfWeek = 2, // Tuesday
            startTime24 = "08:00",
            leadMinutes = 15,
            now = now
        )
        assertNotNull(trigger)
        val expected = ZonedDateTime.of(LocalDate.of(2026, 12, 29), LocalTime.of(7, 45), ZoneId.of("UTC"))
        assertEquals(expected.toInstant().toEpochMilli(), trigger)
    }

    @Test
    fun `computeNextTriggerMillis rolls a past class to next week`() {
        val now = ZonedDateTime.of(LocalDate.of(2026, 12, 28), LocalTime.of(10, 0), ZoneId.of("UTC")) // Monday
        val trigger = AlarmScheduler.computeNextTriggerMillis(
            dayOfWeek = 1,
            startTime24 = "09:00",
            leadMinutes = 10,
            now = now
        )
        val expected = ZonedDateTime.of(LocalDate.of(2027, 1, 4), LocalTime.of(8, 50), ZoneId.of("UTC"))
        assertEquals(expected.toInstant().toEpochMilli(), trigger)
    }

    @Test
    fun `raw timetable parser extracts day time subject and batch rows`() {
        val text = """
            Day,Time,Subject,Room,Batch
            Monday,09:00-10:00,Data Structures,A101,CS-A
            Wednesday,14:00,Databases,B204,CS-A
            Friday,11:00-12:00,Break,A101,CS-A
        """.trimIndent()
        val result = TimetableTableParser.parseFromRawTable(text)
        assertEquals(2, result.rows.size)
        assertEquals("Data Structures", result.rows[0].subject)
        assertEquals(1, result.rows[0].dayOfWeek)
        assertEquals("09:00", result.rows[0].startTime)
        assertEquals("10:00", result.rows[0].endTime)
        assertEquals("CS-A", result.rows[0].batch)
        assertEquals(3, result.rows[1].dayOfWeek)
        assertEquals("14:00", result.rows[1].startTime)
        assertEquals(null, result.rows[1].endTime)
    }

    @Test
    fun `raw timetable parser rejects empty input`() {
        val result = TimetableTableParser.parseFromRawTable("   ")
        assertTrue(result.rows.isEmpty())
        assertTrue(result.warnings.isNotEmpty())
    }
}
