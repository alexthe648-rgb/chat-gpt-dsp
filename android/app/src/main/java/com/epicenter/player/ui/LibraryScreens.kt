package com.epicenter.player.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.epicenter.player.library.ArtistGroup
import com.epicenter.player.library.Playlist
import com.epicenter.player.library.Song

// ---------------------------------------------------------------------------------------------
// Fila de canción
// ---------------------------------------------------------------------------------------------

/** Una canción con su menú (⋮): a continuación, agregar a la fila, playlists y más. */
@Composable
fun SongRow(
    song: Song,
    isCurrent: Boolean,
    allowDelete: Boolean = false,
    removeLabel: String? = null,
    onRemove: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val engine = LocalEngine.current
    val library = LocalLibrary.current
    var menu by remember { mutableStateOf(false) }
    var playlistMenu by remember { mutableStateOf(false) }

    Row(
        Modifier
            .fillMaxWidth()
            .cardStyle(highlight = isCurrent, radius = 24.dp)
            .padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f).clickable(onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(16.dp))
                    .background(if (isCurrent) Color(0.25f, 0.04f, 0.08f) else gray(0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (isCurrent) Icons.Filled.GraphicEq else Icons.Filled.MusicNote, null,
                    tint = if (isCurrent) Theme.red else Color.White, modifier = Modifier.size(22.dp)
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(song.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${song.artist} · ${song.format}", color = Theme.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box {
            Box(Modifier.size(46.dp).clickable { menu = true }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.MoreVert, null, tint = if (isCurrent) Theme.red else Theme.muted)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false; playlistMenu = false }) {
                if (!playlistMenu) {
                    DropdownMenuItem(
                        text = { Text("Reproducir a continuación") },
                        leadingIcon = { Icon(Icons.Filled.SkipNext, null) },
                        onClick = {
                            menu = false
                            if (library.currentSong == null) library.play(song, library.songs, engine) else library.playAfterCurrent(song)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Agregar a la fila") },
                        leadingIcon = { Icon(Icons.Filled.QueueMusic, null) },
                        onClick = {
                            menu = false
                            if (library.currentSong == null) library.play(song, library.songs, engine) else library.addToQueue(song)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Agregar a playlist") },
                        leadingIcon = { Icon(Icons.Filled.PlaylistAdd, null) },
                        onClick = { playlistMenu = true }
                    )
                    if (onRemove != null) {
                        DropdownMenuItem(
                            text = { Text(removeLabel ?: "Quitar") },
                            leadingIcon = { Icon(Icons.Filled.RemoveCircleOutline, null) },
                            onClick = { menu = false; onRemove() }
                        )
                    }
                    if (allowDelete) {
                        DropdownMenuItem(
                            text = { Text("Eliminar de la biblioteca", color = Theme.red) },
                            leadingIcon = { Icon(Icons.Filled.Delete, null, tint = Theme.red) },
                            onClick = { menu = false; library.remove(song) }
                        )
                    }
                } else {
                    if (library.playlists.isEmpty()) {
                        DropdownMenuItem(text = { Text("Aún no tienes playlists") }, onClick = { menu = false; playlistMenu = false })
                    }
                    for (playlist in library.playlists) {
                        DropdownMenuItem(
                            text = { Text(playlist.name) },
                            leadingIcon = { Icon(if (library.contains(song, playlist.id)) Icons.Filled.Check else Icons.Filled.Add, null) },
                            onClick = { library.add(song, playlist.id); menu = false; playlistMenu = false }
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Mi música
// ---------------------------------------------------------------------------------------------

@Composable
fun LibraryScreen() {
    val engine = LocalEngine.current
    val library = LocalLibrary.current

    var section by remember { mutableStateOf(0) }
    var openArtistName by remember { mutableStateOf<String?>(null) }
    var openPlaylistId by remember { mutableStateOf<String?>(null) }
    var newPlaylistOpen by remember { mutableStateOf(false) }
    var renameOpen by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }
    var pickerOpen by remember { mutableStateOf(false) }
    var nameText by remember { mutableStateOf("") }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        library.importFiles(uris)
    }

    val openArtist: ArtistGroup? = openArtistName?.let { name -> library.artists.firstOrNull { it.name == name } }
    val openPlaylist: Playlist? = openPlaylistId?.let { library.playlist(it) }

    ScreenScroll {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            ScreenHeader("LIBRARY", "MI MÚSICA")
            Box(
                Modifier.size(52.dp).clip(CircleShape).background(gray(0.06f))
                    .border(1.5.dp, Theme.red.copy(alpha = 0.7f), CircleShape)
                    .clickable { importer.launch(arrayOf("audio/*", "application/ogg")) },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.Add, null, tint = Color.White) }
        }

        when {
            openArtist != null -> ArtistDetail(openArtist) { openArtistName = null }
            openPlaylist != null -> PlaylistDetail(
                openPlaylist,
                onBack = { openPlaylistId = null },
                onRename = { nameText = openPlaylist.name; renameOpen = true },
                onDelete = { deleteOpen = true },
                onAdd = { pickerOpen = true }
            )
            else -> {
                OptionPicker(listOf("CANCIONES", "ARTISTAS", "PLAYLISTS"), section) { section = it }
                when (section) {
                    0 -> SongsSection()
                    1 -> ArtistsSection { openArtistName = it }
                    else -> PlaylistsSection(onNew = { nameText = ""; newPlaylistOpen = true }, onOpen = { openPlaylistId = it })
                }
            }
        }
    }

    if (newPlaylistOpen) {
        NameDialog("Nueva playlist", "Crear", nameText, { nameText = it }, { newPlaylistOpen = false }) {
            library.createPlaylist(nameText)?.let { openPlaylistId = it.id }
            newPlaylistOpen = false
        }
    }
    if (renameOpen) {
        NameDialog("Renombrar playlist", "Guardar", nameText, { nameText = it }, { renameOpen = false }) {
            openPlaylistId?.let { library.renamePlaylist(it, nameText) }
            renameOpen = false
        }
    }
    if (deleteOpen) {
        AlertDialog(
            onDismissRequest = { deleteOpen = false },
            title = { Text("¿Eliminar esta playlist?") },
            confirmButton = {
                TextButton(onClick = {
                    val id = openPlaylistId
                    openPlaylistId = null
                    deleteOpen = false
                    if (id != null) library.deletePlaylist(id)
                }) { Text("Eliminar", color = Theme.red) }
            },
            dismissButton = { TextButton(onClick = { deleteOpen = false }) { Text("Cancelar") } }
        )
    }
    if (pickerOpen) {
        val id = openPlaylistId
        if (id != null) FullSheet({ pickerOpen = false }) { SongPickerSheet(id) { pickerOpen = false } }
    }
}

@Composable
private fun NameDialog(title: String, confirm: String, text: String, onText: (String) -> Unit, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = text, onValueChange = onText, singleLine = true, placeholder = { Text("Nombre") }) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun SongsSection() {
    val engine = LocalEngine.current
    val library = LocalLibrary.current
    val enabled = library.songs.isNotEmpty()

    Row(
        Modifier.fillMaxWidth().cardStyle(highlight = true).clickable(enabled = enabled) { library.shuffleAll(engine) }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(Modifier.size(60.dp).clip(RoundedCornerShape(18.dp)).background(gray(0.22f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Shuffle, null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Reproducción Aleatoria", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Text("${library.songs.size} canciones", color = Theme.muted, fontSize = 16.sp)
        }
        Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(28.dp))
    }

    Eyebrow("CANCIONES", Theme.muted, Modifier.padding(top = 6.dp))
    if (library.songs.isEmpty()) {
        EmptyCard(Icons.Filled.QueueMusic, "Todavía no hay música.\nAgrega tus canciones con el botón +")
    } else {
        for (song in library.songs) {
            SongRow(song, song == library.currentSong, allowDelete = true) { library.play(song, library.songs, engine) }
        }
    }
}

@Composable
private fun ArtistsSection(onOpen: (String) -> Unit) {
    val library = LocalLibrary.current
    if (library.artists.isEmpty()) {
        EmptyCard(Icons.Filled.Mic, "Todavía no hay música.\nCuando agregues canciones aquí aparecen tus artistas")
        return
    }
    Eyebrow("${library.artists.size} ARTISTAS", Theme.muted)
    for (group in library.artists) {
        Row(
            Modifier.fillMaxWidth().cardStyle(radius = 24.dp).clickable { onOpen(group.name) }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(Modifier.size(54.dp).clip(CircleShape).background(gray(0.15f)), contentAlignment = Alignment.Center) {
                Text(
                    if (group.name == Song.UNKNOWN_ARTIST) "?" else group.name.take(1).uppercase(),
                    color = Theme.red, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(group.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Muted(countText(group.songs.size), 14.sp)
            }
            Icon(Icons.Filled.ChevronRight, null, tint = Theme.muted)
        }
    }
}

private fun countText(n: Int) = if (n == 1) "1 canción" else "$n canciones"

@Composable
private fun PlaylistsSection(onNew: () -> Unit, onOpen: (String) -> Unit) {
    val library = LocalLibrary.current
    Row(
        Modifier.fillMaxWidth().cardStyle(highlight = true, radius = 24.dp).clickable(onClick = onNew).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).background(gray(0.22f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Add, null, tint = Color.White)
        }
        Text("Nueva playlist", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
    if (library.playlists.isEmpty()) {
        EmptyCard(Icons.Filled.PlaylistPlay, "Crea una playlist y agrégale tus canciones")
    } else {
        for (playlist in library.playlists) {
            Row(
                Modifier.fillMaxWidth().cardStyle(radius = 24.dp).clickable { onOpen(playlist.id) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(gray(0.15f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlaylistPlay, null, tint = Theme.red)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(playlist.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Muted(countText(library.songs(playlist.id).size), 14.sp)
                }
                Icon(Icons.Filled.ChevronRight, null, tint = Theme.muted)
            }
        }
    }
}

@Composable
private fun BackButton(title: String, onClick: () -> Unit) {
    Row(Modifier.clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.ChevronLeft, null, tint = Theme.red)
        Eyebrow(title, Theme.red)
    }
}

@Composable
private fun PillButton(title: String, icon: ImageVector, filled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .clip(CircleShape)
            .background(if (filled) Theme.red else gray(0.1f))
            .then(if (filled) Modifier else Modifier.border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Text("  $title", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
    }
}

@Composable
private fun PlayButtons(list: List<Song>) {
    val engine = LocalEngine.current
    val library = LocalLibrary.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PillButton("REPRODUCIR", Icons.Filled.PlayArrow, true, Modifier.weight(1f)) {
            if (list.isNotEmpty()) library.playInOrder(list, engine)
        }
        PillButton("ALEATORIO", Icons.Filled.Shuffle, false, Modifier.weight(1f)) {
            if (list.isNotEmpty()) library.playShuffled(list, engine)
        }
    }
}

@Composable
private fun ArtistDetail(group: ArtistGroup, onBack: () -> Unit) {
    val engine = LocalEngine.current
    val library = LocalLibrary.current
    BackButton("ARTISTAS", onBack)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DisplayText(group.name, 28.sp)
        Muted(countText(group.songs.size), 16.sp)
    }
    PlayButtons(group.songs)
    for (song in group.songs) {
        SongRow(song, song == library.currentSong) { library.play(song, group.songs, engine) }
    }
}

@Composable
private fun PlaylistDetail(playlist: Playlist, onBack: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit, onAdd: () -> Unit) {
    val engine = LocalEngine.current
    val library = LocalLibrary.current
    val songs = library.songs(playlist.id)
    var menu by remember { mutableStateOf(false) }

    BackButton("PLAYLISTS", onBack)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DisplayText(playlist.name, 28.sp)
            Muted(countText(songs.size), 16.sp)
        }
        Box {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(gray(0.08f)).border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                    .clickable { menu = true },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.MoreVert, null, tint = Color.White) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Renombrar") }, leadingIcon = { Icon(Icons.Filled.Edit, null) }, onClick = { menu = false; onRename() })
                DropdownMenuItem(
                    text = { Text("Eliminar playlist", color = Theme.red) },
                    leadingIcon = { Icon(Icons.Filled.Delete, null, tint = Theme.red) },
                    onClick = { menu = false; onDelete() }
                )
            }
        }
    }
    PlayButtons(songs)
    PillButton("AGREGAR CANCIONES", Icons.Filled.Add, false, Modifier.fillMaxWidth(), onAdd)
    if (songs.isEmpty()) {
        EmptyCard(Icons.Filled.MusicNote, "Esta playlist está vacía.\nUsa el botón de arriba para agregar canciones")
    } else {
        for (song in songs) {
            SongRow(
                song, song == library.currentSong,
                removeLabel = "Quitar de la playlist",
                onRemove = { library.remove(song, playlist.id) }
            ) { library.play(song, songs, engine) }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Elegir canciones para una playlist
// ---------------------------------------------------------------------------------------------

@Composable
private fun SongPickerSheet(playlistId: String, onDone: () -> Unit) {
    val library = LocalLibrary.current
    Column(
        Modifier.widthIn(max = 600.dp).fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                ScreenHeader(
                    "AGREGAR CANCIONES", library.playlist(playlistId)?.name ?: "PLAYLIST",
                    "Toca una canción para agregarla o quitarla"
                )
            }
            Text("Listo", color = Theme.red, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onDone).padding(8.dp))
        }
        if (library.songs.isEmpty()) {
            EmptyCard(Icons.Filled.QueueMusic, "Primero agrega música en la pestaña CANCIONES")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(library.songs, key = { it.id }) { song ->
                    val isIn = library.contains(song, playlistId)
                    Row(
                        Modifier.fillMaxWidth().cardStyle(highlight = isIn, radius = 20.dp)
                            .clickable { library.toggle(song, playlistId) }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(song.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Muted(song.artist, 14.sp)
                        }
                        Icon(
                            if (isIn) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
                            tint = if (isIn) Theme.red else Theme.muted, modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Búsqueda
// ---------------------------------------------------------------------------------------------

@Composable
fun SearchScreen() {
    val engine = LocalEngine.current
    val library = LocalLibrary.current
    var query by remember { mutableStateOf("") }
    val text = query.trim()
    val results = if (text.isEmpty()) emptyList() else library.songs.filter {
        it.title.contains(text, ignoreCase = true) || it.artist.contains(text, ignoreCase = true)
    }

    ScreenScroll {
        ScreenHeader("LIBRARY SEARCH", "BÚSQUEDA GLOBAL", "Busca por canción o por artista")
        Row(
            Modifier.fillMaxWidth().clip(CircleShape).background(gray(0.09f))
                .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Filled.Search, null, tint = Theme.red)
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("Buscar en toda la biblioteca...", color = Theme.muted, fontSize = 16.sp)
                BasicTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                    cursorBrush = SolidColor(Theme.gold), modifier = Modifier.fillMaxWidth()
                )
            }
        }
        when {
            text.isEmpty() -> EmptyCard(Icons.Filled.Search, "Escribe para buscar en toda tu biblioteca")
            results.isEmpty() -> EmptyCard(Icons.Filled.Search, "Sin resultados para \"$query\"")
            else -> for (song in results) {
                SongRow(song, song == library.currentSong) { library.play(song, library.songs, engine) }
            }
        }
    }
}
