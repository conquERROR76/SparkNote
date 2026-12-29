package com.bykyo.sparknote

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgendaTest {

    @Test
    fun recurrenceOccursOnExpectedDates() {
        val monday = LocalDate.of(2026, 12, 28) // Monday
        val tuesday = monday.plusDays(1)
        val saturday = monday.plusDays(5)
        val nextMonday = monday.plusWeeks(1)
        val nextMonth = LocalDate.of(2027, 1, 28)

        val once = AgendaItem(title = "Once", date = monday.toString(), recurrence = AgendaRecurrence.NONE)
        assertTrue(once.occursOn(monday))
        assertFalse(once.occursOn(tuesday))

        val daily = AgendaItem(title = "Daily", date = monday.toString(), recurrence = AgendaRecurrence.DAILY)
        assertFalse(daily.occursOn(monday.minusDays(1)))
        assertTrue(daily.occursOn(monday))
        assertTrue(daily.occursOn(saturday))

        val weekdays = AgendaItem(title = "Weekdays", date = monday.toString(), recurrence = AgendaRecurrence.WEEKDAYS)
        assertTrue(weekdays.occursOn(monday))
        assertTrue(weekdays.occursOn(tuesday))
        assertFalse(weekdays.occursOn(saturday))

        val weekly = AgendaItem(title = "Weekly", date = monday.toString(), recurrence = AgendaRecurrence.WEEKLY)
        assertTrue(weekly.occursOn(monday))
        assertFalse(weekly.occursOn(tuesday))
        assertTrue(weekly.occursOn(nextMonday))

        val monthly = AgendaItem(title = "Monthly", date = monday.toString(), recurrence = AgendaRecurrence.MONTHLY)
        assertTrue(monthly.occursOn(monday))
        assertFalse(monthly.occursOn(nextMonday))
        assertTrue(monthly.occursOn(nextMonth))
    }

    @Test
    fun recurringCompletionTracksPerDate() {
        val day1 = LocalDate.of(2026, 12, 29)
        val day2 = day1.plusDays(1)
        val habit = AgendaItem(title = "Read", date = day1.toString(), kind = AgendaKind.HABIT, recurrence = AgendaRecurrence.DAILY)

        assertFalse(habit.isCompletedOn(day1))
        val doneDay1 = habit.toggleCompletedOn(day1)
        assertTrue(doneDay1.isCompletedOn(day1))
        assertFalse(doneDay1.isCompletedOn(day2))

        val undoneDay1 = doneDay1.toggleCompletedOn(day1)
        assertFalse(undoneDay1.isCompletedOn(day1))
    }

    @Test
    fun allTwelveLanguagesRegistered() {
        val expected = setOf("tr", "en", "ar", "ru", "de", "sl", "es", "zh", "pt", "pt-BR", "fr", "hi")
        assertEquals(expected, Lang.choices.map { it.first }.toSet())
        expected.forEach { code ->
            assertTrue("Missing dictation language: $code", DictationLanguage.entries.any { it.id == code })
        }
    }
}
