package fi.sakky.wilmafast.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fi.sakky.wilmafast.Lesson
import fi.sakky.wilmafast.formatDateChip
import java.time.LocalDate
import java.time.LocalTime

/** Stable wrapper so the schedule page can skip recomposition when only messages change. */
@Immutable
data class ScheduleUiData(val lessons: List<Lesson> = emptyList())

@Immutable
data class ScheduleModel(
    val dates: List<String>,
    val lessonsByDate: Map<String, List<Lesson>>,
    val labels: Map<String, String>,
    val targetDate: String
)

@Composable
fun ScheduleScreen(
    data: ScheduleUiData,
    onLessonClick: (Lesson) -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false
) {
    val model = remember(data) {
        buildScheduleModel(data.lessons, LocalDate.now(), LocalTime.now())
    }

    // Remember the user's explicit choice, but fall back to the smart target
    // when that date disappears after a refresh.
    var pickedDate by rememberSaveable { mutableStateOf("") }
    val selectedDate = pickedDate.takeIf { it in model.lessonsByDate }
        ?: defaultSelectedDate(model.dates, model.targetDate)
        ?: model.targetDate
    val dayLessons = model.lessonsByDate[selectedDate].orEmpty()

    Column(modifier = modifier.fillMaxSize()) {
        if (model.dates.isNotEmpty()) {
            DaySelector(
                dates = model.dates,
                labels = model.labels,
                selectedDate = selectedDate,
                targetDate = model.targetDate,
                onSelectDate = { pickedDate = it }
            )
            Spacer(Modifier.height(8.dp))
        }

        when {
            loading && data.lessons.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        strokeWidth = 2.5.dp
                    )
                }
            }

            dayLessons.isEmpty() -> {
                EmptyDay(
                    label = model.labels[selectedDate] ?: formatDateChip(selectedDate),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }

            else -> {
                LessonList(
                    lessons = dayLessons,
                    onLessonClick = onLessonClick,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun DaySelector(
    dates: List<String>,
    labels: Map<String, String>,
    selectedDate: String,
    targetDate: String,
    onSelectDate: (String) -> Unit
) {
    val listState = rememberLazyListState()
    var initialScrollDone by remember { mutableStateOf(false) }

    LaunchedEffect(dates) {
        if (initialScrollDone) return@LaunchedEffect
        val index = dates.indexOf(selectedDate)
        if (index >= 0) {
            // Keep one chip of context to the left when jumping to today.
            listState.scrollToItem((index - 1).coerceAtLeast(0))
            initialScrollDone = true
        }
    }

    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(dates, key = { it }) { date ->
            DayChip(
                label = labels[date] ?: date,
                selected = date == selectedDate,
                isTarget = date == targetDate,
                isPast = date < targetDate,
                onClick = { onSelectDate(date) }
            )
        }
    }
}

@Composable
private fun DayChip(
    label: String,
    selected: Boolean,
    isTarget: Boolean,
    isPast: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val containerColor = when {
        selected && !isPast -> colors.primary
        selected -> colors.surfaceContainerHighest
        isTarget -> colors.primary.copy(alpha = 0.12f)
        else -> colors.surfaceContainerHigh
    }
    val contentColor = when {
        selected && !isPast -> colors.onPrimary
        selected -> colors.onSurfaceVariant
        isTarget -> colors.primary
        isPast -> colors.onSurfaceVariant.copy(alpha = 0.55f)
        else -> colors.onSurface
    }
    val border = when {
        selected && !isPast -> null
        selected -> BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f))
        isTarget -> BorderStroke(1.5.dp, colors.primary)
        else -> null
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = containerColor,
        contentColor = contentColor,
        border = border
    ) {
        Box(
            modifier = Modifier
                .height(36.dp)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected || isTarget) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LessonList(
    lessons: List<Lesson>,
    onLessonClick: (Lesson) -> Unit,
    modifier: Modifier = Modifier
) {
    val rubberBand = rememberRubberBandOverscroll()

    LaunchedEffect(lessons) {
        rubberBand.state.reset()
    }

    Box(modifier = modifier.clipToBounds()) {
        // Disable the platform stretch effect so only our rubber band runs.
        CompositionLocalProvider(LocalOverscrollFactory provides null) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(rubberBand.connection)
                    .graphicsLayer { translationY = rubberBand.state.translation },
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(lessons) { lesson ->
                    LessonRow(lesson = lesson, onClick = { onLessonClick(lesson) })
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }
}

@Composable
private fun LessonRow(
    lesson: Lesson,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(modifier = Modifier.width(68.dp)) {
            Text(
                lesson.start,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                lesson.end,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                lesson.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            val meta = remember(lesson.room, lesson.teacher) {
                listOf(lesson.room, lesson.teacher)
                    .filter { it.isNotEmpty() }
                    .joinToString(" · ")
            }
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = "Lesson details",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .padding(start = 8.dp)
                .size(18.dp)
        )
    }
}

@Composable
private fun EmptyDay(
    label: String,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.padding(24.dp)) {
        Text(
            "No classes on $label.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

internal fun buildScheduleModel(
    lessons: List<Lesson>,
    today: LocalDate,
    now: LocalTime
): ScheduleModel {
    val grouped = lessons
        .groupBy { it.date }
        .mapValues { (_, dayLessons) ->
            dayLessons.sortedBy { parseLessonTime(it.start) ?: LocalTime.MAX }
        }
    val targetDate = computeTargetDate(lessons, today, now).toString()
    // Keep the target day in the bar even when it has no lessons (for example
    // the day after the last school day), so the empty state is selectable.
    val dates = (grouped.keys + targetDate).distinct().sorted()
    return ScheduleModel(
        dates = dates,
        lessonsByDate = grouped,
        labels = dates.associateWith(::formatDateChip),
        targetDate = targetDate
    )
}

/**
 * Picks the day the schedule should open on.
 *
 * Start with today. If today had lessons and all of them have ended, move to
 * tomorrow. If the chosen day has no lessons (for example a weekend), advance
 * to the next day that does; when no future lessons exist, keep the chosen day
 * so the empty state can explain the situation instead of jumping backwards.
 */
internal fun computeTargetDate(
    lessons: List<Lesson>,
    today: LocalDate,
    now: LocalTime
): LocalDate {
    val todayIso = today.toString()
    val todayLessons = lessons.filter { it.date == todayIso }
    val todayFinished = todayLessons.isNotEmpty() && todayLessons.all { lesson ->
        val end = parseLessonTime(lesson.end)
        end != null && !now.isBefore(end)
    }
    val start = if (todayFinished) today.plusDays(1) else today
    val startIso = start.toString()

    val nextDate = lessons.asSequence()
        .map { it.date }
        .filter { it >= startIso }
        .distinct()
        .sorted()
        .firstOrNull()

    return nextDate
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        ?: start
}

internal fun defaultSelectedDate(dates: List<String>, targetDate: String): String? {
    return dates.firstOrNull { it >= targetDate } ?: dates.lastOrNull()
}

internal fun parseLessonTime(raw: String): LocalTime? {
    return try {
        val parts = raw.trim().split(':')
        LocalTime.of(parts[0].toInt(), parts[1].toInt())
    } catch (_: Exception) {
        null
    }
}
