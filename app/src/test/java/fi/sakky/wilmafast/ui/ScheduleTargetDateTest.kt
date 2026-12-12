package fi.sakky.wilmafast.ui

import fi.sakky.wilmafast.Lesson
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class ScheduleTargetDateTest {

    private fun lesson(
        date: String,
        start: String,
        end: String,
        name: String = "Lesson"
    ) = Lesson(
        date = date,
        day = 0,
        start = start,
        end = end,
        name = name,
        room = "",
        teacher = ""
    )

    @Test
    fun keepsTodayWhileLessonsAreStillRunning() {
        val today = LocalDate.parse("2026-03-06") // Friday
        val lessons = listOf(
            lesson("2026-03-06", "08:00", "09:00"),
            lesson("2026-03-06", "09:00", "10:00")
        )

        val target = computeTargetDate(lessons, today, LocalTime.parse("09:30"))

        assertEquals(today, target)
    }

    @Test
    fun movesToNextSchoolDayAfterLastLesson() {
        val today = LocalDate.parse("2026-03-06") // Friday
        val lessons = listOf(
            lesson("2026-03-06", "08:00", "09:00"),
            lesson("2026-03-06", "09:00", "10:00"),
            lesson("2026-03-09", "08:00", "09:00") // Monday
        )

        val target = computeTargetDate(lessons, today, LocalTime.parse("10:01"))

        assertEquals(LocalDate.parse("2026-03-09"), target)
    }

    @Test
    fun keepsTomorrowWhenNoFutureLessonsExist() {
        val today = LocalDate.parse("2026-03-06") // Friday
        val lessons = listOf(lesson("2026-03-06", "08:00", "09:00"))

        val target = computeTargetDate(lessons, today, LocalTime.parse("12:00"))

        assertEquals(LocalDate.parse("2026-03-07"), target)
    }

    @Test
    fun skipsEmptyTodayToNextSchoolDay() {
        val today = LocalDate.parse("2026-03-07") // Saturday
        val lessons = listOf(lesson("2026-03-09", "08:00", "09:00"))

        val target = computeTargetDate(lessons, today, LocalTime.parse("10:00"))

        assertEquals(LocalDate.parse("2026-03-09"), target)
    }

    @Test
    fun malformedEndTimeDoesNotSkipToday() {
        val today = LocalDate.parse("2026-03-06")
        val lessons = listOf(lesson("2026-03-06", "08:00", "not-a-time"))

        val target = computeTargetDate(lessons, today, LocalTime.parse("23:00"))

        assertEquals(today, target)
    }

    @Test
    fun selectionUsesFirstAvailableDateOnOrAfterTarget() {
        val dates = listOf("2026-03-06", "2026-03-09")

        assertEquals("2026-03-09", defaultSelectedDate(dates, "2026-03-07"))
        assertEquals("2026-03-09", defaultSelectedDate(dates, "2026-03-10"))
        assertEquals("2026-03-06", defaultSelectedDate(dates, "2026-03-01"))
    }

    @Test
    fun modelKeepsEmptyTargetDayInTheBar() {
        val today = LocalDate.parse("2026-03-06") // Friday
        val lessons = listOf(lesson("2026-03-06", "08:00", "09:00"))

        val model = buildScheduleModel(lessons, today, LocalTime.parse("12:00"))

        assertEquals(listOf("2026-03-06", "2026-03-07"), model.dates)
        assertEquals("2026-03-07", model.targetDate)
    }

    @Test
    fun olderCachedLessonsDoNotStealInitialSelectionFromTargetDay() {
        val dates = listOf("2026-11-20", "2026-11-25", "2026-12-12")

        assertEquals("2026-12-12", defaultSelectedDate(dates, "2026-12-12"))
    }

    @Test
    fun dayBarScrollsActiveDayToLeadingEdge() {
        val dates = listOf("2026-11-20", "2026-11-25", "2026-12-12")

        // The regression scrolled to index - 1, leaving 25.11 at the start.
        assertEquals(2, dayScrollIndex(dates, "2026-12-12"))
        assertEquals(0, dayScrollIndex(dates, "2026-11-20"))
        assertEquals(-1, dayScrollIndex(dates, "2026-12-13"))
    }
}
