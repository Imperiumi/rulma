package dev.rulma.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.rulma.app.Exam
import dev.rulma.app.Lesson
import dev.rulma.app.WilmaMessage
import dev.rulma.app.formatDateChip
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** A quiet set of warm rust shades used to tell lessons apart on the timeline. */
private data class LessonTone(val container: Color, val accent: Color)

private val LightLessonTones = listOf(
    LessonTone(Color(0xFFFBE3D9), Color(0xFFD34516)),
    LessonTone(Color(0xFFF8E8D2), Color(0xFFB36B1E)),
    LessonTone(Color(0xFFF5DFDC), Color(0xFFA14B3F)),
    LessonTone(Color(0xFFF0E4DA), Color(0xFF8A5535)),
    LessonTone(Color(0xFFF6E2CF), Color(0xFFC06A2E))
)

private val DarkLessonTones = listOf(
    LessonTone(Color(0xFF3A2017), Color(0xFFFF9E78)),
    LessonTone(Color(0xFF382A17), Color(0xFFE8B168)),
    LessonTone(Color(0xFF38201F), Color(0xFFE79A8E)),
    LessonTone(Color(0xFF2F231B), Color(0xFFC99A78)),
    LessonTone(Color(0xFF3B2718), Color(0xFFF0A46A))
)

@Composable
fun TodayScreen(
    lessons: List<Lesson>,
    meals: Map<String, List<String>>,
    messages: List<WilmaMessage>,
    exams: List<Exam>,
    onLessonClick: (Lesson) -> Unit,
    onMessageClick: (WilmaMessage) -> Unit,
    onSeeMessages: () -> Unit,
    onSeeExams: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false
) {
    val today = remember { LocalDate.now() }
    val now = remember { LocalTime.now() }
    val targetDate = remember(lessons) {
        computeTargetDate(lessons, today, now).toString()
    }
    var pickedDate by remember { mutableStateOf("") }
    val selectedDate = pickedDate.ifBlank { targetDate }
    val selectedLocal = remember(selectedDate, today) {
        runCatching { LocalDate.parse(selectedDate) }.getOrDefault(today)
    }
    val weekStart = remember(selectedLocal) {
        selectedLocal.minusDays((selectedLocal.dayOfWeek.value - 1).toLong())
    }
    val weekDays = remember(weekStart) {
        (0L..4L).map { weekStart.plusDays(it) }
    }
    val dayLessons = remember(lessons, selectedDate) {
        lessons
            .filter { it.date == selectedDate }
            .sortedBy { parseLessonTime(it.start) ?: LocalTime.MAX }
    }
    val dayMeals = meals[selectedDate].orEmpty()
    val homework = remember(lessons) {
        lessons
            .sortedByDescending { it.date }
            .flatMap { lesson ->
                lesson.homework.map { text -> lesson to text }
            }
            .take(2)
    }

    val emptyEverything = lessons.isEmpty() && messages.isEmpty() && exams.isEmpty()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        if (emptyEverything) {
            if (loading) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 64.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Loading your day…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 48.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Nothing cached yet",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Tap sync to load your schedule, messages and exams.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            return@Column
        }

        WeekHeader(
            monthLabel = selectedLocal.format(
                DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
            ),
            weekDays = weekDays,
            selectedDate = selectedDate,
            today = today,
            onSelectDate = { pickedDate = it.toString() }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                selectedLocal.format(
                    DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                when (dayLessons.size) {
                    0 -> "No lessons"
                    1 -> "1 lesson"
                    else -> "${dayLessons.size} lessons"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (dayLessons.isEmpty()) {
            Text(
                "No classes on this day.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)
            )
        } else {
            DayTimeline(
                lessons = dayLessons,
                selectedDate = selectedDate,
                todayIso = today.toString(),
                now = now,
                onLessonClick = onLessonClick
            )
        }

        if (dayMeals.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Lounas",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        dayMeals.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        PreviewSection(title = "Messages", onSeeAll = onSeeMessages) {
            if (messages.isEmpty()) {
                EmptySectionRow("No messages")
            } else {
                messages.take(2).forEachIndexed { index, msg ->
                    MessagePreviewRow(msg = msg, onClick = { onMessageClick(msg) })
                    if (index == 0 && messages.size > 1) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }

        if (homework.isNotEmpty()) {
            PreviewSection(title = "Homework", onSeeAll = null) {
                homework.forEachIndexed { index, (lesson, text) ->
                    LessonPreviewRow(
                        title = text,
                        meta = listOf(lesson.name, formatDateChip(lesson.date))
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        onClick = { onLessonClick(lesson) }
                    )
                    if (index == 0 && homework.size > 1) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }

        PreviewSection(title = "Exams", onSeeAll = onSeeExams) {
            if (exams.isEmpty()) {
                EmptySectionRow("No exams")
            } else {
                exams.take(2).forEachIndexed { index, exam ->
                    ExamPreviewRow(exam = exam)
                    if (index == 0 && exams.size > 1) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekHeader(
    monthLabel: String,
    weekDays: List<LocalDate>,
    selectedDate: String,
    today: LocalDate,
    onSelectDate: (LocalDate) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp)) {
        Text(
            monthLabel,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            weekDays.forEach { day ->
                val iso = day.toString()
                val selected = iso == selectedDate
                val isToday = day == today
                val colors = MaterialTheme.colorScheme
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelectDate(day) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
                            .uppercase(Locale.ENGLISH),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            selected -> colors.primary
                            isToday -> colors.primary
                            else -> colors.onSurfaceVariant
                        }
                    )
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(
                                color = if (selected) colors.primary else Color.Transparent,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            day.dayOfMonth.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (selected || isToday) {
                                FontWeight.SemiBold
                            } else {
                                FontWeight.Normal
                            },
                            color = when {
                                selected -> colors.onPrimary
                                isToday -> colors.primary
                                else -> colors.onSurface
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DayTimeline(
    lessons: List<Lesson>,
    selectedDate: String,
    todayIso: String,
    now: LocalTime,
    onLessonClick: (Lesson) -> Unit
) {
    val startTimes = lessons.mapNotNull { parseLessonTime(it.start) }
    val endTimes = lessons.mapNotNull { parseLessonTime(it.end) }
    if (startTimes.isEmpty() || endTimes.isEmpty()) return

    val startHour = floor(startTimes.minOf { it.hour * 60 + it.minute } / 60.0).toInt()
    val endHour = ceil(endTimes.maxOf { it.hour * 60 + it.minute } / 60.0)
        .toInt()
        .coerceAtLeast(startHour + 1)
        .coerceAtMost(24)
    val hourHeight = 52.dp
    val totalHeight = hourHeight * (endHour - startHour)
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val tones = if (dark) DarkLessonTones else LightLessonTones
    val colors = MaterialTheme.colorScheme

    val nowMinutes = now.hour * 60 + now.minute
    val isToday = selectedDate == todayIso
    val focusLesson: Lesson? = if (!isToday) {
        null
    } else {
        lessons.firstOrNull { lesson ->
            val s = parseLessonTime(lesson.start)?.let { it.hour * 60 + it.minute } ?: return@firstOrNull false
            val e = parseLessonTime(lesson.end)?.let { it.hour * 60 + it.minute } ?: return@firstOrNull false
            nowMinutes in s until e
        } ?: lessons.firstOrNull { lesson ->
            val s = parseLessonTime(lesson.start)?.let { it.hour * 60 + it.minute } ?: return@firstOrNull false
            s > nowMinutes
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .height(totalHeight)
    ) {
        for (hour in startHour..endHour) {
            val y = hourHeight * (hour - startHour)
            HorizontalDivider(
                modifier = Modifier
                    .offset(y = y)
                    .padding(start = 44.dp, end = 4.dp),
                color = colors.outlineVariant.copy(alpha = 0.7f)
            )
            Text(
                text = "%02d:00".format(hour),
                modifier = Modifier
                    .width(36.dp)
                    .offset(y = y - 8.dp),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.End,
                fontSize = 12.sp
            )
        }

        lessons.forEach { lesson ->
            val startTime = parseLessonTime(lesson.start) ?: return@forEach
            val endTime = parseLessonTime(lesson.end) ?: return@forEach
            val startMin = startTime.hour * 60 + startTime.minute
            val endMin = endTime.hour * 60 + endTime.minute
            if (endMin <= startHour * 60 || startMin >= endHour * 60) return@forEach

            val offsetMinutes = (startMin - startHour * 60).coerceAtLeast(0)
            val top = ((offsetMinutes / 60f) * hourHeight.value).dp
            val rawHeight = (max(endMin - startMin, 30) / 60f) * hourHeight.value - 2f
            val eventHeight = rawHeight.coerceAtLeast(36f).dp
            val compact = eventHeight < 52.dp
            val tone = tones[lesson.name.hashCode().ushr(1) % tones.size]
            val focused = lesson == focusLesson

            Surface(
                onClick = { onLessonClick(lesson) },
                modifier = Modifier
                    .padding(start = 48.dp, end = 4.dp)
                    .offset(y = top)
                    .fillMaxWidth()
                    .height(eventHeight),
                shape = RoundedCornerShape(10.dp),
                color = tone.container,
                border = if (focused) BorderStroke(1.5.dp, tone.accent) else null
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .fillMaxHeight()
                            .background(tone.accent)
                    )
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = lesson.name,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 15.sp,
                                lineHeight = 19.sp
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            maxLines = if (compact) 1 else 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!compact) {
                            val meta = listOf(
                                "${lesson.start}–${lesson.end}",
                                lesson.room
                            ).filter { it.isNotBlank() }.joinToString(" · ")
                            if (meta.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isToday && nowMinutes in (startHour * 60)..(endHour * 60)) {
            val y = (((nowMinutes - startHour * 60) / 60f) * hourHeight.value).dp
            Box(
                modifier = Modifier
                    .offset(y = y)
                    .fillMaxWidth()
                    .height(8.dp)
            ) {
                HorizontalDivider(
                    modifier = Modifier
                        .padding(start = 48.dp, end = 4.dp)
                        .align(Alignment.Center),
                    color = colors.primary,
                    thickness = 1.5.dp
                )
                Box(
                    modifier = Modifier
                        .padding(start = 44.dp)
                        .size(8.dp)
                        .background(colors.primary, CircleShape)
                )
            }
        }
    }
}

@Composable
private fun PreviewSection(
    title: String,
    onSeeAll: (() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            if (onSeeAll != null) {
                TextButton(
                    onClick = onSeeAll,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        "See all",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        )
        content()
    }
}

@Composable
private fun MessagePreviewRow(msg: WilmaMessage, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(
                    color = if (msg.unread) colors.primary else Color.Transparent,
                    shape = CircleShape
                )
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = msg.subject,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (msg.unread) FontWeight.SemiBold else FontWeight.Medium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = listOf(msg.sender, msg.date)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(1.dp))
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Icon(
            imageVector = Icons.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun LessonPreviewRow(
    title: String,
    meta: String,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(1.dp))
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Icon(
            imageVector = Icons.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun ExamPreviewRow(exam: Exam) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (exam.date.isNotBlank()) {
            Text(
                text = exam.date,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(58.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = exam.course,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = listOf(exam.name, exam.teacher)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(1.dp))
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (exam.grade.isNotBlank()) {
            Text(
                text = exam.grade,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

@Composable
private fun EmptySectionRow(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
    )
}
