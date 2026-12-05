package com.xander.files.ui.music

import com.xander.files.L
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import coil3.compose.SubcomposeAsyncImage
import com.xander.files.R
import com.xander.files.data.db.PlaylistEntity
import com.xander.files.data.music.Album
import com.xander.files.data.music.Artist
import com.xander.files.data.music.MusicController
import com.xander.files.data.music.MusicFolder
import com.xander.files.data.music.MusicLibrary
import com.xander.files.data.music.Song
import com.xander.files.domain.fs.FileEntry
import com.xander.files.domain.fs.FsPath
import com.xander.files.ui.common.EmptyState
import com.xander.files.ui.common.Format
import com.xander.files.ui.common.TextInputDialog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SongSort(val label: Int) { DATE(R.string.sort_date), TITLE(R.string.m_sort_title), ARTIST(R.string.m_sort_artist), ALBUM(R.string.m_sort_album), DURATION(R.string.m_sort_duration) }
enum class GroupSort(val label: Int) { NAME(R.string.sort_name), COUNT(R.string.m_sort_count), RECENT(R.string.m_sort_recent) }

@HiltViewModel
class MusicViewModel @Inject constructor(private val lib: MusicLibrary, val player: MusicController, val mixer: com.xander.files.data.music.AudioMixer) : ViewModel() {
    private val prefs = MusicController.prefs(lib.context)
    val songs = MutableStateFlow<List<Song>>(emptyList())
    val albums = MutableStateFlow<List<Album>>(emptyList())
    val artists = MutableStateFlow<List<Artist>>(emptyList())
    val genres = MutableStateFlow<List<com.xander.files.data.music.Genre>>(emptyList())
    val folders = MutableStateFlow<List<MusicFolder>>(emptyList())
    val loading = MutableStateFlow(true)
    val playlists = lib.playlistFlow.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val state = player.state
    // Newest first by default, like the file browser.
    val songSort = MutableStateFlow(runCatching { SongSort.valueOf(prefs.getString("song_sort", null)!!) }.getOrDefault(SongSort.DATE))
    val groupSort = MutableStateFlow(runCatching { GroupSort.valueOf(prefs.getString("group_sort", null)!!) }.getOrDefault(GroupSort.NAME))
    fun setSongSort(s: SongSort) { songSort.value = s; prefs.edit().putString("song_sort", s.name).apply() }
    fun setGroupSort(s: GroupSort) { groupSort.value = s; prefs.edit().putString("group_sort", s.name).apply() }

    init { player.connect(); load(false) }

    fun load(refresh: Boolean) = viewModelScope.launch {
        loading.value = true
        publish(lib.songs(refresh))
        loading.value = false
        // Then read tags of audio files Android hasn't indexed yet, and show them when done.
        if (lib.scanMissing()) publish(lib.songs())
    }

    private suspend fun publish(all: List<Song>) {
        songs.value = all; albums.value = lib.albums(); artists.value = lib.artists(); genres.value = lib.genres(); folders.value = lib.folders()
    }

    fun play(list: List<Song>, index: Int, shuffle: Boolean = false) = player.play(list.map(player::songItem), index, shuffle)
    fun playNext(s: Song) = player.enqueue(listOf(player.songItem(s)), next = true)
    fun enqueue(s: List<Song>) = player.enqueue(s.map(player::songItem))
    fun newPlaylist(name: String, songs: List<Song>) = viewModelScope.launch { val id = lib.createPlaylist(name); if (songs.isNotEmpty()) lib.addToPlaylist(id, songs) }
    fun addTo(p: PlaylistEntity, s: List<Song>) = viewModelScope.launch { lib.addToPlaylist(p.id, s) }
    fun deletePlaylist(p: PlaylistEntity) = viewModelScope.launch { lib.deletePlaylist(p.id) }
    fun playPlaylist(p: PlaylistEntity, shuffle: Boolean = false) = viewModelScope.launch {
        val items = lib.itemsOf(p.id).map { player.item(FsPath.parse(it.uri), it.title, it.artist, it.album) }
        if (items.isNotEmpty()) player.play(items, 0, shuffle)
    }
    fun playlistItems(id: Long) = lib.items(id)
    fun removeFromPlaylist(id: Long, pos: Int) = viewModelScope.launch { lib.removeFromPlaylist(id, pos) }
}

/** Every word of the query must appear somewhere in the song's title, artist, album, genre or file name. */
internal fun matches(q: List<String>, vararg fields: String) = q.all { w -> fields.any { it.contains(w, ignoreCase = true) } }
internal fun words(q: String) = q.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

internal fun sortSongs(l: List<Song>, s: SongSort) = when (s) {
    SongSort.DATE -> l.sortedByDescending { it.modified }
    SongSort.TITLE -> l.sortedBy { it.title.lowercase() }
    SongSort.ARTIST -> l.sortedWith(compareBy({ it.artist.lowercase() }, { it.album.lowercase() }, { it.track }))
    SongSort.ALBUM -> l.sortedWith(compareBy({ it.album.lowercase() }, { it.track }))
    SongSort.DURATION -> l.sortedByDescending { it.durationMs }
}

internal fun <T> sortGroups(l: List<T>, s: GroupSort, name: (T) -> String, songs: (T) -> List<Song>) = when (s) {
    GroupSort.NAME -> l.sortedBy { name(it).lowercase() }
    GroupSort.COUNT -> l.sortedByDescending { songs(it).size }
    GroupSort.RECENT -> l.sortedByDescending { songs(it).maxOf { x -> x.modified } }
}

internal fun initial(s: String) = s.trim().firstOrNull()?.uppercaseChar()?.let { if (it.isLetter()) it.toString() else "#" } ?: "#"
internal fun songLabel(s: Song, sort: SongSort) = when (sort) {
    SongSort.DATE -> monthYear(s.modified)
    SongSort.TITLE -> initial(s.title); SongSort.ARTIST -> initial(s.artist); SongSort.ALBUM -> initial(s.album)
    SongSort.DURATION -> Format.duration(s.durationMs / 1000)
}

@Composable
fun AlbumArt(path: FsPath?, size: Int, modifier: Modifier = Modifier) {
    val m = modifier.size(size.dp).clip(RoundedCornerShape((size / 8).dp))
    if (path == null) { Box(m.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { Icon(Icons.Filled.MusicNote, null) }; return }
    SubcomposeAsyncImage(FileEntry(path, false), null, contentScale = ContentScale.Crop, modifier = m,
        loading = { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { Icon(Icons.Filled.MusicNote, null) } },
        error = { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { Icon(Icons.Filled.MusicNote, null) } })
}

private enum class MusicTab(val label: Int) { SONGS(R.string.songs), ARTISTS(R.string.artists), ALBUMS(R.string.albums), GENRES(R.string.m_genres), FOLDERS(R.string.folders), PLAYLISTS(R.string.playlists) }

/** An opened artist, album, genre or folder. */
private data class Detail(val title: String, val subtitle: String, val art: FsPath?, val songs: List<Song>, val byAlbum: Boolean = false, val keepOrder: Boolean = false)

@Composable
fun MusicScreen(onBack: () -> Unit, onNowPlaying: () -> Unit, vm: MusicViewModel = hiltViewModel()) {
    val songs by vm.songs.collectAsStateWithLifecycle()
    val albums by vm.albums.collectAsStateWithLifecycle()
    val artists by vm.artists.collectAsStateWithLifecycle()
    val genres by vm.genres.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val songSort by vm.songSort.collectAsStateWithLifecycle()
    val groupSort by vm.groupSort.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(MusicTab.SONGS) }
    var detail by remember { mutableStateOf<Detail?>(null) }
    var openPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }
    var addTarget by remember { mutableStateOf<List<Song>?>(null) }
    var newPlaylist by remember { mutableStateOf<List<Song>?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var sortMenu by remember { mutableStateOf(false) }
    val inner = detail != null || openPlaylist != null
    androidx.activity.compose.BackHandler(enabled = inner || searching) {
        when { detail != null -> detail = null; openPlaylist != null -> openPlaylist = null; else -> { searching = false; query = "" } }
    }
    val unknownAlbum = stringResource(R.string.m_unknown_album)
    fun albumDetail(a: Album) = Detail(a.title.ifEmpty { unknownAlbum }, listOfNotNull(a.artist, a.year.takeIf { it > 0 }?.toString()).joinToString(" · "), a.songs.first().fsPath, a.songs, keepOrder = true)
    fun artistDetail(a: Artist) = Detail(a.name, "", a.songs.first().fsPath, a.songs.sortedWith(compareBy({ it.album.lowercase() }, { it.track }, { it.title.lowercase() })), byAlbum = true, keepOrder = true)

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = { when { detail != null -> detail = null; openPlaylist != null -> openPlaylist = null; searching -> { searching = false; query = "" }; else -> onBack() } }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                    title = {
                        if (searching && !inner) {
                            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                            TextField(query, { query = it }, placeholder = { Text(stringResource(R.string.m_search_music)) }, singleLine = true,
                                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
                                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, stringResource(R.string.clear)) } },
                                modifier = Modifier.fillMaxWidth().focusRequester(focus))
                            LaunchedEffect(Unit) { focus.requestFocus() }
                        } else Text(detail?.title ?: openPlaylist?.name ?: stringResource(R.string.music), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    actions = {
                        if (!inner && !searching) IconButton(onClick = { searching = true }) { Icon(Icons.Filled.Search, stringResource(R.string.search)) }
                        if (!inner && tab != MusicTab.PLAYLISTS) Box {
                            IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, stringResource(R.string.sort)) }
                            DropdownMenu(sortMenu, { sortMenu = false }) {
                                if (tab == MusicTab.SONGS || searching) SongSort.entries.forEach { o ->
                                    DropdownMenuItem(text = { Text(stringResource(o.label)) }, onClick = { vm.setSongSort(o); sortMenu = false },
                                        trailingIcon = { if (o == songSort) Icon(Icons.Filled.Check, null) })
                                } else GroupSort.entries.forEach { o ->
                                    DropdownMenuItem(text = { Text(stringResource(o.label)) }, onClick = { vm.setGroupSort(o); sortMenu = false },
                                        trailingIcon = { if (o == groupSort) Icon(Icons.Filled.Check, null) })
                                }
                            }
                        }
                    }
                )
                if (!inner && !searching) PrimaryScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 8.dp) {
                    MusicTab.entries.forEach { t -> Tab(tab == t, { tab = t }, text = { Text(stringResource(t.label)) }) }
                }
            }
        },
        bottomBar = { if (state.active || vm.mixer.layers.collectAsStateWithLifecycle().value.isNotEmpty()) MiniPlayer(vm, onNowPlaying) }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val pl = openPlaylist
            val d = detail
            when {
                d != null -> DetailView(d, songSort, vm, onAddToPlaylist = { addTarget = it })
                pl != null -> PlaylistDetail(pl, vm)
                loading && songs.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                songs.isEmpty() && tab != MusicTab.PLAYLISTS -> EmptyState(Icons.Filled.MusicNote, stringResource(R.string.no_music))
                searching && query.isNotBlank() -> SearchResults(words(query), songs, artists, albums, songSort, vm,
                    onArtist = { detail = artistDetail(it) }, onAlbum = { detail = albumDetail(it) }, onAddToPlaylist = { addTarget = it })
                tab == MusicTab.SONGS -> Column {
                    PlayHeader(pluralStringResource(R.plurals.m_n_songs, songs.size, songs.size), onPlay = { vm.play(sortSongs(songs, songSort), 0) }, onShuffle = { vm.play(songs, 0, shuffle = true) })
                    SongList(remember(songs, songSort) { sortSongs(songs, songSort) }, vm, onAddToPlaylist = { addTarget = it }, label = { songLabel(it, songSort) })
                }
                tab == MusicTab.ARTISTS -> {
                    val list = remember(artists, groupSort) { sortGroups(artists, groupSort, { it.name }, { it.songs }) }
                    GroupList(list.size, { initial(list[it].name) }) { i ->
                        val a = list[i]
                        GroupRow(a.songs.first().fsPath, a.name, stringResource(R.string.albums_songs, a.albums, a.songs.size)) { detail = artistDetail(a) }
                    }
                }
                tab == MusicTab.ALBUMS -> {
                    val list = remember(albums, groupSort) { sortGroups(albums, groupSort, { it.title }, { it.songs }) }
                    AlbumGrid(list, groupSort) { detail = albumDetail(it) }
                }
                tab == MusicTab.GENRES -> {
                    val list = remember(genres, groupSort) { sortGroups(genres, groupSort, { it.name }, { it.songs }) }
                    GroupList(list.size, { initial(list[it].name) }) { i ->
                        val g = list[i]
                        GroupRow(g.songs.first().fsPath, g.name, pluralStringResource(R.plurals.m_n_songs, g.songs.size, g.songs.size)) {
                            detail = Detail(g.name, "", g.songs.first().fsPath, g.songs)
                        }
                    }
                }
                tab == MusicTab.FOLDERS -> {
                    val list = remember(folders, groupSort) { sortGroups(folders, groupSort, { it.name }, { it.songs }) }
                    GroupList(list.size, { initial(list[it].name) }) { i ->
                        val f = list[i]
                        GroupRow(null, f.name, "${f.songs.size} · ${f.path}") { detail = Detail(f.name, f.path, null, f.songs) }
                    }
                }
                else -> LazyColumn {
                    item { TextButton(onClick = { newPlaylist = emptyList() }, modifier = Modifier.padding(8.dp)) { Icon(Icons.Filled.Add, null); Text(" " + stringResource(R.string.new_playlist)) } }
                    items(playlists, key = { it.id }) { p ->
                        Row(Modifier.fillMaxWidth().clickable { openPlaylist = p }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.AutoMirrored.Filled.QueueMusic, null); Text(p.name, Modifier.weight(1f).padding(start = 16.dp))
                            IconButton(onClick = { vm.playPlaylist(p) }) { Icon(Icons.Filled.PlayArrow, stringResource(R.string.play)) }
                            IconButton(onClick = { vm.deletePlaylist(p) }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
                        }
                    }
                }
            }
        }
    }
    addTarget?.let { target ->
        ModalBottomSheet(onDismissRequest = { addTarget = null }) {
            Text(stringResource(R.string.add_to_playlist), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp))
            TextButton(onClick = { newPlaylist = target; addTarget = null }, modifier = Modifier.padding(horizontal = 8.dp)) { Icon(Icons.Filled.Add, null); Text(" " + stringResource(R.string.new_playlist)) }
            playlists.forEach { p -> Text(p.name, Modifier.fillMaxWidth().clickable { vm.addTo(p, target); addTarget = null }.padding(16.dp)) }
            Box(Modifier.padding(24.dp))
        }
    }
    newPlaylist?.let { songsToAdd -> TextInputDialog(stringResource(R.string.new_playlist), "", selectBaseName = false, onDismiss = { newPlaylist = null }) { n -> vm.newPlaylist(n, songsToAdd); newPlaylist = null } }
}

@Composable
private fun PlayHeader(text: String, onPlay: () -> Unit, onShuffle: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        TextButton(onClick = onPlay) { Icon(Icons.Filled.PlayArrow, null); Text(" " + stringResource(R.string.play)) }
        TextButton(onClick = onShuffle) { Icon(Icons.Filled.Shuffle, null); Text(" " + stringResource(R.string.shuffle)) }
    }
}

/**
 * Draggable scrollbar on the right edge for long lists: drag to jump anywhere, with a bubble showing where you are
 * (letter, month, or length, depending on the sort).
 */
@Composable
private fun BoxScope.FastScroll(total: Int, first: () -> Int, visible: () -> Int, scrollTo: suspend (Int) -> Unit, label: (Int) -> String) {
    if (total < 40) return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current
    var dragging by remember { mutableStateOf(false) }
    var frac by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableIntStateOf(1) }
    val index = { (frac * (total - 1)).toInt().coerceIn(0, total - 1) }
    val shown = if (dragging) frac else (first().toFloat() / (total - visible()).coerceAtLeast(1)).coerceIn(0f, 1f)
    val thumb = with(density) { 44.dp.toPx() }
    Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(32.dp).onSizeChanged { height = it.height.coerceAtLeast(1) }
        .pointerInput(total) {
            fun jump(y: Float) { frac = (y / height).coerceIn(0f, 1f); val i = index(); scope.launch { scrollTo(i) } }
            detectVerticalDragGestures(onDragStart = { dragging = true; jump(it.y) }, onDragEnd = { dragging = false }, onDragCancel = { dragging = false }) { c, _ -> jump(c.position.y) }
        }) {
        Box(Modifier.align(Alignment.TopEnd).offset { IntOffset(0, ((height - thumb) * shown).toInt()) }.padding(end = 3.dp)
            .size(if (dragging) 8.dp else 5.dp, 44.dp).background(if (dragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp)))
    }
    if (dragging) Box(Modifier.align(Alignment.TopEnd).offset { IntOffset(-44.dp.roundToPx(), ((height - 64.dp.toPx()) * frac).toInt()) }
        .heightIn(min = 64.dp).widthIn(min = 64.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(32.dp)).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center) {
        Text(label(index()), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1)
    }
}

@Composable
private fun GroupList(count: Int, label: (Int) -> String, row: @Composable (Int) -> Unit) {
    val st = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = st, modifier = Modifier.fillMaxSize()) { items(count) { row(it) } }
        FastScroll(count, { st.firstVisibleItemIndex }, { st.layoutInfo.visibleItemsInfo.size }, { st.scrollToItem(it) }, label)
    }
}

@Composable
private fun AlbumGrid(list: List<Album>, sort: GroupSort, onOpen: (Album) -> Unit) {
    val st = rememberLazyGridState()
    val unknown = stringResource(R.string.m_unknown_album)
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(GridCells.Adaptive(150.dp), state = st, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(8.dp)) {
            items(list.size, key = { list[it].id }) { i ->
                val a = list[i]
                Column(Modifier.padding(6.dp).clip(RoundedCornerShape(12.dp)).clickable { onOpen(a) }.padding(4.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f)) { AlbumArt(a.songs.first().fsPath, 160, Modifier.fillMaxSize()) }
                    Text(a.title.ifEmpty { unknown }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    Text(a.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        FastScroll(list.size, { st.firstVisibleItemIndex }, { st.layoutInfo.visibleItemsInfo.size }, { st.scrollToItem(it) }) { i ->
            if (sort == GroupSort.RECENT) monthYear(list[i].modified) else if (sort == GroupSort.COUNT) list[i].songs.size.toString() else initial(list[i].title)
        }
    }
}

private fun monthYear(ms: Long) = if (ms > 0) java.text.SimpleDateFormat("MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(ms)) else "—"

@Composable
private fun GroupRow(art: FsPath?, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 32.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        AlbumArt(art, 48)
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SongRow(s: Song, current: Boolean, showAlbum: Boolean, vm: MusicViewModel, onClick: () -> Unit, onAddToPlaylist: (List<Song>) -> Unit) {
    Row(Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = { onAddToPlaylist(listOf(s)) })
        .padding(start = 16.dp, end = 24.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        AlbumArt(s.fsPath, 44)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(s.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            Text(listOfNotNull(s.artist, s.album.takeIf { showAlbum && it.isNotEmpty() }, Format.duration(s.durationMs / 1000)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = { vm.playNext(s) }) { Icon(Icons.AutoMirrored.Filled.QueueMusic, stringResource(R.string.play_next)) }
        IconButton(onClick = { onAddToPlaylist(listOf(s)) }) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, stringResource(R.string.add_to_playlist)) }
    }
}

@Composable
private fun SongList(list: List<Song>, vm: MusicViewModel, onAddToPlaylist: (List<Song>) -> Unit, label: (Song) -> String) {
    val state by vm.state.collectAsStateWithLifecycle()
    val st = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = st, modifier = Modifier.fillMaxSize()) {
            itemsIndexed(list, key = { _, s -> s.id }) { i, s -> SongRow(s, state.path?.path == s.path, true, vm, { vm.play(list, i) }, onAddToPlaylist) }
        }
        FastScroll(list.size, { st.firstVisibleItemIndex }, { st.layoutInfo.visibleItemsInfo.size }, { st.scrollToItem(it) }) { label(list[it]) }
    }
}

@Composable
private fun DetailView(d: Detail, sort: SongSort, vm: MusicViewModel, onAddToPlaylist: (List<Song>) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val songs = remember(d, sort) { if (d.keepOrder) d.songs else sortSongs(d.songs, sort) }
    val total = remember(d) { d.songs.sumOf { it.durationMs } }
    val unknown = stringResource(R.string.m_unknown_album)
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                AlbumArt(d.art, 112)
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(d.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (d.subtitle.isNotEmpty()) Text(d.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(pluralStringResource(R.plurals.m_n_songs, songs.size, songs.size) + " · " + Format.duration(total / 1000),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.padding(top = 8.dp)) {
                        FilledTonalButton(onClick = { vm.play(songs, 0) }) { Icon(Icons.Filled.PlayArrow, null); Text(" " + stringResource(R.string.play)) }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = { vm.play(songs, 0, shuffle = true) }) { Icon(Icons.Filled.Shuffle, null) }
                    }
                }
            }
        }
        songs.forEachIndexed { i, s ->
            if (d.byAlbum && (i == 0 || songs[i - 1].album != s.album)) item(key = "h$i") {
                Text(s.album.ifEmpty { unknown }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
            }
            item(key = s.id) { SongRow(s, state.path?.path == s.path, !d.byAlbum && !d.keepOrder, vm, { vm.play(songs, i) }, onAddToPlaylist) }
        }
        item { Box(Modifier.padding(24.dp)) }
    }
}

/** Search across the whole library: matching artists and albums first, then every matching song. */
@Composable
private fun SearchResults(q: List<String>, songs: List<Song>, artists: List<Artist>, albums: List<Album>, sort: SongSort, vm: MusicViewModel,
                          onArtist: (Artist) -> Unit, onAlbum: (Album) -> Unit, onAddToPlaylist: (List<Song>) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val hitSongs = remember(q, songs, sort) { sortSongs(songs.filter { matches(q, it.title, it.artist, it.album, it.genre, it.path.substringAfterLast('/')) }, sort) }
    val hitArtists = remember(q, artists) { artists.filter { matches(q, it.name) }.sortedByDescending { it.songs.size } }
    val hitAlbums = remember(q, albums) { albums.filter { matches(q, it.title, it.artist) }.sortedByDescending { it.songs.size } }
    if (hitSongs.isEmpty() && hitArtists.isEmpty() && hitAlbums.isEmpty()) { EmptyState(Icons.Filled.SearchOff, stringResource(R.string.m_no_matches)); return }
    LazyColumn(Modifier.fillMaxSize()) {
        if (hitArtists.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.artists)) }
            items(hitArtists.take(8), key = { "a" + it.name }) { a -> GroupRow(a.songs.first().fsPath, a.name, stringResource(R.string.albums_songs, a.albums, a.songs.size)) { onArtist(a) } }
        }
        if (hitAlbums.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.albums)) }
            items(hitAlbums.take(8), key = { "b" + it.id }) { a -> GroupRow(a.songs.first().fsPath, a.title.ifEmpty { "—" }, "${a.artist} · ${a.songs.size}") { onAlbum(a) } }
        }
        if (hitSongs.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.songs) + " · " + hitSongs.size) }
            itemsIndexed(hitSongs, key = { _, s -> s.id }) { i, s -> SongRow(s, state.path?.path == s.path, true, vm, { vm.play(hitSongs, i) }, onAddToPlaylist) }
        }
        item { Box(Modifier.padding(24.dp)) }
    }
}

@Composable
private fun SectionTitle(t: String) = Text(t, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))

@Composable
private fun PlaylistDetail(p: PlaylistEntity, vm: MusicViewModel) {
    val items by vm.playlistItems(p.id).collectAsStateWithLifecycle(emptyList())
    Column {
        Row(Modifier.padding(8.dp)) {
            TextButton(onClick = { vm.playPlaylist(p) }) { Icon(Icons.Filled.PlayArrow, null); Text(" " + stringResource(R.string.play)) }
            TextButton(onClick = { vm.playPlaylist(p, shuffle = true) }) { Icon(Icons.Filled.Shuffle, null); Text(" " + stringResource(R.string.shuffle)) }
        }
        if (items.isEmpty()) EmptyState(Icons.AutoMirrored.Filled.QueueMusic, stringResource(R.string.playlist_empty))
        LazyColumn {
            itemsIndexed(items, key = { i, it -> "$i${it.uri}" }) { i, it ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    AlbumArt(FsPath.parse(it.uri), 40)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(it.title, maxLines = 1); Text(it.artist.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { vm.removeFromPlaylist(p.id, i) }) { Icon(Icons.Filled.Close, stringResource(R.string.remove)) }
                }
            }
        }
    }
}

@Composable
fun MiniPlayer(vm: MusicViewModel, onOpen: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    Surface(tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        // Content clears the system navigation bar; the surface colour still runs behind it.
        Row(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            AlbumArt(s.path, 44)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(s.title, maxLines = 1, style = MaterialTheme.typography.bodyMedium); Text(s.artist, maxLines = 1, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = { vm.player.toggle() }) { Icon(if (s.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, stringResource(R.string.play)) }
            IconButton(onClick = { vm.player.next() }) { Icon(Icons.Filled.SkipNext, stringResource(R.string.next)) }
        }
    }
}

/** Sound layers: extra audio files playing at the same time, each with play/pause, volume, loop and remove. */
@Composable
private fun SoundLayers(vm: MusicViewModel) {
    val layers by vm.mixer.layers.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { u ->
            val name = runCatching { ctx.contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull()
            vm.mixer.add(u, (name ?: u.lastPathSegment ?: L.s(R.string.m_sound)).substringBeforeLast('.'))
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 24.dp)) {
        Text(stringResource(R.string.sound_layers), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.sound_layers_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        layers.forEach { l ->
            Surface(tonalElevation = 2.dp, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(onClick = { vm.mixer.toggle(l.id) }, modifier = Modifier.size(52.dp)) {
                            Icon(if (l.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, stringResource(R.string.play), Modifier.size(30.dp))
                        }
                        Text(l.title, Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 2, style = MaterialTheme.typography.bodyLarge)
                        IconToggleButton(checked = l.loop, onCheckedChange = { vm.mixer.setLoop(l.id, it) }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.Repeat, stringResource(R.string.loop), tint = if (l.loop) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { vm.mixer.remove(l.id) }, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.Close, stringResource(R.string.remove)) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp)) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, stringResource(R.string.volume), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Slider(value = l.volume, onValueChange = { vm.mixer.setVolume(l.id, it) }, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                    }
                }
            }
        }
        OutlinedButton(onClick = { pick.launch(arrayOf("audio/*")) }, modifier = Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.add_sound))
        }
    }
}

@Composable
fun NowPlayingScreen(onBack: () -> Unit, castButton: @Composable () -> Unit = {}, vm: MusicViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    var queue by remember { mutableStateOf(false) }
    var dragPos by remember { mutableStateOf<Float?>(null) }
    Scaffold(topBar = {
        TopAppBar(navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } }, title = { Text(stringResource(R.string.now_playing)) },
            actions = { castButton(); IconButton(onClick = { queue = true }) { Icon(Icons.AutoMirrored.Filled.QueueMusic, stringResource(R.string.queue)) } })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (s.active) Box(Modifier.fillMaxWidth().aspectRatio(1f)) { AlbumArt(s.path, 320, Modifier.align(Alignment.Center)) }
            Text(s.title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, modifier = Modifier.padding(top = 24.dp))
            Text(listOf(s.artist, s.album).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(value = dragPos ?: (if (s.durationMs > 0) s.positionMs.toFloat() / s.durationMs else 0f), onValueChange = { dragPos = it },
                onValueChangeFinished = { dragPos?.let { vm.player.seek((it * s.durationMs).toLong()) }; dragPos = null }, modifier = Modifier.padding(top = 16.dp))
            Row(Modifier.fillMaxWidth()) {
                Text(Format.duration(s.positionMs / 1000), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                Text(Format.duration(s.durationMs / 1000), style = MaterialTheme.typography.labelSmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 16.dp)) {
                IconButton(onClick = { vm.player.setShuffle(!s.shuffle) }) { Icon(Icons.Filled.Shuffle, stringResource(R.string.shuffle), tint = if (s.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
                IconButton(onClick = { vm.player.previous() }, modifier = Modifier.size(56.dp)) { Icon(Icons.Filled.SkipPrevious, stringResource(R.string.previous), Modifier.size(36.dp)) }
                FilledIconButton(onClick = { vm.player.toggle() }, modifier = Modifier.size(72.dp), colors = IconButtonDefaults.filledIconButtonColors()) {
                    Icon(if (s.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, stringResource(R.string.play), Modifier.size(40.dp))
                }
                IconButton(onClick = { vm.player.next() }, modifier = Modifier.size(56.dp)) { Icon(Icons.Filled.SkipNext, stringResource(R.string.next), Modifier.size(36.dp)) }
                IconButton(onClick = { vm.player.cycleRepeat() }) {
                    Icon(if (s.repeat == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat, stringResource(R.string.repeat),
                        tint = if (s.repeat != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val volume by vm.player.volume.collectAsStateWithLifecycle()
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                IconButton(onClick = { vm.player.setVolume(if (volume > 0f) 0f else 1f) }) {
                    Icon(if (volume > 0f) Icons.AutoMirrored.Filled.VolumeDown else Icons.AutoMirrored.Filled.VolumeOff, stringResource(R.string.volume))
                }
                Slider(value = volume, onValueChange = { vm.player.setVolume(it) }, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.VolumeUp, null, Modifier.padding(start = 8.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val focus by vm.player.focus.collectAsStateWithLifecycle()
            FilterChip(selected = focus, onClick = { vm.player.setAudioFocus(!focus) }, label = { Text(stringResource(R.string.pause_other_audio)) },
                leadingIcon = { if (focus) Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) }, modifier = Modifier.padding(top = 12.dp).heightIn(min = 48.dp))
            SoundLayers(vm)
        }
    }
    if (queue) ModalBottomSheet(onDismissRequest = { queue = false }) {
        Text(stringResource(R.string.queue), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp))
        LazyColumn {
            itemsIndexed(s.queue) { i, item ->
                Row(Modifier.fillMaxWidth().clickable { vm.player.skipTo(i) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(item.mediaMetadata.title?.toString().orEmpty(), Modifier.weight(1f), maxLines = 1, color = if (i == s.index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    IconButton(onClick = { vm.player.remove(i) }) { Icon(Icons.Filled.Close, stringResource(R.string.remove)) }
                }
            }
            item { Box(Modifier.padding(24.dp)) }
        }
    }
}
