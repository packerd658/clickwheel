package com.layeredmidwest.clickwheel

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val track: Int,
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val artUri: Uri get() = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)
}

data class Album(val id: Long, val title: String, val artist: String, val songs: List<Song>)

class Library(val songs: List<Song>) {
    val albums: List<Album> = songs.groupBy { it.albumId }
        .map { (id, s) ->
            val sorted = s.sortedWith(compareBy({ it.track % 1000 }, { it.title.lowercase() }))
            Album(id, s.first().album, s.groupingBy { it.artist }.eachCount().maxBy { it.value }.key, sorted)
        }
        .sortedBy { it.title.lowercase() }

    val artists: List<String> = songs.map { it.artist }.distinct().sortedBy { it.lowercase() }

    fun albumsBy(artist: String) = albums.filter { a -> a.songs.any { it.artist == artist } }
    fun songsBy(artist: String) = albumsBy(artist).flatMap { a -> a.songs.filter { it.artist == artist } }

    companion object {
        val EMPTY = Library(emptyList())

        /** Every music file Android has indexed, including the SD card. */
        fun load(context: Context): Library {
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.TRACK,
            )
            val songs = ArrayList<Song>()
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    fun str(i: Int, fallback: String) =
                        c.getString(i)?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: fallback
                    songs += Song(
                        id = c.getLong(0),
                        title = str(1, "Unknown Song"),
                        artist = str(2, "Unknown Artist"),
                        album = str(3, "Unknown Album"),
                        albumId = c.getLong(4),
                        durationMs = c.getLong(5),
                        track = c.getInt(6),
                    )
                }
            }
            return Library(songs)
        }
    }
}
