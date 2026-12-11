package fi.sakky.wilmafast

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import fi.sakky.wilmafast.ui.*
import fi.sakky.wilmafast.ui.theme.WilmaFastTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class WilmaServer(val name: String, val url: String)

val DEFAULT_SERVERS = listOf(
    WilmaServer("Sakky (Savon ammattiopisto)", "https://sakky.inschool.fi"),
    WilmaServer("Kuopio", "https://kuopio.inschool.fi"),
    WilmaServer("Tampere", "https://tampere.inschool.fi"),
    WilmaServer("Tredu (Tampereen seudun ammattiopisto)", "https://tredu.inschool.fi"),
    WilmaServer("Helsinki", "https://helsinki.inschool.fi"),
    WilmaServer("Stadin AO", "https://stadinao.inschool.fi"),
    WilmaServer("Espoo", "https://espoo.inschool.fi"),
    WilmaServer("Omnia", "https://omnia.inschool.fi"),
    WilmaServer("Vantaa", "https://vantaa.inschool.fi"),
    WilmaServer("Varia", "https://varia.inschool.fi"),
    WilmaServer("Oulu", "https://oulu.inschool.fi"),
    WilmaServer("OSAO", "https://osao.inschool.fi"),
    WilmaServer("Turku", "https://turku.inschool.fi"),
    WilmaServer("Jyväskylä", "https://jyvaskyla.inschool.fi"),
    WilmaServer("Gradia", "https://gradia.inschool.fi"),
    WilmaServer("Lahti", "https://lahti.inschool.fi"),
    WilmaServer("Salpaus", "https://salpaus.inschool.fi"),
    WilmaServer("Vaasa", "https://vaasa.inschool.fi"),
    WilmaServer("Vamia", "https://vamia.inschool.fi")
)

fun parseWilmaServers(raw: String): List<WilmaServer> {
    if (raw.isBlank()) return DEFAULT_SERVERS
    return try {
        val root = JSONObject(raw)
        val arr = root.optJSONArray("wilmat") ?: return DEFAULT_SERVERS
        val parsed = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val url = o.optString("url").trim().trimEnd('/')
            val name = o.optString("name").ifBlank { o.optString("municipality") }.trim()
            if (url.isNotEmpty() && name.isNotEmpty()) WilmaServer(name, url) else null
        }
        if (parsed.isNotEmpty()) parsed.sortedBy { it.name.lowercase() } else DEFAULT_SERVERS
    } catch (_: Exception) {
        DEFAULT_SERVERS
    }
}

data class LessonNote(
    val topic: String = "",
    val note: String = "",
    val teacher: String = ""
)

data class Lesson(
    val date: String,
    val day: Int,
    val start: String,
    val end: String,
    val name: String,
    val room: String,
    val teacher: String,
    val courseCode: String = "",
    val homework: List<String> = emptyList(),
    val notes: List<LessonNote> = emptyList()
)

data class Exam(
    val course: String,
    val name: String,
    val date: String,
    val grade: String,
    val verbal: String,
    val teacher: String
)

data class WilmaMessage(
    val id: String,
    val subject: String,
    val sender: String,
    val date: String,
    val body: String,
    val unread: Boolean
)

data class OverviewData(
    val baseUrl: String = "https://sakky.inschool.fi",
    val lessons: List<Lesson> = emptyList(),
    val exams: List<Exam> = emptyList(),
    val messages: List<WilmaMessage> = emptyList(),
    val error: String? = null
)

fun parseOverview(raw: String): OverviewData {
    if (raw.isBlank()) return OverviewData()
    val root = JSONObject(raw)
    if (root.has("error")) {
        return OverviewData(error = root.optString("error", "Unknown error"))
    }

    val lessonsArr = root.optJSONArray("lessons")
    val lessons = if (lessonsArr != null) {
        (0 until lessonsArr.length()).map { i ->
            val o = lessonsArr.getJSONObject(i)
            val homeworkArr = o.optJSONArray("homework")
            val homework = if (homeworkArr != null) {
                (0 until homeworkArr.length()).mapNotNull { idx ->
                    homeworkArr.optString(idx).takeIf { it.isNotBlank() }
                }
            } else emptyList()
            val notesArr = o.optJSONArray("notes")
            val notes = if (notesArr != null) {
                (0 until notesArr.length()).mapNotNull { idx ->
                    val n = notesArr.optJSONObject(idx) ?: return@mapNotNull null
                    LessonNote(
                        topic = n.optString("topic"),
                        note = n.optString("note"),
                        teacher = n.optString("teacher")
                    )
                }.filter { it.topic.isNotBlank() || it.note.isNotBlank() }
            } else emptyList()
            Lesson(
                date = o.optString("date"),
                day = o.optInt("day"),
                start = o.optString("start"),
                end = o.optString("end"),
                name = o.optString("name"),
                room = o.optString("room"),
                teacher = o.optString("teacher"),
                courseCode = o.optString("courseCode"),
                homework = homework,
                notes = notes
            )
        }
    } else emptyList()

    val examsArr = root.optJSONArray("exams")
    val exams = if (examsArr != null) {
        (0 until examsArr.length()).map { i ->
            val o = examsArr.getJSONObject(i)
            Exam(
                course = o.optString("course"),
                name = o.optString("name"),
                date = o.optString("date"),
                grade = o.optString("grade"),
                verbal = o.optString("verbal"),
                teacher = o.optString("teacher")
            )
        }
    } else emptyList()

    val msgsArr = root.optJSONArray("messages")
    val messages = if (msgsArr != null) {
        (0 until msgsArr.length()).map { i ->
            val o = msgsArr.getJSONObject(i)
            WilmaMessage(
                id = o.optString("id", "idx_$i"),
                subject = o.optString("subject"),
                sender = o.optString("sender"),
                date = o.optString("date"),
                body = o.optString("body"),
                unread = o.optBoolean("unread", false)
            )
        }
    } else emptyList()

    return OverviewData(
        baseUrl = root.optString("base_url", "https://sakky.inschool.fi"),
        lessons = lessons,
        exams = exams,
        messages = messages
    )
}

fun formatDateChip(isoDate: String): String {
    return try {
        val d = LocalDate.parse(isoDate)
        val dayName = when (d.dayOfWeek.value) {
            1 -> "Ma"
            2 -> "Ti"
            3 -> "Ke"
            4 -> "To"
            5 -> "Pe"
            6 -> "La"
            else -> "Su"
        }
        "$dayName ${d.format(DateTimeFormatter.ofPattern("d.M."))}"
    } catch (_: Exception) {
        isoDate
    }
}

@OptIn(ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cacheDir = filesDir.absolutePath
        val prefs = getSharedPreferences("wilma_prefs", Context.MODE_PRIVATE)

        setContent {
            var themeMode by remember {
                val saved = prefs.getString("theme_mode", ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name
                mutableStateOf(runCatching { ThemeMode.valueOf(saved) }.getOrDefault(ThemeMode.SYSTEM))
            }
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            WilmaFastTheme(darkTheme = darkTheme) {
                val scope = rememberCoroutineScope()

                var baseUrl by remember {
                    mutableStateOf(prefs.getString("base_url", "https://sakky.inschool.fi") ?: "https://sakky.inschool.fi")
                }
                var username by remember { mutableStateOf(prefs.getString("username", "") ?: "") }
                var password by remember { mutableStateOf(prefs.getString("password", "") ?: "") }

                var servers by remember { mutableStateOf(DEFAULT_SERVERS) }
                var showAccountSheet by remember {
                    mutableStateOf(username.isBlank() || password.isBlank())
                }

                var data by remember { mutableStateOf(OverviewData()) }
                var status by remember {
                    mutableStateOf(if (data.lessons.isNotEmpty()) "Cached" else "Ready")
                }
                var refreshing by remember { mutableStateOf(false) }
                var selectedTab by remember { mutableIntStateOf(0) }

                var openedMessage by remember { mutableStateOf<WilmaMessage?>(null) }
                var openedLesson by remember { mutableStateOf<Lesson?>(null) }
                var loadingMessageBody by remember { mutableStateOf(false) }

                val todayIso = remember { LocalDate.now().toString() }
                val availableDates = remember(data.lessons) {
                    data.lessons.map { it.date }.distinct().sorted()
                }
                var selectedDate by remember(availableDates) {
                    mutableStateOf(
                        availableDates.firstOrNull { it >= todayIso }
                            ?: availableDates.lastOrNull()
                            ?: todayIso
                    )
                }

                fun triggerSync(urlVal: String, userVal: String, passVal: String) {
                    if (userVal.isBlank() || passVal.isBlank()) {
                        showAccountSheet = true
                        return
                    }
                    scope.launch {
                        refreshing = true
                        status = "Syncing..."
                        val raw = withContext(Dispatchers.IO) {
                            WilmaBridge.refreshOverview(cacheDir, urlVal, userVal, passVal)
                        }
                        val fresh = parseOverview(raw)
                        if (fresh.error != null) {
                            status = "Error: ${fresh.error}"
                        } else {
                            data = fresh
                            status = "Synced"
                        }
                        refreshing = false
                    }
                }

                fun openMessage(msg: WilmaMessage) {
                    openedMessage = msg
                    if (msg.body.isBlank()) {
                        scope.launch {
                            loadingMessageBody = true
                            val raw = withContext(Dispatchers.IO) {
                                WilmaBridge.getMessageBody(cacheDir, baseUrl, username, password, msg.id)
                            }
                            val obj = runCatching { JSONObject(raw) }.getOrNull()
                            val fetchedBody = obj?.optString("body").orEmpty()
                            val err = obj?.optString("error").orEmpty()
                            val finalBody = when {
                                fetchedBody.isNotBlank() -> fetchedBody
                                err.isNotBlank() -> "Failed to load message: $err"
                                else -> "(Empty message)"
                            }
                            openedMessage = msg.copy(body = finalBody)
                            data = data.copy(
                                messages = data.messages.map {
                                    if (it.id == msg.id) it.copy(body = finalBody, unread = false) else it
                                }
                            )
                            loadingMessageBody = false
                        }
                    }
                }

                LaunchedEffect(Unit) {
                val cached = withContext(Dispatchers.IO) {
                    WilmaBridge.ensureLoaded()
                    parseOverview(WilmaBridge.getCachedOverview(cacheDir))
                }
                if (cached.lessons.isNotEmpty() || cached.messages.isNotEmpty() || cached.exams.isNotEmpty()) {
                    data = cached
                    status = "Cached"
                }
                launch(Dispatchers.IO) {
                    val fetched = parseWilmaServers(WilmaBridge.fetchWilmaServers())
                    withContext(Dispatchers.Main) { servers = fetched }
                }
                if (username.isNotBlank() && password.isNotBlank()) {
                    triggerSync(baseUrl, username, password)
                }
            }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    topBar = {
                        TopAppBar(
                            title = {
                                Column {
                                    Text(
                                        when (selectedTab) {
                                            0 -> "Schedule"
                                            1 -> "Messages"
                                            else -> "Exams"
                                        },
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        status,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            actions = {
                                TextButton(onClick = {
                                    themeMode = when (themeMode) {
                                        ThemeMode.SYSTEM -> ThemeMode.LIGHT
                                        ThemeMode.LIGHT -> ThemeMode.DARK
                                        ThemeMode.DARK -> ThemeMode.SYSTEM
                                    }
                                    prefs.edit().putString("theme_mode", themeMode.name).apply()
                                }) {
                                    Text(
                                        when (themeMode) {
                                            ThemeMode.SYSTEM -> "Auto"
                                            ThemeMode.LIGHT -> "Light"
                                            ThemeMode.DARK -> "Dark"
                                        },
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                                TextButton(
                                    onClick = { triggerSync(baseUrl, username, password) },
                                    enabled = !refreshing
                                ) {
                                    Text(if (refreshing) "..." else "Sync")
                                }
                                TextButton(onClick = { showAccountSheet = true }) {
                                    Text("Account")
                                }
                            }
                        )
                    },
                ) { pad ->
                    RulmaMainPagerScreen(
                        selectedTab = selectedTab,
                        onSelectedTabChange = { selectedTab = it },
                        messagesCount = data.messages.size,
                        examsCount = data.exams.size,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(pad),
                        scheduleContent = {
                            val dateChips = remember(availableDates) {
                                availableDates.map { it to formatDateChip(it) }
                            }
                            val selectedDateLabel = remember(selectedDate) {
                                formatDateChip(selectedDate)
                            }
                            val dayLessons = remember(data.lessons, selectedDate) {
                                data.lessons.filter { it.date == selectedDate }
                            }
                            Column(modifier = Modifier.fillMaxSize()) {
                                if (dateChips.isNotEmpty()) {
                                                                    LazyRow(
                                                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                                    ) {
                                                                        items(dateChips, key = { it.first }) { (date, label) ->
                                                                            FilterChip(
                                                                                selected = date == selectedDate,
                                                                                onClick = { selectedDate = date },
                                                                                label = { Text(label) }
                                                                            )
                                                                        }
                                                                    }
                                                                    Spacer(Modifier.height(8.dp))
                                                                }

                                                                if (dayLessons.isEmpty()) {
                                                                    Box(Modifier.fillMaxSize().padding(24.dp)) {
                                                                        Text(
                                                                            "No classes on $selectedDateLabel.",
                                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                        )
                                                                    }
                                                                } else {
                                                                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                                                                        items(dayLessons) { c ->
                                                                            Row(
                                                                                modifier = Modifier
                                                                                    .fillMaxWidth()
                                                                                    .clickable { openedLesson = c }
                                                                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                                                                verticalAlignment = Alignment.Top
                                                                            ) {
                                                                                Column(modifier = Modifier.width(68.dp)) {
                                                                                    Text(
                                                                                        c.start,
                                                                                        style = MaterialTheme.typography.titleSmall,
                                                                                        fontWeight = FontWeight.SemiBold,
                                                                                        color = MaterialTheme.colorScheme.primary
                                                                                    )
                                                                                    Text(
                                                                                        c.end,
                                                                                        style = MaterialTheme.typography.bodySmall,
                                                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                                    )
                                                                                }
                                                                                Spacer(Modifier.width(12.dp))
                                                                                Column(modifier = Modifier.weight(1f)) {
                                                                                    Text(
                                                                                        c.name,
                                                                                        style = MaterialTheme.typography.bodyLarge,
                                                                                        fontWeight = FontWeight.Medium
                                                                                    )
                                                                                    val meta = listOf(c.room, c.teacher)
                                                                                        .filter { it.isNotEmpty() }
                                                                                        .joinToString(" · ")
                                                                                    if (meta.isNotEmpty()) {
                                                                                        Spacer(Modifier.height(2.dp))
                                                                                        Text(
                                                                                            meta,
                                                                                            style = MaterialTheme.typography.bodySmall,
                                                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                                                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                                                        }
                                                                    }
                                                                }
                            }
                        },
                        messagesContent = {
                            Column(modifier = Modifier.fillMaxSize()) {
                                if (data.messages.isEmpty()) {
                                                                    Box(Modifier.fillMaxSize().padding(24.dp)) {
                                                                        Text(
                                                                            "No messages found.",
                                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                        )
                                                                    }
                                                                } else {
                                                                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                                                                        items(data.messages, key = { it.id }) { msg ->
                                                                            Column(
                                                                                modifier = Modifier
                                                                                    .fillMaxWidth()
                                                                                    .clickable { openMessage(msg) }
                                                                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                                                                            ) {
                                                                                Row(
                                                                                    modifier = Modifier.fillMaxWidth(),
                                                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                                                ) {
                                                                                    Text(
                                                                                        if (msg.unread) "• ${msg.subject}" else msg.subject,
                                                                                        style = MaterialTheme.typography.titleSmall,
                                                                                        fontWeight = if (msg.unread) FontWeight.Bold else FontWeight.SemiBold,
                                                                                        maxLines = 1,
                                                                                        overflow = TextOverflow.Ellipsis,
                                                                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                                                                    )
                                                                                    if (msg.date.isNotEmpty()) {
                                                                                        Text(
                                                                                            msg.date,
                                                                                            style = MaterialTheme.typography.labelSmall,
                                                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                                        )
                                                                                    }
                                                                                }
                                                                                if (msg.sender.isNotEmpty()) {
                                                                                    Spacer(Modifier.height(3.dp))
                                                                                    Text(
                                                                                        msg.sender,
                                                                                        style = MaterialTheme.typography.bodySmall,
                                                                                        color = MaterialTheme.colorScheme.primary
                                                                                    )
                                                                                }
                                                                                if (msg.body.isNotEmpty()) {
                                                                                    Spacer(Modifier.height(4.dp))
                                                                                    Text(
                                                                                        msg.body,
                                                                                        style = MaterialTheme.typography.bodySmall,
                                                                                        maxLines = 2,
                                                                                        overflow = TextOverflow.Ellipsis,
                                                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                                    )
                                                                                }
                                                                            }
                                                                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                                                        }
                                                                    }
                                                                }
                            }
                        },
                        examsContent = {
                            Column(modifier = Modifier.fillMaxSize()) {
                                if (data.exams.isEmpty()) {
                                                                    Box(Modifier.fillMaxSize().padding(24.dp)) {
                                                                        Text(
                                                                            "No exams cached yet.",
                                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                        )
                                                                    }
                                                                } else {
                                                                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                                                                        items(data.exams) { ex ->
                                                                            Row(
                                                                                modifier = Modifier
                                                                                    .fillMaxWidth()
                                                                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                                                verticalAlignment = Alignment.CenterVertically
                                                                            ) {
                                                                                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                                                                    Text(
                                                                                        ex.course,
                                                                                        style = MaterialTheme.typography.bodyLarge,
                                                                                        fontWeight = FontWeight.Medium
                                                                                    )
                                                                                    val info = listOf(ex.name, ex.date, ex.teacher)
                                                                                        .filter { it.isNotEmpty() }
                                                                                        .joinToString(" · ")
                                                                                    if (info.isNotEmpty()) {
                                                                                        Text(
                                                                                            info,
                                                                                            style = MaterialTheme.typography.bodySmall,
                                                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                                        )
                                                                                    }
                                                                                }
                                                                                Column(horizontalAlignment = Alignment.End) {
                                                                                    Text(
                                                                                        ex.grade,
                                                                                        style = MaterialTheme.typography.titleLarge,
                                                                                        fontWeight = FontWeight.Bold,
                                                                                        color = MaterialTheme.colorScheme.primary
                                                                                    )
                                                                                    if (ex.verbal.isNotEmpty()) {
                                                                                        Text(
                                                                                            ex.verbal,
                                                                                            style = MaterialTheme.typography.labelSmall,
                                                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                                        )
                                                                                    }
                                                                                }
                                                                            }
                                                                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                                                        }
                                                                    }
                                                                }
                            }
                        }
                    )
                }

                openedMessage?.let { msg ->
                    ModalBottomSheet(onDismissRequest = { openedMessage = null }) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 8.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                msg.subject,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            val meta = listOf(msg.sender, msg.date)
                                .filter { it.isNotEmpty() }
                                .joinToString(" · ")
                            if (meta.isNotEmpty()) {
                                Text(
                                    meta,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            HorizontalDivider()
                            if (loadingMessageBody && msg.body.isBlank()) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator()
                                }
                            } else {
                                Text(
                                    msg.body.ifBlank { "(No message content)" },
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                }

                openedLesson?.let { lesson ->
                    val lessonSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                    ModalBottomSheet(
                        onDismissRequest = { openedLesson = null },
                        sheetState = lessonSheetState
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                lesson.name,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (lesson.courseCode.isNotBlank()) {
                                Text(
                                    lesson.courseCode,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                listOf(formatDateChip(lesson.date), "${lesson.start}–${lesson.end}")
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val lessonMeta = listOf(lesson.room, lesson.teacher)
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                            if (lessonMeta.isNotEmpty()) {
                                Text(
                                    lessonMeta,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            HorizontalDivider()
                            LessonDetailsSection(
                                title = "Homework · Läksyt",
                                emptyText = "Ei merkittyjä läksyjä",
                                isEmpty = lesson.homework.isEmpty()
                            ) {
                                lesson.homework.forEach { item ->
                                    Text("• $item", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            LessonDetailsSection(
                                title = "Lesson notes · Tuntimerkinnät",
                                emptyText = "Ei tuntimerkintöjä",
                                isEmpty = lesson.notes.isEmpty()
                            ) {
                                lesson.notes.forEach { note ->
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        if (note.topic.isNotBlank()) {
                                            Text(
                                                note.topic,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        if (note.note.isNotBlank()) {
                                            Text(note.note, style = MaterialTheme.typography.bodyMedium)
                                        }
                                        if (note.teacher.isNotBlank()) {
                                            Text(
                                                note.teacher,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                }

                if (showAccountSheet) {
                    var draftUrl by remember(baseUrl) { mutableStateOf(baseUrl) }
                    var serverQuery by remember { mutableStateOf("") }
                    var draftUser by remember(username) { mutableStateOf(username) }
                    var draftPass by remember(password) { mutableStateOf(password) }

                    val filteredServers = remember(servers, serverQuery) {
                        val q = serverQuery.trim().lowercase()
                        if (q.isEmpty()) servers.take(25)
                        else servers.filter {
                            it.name.lowercase().contains(q) || it.url.lowercase().contains(q)
                        }.take(25)
                    }

                    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                    ModalBottomSheet(
                        onDismissRequest = { showAccountSheet = false },
                        sheetState = sheetState
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .imePadding()
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Wilma Account", style = MaterialTheme.typography.titleLarge)

                            OutlinedTextField(
                                value = serverQuery,
                                onValueChange = { serverQuery = it },
                                label = { Text("Search municipality or school (${servers.size})") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(filteredServers) { srv ->
                                    FilterChip(
                                        selected = draftUrl.trimEnd('/') == srv.url,
                                        onClick = { draftUrl = srv.url },
                                        label = { Text(srv.name) }
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = draftUrl,
                                onValueChange = { draftUrl = it },
                                label = { Text("Wilma URL (or enter any custom URL)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = draftUser,
                                onValueChange = { draftUser = it },
                                label = { Text("Username / Email") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = draftPass,
                                onValueChange = { draftPass = it },
                                label = { Text("Password") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Button(
                                onClick = {
                                    val cleanUrl = draftUrl.trim().ifEmpty { "https://sakky.inschool.fi" }
                                    val cleanUser = draftUser.trim()
                                    val cleanPass = draftPass
                                    baseUrl = cleanUrl
                                    username = cleanUser
                                    password = cleanPass
                                    prefs.edit()
                                        .putString("base_url", cleanUrl)
                                        .putString("username", cleanUser)
                                        .putString("password", cleanPass)
                                        .apply()
                                    showAccountSheet = false
                                    triggerSync(cleanUrl, cleanUser, cleanPass)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Save & Sync")
                            }
                            Spacer(Modifier.height(120.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LessonDetailsSection(
    title: String,
    emptyText: String,
    isEmpty: Boolean,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            if (isEmpty) {
                Text(
                    emptyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                content()
            }
        }
    }
}
