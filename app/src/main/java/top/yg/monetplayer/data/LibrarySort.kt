package top.yg.monetplayer.data

import top.yg.monetplayer.model.Track

/** 曲库排序。UI 只显示中文标签，持久化用 enum 名。 */
enum class LibrarySort(val label: String) {
    TITLE("标题"),
    ARTIST("艺人"),
    ALBUM("专辑"),
    DURATION("时长"),
}

fun sortTracks(tracks: List<Track>, sort: LibrarySort): List<Track> = when (sort) {
    LibrarySort.TITLE -> tracks.sortedWith(
        compareBy<Track, String>(String.CASE_INSENSITIVE_ORDER) { it.title }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.artist }
            .thenBy { it.id }
    )
    LibrarySort.ARTIST -> tracks.sortedWith(
        compareBy<Track, String>(String.CASE_INSENSITIVE_ORDER) { it.artist }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            .thenBy { it.id }
    )
    LibrarySort.ALBUM -> tracks.sortedWith(
        compareBy<Track, String>(String.CASE_INSENSITIVE_ORDER) { it.album }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            .thenBy { it.id }
    )
    LibrarySort.DURATION -> tracks.sortedWith(
        compareBy<Track> { it.durationMs }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            .thenBy { it.id }
    )
}
