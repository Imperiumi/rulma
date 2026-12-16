package dev.rulma.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.rulma.app.Exam
import dev.rulma.app.HomeworkEntry
import dev.rulma.app.Lesson
import dev.rulma.app.NoteEntry
import dev.rulma.app.WilmaMessage
import dev.rulma.app.ui.theme.RulmaCardGray
import dev.rulma.app.ui.theme.RulmaCardSchedule
import dev.rulma.app.ui.theme.RulmaHeaderBlue
import dev.rulma.app.ui.theme.RulmaStatusBlue
import dev.rulma.app.ui.theme.RulmaStripeGreen
import dev.rulma.app.ui.theme.RulmaStripeSchedule
import dev.rulma.app.ui.theme.RulmaStripeYellow
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale

private val SectionStyle = TextStyle(
    fontSize = 14.sp,
    lineHeight = 16.sp,
    fontWeight = FontWeight.Normal
)

private val SubtitleStyle = TextStyle(
    fontSize = 9.8.sp,
    lineHeight = 11.sp,
    fontWeight = FontWeight.Normal
)

private val MetaStyle = TextStyle(
    fontSize = 9.8.sp,
    lineHeight = 13.sp,
    fontWeight = FontWeight.Normal
)

private val CompactMetaStyle = MetaStyle.copy(fontSize = 9.2.sp)

private val TitleStyle = TextStyle(
    fontSize = 17.2.sp,
    lineHeight = 20.sp,
    fontWeight = FontWeight.Normal
)

private val DetailStyle = TextStyle(
    fontSize = 12.5.sp,
    lineHeight = 15.sp,
    fontWeight = FontWeight.Normal
)

private val MutedText = Color(0xFFC4C4C4)
private val SoftWhite = Color(0xFFE0E0E0)
private val SectionText = Color(0xFFA9A9A9)
private val ChevronGray = Color(0xFFA0A0A0)

/**
 * Home screen laid out like the original Wilma front page: a plain blue header
 * with a menu button and class caption, then flat, nearly square cards in dense
 * horizontal rows on a black background.
 */
@Composable
fun HomeScreen(
    lessons: List<Lesson>,
    meals: Map<String, List<String>>,
    messages: List<WilmaMessage>,
    exams: List<Exam>,
    noteEntries: List<NoteEntry>,
    homeworkEntries: List<HomeworkEntry>,
    studentGroup: String,
    username: String,
    loading: Boolean,
    onMenuClick: () -> Unit,
    onMessagesClick: () -> Unit,
    onLessonClick: (Lesson) -> Unit,
    onNoteClick: (NoteEntry) -> Unit,
    onHomeworkClick: (HomeworkEntry) -> Unit,
    onMessageClick: (WilmaMessage) -> Unit,
    modifier: Modifier = Modifier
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

    // Prefer the aggregated diary/homework lists from the backend. Older
    // caches only carry notes/homework attached to scheduled lessons.
    val notes = remember(noteEntries, lessons) {
        if (noteEntries.isNotEmpty()) {
            noteEntries
        } else {
            lessons
                .sortedByDescending { it.date }
                .flatMap { lesson ->
                    lesson.notes.map { note ->
                        NoteEntry(
                            date = lesson.date,
                            start = lesson.start,
                            course = lesson.name,
                            courseCode = lesson.courseCode,
                            topic = note.topic,
                            note = note.note,
                            teacher = note.teacher
                        )
                    }
                }
        }
    }
    val homework = remember(homeworkEntries, lessons) {
        if (homeworkEntries.isNotEmpty()) {
            homeworkEntries
        } else {
            lessons
                .sortedByDescending { it.date }
                .flatMap { lesson ->
                    lesson.homework.map { text ->
                        HomeworkEntry(
                            date = lesson.date,
                            course = lesson.name,
                            courseCode = lesson.courseCode,
                            text = text
                        )
                    }
                }
        }
    }
    val targetLabel = remember(targetDate, today) { scheduleLabel(targetDate, today) }
    val upcomingExams = remember(exams, today) {
        exams.filter { exam ->
            val examDate = runCatching { LocalDate.parse(exam.date.take(10)) }.getOrNull()
            examDate != null && !examDate.isBefore(today)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF111111)),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item {
            HomeHeader(
                title = greetingName(username),
                groupName = studentGroup,
                onMenuClick = onMenuClick,
                onMessagesClick = onMessagesClick
            )
        }

        item {
            HomeSection(
                title = "Schedule",
                subtitle = targetLabel,
                topPadding = 7.dp
            ) {
                if (dayLessons.isEmpty() && dayMeals.isEmpty()) {
                    EmptySectionText(if (loading) "Loading…" else "No lessons on this day.")
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(15.dp)
                    ) {
                        items(
                            dayLessons,
                            key = { it.date + it.start + it.name + it.room + it.teacher }
                        ) { lesson ->
                            ScheduleCard(lesson = lesson, onClick = { onLessonClick(lesson) })
                        }
                        if (dayMeals.isNotEmpty()) {
                            item(key = "lunch") {
                                LunchCard(meals = dayMeals)
                            }
                        }
                    }
                }
            }
        }

        item {
            HomeSection(title = "Messages", topPadding = 13.dp) {
                if (messages.isEmpty()) {
                    EmptySectionText(if (loading) "Loading…" else "No messages.")
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 11.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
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
            HomeSection(title = "Lesson notes", topPadding = 15.dp) {
                if (notes.isEmpty()) {
                    EmptySectionText(if (loading) "Loading…" else "No lesson notes.")
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 11.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(notes) { entry ->
                            NoteCard(
                                entry = entry,
                                onClick = { onNoteClick(entry) }
                            )
                        }
                    }
                }
            }
        }

        item {
            HomeSection(title = "Homework", topPadding = 11.dp) {
                if (homework.isEmpty()) {
                    EmptySectionText(if (loading) "Loading…" else "No homework.")
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 11.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(homework) { entry ->
                            HomeworkCard(
                                entry = entry,
                                onClick = { onHomeworkClick(entry) }
                            )
                        }
                    }
                }
            }
        }

        item {
            HomeSection(title = "Exams", topPadding = 12.dp, contentGap = 12.dp) {
                if (upcomingExams.isEmpty()) {
                    EmptySectionText(if (loading) "Loading…" else "No upcoming exams.")
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 11.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(upcomingExams, key = { it.course + it.date + it.name + it.teacher }) { exam ->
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
    title: String,
    groupName: String,
    onMenuClick: () -> Unit,
    onMessagesClick: () -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth().background(RulmaHeaderBlue)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(RulmaStatusBlue)
                    .windowInsetsPadding(WindowInsets.statusBars)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(136.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 2.dp, top = 1.5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onMenuClick,
                        modifier = Modifier
                            .size(52.dp)
                            .offset(x = (-0.5).dp, y = (-0.5).dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Menu,
                            contentDescription = "Menu",
                            tint = Color.White,
                            modifier = Modifier.size(25.dp)
                        )
                    }
                    Text(
                        text = title,
                        style = TextStyle(
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Normal
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 18.dp, end = 8.dp)
                    )
                }
                if (groupName.isNotBlank()) {
                    Text(
                        text = groupName,
                        style = TextStyle(
                            fontSize = 12.5.sp,
                            lineHeight = 14.5.sp,
                            fontWeight = FontWeight.Normal
                        ),
                        color = Color(0xFFBDE6FA),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(start = 8.dp, end = 8.dp, bottom = 0.dp)
                    )
                }
            }
        }
        Surface(
            onClick = onMessagesClick,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 5.5.dp)
                .offset(y = 22.dp)
                .size(45.dp),
            shape = CircleShape,
            color = RulmaHeaderBlue,
            shadowElevation = 0.dp,
            tonalElevation = 0.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                ChatBubbleIcon(color = Color.White)
            }
        }
    }
}

@Composable
private fun ChatBubbleIcon(color: Color) {
    val lineColor = Color(0xFF0E4C61)
    Canvas(modifier = Modifier.size(24.dp).offset(y = 1.dp)) {
        val bodyLeft = 4.4.dp.toPx()
        val bodyTop = 3.4.dp.toPx()
        val bodyWidth = 15.6.dp.toPx()
        val bodyHeight = 11.8.dp.toPx()
        val radius = 1.8.dp.toPx()
        // Filled speech bubble with a small tail at the bottom-left.
        drawRoundRect(
            color = color,
            topLeft = Offset(bodyLeft, bodyTop),
            size = Size(bodyWidth, bodyHeight),
            cornerRadius = CornerRadius(radius, radius)
        )
        val tailX = bodyLeft + 1.0.dp.toPx()
        val tailTop = bodyTop + bodyHeight - 1.0.dp.toPx()
        val tailBottom = bodyTop + bodyHeight + 3.4.dp.toPx()
        val tailInnerX = bodyLeft + 4.6.dp.toPx()
        val tailInnerY = bodyTop + bodyHeight - 0.6.dp.toPx()
        val tail = Path().apply {
            moveTo(tailX, tailTop)
            lineTo(tailX, tailBottom)
            lineTo(tailInnerX, tailInnerY)
            close()
        }
        drawPath(path = tail, color = color)
        // Three short blue text lines inside the white bubble.
        val lineStart = bodyLeft + 2.1.dp.toPx()
        val lineEnd = lineStart + 10.2.dp.toPx()
        val lineWidth = 0.9.dp.toPx()
        listOf(3.1.dp, 5.8.dp, 8.5.dp).forEach { offset ->
            val y = bodyTop + offset.toPx()
            drawLine(
                color = lineColor,
                start = Offset(lineStart, y),
                end = Offset(lineEnd, y),
                strokeWidth = lineWidth,
                cap = StrokeCap.Round
            )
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
    Column(modifier = Modifier.fillMaxWidth().background(RulmaHeaderBlue)) {
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .background(RulmaStatusBlue)
                .windowInsetsPadding(WindowInsets.statusBars)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onMenuClick, modifier = Modifier.size(52.dp)) {
                Icon(
                    imageVector = Icons.Filled.Menu,
                    contentDescription = "Menu",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = TextStyle(
                        fontSize = 19.sp,
                        lineHeight = 23.sp,
                        fontWeight = FontWeight.Normal
                    ),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = TextStyle(fontSize = 11.sp, lineHeight = 13.sp),
                        color = Color(0xFFD2E5EF),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onSyncClick, modifier = Modifier.size(44.dp)) {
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
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeSection(
    title: String,
    topPadding: Dp,
    subtitle: String? = null,
    contentGap: Dp = 11.dp,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = topPadding)) {
        Text(
            text = title,
            style = SectionStyle,
            color = SectionText,
            modifier = Modifier.padding(start = 9.dp, end = 8.dp)
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = SubtitleStyle,
                color = Color(0xFFA8A8A8),
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        } else {
            Spacer(Modifier.height(contentGap))
        }
        content()
    }
}

@Composable
private fun ScheduleCard(lesson: Lesson, onClick: () -> Unit) {
    val timeText = "${cardClock(lesson.start)} - ${cardClock(lesson.end)}"
    val codeText = scheduleRoomLabel(lesson.room)
    ReferenceCard(
        width = 140.dp,
        height = 73.dp,
        background = RulmaCardSchedule,
        stripe = RulmaStripeSchedule,
        stripeWidth = 7.dp,
        topPadding = 1.dp,
        chevronTint = Color(0xFFD0D0D0),
        onClick = onClick
    ) {
        CardMeta(timeText, compact = true)
        Spacer(Modifier.height(3.dp))
        CardTitle(lesson.name, maxLines = 1)
        Spacer(Modifier.height(3.dp))
        CardDetail(codeText)
    }
}

@Composable
private fun LunchCard(meals: List<String>) {
    ReferenceCard(
        width = 140.dp,
        height = 73.dp,
        background = RulmaCardSchedule,
        stripe = RulmaStripeSchedule,
        stripeWidth = 7.dp,
        topPadding = 3.dp,
        chevronTint = Color(0xFFD0D0D0)
    ) {
        CardMeta("Lounas", compact = true)
        Spacer(Modifier.height(1.dp))
        CardTitle(meals.joinToString(" · "), maxLines = 2)
    }
}

@Composable
private fun MessageCard(message: WilmaMessage, onClick: () -> Unit) {
    ReferenceCard(
        width = 240.dp,
        height = 82.dp,
        background = RulmaCardGray,
        topPadding = 10.3.dp,
        onClick = onClick
    ) {
        CardMeta(formatCardDate(message.date))
        Spacer(Modifier.height(1.5.dp))
        CardTitle(message.subject, maxLines = 2)
        if (message.sender.isNotBlank()) {
            Spacer(Modifier.height(1.5.dp))
            CardDetail(message.sender, color = Color(0xFFD2D2D2))
        }
    }
}

@Composable
private fun NoteCard(entry: NoteEntry, onClick: () -> Unit) {
    val noteLines = entry.note
        .split('\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    val mainText = noteLines.firstOrNull()
        ?.takeIf { it.isNotBlank() }
        ?: entry.topic.ifBlank { entry.course }
    val details = buildList {
        noteLines.drop(1).forEach { if (it.isNotBlank() && it != mainText) add(it) }
        if (entry.topic.isNotBlank() && entry.topic != mainText && !contains(entry.topic)) {
            add(entry.topic)
        }
        if (entry.course.isNotBlank() && entry.course != mainText && !contains(entry.course)) {
            add(entry.course)
        }
    }.take(2)
    val combined = listOf(entry.topic, entry.note).joinToString(" ")
    val isLate = combined.contains("Myöhäst", ignoreCase = true) ||
        combined.contains("tuntila", ignoreCase = true) ||
        combined.contains("myöh", ignoreCase = true)
    ReferenceCard(
        width = 240.dp,
        height = 83.dp,
        background = RulmaCardGray,
        stripe = if (isLate) RulmaStripeYellow else RulmaStripeGreen,
        stripeWidth = 7.dp,
        topPadding = 1.dp,
        onClick = onClick
    ) {
        CardMeta(noteTimeLabel(entry.date, entry.start))
        Spacer(Modifier.height(2.dp))
        CardTitle(mainText, maxLines = 1)
        if (details.isNotEmpty()) {
            Spacer(Modifier.height(4.5.dp))
        }
        details.forEachIndexed { index, line ->
            if (index > 0) Spacer(Modifier.height(1.5.dp))
            CardDetail(line, maxLines = 1)
        }
    }
}

@Composable
private fun HomeworkCard(entry: HomeworkEntry, onClick: () -> Unit) {
    ReferenceCard(
        width = 240.dp,
        height = 97.dp,
        background = RulmaCardGray,
        topPadding = 10.dp,
        onClick = onClick
    ) {
        CardMeta(cardDate(entry.date))
        Spacer(Modifier.height(1.5.dp))
        CardTitle(entry.course, maxLines = 2)
        if (entry.text.isNotBlank()) {
            Spacer(Modifier.height(4.5.dp))
            CardDetail(entry.text, maxLines = 2)
        }
    }
}

@Composable
private fun ExamCard(exam: Exam) {
    val lines = listOf(exam.course, exam.teacher, exam.verbal)
        .map { it.trim() }
        .filter { it.isNotBlank() }
    val details = when {
        lines.isEmpty() -> ""
        else -> lines.joinToString("\n")
    }
    ReferenceCard(
        width = 240.dp,
        height = 80.dp,
        background = RulmaCardGray,
        topPadding = 10.5.dp,
        chevronTint = Color(0xFF9E9E9E)
    ) {
        CardMeta(cardDate(exam.date))
        Spacer(Modifier.height(1.dp))
        CardTitle(exam.name.ifBlank { exam.course }, maxLines = 1)
        if (details.isNotBlank()) {
            Spacer(Modifier.height(5.dp))
            CardDetail(details, maxLines = 2)
        }
    }
}

@Composable
private fun CardMeta(text: String, color: Color = MutedText, compact: Boolean = false) {
    Text(
        text = text,
        style = if (compact) CompactMetaStyle else MetaStyle,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun CardTitle(text: String, maxLines: Int) {
    Text(
        text = text,
        style = TitleStyle,
        color = Color.White,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(end = 19.dp)
    )
}

@Composable
private fun CardDetail(text: String, maxLines: Int = 1, color: Color = SoftWhite) {
    Text(
        text = text,
        style = DetailStyle,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun ReferenceCard(
    width: Dp,
    height: Dp,
    background: Color,
    onClick: (() -> Unit)? = null,
    stripe: Color? = null,
    stripeWidth: Dp = 7.dp,
    topPadding: Dp = 4.dp,
    chevronTint: Color = ChevronGray,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(2.dp)
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .shadow(elevation = 3.dp, shape = shape, clip = false)
            .clip(shape)
            .background(background)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            if (stripe != null) {
                Box(
                    modifier = Modifier
                        .width(stripeWidth)
                        .fillMaxHeight()
                        .background(stripe)
                )
            }
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = when {
                                stripe == null -> 10.dp
                                background == RulmaCardSchedule -> 6.dp
                                else -> 1.dp
                            },
                            end = 5.dp,
                            top = topPadding,
                            bottom = 2.dp
                        ),
                    content = content
                )
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = chevronTint,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 7.dp)
                        .size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun EmptySectionText(text: String) {
    Text(
        text = text,
        style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
        color = MutedText,
        modifier = Modifier.padding(horizontal = 8.dp)
    )
}

private fun greetingName(username: String): String {
    val local = username.substringBefore('@').trim()
    if (local.isEmpty()) return "Rulma"
    val parts = local
        .split('.', '_', '-', ' ')
        .filter { it.isNotBlank() }
        .map { word -> word.replaceFirstChar { ch -> ch.titlecase(Locale.getDefault()) } }
    return if (parts.isEmpty()) "Rulma" else "Hei, ${parts.joinToString(" ")}"
}

private fun cardClock(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val withoutLeadingZero = if (trimmed.length >= 2 && trimmed[0] == '0' && trimmed[1].isDigit()) {
        trimmed.substring(1)
    } else {
        trimmed
    }
    return withoutLeadingZero.replace(':', '.')
}

private fun cardDate(iso: String): String {
    val value = iso.trim()
    if (value.isEmpty()) return ""
    val datePart = value.take(10)
    val rest = value.drop(10).trim()
    return runCatching {
        val formatted = LocalDate.parse(datePart)
            .format(DateTimeFormatter.ofPattern("d.M.yyyy", Locale.ENGLISH))
        if (rest.isNotEmpty()) "$formatted $rest" else formatted
    }.getOrDefault(value.replace('-', '.'))
}

private fun formatCardDate(raw: String): String = cardDate(raw)

private fun noteTimeLabel(date: String, start: String): String {
    val datePart = cardDate(date).substringBefore(' ')
    val timePart = cardClock(start)
    return listOf(datePart, timePart).filter { it.isNotBlank() }.joinToString(" ")
}

private fun scheduleRoomLabel(room: String): String {
    val raw = room.trim()
    if (raw.isEmpty()) return ""
    val first = raw.split(',').map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return ""
    // Wilma room captions look like "KS_A2TS06_Giga (laitetila)" or
    // "KS_U5OP03 (U536)_Oppimistila 35"; show the short room code on cards.
    val parts = first.split('_')
    if (parts.size >= 2 && parts[0].equals("KS", ignoreCase = true)) {
        val code = parts[1].substringBefore(" (").trim()
        if (code.isNotEmpty()) return code
    }
    return first
}

private fun scheduleLabel(targetIso: String, today: LocalDate): String {
    val date = runCatching { LocalDate.parse(targetIso) }.getOrNull() ?: return targetIso
    val prefix = when {
        date == today -> "Today"
        date == today.plusDays(1) -> "Tomorrow"
        else -> date.dayOfWeek.getDisplayName(JavaTextStyle.FULL, Locale.ENGLISH)
    }
    return "$prefix ${cardDate(targetIso)}"
}
