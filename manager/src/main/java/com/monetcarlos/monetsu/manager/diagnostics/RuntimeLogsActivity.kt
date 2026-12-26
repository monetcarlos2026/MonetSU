package com.monetcarlos.monetsu.manager.diagnostics

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.monetcarlos.monetsu.RuntimeLog
import com.monetcarlos.monetsu.manager.*
import com.monetcarlos.monetsu.manager.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.text.DateFormat
import java.util.Date

class RuntimeLogsActivity : LogExportActivity() {
    private enum class Tab(val label: Int) {
        LIVE(R.string.ms_console_live), RECORD(R.string.ms_console_record), SAVED(R.string.ms_console_saved)
    }
    private enum class Source(val label: Int) {
        ALL(R.string.ms_filter_all), STARTUP(R.string.ms_startup_diagnostics),
        MANAGER(R.string.ms_log_manager), SERVICE(R.string.ms_log_service)
    }
    private enum class Picker { SOURCE, LEVEL, RETENTION }
    private var picker by mutableStateOf<Picker?>(null)
    private data class Event(val source: Source, val timestamp: Long, val level: RuntimeLog.Level, val line: String)
    private var tab by mutableStateOf(Tab.LIVE)
    private var source by mutableStateOf(Source.ALL)
    private var query by mutableStateOf("")
    private var startupLog by mutableStateOf<List<RuntimeLog.Entry>>(emptyList())
    private var localLog by mutableStateOf<List<RuntimeLog.Entry>>(emptyList())
    private var serviceLog by mutableStateOf<List<RuntimeLog.Entry>?>(null)
    private var filter by mutableStateOf(LogFilter.ALL)
    private var retention by mutableStateOf(LogRetention.ONE_DAY)
    private var showClearConfirmation by mutableStateOf(false)
    private var clearing by mutableStateOf(false)
    private val logAccess = Mutex()
    private val store by lazy { ConsoleRecordings(applicationContext) }
    private var recording by mutableStateOf(false)
    private var recordingStart = 0L
    private var recordingChars = 0
    private var recorded by mutableStateOf<List<Event>>(emptyList())
    private val seen = linkedSetOf<Event>()
    private var saved by mutableStateOf<List<File>>(emptyList())
    private var openedFile by mutableStateOf<File?>(null)
    private var openedText by mutableStateOf("")
    private var pendingSaves by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Diagnostics.isLoggingEnabled()) { finish(); return }
        filter = Diagnostics.filter()
        retention = Diagnostics.retention()
        showSubpage {
            ScrollViewport(header = {
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PageBackButton(::returnToParent)
                    Label(stringResource(R.string.ms_console_title), 26, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    RefreshIconButton { lifecycleScope.launch { refreshLogs(); refreshSaved() } }
                }
            }) { top, bottom ->
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 18.dp, top = top + 24.dp, end = 18.dp, bottom = bottom),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        Column(Modifier.padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SegmentedOptions(Tab.entries, tab, { stringResource(it.label) }) { tab = it }
                            Label(stringResource(R.string.ms_console_hint), 12, muted(),
                                modifier = Modifier.padding(horizontal = 2.dp))
                        }
                    }
                    if (tab != Tab.SAVED) {
                        item {
                            AppSearchField(query, R.string.ms_console_search) { query = it.take(256) }
                        }
                        item {
                            Row(
                                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterCell(stringResource(R.string.ms_console_source), stringResource(source.label),
                                    source != Source.ALL, Modifier.weight(1f)) { picker = Picker.SOURCE }
                                FilterCell(stringResource(R.string.ms_console_level), stringResource(filter.label),
                                    filter != LogFilter.ALL, Modifier.weight(1f)) { picker = Picker.LEVEL }
                                if (tab == Tab.LIVE) {
                                    FilterCell(stringResource(R.string.ms_console_retention_short), stringResource(retention.label),
                                        false, Modifier.weight(1f)) { picker = Picker.RETENTION }
                                }
                            }
                        }
                    }
                    when (tab) {
                        Tab.LIVE -> {
                            item {
                                Row(
                                    Modifier.fillMaxWidth().height(IntrinsicSize.Min)
                                        .background(paper(), optionShape).padding(3.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    ConsoleAction(stringResource(R.string.ms_log_export), Modifier.weight(1f)) {
                                        exportLog("MonetSU-runtime-log.txt", report(filtered(events())))
                                    }
                                    ConsoleAction(stringResource(R.string.ms_console_share), Modifier.weight(1f)) {
                                        share(report(filtered(events())))
                                    }
                                    ConsoleAction(stringResource(R.string.ms_console_snapshot), Modifier.weight(1f), enabled = pendingSaves == 0) {
                                        save(report(filtered(events())))
                                    }
                                    ConsoleAction(stringResource(R.string.ms_clear_logs), Modifier.weight(1f),
                                        danger = true, enabled = !clearing && !recording) { showClearConfirmation = true }
                                }
                            }
                            if (serviceLog == null && (source == Source.ALL || source == Source.SERVICE)) {
                                item { Label(stringResource(R.string.ms_log_service_missing), 14, muted()) }
                            }
                            renderEvents(filtered(events()))
                        }
                        Tab.RECORD -> {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Label(stringResource(R.string.ms_console_record_hint), 12, muted())
                                    Label(stringResource(R.string.ms_console_count, recorded.size), 14, weight = FontWeight.Medium)
                                    if (recording) {
                                        Action(stringResource(R.string.ms_console_stop_save), Modifier.fillMaxWidth(), true) { stopRecording() }
                                    } else {
                                        Action(stringResource(R.string.ms_console_start_record), Modifier.fillMaxWidth(), true) {
                                            if (pendingSaves == 0) startRecording()
                                        }
                                    }
                                }
                            }
                            renderEvents(filtered(recorded))
                        }
                        Tab.SAVED -> {
                            val selected = openedFile
                            if (selected == null) {
                                if (saved.isEmpty()) item { Label(stringResource(R.string.ms_log_empty), 14, muted()) }
                                items(saved, key = { it.name }) { file ->
                                    Block {
                                        Line(DateFormat.getDateTimeInstance().format(Date(file.lastModified())), file.name) { open(file) }
                                    }
                                }
                            } else {
                                item {
                                    Label(selected.name, 16, weight = FontWeight.SemiBold)
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Action(stringResource(R.string.ms_console_back_list), Modifier.fillMaxWidth()) { openedFile = null; openedText = "" }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Action(stringResource(R.string.ms_log_export), Modifier.weight(1f)) { exportLog(selected.name, openedText) }
                                            Action(stringResource(R.string.ms_console_share), Modifier.weight(1f)) { share(openedText) }
                                        }
                                        Action(stringResource(R.string.ms_console_delete), Modifier.fillMaxWidth(), danger = true) {
                                            lifecycleScope.launch {
                                                if (withContext(Dispatchers.IO) { store.remove(selected) }) {
                                                    openedFile = null
                                                    openedText = ""
                                                    refreshSaved()
                                                } else message(R.string.ms_log_action_failed)
                                            }
                                        }
                                    }
                                }
                                items(openedText.chunked(2000)) { line -> LogLine(line) }
                            }
                        }
                    }
                }
            }
            when (picker) {
                Picker.SOURCE -> ConsoleChoice(stringResource(R.string.ms_console_source), Source.entries, source, { stringResource(it.label) }) {
                    source = it
                }
                Picker.LEVEL -> ConsoleChoice(stringResource(R.string.ms_console_level), LogFilter.entries, filter, { stringResource(it.label) }) {
                    filter = it
                    Diagnostics.setFilter(it)
                }
                Picker.RETENTION -> ConsoleChoice(stringResource(R.string.ms_log_retention), LogRetention.entries, retention, { stringResource(it.label) }) {
                    Diagnostics.setRetention(it)
                    retention = it
                    startupLog = StartupJournal.snapshot(this@RuntimeLogsActivity)
                }
                null -> Unit
            }
            if (showClearConfirmation) ClearLogDialog({ showClearConfirmation = false }, ::clearLogs)
        }
        lifecycleScope.launch {
            refreshSaved()
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (Diagnostics.isLoggingEnabled()) {
                    refreshLogs()
                    delay(1000)
                }
                finish()
            }
        }
    }

    private suspend fun refreshLogs() = logAccess.withLock {
        serviceLog = withContext(Dispatchers.IO) { Diagnostics.readServiceLog() }
        startupLog = StartupJournal.snapshot(this@RuntimeLogsActivity)
        localLog = RuntimeLog.snapshot()
        if (recording) {
            val new = events().filter { seen.add(it) }
            val next = recorded.toMutableList()
            for (event in new) {
                if (next.size >= ConsoleRecordings.MAX_ENTRIES || recordingChars + event.line.length + 100 > ConsoleRecordings.MAX_CHARS) {
                    recorded = next
                    stopRecording()
                    return@withLock
                }
                next.add(event)
                recordingChars += event.line.length + 100
            }
            recorded = next
            if (SystemClock.elapsedRealtime() - recordingStart >= ConsoleRecordings.MAX_DURATION_MS) stopRecording()
        }
    }

    private fun events(): List<Event> = buildList {
        fun entries(source: Source, entries: List<RuntimeLog.Entry>) {
            entries.forEach { add(Event(source, it.timestamp, it.level, it.line)) }
        }
        entries(Source.STARTUP, startupLog)
        entries(Source.MANAGER, localLog)
        entries(Source.SERVICE, serviceLog.orEmpty())
    }.sortedBy { it.timestamp }

    private fun filtered(entries: List<Event>): List<Event> {
        val cutoff = retention.cutoff()
        return entries.filter {
            (tab == Tab.RECORD || it.timestamp == 0L || it.timestamp >= cutoff) &&
                (source == Source.ALL || it.source == source) &&
                (filter.level == null || it.level == filter.level) &&
                (query.isBlank() || it.line.contains(query, ignoreCase = true) || getString(it.source.label).contains(query, ignoreCase = true))
        }
    }
    private fun report(entries: List<Event>): String = buildString {
        appendLine("MonetSU ${BuildConfig.VERSION_NAME}")
        entries.asReversed().forEach {
            val line = "[${getString(it.source.label)}] ${it.line}"
            if (length + line.length + 1 > ConsoleRecordings.MAX_CHARS) return@buildString
            appendLine(line)
        }
    }
    private fun startRecording() {
        seen.clear()
        seen.addAll(events())
        recorded = emptyList()
        recordingChars = 0
        recordingStart = SystemClock.elapsedRealtime()
        recording = true
    }
    private fun stopRecording() {
        if (!recording) return
        recording = false
        seen.clear()
        save(report(recorded))
    }
    override fun onStop() {
        // Never silently record outside this visible console.
        if (recording) stopRecording()
        super.onStop()
    }
    private fun save(report: String) {
        pendingSaves++
        val storage = store
        // Finish this bounded, explicit save even if the Activity is closed.
        CoroutineScope(Dispatchers.IO).launch {
            val success = runCatching { storage.save(report) }.isSuccess
            val entries = storage.list()
            withContext(Dispatchers.Main) {
                pendingSaves--
                if (!isDestroyed) {
                    saved = entries
                    message(if (success) R.string.ms_console_saved_ok else R.string.ms_log_action_failed)
                }
            }
        }
    }
    private suspend fun refreshSaved() {
        saved = withContext(Dispatchers.IO) { store.list() }
    }
    private fun open(file: File) {
        lifecycleScope.launch {
            val report = withContext(Dispatchers.IO) { runCatching { store.read(file) }.getOrNull() }
            if (report == null) message(R.string.ms_log_action_failed)
            else { openedText = report; openedFile = file }
        }
    }
    private fun share(report: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
        runCatching { startActivity(Intent.createChooser(send, getString(R.string.ms_console_share))) }
            .onFailure { message(R.string.ms_log_action_failed) }
    }
    private fun message(label: Int) = Toast.makeText(this, label, Toast.LENGTH_SHORT).show()
    private fun clearLogs() {
        if (clearing) return
        clearing = true
        lifecycleScope.launch {
            val success = logAccess.withLock {
                val remoteCleared = withContext(Dispatchers.IO) { Diagnostics.clearRuntimeLogs() }
                startupLog = StartupJournal.snapshot(this@RuntimeLogsActivity)
                localLog = RuntimeLog.snapshot()
                if (remoteCleared && serviceLog != null) serviceLog = emptyList()
                remoteCleared
            }
            clearing = false
            message(if (success) R.string.ms_logs_cleared else R.string.ms_log_clear_failed)
        }
    }
    private fun LazyListScope.renderEvents(lines: List<Event>) {
        if (lines.isEmpty()) item { Label(stringResource(R.string.ms_log_no_matches), 14, muted()) }
        items(lines.asReversed()) { event ->
            EventLine(event)
        }
    }
    @Composable
    private fun FilterCell(title: String, value: String, active: Boolean, modifier: Modifier, select: () -> Unit) {
        Column(
            modifier.fillMaxHeight().heightIn(min = 56.dp).clip(optionShape)
                .background(if (active) accent().copy(alpha = .12f) else paper())
                .clickable(role = Role.Button, onClick = select).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Label(title, 11, muted(), lines = 2)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Label(value, 13, if (active) accent() else ink(), FontWeight.Medium, Modifier.weight(1f), lines = 2)
                Glyph("chevron_down", muted(), 13)
            }
        }
    }

    @Composable
    private fun ConsoleAction(title: String, modifier: Modifier, danger: Boolean = false, enabled: Boolean = true, click: () -> Unit) {
        val color = if (danger) Color(0xFFD63C35) else accent()
        Box(
            modifier.fillMaxHeight().heightIn(min = 48.dp).clip(optionShape)
                .clickable(enabled = enabled, role = Role.Button, onClick = click)
                .padding(horizontal = 4.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            BasicText(title, style = TextStyle(color = color.copy(alpha = if (enabled) 1f else .45f),
                fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center))
        }
    }

    @Composable
    private fun <T> ConsoleChoice(title: String, entries: List<T>, selected: T, label: @Composable (T) -> String, choose: (T) -> Unit) {
        Dialog(onDismissRequest = { picker = null }) {
            val entrance = rememberDialogEntrance()
            GlassDialogPanel(Modifier.dialogEntrance(entrance)) {
                FixedDialogLayout(
                    padding = 18.dp, spacing = 8.dp,
                    header = {
                        Label(title, 20, weight = FontWeight.SemiBold)
                    },
                    footer = {
                        Action(stringResource(R.string.ms_close), Modifier.fillMaxWidth()) { picker = null }
                    },
                ) {
                    ChoiceOptions(entries, selected, label) { picker = null; choose(it) }
                }
            }
        }
    }

    @Composable
    private fun EventLine(event: Event) {
        val line = event.line
        val header = if ('\n' in line) line.substringBefore('\n') else null
        val body = line.substringAfter('\n', line)
        Column(
            Modifier.fillMaxWidth().background(colorResource(R.color.soft), optionShape)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val levelColor = when (event.level) {
                RuntimeLog.Level.ERROR -> Color(0xFFD63C35)
                RuntimeLog.Level.WARNING -> accent()
                else -> muted()
            }
            Label(stringResource(event.source.label), 11, levelColor, FontWeight.Medium)
            if (header != null) BasicText(header, style = TextStyle(color = muted(), fontSize = 11.sp, lineHeight = 15.sp, fontFamily = FontFamily.Monospace))
            if (body.isNotEmpty()) BasicText(body, style = TextStyle(color = ink(), fontSize = 13.sp, lineHeight = 18.sp, fontFamily = FontFamily.Monospace))
        }
    }

    @Composable
    private fun LogLine(text: String) {
        BasicText(
            text,
            modifier = Modifier.fillMaxWidth().background(colorResource(R.color.soft), optionShape).padding(10.dp),
            style = TextStyle(color = ink(), fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp)
        )
    }
}
