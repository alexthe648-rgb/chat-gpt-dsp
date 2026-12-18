package com.epicenter.player.library

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.epicenter.player.audio.AudioEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/** Datos que se leen del archivo (título y artista). */
class SongInfo(val title: String?, val artist: String?)

class Song(val file: File, info: SongInfo? = null) {
    val title: String
    val artist: String

    init {
        val fallback = file.nameWithoutExtension
        val rawTitle = info?.title?.trim().orEmpty()
        val rawArtist = info?.artist?.trim().orEmpty()
        title = rawTitle.ifEmpty { fallback }
        artist = rawArtist.ifEmpty { UNKNOWN_ARTIST }
    }

    val id: String get() = file.absolutePath
    val format: String get() = file.extension.uppercase(Locale.ROOT)
    val fileName: String get() = file.name

    // Dos canciones son la misma si es el mismo archivo, aunque cambie su título.
    override fun equals(other: Any?): Boolean = other is Song && other.file == file
    override fun hashCode(): Int = file.hashCode()

    companion object {
        const val UNKNOWN_ARTIST = "Artista desconocido"
    }
}

class ArtistGroup(val name: String, val songs: List<Song>)

class Playlist(val id: String = UUID.randomUUID().toString(), val name: String, val fileNames: List<String> = emptyList())

enum class RepeatMode { OFF, ALL, ONE }

/**
 * Guarda tus canciones dentro de la app (carpeta "Musica") para que sigan ahí cada vez que la
 * abras, y maneja la cola de reproducción, los artistas y las playlists.
 */
class MusicLibrary(private val context: Context) {

    var songs by mutableStateOf<List<Song>>(emptyList()); private set
    var queue by mutableStateOf<List<Song>>(emptyList()); private set
    var currentSong by mutableStateOf<Song?>(null); private set
    var playlists by mutableStateOf<List<Playlist>>(emptyList()); private set

    /** Aviso corto que se muestra abajo ("Agregada a la fila"). */
    var toast by mutableStateOf<String?>(null); private set

    var repeatMode by mutableStateOf(RepeatMode.OFF); private set
    var isShuffled by mutableStateOf(false); private set

    private var originalQueue: List<Song> = emptyList()

    /** Cuántas canciones agregadas a mano esperan justo después de la que suena. */
    private var manualCount = 0
    private var toastJob: Job? = null
    private var attachedEngine: AudioEngine? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val prefs = context.getSharedPreferences("epicenter_library", Context.MODE_PRIVATE)
    private val infoCache = HashMap<String, SongInfo>()
    private val folder = File(context.filesDir, "Musica").apply { mkdirs() }
    private val supported = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "oga")

    init {
        loadInfoCache()
        loadPlaylists()
        repeatMode = RepeatMode.values().getOrElse(prefs.getInt("repeat", 0)) { RepeatMode.OFF }
        isShuffled = prefs.getBoolean("shuffle", false)
        reload()
    }

    val queueDescription: String
        get() {
            val current = currentSong ?: return "Agrega música"
            val index = queue.indexOf(current)
            if (index < 0) return "Agrega música"
            return "${index + 1} de ${queue.size} en la cola"
        }

    // ---------------------------------------------------------------------------------------
    // Archivos
    // ---------------------------------------------------------------------------------------

    private fun sorted(list: List<Song>): List<Song> =
        list.sortedWith { a, b -> a.title.compareTo(b.title, ignoreCase = true) }

    fun reload() {
        val files = (folder.listFiles() ?: emptyArray()).filter {
            it.isFile && it.extension.lowercase(Locale.ROOT) in supported
        }
        songs = sorted(files.map { Song(it, infoCache[it.name]) })
        val missing = files.filter { infoCache[it.name] == null }
        if (missing.isNotEmpty()) loadInfo(missing)
    }

    /** Copia las canciones elegidas a la carpeta de la app y avisa qué pasó. */
    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val result = withContext(Dispatchers.IO) { copyAll(uris) }
            reload()
            val error = result.firstError
            when {
                error != null -> {
                    val prefix = if (result.added > 0) {
                        "Se agregaron ${result.added}, pero ${result.failed} fallaron. "
                    } else "No se pudo importar. "
                    showToast(prefix + error, 6000)
                }
                result.added > 0 -> showToast(
                    if (result.added == 1) "Se agregó 1 canción" else "Se agregaron ${result.added} canciones"
                )
                result.skipped > 0 -> showToast("Ya estaban en la biblioteca")
            }
        }
    }

    private class ImportResult(val added: Int, val skipped: Int, val failed: Int, val firstError: String?)

    private fun displayName(uri: Uri): String? {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val index = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) return c.getString(index)
                }
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun copyAll(uris: List<Uri>): ImportResult {
        folder.mkdirs()
        var added = 0
        var skipped = 0
        var failed = 0
        var firstError: String? = null
        for (uri in uris) {
            val raw = displayName(uri) ?: "audio_${System.currentTimeMillis()}"
            // Nada de diagonales ni caracteres raros en el nombre del archivo
            val name = raw.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            if (name.substringAfterLast('.', "").lowercase(Locale.ROOT) !in supported) {
                failed++
                if (firstError == null) firstError = "$name: formato no compatible"
                continue
            }
            val destination = File(folder, name)
            if (destination.exists()) {
                skipped++
                continue
            }
            try {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("no se pudo abrir el archivo")
                input.use { source ->
                    destination.outputStream().use { target -> source.copyTo(target) }
                }
                added++
            } catch (e: Exception) {
                destination.delete()
                failed++
                if (firstError == null) firstError = "$name: ${e.message ?: "error al copiar"}"
            }
        }
        return ImportResult(added, skipped, failed, firstError)
    }

    fun remove(song: Song) {
        song.file.delete()
        removeFromQueue(song)
        infoCache.remove(song.fileName)
        saveInfo()
        reload()
    }

    // ---------------------------------------------------------------------------------------
    // Datos del archivo (título y artista)
    // ---------------------------------------------------------------------------------------

    private fun loadInfo(files: List<File>) {
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                val map = HashMap<String, SongInfo>()
                for (file in files) map[file.name] = readInfo(file)
                map
            }
            applyInfo(found)
        }
    }

    private fun readInfo(file: File): SongInfo {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            SongInfo(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            )
        } catch (_: Exception) {
            SongInfo(null, null)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun applyInfo(found: Map<String, SongInfo>) {
        infoCache.putAll(found)
        saveInfo()

        songs = sorted(songs.map { Song(it.file, infoCache[it.fileName]) })
        val byFile = HashMap<File, Song>()
        for (song in songs) byFile[song.file] = song
        queue = queue.map { byFile[it.file] ?: it }
        originalQueue = originalQueue.map { byFile[it.file] ?: it }
        currentSong?.let { currentSong = byFile[it.file] ?: it }
    }

    private fun loadInfoCache() {
        val text = prefs.getString("songInfo", null) ?: return
        try {
            val json = JSONObject(text)
            for (key in json.keys()) {
                val item = json.getJSONObject(key)
                infoCache[key] = SongInfo(
                    if (item.isNull("title")) null else item.getString("title"),
                    if (item.isNull("artist")) null else item.getString("artist")
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun saveInfo() {
        val json = JSONObject()
        for ((name, info) in infoCache) {
            json.put(name, JSONObject().put("title", info.title ?: JSONObject.NULL).put("artist", info.artist ?: JSONObject.NULL))
        }
        prefs.edit().putString("songInfo", json.toString()).apply()
    }

    // ---------------------------------------------------------------------------------------
    // Artistas
    // ---------------------------------------------------------------------------------------

    val artists: List<ArtistGroup>
        get() {
            val groups = songs.groupBy { it.artist }.map { (name, list) -> ArtistGroup(name, sorted(list)) }
            return groups.sortedWith { a, b ->
                when {
                    a.name == Song.UNKNOWN_ARTIST && b.name == Song.UNKNOWN_ARTIST -> 0
                    a.name == Song.UNKNOWN_ARTIST -> 1
                    b.name == Song.UNKNOWN_ARTIST -> -1
                    else -> a.name.compareTo(b.name, ignoreCase = true)
                }
            }
        }

    // ---------------------------------------------------------------------------------------
    // Playlists
    // ---------------------------------------------------------------------------------------

    private fun loadPlaylists() {
        val text = prefs.getString("playlists", null) ?: return
        try {
            val array = JSONArray(text)
            val list = ArrayList<Playlist>()
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val names = item.getJSONArray("fileNames")
                list.add(Playlist(item.getString("id"), item.getString("name"), List(names.length()) { names.getString(it) }))
            }
            playlists = list
        } catch (_: Exception) {
        }
    }

    private fun savePlaylists() {
        val array = JSONArray()
        for (p in playlists) {
            array.put(
                JSONObject().put("id", p.id).put("name", p.name).put("fileNames", JSONArray(p.fileNames))
            )
        }
        prefs.edit().putString("playlists", array.toString()).apply()
    }

    fun playlist(id: String): Playlist? = playlists.firstOrNull { it.id == id }

    private fun updatePlaylist(id: String, change: (Playlist) -> Playlist) {
        playlists = playlists.map { if (it.id == id) change(it) else it }
        savePlaylists()
    }

    fun createPlaylist(name: String): Playlist? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        val playlist = Playlist(name = clean)
        playlists = playlists + playlist
        savePlaylists()
        return playlist
    }

    fun renamePlaylist(id: String, name: String) {
        val clean = name.trim()
        if (clean.isEmpty() || playlist(id) == null) return
        updatePlaylist(id) { Playlist(it.id, clean, it.fileNames) }
    }

    fun deletePlaylist(id: String) {
        playlists = playlists.filter { it.id != id }
        savePlaylists()
    }

    fun contains(song: Song, id: String): Boolean = playlist(id)?.fileNames?.contains(song.fileName) ?: false

    /** Agrega la canción si no estaba, o la quita si ya estaba. */
    fun toggle(song: Song, id: String) {
        val p = playlist(id) ?: return
        updatePlaylist(id) {
            val names = if (song.fileName in p.fileNames) p.fileNames - song.fileName else p.fileNames + song.fileName
            Playlist(it.id, it.name, names)
        }
    }

    fun add(song: Song, id: String) {
        val p = playlist(id) ?: return
        if (song.fileName in p.fileNames) {
            showToast("Ya estaba en «${p.name}»")
            return
        }
        updatePlaylist(id) { Playlist(it.id, it.name, it.fileNames + song.fileName) }
        showToast("Agregada a «${p.name}»")
    }

    fun remove(song: Song, id: String) {
        updatePlaylist(id) { Playlist(it.id, it.name, it.fileNames.filter { n -> n != song.fileName }) }
    }

    /** Las canciones de una playlist (las que ya no existan se saltan). */
    fun songs(id: String): List<Song> {
        val p = playlist(id) ?: return emptyList()
        val lookup = songs.associateBy { it.fileName }
        return p.fileNames.mapNotNull { lookup[it] }
    }

    // ---------------------------------------------------------------------------------------
    // Aviso corto
    // ---------------------------------------------------------------------------------------

    fun showToast(text: String, millis: Long = 1800) {
        toastJob?.cancel()
        toast = text
        toastJob = scope.launch {
            delay(millis)
            toast = null
        }
    }

    // ---------------------------------------------------------------------------------------
    // Cola, shuffle y repeat
    // ---------------------------------------------------------------------------------------

    fun toggleShuffle() {
        isShuffled = !isShuffled
        prefs.edit().putBoolean("shuffle", isShuffled).apply()
        rebuildQueue()
    }

    fun cycleRepeat() {
        repeatMode = when (repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        prefs.edit().putInt("repeat", repeatMode.ordinal).apply()
        attachedEngine?.let { syncCrossfade(it) }
    }

    private fun rebuildQueue() {
        if (originalQueue.isEmpty()) return
        manualCount = 0
        queue = if (isShuffled) {
            val rest = originalQueue.filter { it != currentSong }.shuffled()
            val current = currentSong
            if (current != null) listOf(current) + rest else rest
        } else {
            originalQueue
        }
        attachedEngine?.let { syncCrossfade(it) }
    }

    /** La canción que sigue cuando esta termina sola (respeta el repeat). */
    private fun nextSong(): Song? {
        val current = currentSong ?: return null
        val index = queue.indexOf(current)
        if (index < 0 || queue.isEmpty()) return null
        return when (repeatMode) {
            RepeatMode.ONE -> current
            RepeatMode.ALL -> queue[(index + 1) % queue.size]
            RepeatMode.OFF -> if (index + 1 < queue.size) queue[index + 1] else null
        }
    }

    // ---------------------------------------------------------------------------------------
    // A continuación y agregar a la fila
    // ---------------------------------------------------------------------------------------

    /** Pone la canción justo después de la que suena. */
    fun playAfterCurrent(song: Song) {
        insertManual(song, atEnd = false)
        showToast("Suena a continuación")
    }

    /** Agrega la canción al final de lo que va a continuación. */
    fun addToQueue(song: Song) {
        insertManual(song, atEnd = true)
        showToast("Agregada a la fila")
    }

    fun removeFromQueue(song: Song) {
        if (song == currentSong) return
        adjustManualBeforeRemoving(song)
        queue = queue.filter { it != song }
        originalQueue = originalQueue.filter { it != song }
        attachedEngine?.let { syncCrossfade(it) }
    }

    private fun adjustManualBeforeRemoving(song: Song) {
        val current = currentSong ?: return
        if (manualCount <= 0) return
        val c = queue.indexOf(current)
        val s = queue.indexOf(song)
        if (c < 0 || s < 0) return
        if (s > c && s <= c + manualCount) manualCount -= 1
    }

    private fun insertManual(song: Song, atEnd: Boolean) {
        val current = currentSong ?: return
        if (song == current) return

        adjustManualBeforeRemoving(song)
        val newQueue = queue.filter { it != song }.toMutableList()
        val newOriginal = originalQueue.filter { it != song }.toMutableList()

        val offset = if (atEnd) manualCount else 0
        val c = newQueue.indexOf(current)
        newQueue.add(minOf(c + 1 + offset, newQueue.size), song)
        val oc = newOriginal.indexOf(current)
        newOriginal.add(minOf(oc + 1 + offset, newOriginal.size), song)

        queue = newQueue
        originalQueue = newOriginal
        manualCount += 1
        attachedEngine?.let { syncCrossfade(it) }
    }

    /** Cuando suena una canción de las agregadas a mano, deja de contar como pendiente. */
    private fun advanceManual(next: Song) {
        val current = currentSong
        if (manualCount <= 0 || current == null) {
            manualCount = 0
            return
        }
        val o = queue.indexOf(current)
        val n = queue.indexOf(next)
        if (o < 0 || n < 0) {
            manualCount = 0
            return
        }
        if (n == o) return
        if (n > o && n <= o + manualCount) manualCount -= (n - o) else manualCount = 0
    }

    // ---------------------------------------------------------------------------------------
    // Reproducción
    // ---------------------------------------------------------------------------------------

    fun play(song: Song, list: List<Song>, engine: AudioEngine) {
        originalQueue = list
        manualCount = 0
        currentSong = song
        rebuildQueue()
        start(song, engine)
    }

    /** Toca la lista en orden, desde la primera. */
    fun playInOrder(list: List<Song>, engine: AudioEngine) {
        val first = list.firstOrNull() ?: return
        isShuffled = false
        prefs.edit().putBoolean("shuffle", false).apply()
        play(first, list, engine)
    }

    /** Toca la lista en orden aleatorio. */
    fun playShuffled(list: List<Song>, engine: AudioEngine) {
        val first = list.randomOrNull() ?: return
        isShuffled = true
        prefs.edit().putBoolean("shuffle", true).apply()
        play(first, list, engine)
    }

    /** Para la hoja de la cola: toca esa canción sin cambiar el orden. */
    fun playFromQueue(song: Song, engine: AudioEngine) = start(song, engine)

    fun shuffleAll(engine: AudioEngine) = playShuffled(songs, engine)

    /** Botón "siguiente": siempre avanza, aunque el repeat esté en "una". */
    fun playNext(engine: AudioEngine) {
        val current = currentSong ?: return
        val index = queue.indexOf(current)
        if (index < 0) return
        if (index + 1 < queue.size) {
            start(queue[index + 1], engine)
        } else if (repeatMode != RepeatMode.OFF) {
            queue.firstOrNull()?.let { start(it, engine) }
        }
    }

    fun playPrevious(engine: AudioEngine) {
        // Si ya sonaron más de 3 segundos, "anterior" reinicia la canción.
        if (engine.currentTime > 3.0) {
            engine.seekTo(0.0)
            return
        }
        val current = currentSong
        val index = if (current == null) -1 else queue.indexOf(current)
        if (index <= 0) {
            engine.seekTo(0.0)
            return
        }
        start(queue[index - 1], engine)
    }

    /** El motor avisa que la canción terminó sola. */
    fun trackFinished(engine: AudioEngine) {
        val next = nextSong() ?: run {
            engine.finishedLast()
            return
        }
        start(next, engine)
    }

    private fun start(song: Song, engine: AudioEngine) {
        attachedEngine = engine
        advanceManual(song)
        currentSong = song
        engine.load(song.file, song.title, song.artist)
        engine.play()
        syncCrossfade(engine)
    }

    /** Prepara la siguiente canción para una transición real entre dos reproductores. */
    fun syncCrossfade(engine: AudioEngine) {
        val upcoming = nextSong()?.takeIf { it != currentSong }
        engine.prepareNext(upcoming)
    }

    /** Actualiza la cola cuando el reproductor secundario termina el crossfade. */
    fun crossfadeCompleted(song: Song, engine: AudioEngine) {
        advanceManual(song)
        currentSong = song
        attachedEngine = engine
        syncCrossfade(engine)
    }
}
