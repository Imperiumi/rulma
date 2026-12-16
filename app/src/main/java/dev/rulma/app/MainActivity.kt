package dev.rulma.app

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import dev.rulma.app.ui.*
import dev.rulma.app.ui.theme.ThemeMode
import dev.rulma.app.ui.theme.WilmaFastTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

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

private const val PREFS_NAME = "wilma_prefs"

/** No default tenant: users must pick a school or enter their own Wilma URL. */
private const val DEFAULT_BASE_URL = ""

/**
 * Immutable snapshot of everything persisted in [PREFS_NAME]. The credentials
 * inside it are already decrypted; disk and Keystore work happens on IO after
 * the launch frame.
 */
@Immutable
data class SavedPreferences(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val baseUrl: String = DEFAULT_BASE_URL,
    val username: String = "",
    val password: String = "",
    val menuUrl: String = "",
    val loaded: Boolean = false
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

@Immutable
data class LessonNote(
    val topic: String = "",
    val note: String = "",
    val teacher: String = ""
)

@Immutable
data class NoteEntry(
    val date: String = "",
    val start: String = "",
    val course: String = "",
    val courseCode: String = "",
    val topic: String = "",
    val note: String = "",
    val teacher: String = ""
)

@Immutable
data class HomeworkEntry(
    val date: String = "",
    val course: String = "",
    val courseCode: String = "",
    val text: String = ""
)

@Immutable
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

@Immutable
data class Exam(
    val course: String,
    val name: String,
    val date: String,
    val grade: String,
    val verbal: String,
    val teacher: String
)

@Immutable
data class WilmaMessage(
    val id: String,
    val subject: String,
    val sender: String,
    val date: String,
    val body: String,
    val unread: Boolean
)

@Immutable
data class OverviewData(
    val baseUrl: String = DEFAULT_BASE_URL,
    val studentGroup: String = "",
    val lessons: List<Lesson> = emptyList(),
    val noteEntries: List<NoteEntry> = emptyList(),
    val homeworkEntries: List<HomeworkEntry> = emptyList(),
    val exams: List<Exam> = emptyList(),
    val messages: List<WilmaMessage> = emptyList(),
    val meals: Map<String, List<String>> = emptyMap(),
    val error: String? = null
)

/**
 * Last overview held in memory so activity re-creation (rotation, returning to
 * the app) can paint the schedule without waiting for disk.
 */
private object OverviewMemory {
    @Volatile
    var last: OverviewData? = null
}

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

    val noteEntriesArr = root.optJSONArray("notes")
    val noteEntries = if (noteEntriesArr != null) {
        (0 until noteEntriesArr.length()).mapNotNull { i ->
            val o = noteEntriesArr.optJSONObject(i) ?: return@mapNotNull null
            val entry = NoteEntry(
                date = o.optString("date"),
                start = o.optString("start"),
                course = o.optString("course"),
                courseCode = o.optString("courseCode"),
                topic = o.optString("topic"),
                note = o.optString("note"),
                teacher = o.optString("teacher")
            )
            if (entry.topic.isBlank() && entry.note.isBlank()) null else entry
        }
    } else emptyList()

    val homeworkEntriesArr = root.optJSONArray("homeworks")
    val homeworkEntries = if (homeworkEntriesArr != null) {
        (0 until homeworkEntriesArr.length()).mapNotNull { i ->
            val o = homeworkEntriesArr.optJSONObject(i) ?: return@mapNotNull null
            val entry = HomeworkEntry(
                date = o.optString("date"),
                course = o.optString("course"),
                courseCode = o.optString("courseCode"),
                text = o.optString("text")
            )
            if (entry.text.isBlank()) null else entry
        }
    } else emptyList()

    return OverviewData(
        baseUrl = root.optString("base_url", DEFAULT_BASE_URL),
        studentGroup = root.optString("studentGroup").trim(),
        lessons = lessons,
        noteEntries = noteEntries,
        homeworkEntries = homeworkEntries,
        exams = exams,
        messages = messages,
        meals = OverviewCache.parseMeals(root)
    )
}

private val DATE_CHIP_FORMATTER = DateTimeFormatter.ofPattern("d.M.")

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
        "$dayName ${d.format(DATE_CHIP_FORMATTER)}"
    } catch (_: Exception) {
        isoDate
    }
}

@OptIn(ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity() {
    private val savedPreferences = mutableStateOf(SavedPreferences())
    private val cachedOverview = mutableStateOf<OverviewData?>(null)

    @Volatile
    private var preferences: SharedPreferences? = null

    private var uiInstalled = false
    private var installScheduled = false
    private var firstDrawListener: ViewTreeObserver.OnDrawListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The window background (brand colour) is the first frame. Compose is
        // installed only after that frame has been drawn, so process start and
        // disk access stay off the launch critical path.
        installUiAfterFirstFrame()
    }

    private fun installUiAfterFirstFrame() {
        val decor = window.decorView
        val listener = object : ViewTreeObserver.OnDrawListener {
            override fun onDraw() {
                if (installScheduled) return
                installScheduled = true
                // Removing a draw listener from inside onDraw is illegal on
                // recent Android versions, so do it on the next message.
                decor.post {
                    removeFirstDrawListener(decor)
                    installUi()
                }
            }
        }
        firstDrawListener = listener
        decor.viewTreeObserver.addOnDrawListener(listener)
        // Safety net for devices/windows where the draw listener is skipped.
        decor.postDelayed({ installUi() }, 1_000L)
    }

    private fun removeFirstDrawListener(decor: View) {
        val listener = firstDrawListener ?: return
        firstDrawListener = null
        runCatching { decor.viewTreeObserver.removeOnDrawListener(listener) }
    }

    private fun installUi() {
        if (uiInstalled) return
        uiInstalled = true
        removeFirstDrawListener(window.decorView)
        setContent { RulmaRoot() }
        loadPreferencesAndCache()
    }

    private fun loadPreferencesAndCache() {
        lifecycleScope.launch {
            val snapshot = withContext(Dispatchers.IO) { readPreferences() }
            savedPreferences.value = snapshot
        }
        lifecycleScope.launch {
            val overview = withContext(Dispatchers.IO) { readCachedOverview() }
            if (overview.lessons.isNotEmpty() ||
                overview.messages.isNotEmpty() ||
                overview.exams.isNotEmpty() ||
                overview.meals.isNotEmpty()
            ) {
                OverviewMemory.last = overview
            }
            cachedOverview.value = overview
        }
    }

    private fun readPreferences(): SavedPreferences {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        preferences = prefs
        val credentials = runCatching { SecureCredentials.load(prefs) }
            .getOrDefault(SecureCredentials.Credentials("", ""))
        return SavedPreferences(
            themeMode = prefs.getString("theme_mode", null)?.let { ThemeMode.fromStorageKey(it) } ?: ThemeMode.DARK,
            baseUrl = prefs.getString("base_url", DEFAULT_BASE_URL) ?: DEFAULT_BASE_URL,
            username = credentials.username,
            password = credentials.password,
            menuUrl = normalizeMenuUrl(
                prefs.getString("menu_url", "").orEmpty()
            ).orEmpty(),
            loaded = true
        )
    }

    /**
     * Reads the pre-formatted overview in pure Kotlin. The native library is
     * only loaded when an old installation has a raw cache but no formatted
     * overview, and even then this runs after the first frame.
     */
    private fun readCachedOverview(): OverviewData {
        val dir = filesDir.absolutePath
        val formatted = OverviewCache.read(dir) ?: run {
            if (!OverviewCache.hasRawCache(dir)) return OverviewData()
            runCatching {
                WilmaBridge.ensureLoaded()
                WilmaBridge.getCachedOverview(dir)
            }.getOrNull()
        } ?: return OverviewData()

        return runCatching { parseOverview(formatted) }.getOrDefault(OverviewData())
    }

    private fun setMenuUrl(url: String) {
        savedPreferences.value = savedPreferences.value.copy(menuUrl = url)
        lifecycleScope.launch(Dispatchers.IO) {
            val prefs = preferences
                ?: getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).also { preferences = it }
            prefs.edit().putString("menu_url", url).apply()
        }
    }

    private fun setThemeMode(mode: ThemeMode) {
        savedPreferences.value = savedPreferences.value.copy(themeMode = mode)
        lifecycleScope.launch(Dispatchers.IO) {
            val prefs = preferences
                ?: getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).also { preferences = it }
            prefs.edit().putString("theme_mode", mode.name).apply()
        }
    }

    private fun saveAccount(baseUrl: String, username: String, password: String) {
        savedPreferences.value = savedPreferences.value.copy(
            baseUrl = baseUrl,
            username = username,
            password = password
        )
        lifecycleScope.launch(Dispatchers.IO) {
            val prefs = preferences
                ?: getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).also { preferences = it }
            SecureCredentials.save(prefs, username, password)
            prefs.edit().putString("base_url", baseUrl).apply()
        }
    }

    @Composable
    private fun RulmaRoot() {
        val saved = savedPreferences.value
        val darkTheme = when (saved.themeMode) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }

        WilmaFastTheme(darkTheme = darkTheme) {
            val scope = rememberCoroutineScope()
            val cacheDir = remember { filesDir.absolutePath }

            val baseUrl = saved.baseUrl
            val username = saved.username
            val password = saved.password

            var servers by remember { mutableStateOf(DEFAULT_SERVERS) }
            var serversFetched by remember { mutableStateOf(false) }
            var showAccountSheet by remember { mutableStateOf(false) }
            var accountSheetChecked by remember { mutableStateOf(false) }
            var showSettingsSheet by remember { mutableStateOf(false) }

            val firstCached = cachedOverview.value
            var data by remember {
                mutableStateOf(OverviewMemory.last ?: firstCached ?: OverviewData())
            }
            var status by remember {
                mutableStateOf(
                    if (OverviewMemory.last?.lessons?.isNotEmpty() == true ||
                        firstCached?.lessons?.isNotEmpty() == true
                    ) "Cached" else "Ready"
                )
            }
            var cacheLoaded by remember {
                mutableStateOf(OverviewMemory.last != null || firstCached != null)
            }
            var refreshing by remember { mutableStateOf(false) }
            var destination by remember { mutableStateOf(RulmaDestination.Home) }
            val drawerState = rememberDrawerState(DrawerValue.Closed)
            val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }
            val closeDrawer: () -> Unit = { scope.launch { drawerState.close() } }

            var openedMessage by remember { mutableStateOf<WilmaMessage?>(null) }
            var openedLesson by remember { mutableStateOf<Lesson?>(null) }
            var loadingMessageBody by remember { mutableStateOf(false) }

            fun triggerSync(
                urlVal: String,
                userVal: String,
                passVal: String,
                menuVal: String = saved.menuUrl
            ) {
                if (urlVal.isBlank()) {
                    status = "Error: set a Wilma URL"
                    showAccountSheet = true
                    return
                }
                if (userVal.isBlank() || passVal.isBlank()) {
                    showAccountSheet = true
                    return
                }
                scope.launch {
                    refreshing = true
                    status = "Syncing..."
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            WilmaBridge.ensureLoaded()
                            WilmaBridge.refreshOverview(
                                cacheDir, urlVal, userVal, passVal, menuVal
                            ) ?: throw IllegalStateException("native bridge returned no data")
                        }
                    }
                    result.fold(
                        onSuccess = { raw ->
                            val fresh = runCatching { parseOverview(raw) }
                                .getOrElse { OverviewData(error = it.message ?: "Invalid response") }
                            if (fresh.error != null) {
                                status = "Error: ${fresh.error}"
                            } else {
                                data = fresh
                                OverviewMemory.last = fresh
                                status = "Synced"
                            }
                        },
                        onFailure = { error ->
                            status = "Error: ${error.message ?: "sync failed"}"
                        }
                    )
                    refreshing = false
                }
            }

            fun openMessage(msg: WilmaMessage) {
                openedMessage = msg
                if (msg.body.isBlank()) {
                    scope.launch {
                        loadingMessageBody = true
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                WilmaBridge.ensureLoaded()
                                WilmaBridge.getMessageBody(
                                    cacheDir, baseUrl, username, password, msg.id
                                )
                            }
                        }
                        val raw = result.getOrNull()
                        val obj = raw?.let { runCatching { JSONObject(it) }.getOrNull() }
                        val fetchedBody = obj?.optString("body").orEmpty()
                        val err = obj?.optString("error").orEmpty()
                            .ifEmpty { result.exceptionOrNull()?.message.orEmpty() }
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

            LaunchedEffect(cachedOverview.value) {
                val cached = cachedOverview.value ?: return@LaunchedEffect
                if (cached.lessons.isNotEmpty() ||
                    cached.messages.isNotEmpty() ||
                    cached.exams.isNotEmpty() ||
                    cached.meals.isNotEmpty()
                ) {
                    data = cached
                    OverviewMemory.last = cached
                    status = "Cached"
                }
                cacheLoaded = true
            }

            // Saved credentials arrive asynchronously. Decide whether to show
            // the account sheet only once, after the read completes.
            LaunchedEffect(saved.loaded) {
                if (!saved.loaded || accountSheetChecked) return@LaunchedEffect
                accountSheetChecked = true
                if (saved.username.isBlank() || saved.password.isBlank()) {
                    showAccountSheet = true
                } else {
                    triggerSync(
                        saved.baseUrl, saved.username, saved.password, saved.menuUrl
                    )
                }
            }

            // The municipality list is only needed when the account sheet is
            // opened. Keeping this network request out of cold start is a
            // measurable startup win.
            LaunchedEffect(showAccountSheet) {
                if (!showAccountSheet || serversFetched) return@LaunchedEffect
                serversFetched = true
                val fetched = withContext(Dispatchers.IO) {
                    runCatching {
                        WilmaBridge.ensureLoaded()
                        WilmaBridge.fetchWilmaServers()
                    }.getOrNull()
                }
                if (fetched != null) servers = parseWilmaServers(fetched)
            }

            ModalNavigationDrawer(
                drawerState = drawerState,
                modifier = Modifier.fillMaxSize(),
                drawerContent = {
                    ModalDrawerSheet(
                        modifier = Modifier.width(300.dp),
                        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(dev.rulma.app.ui.theme.RulmaHeaderBlue)
                                .statusBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 16.dp)
                        ) {
                            Text(
                                "Rulma",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = androidx.compose.ui.graphics.Color.White
                            )
                            val sub = listOf(status, baseUrl.substringAfter("://").trimEnd('/'))
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                            if (sub.isNotBlank()) {
                                Text(
                                    sub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        DrawerEntry(
                            label = "Home",
                            icon = Icons.Filled.Home,
                            selected = destination == RulmaDestination.Home,
                            onClick = {
                                destination = RulmaDestination.Home
                                closeDrawer()
                            }
                        )
                        DrawerEntry(
                            label = "Schedule",
                            icon = Icons.Filled.DateRange,
                            selected = destination == RulmaDestination.Schedule,
                            onClick = {
                                destination = RulmaDestination.Schedule
                                closeDrawer()
                            }
                        )
                        DrawerEntry(
                            label = "Messages",
                            icon = Icons.Filled.Email,
                            selected = destination == RulmaDestination.Messages,
                            trailing = data.messages.count { it.unread }.takeIf { it > 0 }?.toString(),
                            onClick = {
                                destination = RulmaDestination.Messages
                                closeDrawer()
                            }
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        DrawerEntry(
                            label = "Sync now",
                            icon = Icons.Filled.Refresh,
                            selected = false,
                            onClick = {
                                closeDrawer()
                                triggerSync(baseUrl, username, password, saved.menuUrl)
                            }
                        )
                        DrawerEntry(
                            label = "Account",
                            icon = Icons.Filled.AccountCircle,
                            selected = false,
                            onClick = {
                                closeDrawer()
                                showAccountSheet = true
                            }
                        )
                        DrawerEntry(
                            label = "Settings",
                            icon = Icons.Filled.Settings,
                            selected = false,
                            onClick = {
                                closeDrawer()
                                showSettingsSheet = true
                            }
                        )
                    }
                }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    when (destination) {
                        RulmaDestination.Home -> HomeScreen(
                            lessons = data.lessons,
                            meals = if (saved.menuUrl.isBlank()) emptyMap() else data.meals,
                            messages = data.messages,
                            exams = data.exams,
                            noteEntries = data.noteEntries,
                            homeworkEntries = data.homeworkEntries,
                            studentGroup = data.studentGroup,
                            username = username,
                            loading = !cacheLoaded,
                            onMenuClick = openDrawer,
                            onMessagesClick = { destination = RulmaDestination.Messages },
                            onLessonClick = { openedLesson = it },
                            onNoteClick = { entry ->
                                val match = data.lessons.firstOrNull {
                                    it.date == entry.date &&
                                        ((entry.courseCode.isNotBlank() && it.courseCode == entry.courseCode) ||
                                            (entry.course.isNotBlank() && it.name == entry.course))
                                }
                                openedLesson = match?.copy(
                                    notes = if (match.notes.any { it.note == entry.note && it.topic == entry.topic }) {
                                        match.notes
                                    } else {
                                        match.notes + LessonNote(entry.topic, entry.note, entry.teacher)
                                    }
                                ) ?: Lesson(
                                    date = entry.date,
                                    day = 0,
                                    start = entry.start,
                                    end = "",
                                    name = entry.course.ifBlank { entry.courseCode },
                                    room = "",
                                    teacher = entry.teacher,
                                    courseCode = entry.courseCode,
                                    notes = listOf(LessonNote(entry.topic, entry.note, entry.teacher))
                                )
                            },
                            onHomeworkClick = { entry ->
                                val match = data.lessons.firstOrNull {
                                    it.date == entry.date &&
                                        ((entry.courseCode.isNotBlank() && it.courseCode == entry.courseCode) ||
                                            (entry.course.isNotBlank() && it.name == entry.course))
                                }
                                openedLesson = match?.copy(
                                    homework = if (match.homework.contains(entry.text)) {
                                        match.homework
                                    } else {
                                        match.homework + entry.text
                                    }
                                ) ?: Lesson(
                                    date = entry.date,
                                    day = 0,
                                    start = "",
                                    end = "",
                                    name = entry.course.ifBlank { entry.courseCode },
                                    room = "",
                                    teacher = "",
                                    courseCode = entry.courseCode,
                                    homework = listOf(entry.text)
                                )
                            },
                            onMessageClick = { openMessage(it) },
                            modifier = Modifier.fillMaxSize()
                        )

                        RulmaDestination.Schedule -> Column(modifier = Modifier.fillMaxSize()) {
                            RulmaSubHeader(
                                title = "Schedule",
                                subtitle = status,
                                refreshing = refreshing,
                                onMenuClick = openDrawer,
                                onSyncClick = {
                                    triggerSync(baseUrl, username, password, saved.menuUrl)
                                }
                            )
                            val schedule = remember(data.lessons, data.meals, saved.menuUrl) {
                                ScheduleUiData(
                                    lessons = data.lessons,
                                    meals = if (saved.menuUrl.isBlank()) emptyMap() else data.meals
                                )
                            }
                            ScheduleScreen(
                                data = schedule,
                                loading = !cacheLoaded,
                                onLessonClick = { openedLesson = it },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        RulmaDestination.Messages -> Column(modifier = Modifier.fillMaxSize()) {
                            RulmaSubHeader(
                                title = "Messages",
                                subtitle = status,
                                refreshing = refreshing,
                                onMenuClick = openDrawer,
                                onSyncClick = {
                                    triggerSync(baseUrl, username, password, saved.menuUrl)
                                }
                            )
                            if (data.messages.isEmpty()) {
                                Box(Modifier.fillMaxSize().padding(20.dp)) {
                                    Text(
                                        if (!cacheLoaded) "Loading…" else "No messages.",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                RubberBandOverscrollContainer(
                                    modifier = Modifier.fillMaxSize(),
                                    resetKey = data.messages
                                ) { scrollModifier ->
                                    LazyColumn(
                                        modifier = scrollModifier,
                                        contentPadding = PaddingValues(vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(data.messages, key = { it.id }) { msg ->
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp)
                                                    .clickable { openMessage(msg) }
                                                    .background(
                                                        MaterialTheme.colorScheme.surfaceContainer,
                                                        RoundedCornerShape(10.dp)
                                                    )
                                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        msg.subject,
                                                        style = MaterialTheme.typography.bodyLarge,
                                                        fontWeight = if (msg.unread) FontWeight.Bold else FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                                    )
                                                    if (msg.date.isNotEmpty()) {
                                                        Text(
                                                            msg.date,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                                if (msg.sender.isNotEmpty()) {
                                                    Spacer(Modifier.height(2.dp))
                                                    Text(
                                                        msg.sender,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                if (msg.body.isNotEmpty()) {
                                                    Spacer(Modifier.height(3.dp))
                                                    Text(
                                                        msg.body,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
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

            if (showSettingsSheet) {
                SettingsSheet(
                    themeMode = saved.themeMode,
                    onThemeModeChange = { mode -> setThemeMode(mode) },
                    menuUrl = saved.menuUrl,
                    onSaveMenuUrl = { url ->
                        setMenuUrl(url)
                        if (baseUrl.isNotBlank() &&
                            username.isNotBlank() &&
                            password.isNotBlank()
                        ) {
                            triggerSync(baseUrl, username, password, url)
                        }
                    },
                    onClearMenuUrl = {
                        setMenuUrl("")
                        if (baseUrl.isNotBlank() &&
                            username.isNotBlank() &&
                            password.isNotBlank()
                        ) {
                            triggerSync(baseUrl, username, password, "")
                        }
                    },
                    onSyncNow = {
                        showSettingsSheet = false
                        triggerSync(baseUrl, username, password, saved.menuUrl)
                    },
                    onDismissRequest = { showSettingsSheet = false }
                )
            }

            if (showAccountSheet) {
                var draftUrl by remember(baseUrl) { mutableStateOf(baseUrl) }
                var serverQuery by remember { mutableStateOf("") }
                var draftUser by remember(username) { mutableStateOf(username) }
                var draftPass by remember(password) { mutableStateOf(password) }
                var urlError by remember { mutableStateOf(false) }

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
                                    onClick = {
                                        draftUrl = srv.url
                                        urlError = false
                                    },
                                    label = { Text(srv.name) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = draftUrl,
                            onValueChange = {
                                draftUrl = it
                                if (it.isNotBlank()) urlError = false
                            },
                            label = { Text("Wilma URL (or enter any custom URL)") },
                            singleLine = true,
                            isError = urlError,
                            supportingText = if (urlError) {
                                { Text("Choose a school or enter a Wilma URL") }
                            } else null,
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
                                val cleanUrl = draftUrl.trim()
                                val cleanUser = draftUser.trim()
                                val cleanPass = draftPass
                                if (cleanUrl.isBlank()) {
                                    urlError = true
                                } else {
                                    saveAccount(cleanUrl, cleanUser, cleanPass)
                                    showAccountSheet = false
                                    triggerSync(cleanUrl, cleanUser, cleanPass)
                                }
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

@Composable
private fun DrawerEntry(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    trailing: String? = null
) {
    NavigationDrawerItem(
        label = { Text(label) },
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = null) },
        badge = trailing?.let { { Text(it) } },
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurface
        )
    )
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
