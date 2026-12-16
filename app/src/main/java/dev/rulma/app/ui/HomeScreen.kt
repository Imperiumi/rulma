package dev.rulma.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.rulma.app.Exam
import dev.rulma.app.Lesson
import dev.rulma.app.WilmaMessage
import dev.rulma.app.ui.theme.RulmaCardStripeBlue
import dev.rulma.app.ui.theme.RulmaCardStripeCyan
import dev.rulma.app.ui.theme.RulmaCardStripeGreen
import dev.rulma.app.ui.theme.RulmaCardStripeOrange
import dev.rulma.app.ui.theme.RulmaCardStripeYellow
import dev.rulma.app.ui.theme.RulmaHeaderBlue
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale

private val CardMetaStyle = TextStyle(
    fontSize = 11.sp,
    lineHeight = 14.sp,
    fontWeight = FontWeight.Normal
)

private val CardTitleStyle = TextStyle(
    fontSize = 15.sp,
    lineHeight = 19.sp,
    fontWeight = FontWeight.SemiBold
)

private val SectionTitleStyle = TextStyle(
    fontSize = 16.sp,
    lineHeight = 20.sp,
    fontWeight = FontWeight.Medium
)

/**
 * Rulma home: a blue header over a near-black background, with dense
 * horizontally scrolling card carousels for the school data.
 */
@Composable
fun HomeScreen(
    lessons: List<Lesson>,
    meals: Map<String, List<String>>,
    messages: List<WilmaMessage>,
    exams: List<Exam>,
    baseUrl: String,
    status: String,
    refreshing: Boolean,
    onMenuClick: () -> Unit,
    onSyncClick: () -> Unit,
    onMessagesClick: () -> Unit,
    onLessonClick: (Lesson) -> Unit,
    onMessageClick: (WilmaMessage) -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false
) {
    val today = remember { LocalDate.now() }
    val now = remember { LocalTime.now() }
    val targetDate = remember(lessons) {
        computeTargetDate(lessons, today, now).toString()
    }
    val dayLessons = remember(lessons, targetDate) {
        lessons
            .filter { it.date == targetDate }
            .sortedBy { parseLessonTime(it.start) ?: LocalTime.MAX }
    }
    val dayMeals = meals[targetDate].orEmpty()
    val notes = remember(lessons) {
        lessons
            .sortedByDescending { it.date }
            .flatMap { lesson -> lesson.notes.map { note -> lesson to note } }
    }
    val homework = remember(lessons) {
        lessons
            .sortedByDescending { it.date }
            .flatMap { lesson -> lesson.homework.map { text -> lesson to text } }
    }
    val targetLabel = remember(targetDate, today) { scheduleLabel(targetDate, today) }
    val host = remember(baseUrl) { baseUrl.substringAfter("://").trimEnd('/') }
    val emptyText = if (loading) "Loading…" else "Nothing here yet."

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item {
            HomeHeader(
                today = today,
                host = host,
                status = status,
                refreshing = refreshing,
                onMenuClick = onMenuClick,
                onSyncClick = onSyncClick,
                onMessagesClick = onMessagesClick
            )
        }

        item {
            HomeSection(title = "Schedule", subtitle = targetLabel) {
                if (dayLessons.isEmpty() && dayMeals.isEmpty()) {
                    EmptySectionText(if (loading) "Loading…" else "No lessons on this day.")
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(
                            dayLessons,
                            key = { it.date + it.start + it.name + it.room + it.teacher }
                        ) { lesson ->
                            ScheduleCard(lesson = lesson, onClick = { onLessonClick(lesson) })
                        }
                        if (dayMeals.isNotEmpty()) {
                            item(key = "lunch") {
                                LunchCard(meals = dayMeals, label = targetLabel)
                            }
                        }
                    }
                }
            }
        }

        item {
            HomeSection(title = "Messages") {
                if (messages.isEmpty()) {
                    EmptySectionText(if (loading) "Loading…" else "No messages.")
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(messages, key = { it.id }) { message ->
                            MessageCard(
                                message = message,
                                onClick = { onMessageClick(message) }
                            )
                        }
                    }
                }
            }
        }

        item {
            HomeSection(title = "Lesson notes") {
                if (notes.isEmpty()) {
                    EmptySectionText(if (loading) "Loading…" else "No lesson notes.")
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(notes) { (lesson, note) ->
                            NoteCard(
                                lesson = lesson,
                                note = note,
                                onClick = { onLessonClick(lesson) }
                            )
                        }
                    }
                }
            }
        }

        item {
            HomeSection(title = "Homework") {
                if (homework.isEmpty()) {
                    EmptySectionText(if (loading) "Loading…" else "No homework.")
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(homework) { (lesson, text) ->
                            HomeworkCard(
                                lesson = lesson,
                                text = text,
                                onClick = { onLessonClick(lesson) }
                            )
                        }
                    }
                }
            }
        }

        item {
            HomeSection(title = "Exams") {
                if (exams.isEmpty()) {
                    EmptySectionText(if (loading) "Loading…" else "No exams.")
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(exams, key = { it.course + it.date + it.name }) { exam ->
                            ExamCard(exam = exam)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(
    today: LocalDate,
    host: String,
    status: String,
    refreshing: Boolean,
    onMenuClick: () -> Unit,
    onSyncClick: () -> Unit,
    onMessagesClick: () -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth().background(RulmaHeaderBlue)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(bottom = 30.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onMenuClick) {
                    Icon(
                        imageVector = Icons.Filled.Menu,
                        contentDescription = "Menu",
                        tint = Color.White
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Rulma",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = today.format(
                            DateTimeFormatter.ofPattern("EEEE d.M.", Locale.ENGLISH)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                }
                IconButton(onClick = onSyncClick) {
                    if (refreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Sync",
                            tint = Color.White
                        )
                    }
                }
            }
            val meta = listOf(status, host)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (status.startsWith("Error")) {
                        Color(0xFFFFDAD6)
                    } else {
                        Color.White.copy(alpha = 0.72f)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
        FloatingActionButton(
            onClick = onMessagesClick,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp)
                .offset(y = 26.dp),
            containerColor = Color(0xFF1C86C0),
            contentColor = Color.White,
            shape = CircleShape
        ) {
            val bubbleColor = Color(0xFF1C86C0)
            Canvas(modifier = Modifier.size(24.dp)) {
                val w = size.width
                val h = size.height
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(w * 0.10f, h * 0.12f),
                    size = Size(w * 0.80f, h * 0.62f),
                    cornerRadius = CornerRadius(w * 0.16f, w * 0.16f)
                )
                val tail = Path().apply {
                    moveTo(w * 0.24f, h * 0.68f)
                    lineTo(w * 0.24f, h * 0.92f)
                    lineTo(w * 0.44f, h * 0.72f)
                    close()
                }
                drawPath(tail, Color.White)
                listOf(0.30f, 0.50f, 0.70f).forEach { x ->
                    drawCircle(
                        color = bubbleColor,
                        radius = w * 0.055f,
                        center = Offset(w * x, h * 0.43f)
                    )
                }
            }
        }
    }
}

/** Blue header used by the full Schedule and Messages pages. */
@Composable
fun RulmaSubHeader(
    title: String,
    subtitle: String,
    refreshing: Boolean,
    onMenuClick: () -> Unit,
    onSyncClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(RulmaHeaderBlue)
            .statusBarsPadding()
            .height(64.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onMenuClick) {
            Icon(
                imageVector = Icons.Filled.Menu,
                contentDescription = "Menu",
                tint = Color.White
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(onClick = onSyncClick) {
            if (refreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = Color.White,
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Sync",
                    tint = Color.White
                )
            }
        }
    }
}

@Composable
private fun HomeSection(
    title: String,
    subtitle: String? = null,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Text(
            text = title,
            style = SectionTitleStyle,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f),
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun ScheduleCard(lesson: Lesson, onClick: () -> Unit) {
    RulmaCard(
        stripe = RulmaCardStripeBlue,
        onClick = onClick,
        modifier = Modifier.width(200.dp).height(94.dp)
    ) {
        val meta = listOf(
            "${lesson.start}–${lesson.end}",
            listOf(lesson.courseCode, lesson.room)
                .filter { it.isNotBlank() }
                .joinToString(" ")
        ).filter { it.isNotBlank() }.joinToString(" · ")
        CardMeta(meta)
        Spacer(Modifier.height(4.dp))
        CardTitle(lesson.name)
    }
}

@Composable
private fun LunchCard(meals: List<String>, label: String) {
    RulmaCard(
        stripe = RulmaCardStripeGreen,
        modifier = Modifier.width(200.dp).height(94.dp)
    ) {
        CardMeta("Lounas · $label")
        Spacer(Modifier.height(4.dp))
        CardTitle(meals.joinToString(" · "))
    }
}

@Composable
private fun MessageCard(message: WilmaMessage, onClick: () -> Unit) {
    RulmaCard(
        stripe = RulmaCardStripeCyan,
        onClick = onClick,
        modifier = Modifier.width(210.dp).height(94.dp)
    ) {
        val prefix = if (message.unread) "● " else ""
        CardMeta(prefix + listOf(message.date, message.sender).filter { it.isNotBlank() }.joinToString(" · "))
        Spacer(Modifier.height(4.dp))
        CardTitle(message.subject)
    }
}

@Composable
private fun NoteCard(lesson: Lesson, note: dev.rulma.app.LessonNote, onClick: () -> Unit) {
    RulmaCard(
        stripe = RulmaCardStripeGreen,
        onClick = onClick,
        modifier = Modifier.width(210.dp).height(94.dp)
    ) {
        CardMeta(
            listOf(cardDate(lesson.date), lesson.start, lesson.name)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
        )
        Spacer(Modifier.height(4.dp))
        CardTitle(note.topic.ifBlank { note.note })
    }
}

@Composable
private fun HomeworkCard(lesson: Lesson, text: String, onClick: () -> Unit) {
    RulmaCard(
        stripe = RulmaCardStripeYellow,
        onClick = onClick,
        modifier = Modifier.width(210.dp).height(94.dp)
    ) {
        CardMeta(cardDate(lesson.date) + " · " + lesson.name)
        Spacer(Modifier.height(4.dp))
        CardTitle(text)
    }
}

@Composable
private fun ExamCard(exam: Exam) {
    RulmaCard(
        stripe = RulmaCardStripeOrange,
        modifier = Modifier.width(210.dp).height(94.dp)
    ) {
        CardMeta(
            listOf(exam.date, exam.course)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
        )
        Spacer(Modifier.height(4.dp))
        CardTitle(exam.name.ifBlank { exam.course })
    }
}

@Composable
private fun CardMeta(text: String) {
    Text(
        text = text,
        style = CardMetaStyle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun CardTitle(text: String) {
    Text(
        text = text,
        style = CardTitleStyle,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun RulmaCard(
    stripe: Color,
    modifier: Modifier,
    onClick: (() -> Unit)? = null,
    showChevron: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            CardBody(stripe, showChevron, content)
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            CardBody(stripe, showChevron, content)
        }
    }
}

@Composable
private fun CardBody(
    stripe: Color,
    showChevron: Boolean,
    content: @Composable ColumnScope.() -> Unit
) {
    Row(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .width(5.dp)
                .fillMaxHeight()
                .background(stripe)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            content = content
        )
        if (showChevron) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .padding(end = 8.dp)
                    .size(20.dp)
            )
        }
    }
}

@Composable
private fun EmptySectionText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

private fun cardDate(iso: String): String =
    runCatching {
        LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d.M.yyyy", Locale.ENGLISH))
    }.getOrDefault(iso)

private fun scheduleLabel(targetIso: String, today: LocalDate): String {
    val date = runCatching { LocalDate.parse(targetIso) }.getOrNull() ?: return targetIso
    val prefix = when {
        date == today -> "Today"
        date == today.plusDays(1) -> "Tomorrow"
        else -> date.dayOfWeek.getDisplayName(JavaTextStyle.FULL, Locale.ENGLISH)
    }
    return "$prefix, ${cardDate(targetIso)}"
}
