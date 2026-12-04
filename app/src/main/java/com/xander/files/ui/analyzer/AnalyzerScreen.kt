package com.xander.files.ui.analyzer

import com.xander.files.L
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.xander.files.R
import com.xander.files.data.analyzer.AnalysisResult
import com.xander.files.data.analyzer.JunkKind
import com.xander.files.data.analyzer.StorageAnalyzer
import com.xander.files.data.settings.SettingsRepository
import com.xander.files.data.storage.StorageVolumes
import com.xander.files.data.storage.VolumeInfo
import com.xander.files.data.transfer.TransferManager
import com.xander.files.data.transfer.TransferRequest
import com.xander.files.data.transfer.TransferType
import com.xander.files.domain.fs.FileCategory
import com.xander.files.domain.fs.FileEntry
import com.xander.files.domain.fs.FsPath
import com.xander.files.ui.common.CategoryIcon
import com.xander.files.ui.common.ConfirmDialog
import com.xander.files.ui.common.FileIcons
import com.xander.files.ui.common.Format
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class AnalyzerTab(val label: Int) {
    OVERVIEW(R.string.an_overview), ALL(R.string.an_all_files), LARGE(R.string.an_large_files), FOLDERS(R.string.an_folders), DUPLICATES(R.string.an_duplicates),
    JUNK(R.string.an_junk), EMPTY(R.string.an_empty_folders), APKS(R.string.an_old_apks), RECENT(R.string.an_recent), UNREADABLE(R.string.an_unreadable),
}

@HiltViewModel
class AnalyzerViewModel @Inject constructor(
    private val analyzer: StorageAnalyzer,
    private val storage: StorageVolumes,
    private val transfers: TransferManager,
    private val settings: SettingsRepository,
    private val apps: com.xander.files.data.apps.AppRepository,
    val shizuku: com.xander.files.data.fs.shizuku.ShizukuFileSystemProvider,
    private val rootFs: com.xander.files.data.fs.root.RootFileSystemProvider,
) : ViewModel() {
    /** Installed apps' APK + data + cache (needs Usage access); null when not granted. */
    val appBytes = MutableStateFlow<Long?>(null)
    val error = MutableStateFlow<String?>(null)
    fun usageAccessIntent() = apps.usageAccessIntent()
    fun hasUsageAccess() = apps.hasUsageAccess()
    /** Android itself (outside the data partition), shown for internal storage. */
    val systemBytes = MutableStateFlow(0L)
    val primaryRoot get() = storage.primaryRoot
    fun loadAppBytes() = viewModelScope.launch(Dispatchers.IO) {
        // Shizuku or root can switch on usage access for us (what "adb shell appops" does), so nobody has to find it in Settings.
        if (!apps.hasUsageAccess()) {
            val cmd = "appops set ${com.xander.files.BuildConfig.APPLICATION_ID} GET_USAGE_STATS allow"
            if (runCatching { shizuku.isAvailable() }.getOrDefault(false)) runCatching { shizuku.exec(cmd) }
            else if (rootMode.value && runCatching { rootFs.isAvailable() }.getOrDefault(false)) runCatching { com.topjohnwu.superuser.Shell.cmd(cmd).exec() }
        }
        systemBytes.value = apps.systemBytes(storage.space(storage.primaryRoot).first)
        val usage = apps.appUsage()
        appUsage.value = usage.orEmpty()
        appBytes.value = usage?.sumOf { it.total }
    }

    /** Every app's size, biggest first (empty until usage access is allowed). */
    val appUsage = MutableStateFlow<List<com.xander.files.data.apps.AppUsage>>(emptyList())
    val cacheMessage = MutableStateFlow<String?>(null)
    fun appInfoIntent(pkg: String) = apps.appInfoIntent(pkg)

    /** Asks Android to empty every app's cache (as `adb shell pm trim-caches` does) and reports what was really freed. */
    fun clearAllCaches() = viewModelScope.launch(Dispatchers.IO) {
        val before = storage.space(storage.primaryRoot).second
        val cmd = "pm trim-caches 999G"
        val out = when {
            runCatching { shizuku.isAvailable() }.getOrDefault(false) -> runCatching { shizuku.exec(cmd) }.getOrElse { it.message ?: "" }
            rootMode.value && runCatching { rootFs.isAvailable() }.getOrDefault(false) -> runCatching { com.topjohnwu.superuser.Shell.cmd(cmd).exec().out.joinToString("\n") }.getOrElse { it.message ?: "" }
            else -> { cacheMessage.value = "needs_shizuku"; return@launch }
        }
        kotlinx.coroutines.delay(1500)
        val freed = storage.space(storage.primaryRoot).second - before
        cacheMessage.value = if (freed > 0) "freed:$freed" else "none:${out.trim().take(200)}"
        loadAppBytes()
    }
    fun unlockShizuku() = viewModelScope.launch { shizuku.requestPermission() }
    fun unlockRoot() = viewModelScope.launch { if (rootFs.requestRoot()) { settings.update { it.copy(rootMode = true) }; scan() } }
    val rootMode = settings.settings.map { it.rootMode }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val result = MutableStateFlow(analyzer.last)
    val progress = analyzer.progress
    val running = MutableStateFlow(false)
    val volumes = MutableStateFlow<List<VolumeInfo>>(emptyList())
    val root = MutableStateFlow<FsPath?>(analyzer.last?.root)
    val selection = MutableStateFlow<Set<FsPath>>(emptySet())
    val folder = MutableStateFlow<FsPath?>(null)
    private var job: Job? = null

    init {
        // Shizuku allowed or started while (or after) a scan found blocked folders: scan again so they are counted.
        viewModelScope.launch {
            shizuku.state.collect { st ->
                if (st == com.xander.files.data.fs.shizuku.ShizukuState.READY && !running.value && result.value?.unreadable?.isNotEmpty() == true) scan()
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            volumes.value = storage.volumes()
            if (root.value == null) { root.value = volumes.value.firstOrNull()?.root; scan() }
        }
    }

    fun scan() {
        val r = root.value ?: return
        job?.cancel()
        job = viewModelScope.launch {
            running.value = true; selection.value = emptySet(); error.value = null
            try { result.value = analyzer.analyze(r) { walked -> result.value = walked; folder.value = r }; folder.value = r }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Throwable) { error.value = e.message ?: e.javaClass.simpleName }
            finally { running.value = false }
            loadAppBytes()
        }
    }

    fun setRoot(p: FsPath) { if (p != root.value) result.value = null; root.value = p; scan() }
    fun toggle(p: FsPath) { selection.value = selection.value.let { if (p in it) it - p else it + p } }
    fun selectAll(paths: List<FsPath>) { selection.value = selection.value + paths }
    fun clear() { selection.value = emptySet() }
    fun openFolder(p: FsPath?) { folder.value = p }

    /** Deletes through the transfer engine and removes the items from the current views. */
    fun deleteSelected(permanent: Boolean) = viewModelScope.launch {
        val sel = selection.value.toList(); if (sel.isEmpty()) return@launch
        val toBin = !permanent && settings.settings.first().recycleBinEnabled
        transfers.enqueue(TransferRequest(if (toBin) TransferType.RECYCLE else TransferType.DELETE, sel.map { it.toString() }, null, L.s(R.string.m_cleaning_n, sel.size)))
        val gone = sel.toSet()
        result.value = result.value?.let { r ->
            r.copy(
                largest = r.largest.filter { it.path !in gone }, recent = r.recent.filter { it.path !in gone },
                duplicates = r.duplicates.map { g -> g.copy(files = g.files.filter { it.path !in gone }) }.filter { it.files.size > 1 },
                emptyFolders = r.emptyFolders.filter { it.path !in gone }, junk = r.junk.filter { it.entry.path !in gone },
                oldApks = r.oldApks.filter { it.entry.path !in gone },
                archiveCopies = r.archiveCopies.filter { it.archive.path !in gone && it.folder !in gone },
            )
        }
        selection.value = emptySet()
    }
}

@Composable
fun AnalyzerScreen(onBack: () -> Unit, onOpenFolder: (FsPath) -> Unit, vm: AnalyzerViewModel = hiltViewModel()) {
    val r by vm.result.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val sel by vm.selection.collectAsStateWithLifecycle()
    val volumes by vm.volumes.collectAsStateWithLifecycle()
    val root by vm.root.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf(AnalyzerTab.ALL) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) vm.loadAppBytes() }
        lifecycle.addObserver(o); onDispose { lifecycle.removeObserver(o) }
    }
    var confirm by remember { mutableStateOf(false) }
    Scaffold(topBar = {
        TopAppBar(
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
            title = { Text(if (sel.isEmpty()) stringResource(R.string.analyzer) else "${sel.size}") },
            actions = {
                if (sel.isNotEmpty()) IconButton(onClick = { confirm = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
                IconButton(onClick = vm::scan, enabled = !running) { Icon(Icons.Filled.Refresh, stringResource(R.string.rescan)) }
            }
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                volumes.forEach { v -> FilterChip(root == v.root, { vm.setRoot(v.root) }, label = { Text(v.label) }) }
                // Whole device (/system, /data, …) needs root.
                if (vm.rootMode.collectAsStateWithLifecycle().value) {
                    val dev = FsPath(FsPath.SCHEME_ROOT, "", "/")
                    FilterChip(root == dev, { vm.setRoot(dev) }, label = { Text(stringResource(R.string.root_folder)) })
                }
            }
            if (running && r == null) {
                // The walk takes a while on a full phone: something to play meanwhile, with the progress above it.
                Column(Modifier.fillMaxSize()) {
                    progress?.let { p -> Text(stringResource(R.string.an_scanning, p.files, Format.size(p.bytes)), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(16.dp, 8.dp)) }
                    WaitingGame(Modifier.fillMaxWidth().weight(1f))
                }
                return@Column
            }
            if (running) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                progress?.let { p ->
                    Text(if (p.phase == "scan") stringResource(R.string.an_scanning, p.files, Format.size(p.bytes)) else stringResource(R.string.an_hashing, p.files, p.bytes),
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp, 4.dp))
                    p.current?.let { Text(it, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, modifier = Modifier.padding(horizontal = 16.dp)) }
                }
            }
            val res = r
            val err by vm.error.collectAsStateWithLifecycle()
            err?.let { Text(stringResource(R.string.an_failed, it), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
            if (res == null) { if (!running) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Button(onClick = vm::scan) { Text(stringResource(R.string.an_start)) } }; return@Column }
            ScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 8.dp) {
                AnalyzerTab.entries.forEach { t -> Tab(tab == t, { tab = t; vm.clear() }, text = { Text(stringResource(t.label)) }) }
            }
            when (tab) {
                AnalyzerTab.OVERVIEW -> Overview(res, vm, onOpenFolder)
                AnalyzerTab.ALL -> AllFiles(res, sel, vm, onOpenFolder)
                AnalyzerTab.UNREADABLE -> Unreadable(res, onOpenFolder)
                AnalyzerTab.LARGE -> FileList(res.largest, sel, vm, onOpenFolder)
                AnalyzerTab.FOLDERS -> FolderTree(res, vm, onOpenFolder)
                AnalyzerTab.RECENT -> FileList(res.recent, sel, vm, onOpenFolder)
                AnalyzerTab.EMPTY -> FileList(res.emptyFolders, sel, vm, onOpenFolder)
                AnalyzerTab.APKS -> FileList(res.oldApks.map { it.entry }, sel, vm, onOpenFolder) { e ->
                    res.oldApks.firstOrNull { it.entry.path == e.path }?.let { "${it.packageName} ${it.versionName} · ${if (it.reason == "installed") stringResource(R.string.an_already_installed) else stringResource(R.string.an_newer_copy)}" }
                }
                AnalyzerTab.JUNK -> FileList(res.junk.map { it.entry.copy(size = it.size) }, sel, vm, onOpenFolder) { e ->
                    res.junk.firstOrNull { it.entry.path == e.path }?.let { j -> stringResource(junkLabel(j.kind)) + (j.note?.let { " · $it" } ?: "") }
                }
                AnalyzerTab.DUPLICATES -> Duplicates(res, sel, vm)
            }
        }
    }
    if (confirm) ConfirmDialog(stringResource(R.string.delete), stringResource(R.string.an_delete_confirm, sel.size), stringResource(R.string.delete),
        onDismiss = { confirm = false }, onConfirm = { confirm = false; vm.deleteSelected(false) })
}

@Composable
private fun Overview(r: AnalysisResult, vm: AnalyzerViewModel, onOpenFolder: (FsPath) -> Unit) {
    val appBytes by vm.appBytes.collectAsStateWithLifecycle()
    val usage by vm.appUsage.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        // Where the phone's "used" space goes. Files alone never add up to it: apps, blocked folders and the system are invisible to a file scan.
        if (r.volumeTotal > 0) item {
            val primary = r.root.path == vm.primaryRoot
            val system by vm.systemBytes.collectAsStateWithLifecycle()
            val sys = if (primary) system else 0L
            val used = r.volumeTotal - r.volumeFree + sys
            // App sizes from Android already include Android/data and Android/obb, so those folders are not counted twice.
            val apps = if (primary) appBytes else 0L
            val appDirs = if (primary && apps != null) listOf("Android/data", "Android/obb").sumOf { r.folderTree[r.root.child("Android").child(it.substringAfter('/'))]?.size ?: 0L } else 0L
            val files = (r.totalBytes - appDirs).coerceAtLeast(0)
            Column(Modifier.padding(bottom = 12.dp)) {
                Text(stringResource(R.string.an_used_breakdown, Format.size(used)), style = MaterialTheme.typography.titleMedium)
                SpaceRow(stringResource(R.string.an_part_files, r.files), files)
                if (apps != null) { if (primary) SpaceRow(stringResource(R.string.an_part_apps), apps) }
                else Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.an_part_apps_unknown), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { runCatching { ctx.startActivity(vm.usageAccessIntent()) } }) { Text(stringResource(R.string.grant)) }
                }
                if (sys > 0) SpaceRow(stringResource(R.string.an_part_system), sys)
                SpaceRow(stringResource(if (!primary) R.string.an_part_rest_card else if (apps != null) R.string.an_part_rest else R.string.an_part_rest_unmeasured), (used - sys - files - (apps ?: 0)).coerceAtLeast(0))
                // Folders inside an app's own Android/data that even Shizuku's shell may not open: their bytes are
                // already in that app's size above, so nothing is missing from the totals.
                val appPrivate = apps != null && r.unreadable.isNotEmpty() && r.unreadable.all { it.first.path.contains("/Android/data/") || it.first.path.contains("/Android/obb/") }
                if (appPrivate) Text(stringResource(R.string.an_app_private, r.unreadable.size), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                else if (r.unreadable.isNotEmpty()) {
                    Text(stringResource(R.string.an_blocked, r.unreadable.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    // The actual folders and why, not an example.
                    r.unreadable.take(5).forEach { (p, why) ->
                        Text("• ${p.path.removePrefix(r.root.path).ifEmpty { "/" }.trimStart('/').ifEmpty { p.path }}: $why", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Row {
                        TextButton(onClick = vm::unlockShizuku) { Text(stringResource(R.string.use_shizuku)) }
                        TextButton(onClick = vm::unlockRoot) { Text(stringResource(R.string.use_root)) }
                        TextButton(onClick = vm::scan) { Text(stringResource(R.string.rescan)) }
                    }
                }
            }
        }
        // Apps' private storage (/data/data, /data/app) can't be browsed without root, Shizuku included: show where it
        // goes per app instead, with a way in (the app's storage page) and a one-tap cache clear.
        if (r.root.path == vm.primaryRoot) {
            if (usage.isNotEmpty()) {
                item {
                    val msg by vm.cacheMessage.collectAsStateWithLifecycle()
                    Column(Modifier.padding(bottom = 4.dp)) {
                        Text(stringResource(R.string.an_biggest_apps), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.an_biggest_apps_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val caches = usage.sumOf { it.cache }
                        Button(onClick = vm::clearAllCaches, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.an_clear_caches, Format.size(caches))) }
                        msg?.let { m ->
                            Text(when {
                                m == "needs_shizuku" -> stringResource(R.string.an_clear_caches_needs)
                                m.startsWith("freed:") -> stringResource(R.string.an_clear_caches_done, Format.size(m.removePrefix("freed:").toLong()))
                                else -> stringResource(R.string.an_clear_caches_none, m.removePrefix("none:"))
                            }, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
                items(usage.take(15), key = { "app:" + it.packageName }) { a ->
                    Row(Modifier.fillMaxWidth().clickable { runCatching { ctx.startActivity(vm.appInfoIntent(a.packageName)) } }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(R.string.an_app_parts, Format.size(a.code), Format.size(a.data), Format.size(a.cache)), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(Format.size(a.total), style = MaterialTheme.typography.titleSmall)
                        // The app's own folder (Android/data/<package>), opened through Shizuku/root where needed.
                        val own = r.root.child("Android").child("data").child(a.packageName)
                        if (r.folderTree.containsKey(own)) IconButton(onClick = { onOpenFolder(own) }) {
                            Icon(androidx.compose.material.icons.Icons.Filled.FolderOpen, stringResource(R.string.open_containing_folder))
                        }
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val used = r.volumeTotal - r.volumeFree
                val catColors = r.categories.map { FileIcons.color(it.category) to it.size }
                val surface = MaterialTheme.colorScheme.surfaceVariant
                Canvas(Modifier.size(140.dp)) {
                    val stroke = 28f
                    val box = Size(size.width - stroke, size.height - stroke)
                    drawArc(surface, 0f, 360f, false, Offset(stroke / 2, stroke / 2), box, style = Stroke(stroke))
                    var start = -90f
                    val total = if (r.volumeTotal > 0) r.volumeTotal.toFloat() else r.totalBytes.toFloat().coerceAtLeast(1f)
                    catColors.forEach { (c, s) -> val sweep = 360f * s / total; drawArc(c, start, sweep, false, Offset(stroke / 2, stroke / 2), box, style = Stroke(stroke)); start += sweep }
                    if (r.volumeTotal > 0) {
                        val other = (used - r.totalBytes).coerceAtLeast(0)
                        drawArc(androidx.compose.ui.graphics.Color.Gray, start, 360f * other / total, false, Offset(stroke / 2, stroke / 2), box, style = Stroke(stroke))
                    }
                }
                Column(Modifier.padding(start = 16.dp)) {
                    Text(Format.size(r.totalBytes), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.an_files_folders, r.files, r.folders), style = MaterialTheme.typography.bodySmall)
                    if (r.volumeTotal > 0) Text(stringResource(R.string.an_free_of, Format.size(r.volumeFree), Format.size(r.volumeTotal)), style = MaterialTheme.typography.bodySmall)
                    val dupWaste = r.duplicates.sumOf { it.wasted } + r.archiveCopies.sumOf { it.wasted }; val junk = r.junk.sumOf { it.size }
                    Text(stringResource(R.string.an_reclaimable, Format.size(dupWaste + junk)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        items(r.categories) { c ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CategoryIcon(c.category, 36)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("${stringResource(categoryLabel(c.category))} · ${c.count}", style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(progress = { if (r.totalBytes > 0) c.size.toFloat() / r.totalBytes else 0f }, modifier = Modifier.fillMaxWidth().height(6.dp).padding(top = 4.dp),
                        color = FileIcons.color(c.category))
                }
                Text(Format.size(c.size), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
}

@Composable
private fun FileList(items: List<FileEntry>, sel: Set<FsPath>, vm: AnalyzerViewModel, onOpenFolder: (FsPath) -> Unit, note: @Composable (FileEntry) -> String? = { null }) {
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.an_items_total, items.size, Format.size(items.sumOf { it.size })), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f).padding(start = 8.dp))
            TextButton(onClick = { vm.selectAll(items.map { it.path }) }) { Icon(Icons.Filled.SelectAll, null); Text(" " + stringResource(R.string.select_all)) }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(items, key = { it.path.toString() }) { e ->
                Row(Modifier.fillMaxWidth().clickable { vm.toggle(e.path) }.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(e.path in sel, { vm.toggle(e.path) })
                    CategoryIcon(if (e.isDirectory) FileCategory.FOLDER else e.category, 36)
                    Column(Modifier.weight(1f).padding(start = 12.dp).clickable { e.path.parent?.let(onOpenFolder) }) {
                        Text(e.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                        Text(note(e) ?: e.path.parent?.path.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    }
                    Text(Format.size(e.size), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun SpaceRow(label: String, bytes: Long) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(Format.size(bytes), style = MaterialTheme.typography.bodyMedium)
    }
}

private enum class AllSort { SIZE, NAME, DATE, TYPE }

@Composable
private fun AllFiles(r: AnalysisResult, sel: Set<FsPath>, vm: AnalyzerViewModel, onOpenFolder: (FsPath) -> Unit) {
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(AllSort.SIZE) }
    var cat by remember { mutableStateOf<FileCategory?>(null) }
    val cats = remember(r) { r.allFiles.map { it.category }.distinct().sortedBy { it.ordinal } }
    val items = remember(r, query, sort, cat) {
        val q = query.trim().lowercase()
        r.allFiles.asSequence()
            .filter { cat == null || it.category == cat }
            .filter { q.isEmpty() || it.name.lowercase().contains(q) || it.path.path.lowercase().contains(q) }
            .let { s -> when (sort) {
                AllSort.SIZE -> s.sortedByDescending { it.size }; AllSort.NAME -> s.sortedBy { it.name.lowercase() }
                AllSort.DATE -> s.sortedByDescending { it.lastModified }; AllSort.TYPE -> s.sortedWith(compareBy({ it.extension }, { it.name.lowercase() }))
            } }.toList()
    }
    Column {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), singleLine = true,
            placeholder = { Text(stringResource(R.string.search)) })
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AllSort.entries.forEach { s -> FilterChip(sort == s, { sort = s }, label = { Text(stringResource(when (s) { AllSort.SIZE -> R.string.sort_size; AllSort.NAME -> R.string.sort_name; AllSort.DATE -> R.string.sort_date; AllSort.TYPE -> R.string.sort_type })) }) }
            cats.forEach { c -> FilterChip(cat == c, { cat = if (cat == c) null else c }, label = { Text(c.name.lowercase().replaceFirstChar { it.uppercase() }) }) }
        }
        if (r.allFiles.size >= com.xander.files.data.analyzer.StorageAnalyzer.MAX_ALL)
            Text(stringResource(R.string.an_all_capped, r.allFiles.size), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 16.dp))
        FileList(items, sel, vm, onOpenFolder)
    }
}

@Composable
private fun Unreadable(r: AnalysisResult, onOpenFolder: (FsPath) -> Unit) {
    if (r.unreadable.isEmpty()) { Text(stringResource(R.string.an_unreadable_none), Modifier.padding(24.dp)); return }
    LazyColumn(Modifier.fillMaxSize()) {
        item { Text(stringResource(R.string.an_unreadable_hint), Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
        items(r.unreadable, key = { it.first.toString() }) { (p, why) ->
            Column(Modifier.fillMaxWidth().clickable { onOpenFolder(p) }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(p.path, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                Text(why, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun FolderTree(r: AnalysisResult, vm: AnalyzerViewModel, onOpenFolder: (FsPath) -> Unit) {
    val current by vm.folder.collectAsStateWithLifecycle()
    val node = r.folderTree[current ?: r.root] ?: r.folderTree[r.root] ?: return
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (node.path != r.root) TextButton(onClick = { vm.openFolder(node.path.parent) }) { Text("↑ " + stringResource(R.string.up)) }
            Text(node.path.path, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.StartEllipsis, modifier = Modifier.weight(1f))
            TextButton(onClick = { onOpenFolder(node.path) }) { Text(stringResource(R.string.open)) }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(node.children, key = { it.toString() }) { child ->
                val c = r.folderTree[child] ?: return@items
                Row(Modifier.fillMaxWidth().clickable { vm.openFolder(child) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CategoryIcon(FileCategory.FOLDER, 36)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(child.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        LinearProgressIndicator(progress = { if (node.size > 0) c.size.toFloat() / node.size else 0f }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 12.dp)) {
                        Text(Format.size(c.size), style = MaterialTheme.typography.bodySmall)
                        Text("${c.files}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun Duplicates(r: AnalysisResult, sel: Set<FsPath>, vm: AnalyzerViewModel) {
    Column {
        if (r.extrasPending) Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.an_dup_pending), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 12.dp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.an_dup_summary, r.duplicates.size, Format.size(r.duplicates.sumOf { it.wasted })), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f).padding(start = 8.dp))
            // Keep the first copy in every group, select the rest.
            TextButton(onClick = { vm.selectAll(r.duplicates.flatMap { g -> g.files.drop(1).map { it.path } }) }) { Text(stringResource(R.string.an_select_copies)) }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (r.archiveCopies.isNotEmpty()) {
                item(key = "arch-h") {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.an_archive_copies, r.archiveCopies.size, Format.size(r.archiveCopies.sumOf { it.wasted })),
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        TextButton(onClick = { vm.selectAll(r.archiveCopies.map { it.archive.path }) }) { Text(stringResource(R.string.an_select_archives)) }
                    }
                }
                items(r.archiveCopies, key = { "arch" + it.archive.path }) { c ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                        Row(Modifier.clickable { vm.toggle(c.archive.path) }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(c.archive.path in sel, { vm.toggle(c.archive.path) })
                            Column(Modifier.weight(1f)) {
                                Text(c.archive.name + " · " + Format.size(c.archive.size), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                Text(c.archive.path.parent?.path.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                            }
                        }
                        Row(Modifier.clickable { vm.toggle(c.folder) }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(c.folder in sel, { vm.toggle(c.folder) })
                            Column(Modifier.weight(1f)) {
                                Text("📁 " + c.folder.name + " · " + Format.size(c.folderSize) + " · " + stringResource(R.string.an_extracted_match, c.matched, c.total), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                Text(c.folder.path, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                            }
                        }
                    }
                }
            }
            r.duplicates.forEach { g ->
                item(key = "h" + g.hash) {
                    Text("${g.files.size} × ${Format.size(g.size)}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, top = 12.dp))
                }
                items(g.files, key = { g.hash + it.path }) { e ->
                    Row(Modifier.fillMaxWidth().clickable { vm.toggle(e.path) }.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(e.path in sel, { vm.toggle(e.path) })
                        Column(Modifier.weight(1f)) {
                            Text(e.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            Text(e.path.parent?.path.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                        }
                    }
                }
            }
        }
    }
}

private fun junkLabel(k: JunkKind) = when (k) {
    JunkKind.APP_CACHE -> R.string.junk_cache; JunkKind.THUMBNAILS -> R.string.junk_thumbs; JunkKind.TEMP -> R.string.junk_temp
    JunkKind.LOG -> R.string.junk_log; JunkKind.EMPTY_FILE -> R.string.junk_empty; JunkKind.LOST_DIR -> R.string.junk_lost; JunkKind.RESIDUAL -> R.string.junk_residual
}

private fun categoryLabel(c: com.xander.files.domain.fs.FileCategory): Int = when (c) {
    com.xander.files.domain.fs.FileCategory.FOLDER -> R.string.folders
    com.xander.files.domain.fs.FileCategory.IMAGE -> R.string.cat_images
    com.xander.files.domain.fs.FileCategory.VIDEO -> R.string.cat_videos
    com.xander.files.domain.fs.FileCategory.AUDIO -> R.string.cat_music
    com.xander.files.domain.fs.FileCategory.DOCUMENT -> R.string.cat_documents
    com.xander.files.domain.fs.FileCategory.APK -> R.string.cat_apks
    com.xander.files.domain.fs.FileCategory.ARCHIVE -> R.string.cat_archives
    com.xander.files.domain.fs.FileCategory.TEXT -> R.string.cat_text
    com.xander.files.domain.fs.FileCategory.CODE -> R.string.cat_code
    com.xander.files.domain.fs.FileCategory.PDF -> R.string.pdf
    com.xander.files.domain.fs.FileCategory.EBOOK -> R.string.cat_ebooks
    com.xander.files.domain.fs.FileCategory.ENCRYPTED -> R.string.cat_encrypted
    com.xander.files.domain.fs.FileCategory.GAME -> R.string.cat_games
    com.xander.files.domain.fs.FileCategory.OTHER -> R.string.cat_other
}
