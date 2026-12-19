package com.andrewdebug.astraly.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser

// The five sculptures mark the destinations of the Vapor map. Every plate
// uses a 100-unit square. Only the first visit parses the paths for a room.
private val reliefs = Room.entries.map { room -> lazy { plates(room) } }

@Composable
internal fun RoomRelief(room: Room, modifier: Modifier) {
    Canvas(modifier) { drawRelief(room, center, size.minDimension) }
}

internal fun DrawScope.drawRelief(room: Room, at: Offset, side: Float, opacity: Float = 1f) {
    if (side < 1f || opacity <= 0f) return
    val factor = side / 100f
    withTransform({
        translate(at.x - side * .5f, at.y - side * .5f)
        scale(factor, factor, Offset.Zero)
    }) {
        for ((ink, path) in reliefs[room.ordinal].value) drawPath(path, ink, alpha = opacity)
    }
}

private fun plates(room: Room): List<Pair<Color, Path>> {
    fun plate(ink: Color, path: String) = ink to PathParser().parsePathString(path).toPath()
    val iris = Color(0xFF8A78E9)
    val lilac = Color(0xFFAC9BFE)
    val shade = Color(0xFF32225B)
    val violet = Color(0xFF624386)
    val mint = Color(0xFF94F2E3)
    val rose = Color(0xFFF580B2)
    val peach = Color(0xFFFFC3B4)
    val plaster = Color(0xFFFFF7DC)
    return when (room) {
        Room.ATRIUM -> listOf(
            plate(iris, "M14 68 C6 47 17 20 41 13 C70 4 92 25 89 56 C82 86 36 99 14 68 Z"),
            plate(shade, "M17 67 C8 42 26 15 53 14 C83 13 99 55 75 75 C63 88 29 89 17 67 Z"),
            plate(mint, "M10 72 C-4 61 21 48 41 41 C-11 66 9 76 64 55 C79 49 98 38 95 33 C100 43 71 58 47 66 C26 73 13 74 10 72 Z"),
            plate(rose, "M51 5 C56 34 61 41 91 46 C61 51 56 60 51 89 C46 61 38 52 10 46 C39 42 47 31 51 5 Z"),
            plate(plaster, "M51 5 L51 46 L10 46 C39 42 47 31 51 5 Z M51 46 L91 46 C61 51 56 60 51 89 Z"),
            plate(mint, "M51 5 C56 34 61 41 91 46 L51 46 Z"),
            plate(iris, "M51 46 L51 89 C46 61 38 52 10 46 Z"),
            plate(shade, "M35 66 L60 57 L66 54 L64 58 L36 70 Z"),
            plate(plaster, "M23 70 C48 64 78 51 93 39 C87 48 46 68 23 70 Z"),
            plate(mint, "M16 36 L18 25 L14 26 L19 23 L21 16 L22 22 L28 22 L22 25 L21 33 Z M67 79 L74 75 L76 68 L78 74 L84 76 L78 78 L76 85 L74 79 Z")
        )
        Room.ARCHIVE -> listOf(
            plate(peach, "M13 35 C13 -4 78 -4 78 35 L78 75 L13 75 Z"),
            plate(iris, "M28 36 C28 14 59 7 67 22 C49 12 35 25 35 37 L35 77 L28 77 Z"),
            plate(violet, "M3 37 L31 48 L75 31 L78 40 L32 77 L3 72 Z"),
            plate(shade, "M35 35 C37 9 69 15 69 36 L69 75 L35 75 Z"),
            plate(mint, "M43 41 C45 28 58 27 62 37 C55 32 48 35 48 42 L48 59 L43 59 Z"),
            plate(lilac, "M3 45 L24 36 L65 53 L65 65 L21 47 L3 54 Z"),
            plate(plaster, "M3 45 L24 36 L65 53 L54 58 L23 44 L13 49 Z"),
            plate(shade, "M3 45 L54 66 L54 58 L3 37 Z"),
            plate(peach, "M3 37 L17 31 L29 36 L16 42 Z M16 42 L29 36 L42 41 L29 47 Z M29 47 L42 41 L55 46 L42 52 Z M42 52 L55 46 L67 51 L54 57 Z"),
            plate(rose, "M87 30 L98 35 L98 47 L75 57 L66 51 L87 42 Z"),
            plate(iris, "M13 73 L87 42 L87 61 L13 92 Z"),
            plate(mint, "M13 73 L23 73 L23 67 L33 67 L33 61 L43 61 L43 55 L53 55 L53 49 L63 49 L63 43 L73 43 L73 37 L87 37 L87 60 L13 92 Z"),
            plate(lilac, "M13 79 L23 79 L23 73 L33 73 L33 67 L43 67 L43 61 L53 61 L53 55 L63 55 L63 49 L73 49 L73 43 L87 43 L87 61 L13 92 Z"),
            plate(shade, "M3 67 L13 73 L13 92 L3 86 Z M13 61 L23 67 L23 73 L13 67 Z M23 55 L33 61 L33 67 L23 61 Z M33 49 L43 55 L43 61 L33 55 Z M43 43 L53 49 L53 55 L43 49 Z M53 37 L63 43 L63 49 L53 43 Z M63 31 L73 37 L73 43 L63 37 Z"),
            plate(plaster, "M3 67 L13 67 L23 73 L13 73 Z M13 61 L23 61 L33 67 L23 67 Z M23 55 L33 55 L43 61 L33 61 Z M33 49 L43 49 L53 55 L43 55 Z M43 43 L53 43 L63 49 L53 49 Z M53 37 L63 37 L73 43 L63 43 Z M63 31 L77 31 L87 37 L73 37 Z")
        )
        Room.POOL -> listOf(
            plate(rose, "M15 71 L51 53 L93 69 L56 91 Z"),
            plate(violet, "M15 71 L56 87 L93 69 L93 74 L56 94 L15 76 Z"),
            plate(mint, "M43 23 L87 48 L57 67 L14 41 Z"),
            plate(shade, "M14 41 L57 67 L57 82 L14 56 Z"),
            plate(iris, "M57 67 L87 48 L87 62 L57 82 Z"),
            plate(violet, "M24 42 L44 30 L76 48 L56 60 Z"),
            plate(plaster, "M24 42 L44 30 L44 40 L32 47 Z"),
            plate(lilac, "M44 30 L76 48 L68 53 L44 40 Z"),
            plate(mint, "M33 47 L44 40 L68 53 L56 60 Z"),
            plate(peach, "M47 10 C61 9 70 15 69 28 C69 39 61 45 51 45 C38 45 30 33 34 22 C36 16 40 12 47 10 Z"),
            plate(plaster, "M34 29 C34 10 51 6 61 14 C44 9 39 20 34 29 Z"),
            plate(rose, "M35 31 C41 43 63 42 69 23 C72 46 42 55 35 31 Z"),
            plate(lilac, "M12 59 L46 72 L43 74 L8 61 Z M50 75 L58 78 L74 70 L78 72 L58 82 L46 77 Z"),
            plate(mint, "M2 70 L21 71 L15 73 L6 73 Z M20 77 L53 76 L43 79 L17 79 Z M71 82 L98 81 L96 83 L67 84 Z M37 88 L60 87 L77 88 L55 90 Z")
        )
        Room.ORACLE -> listOf(
            plate(rose, "M9 39 C9 1 64 -7 81 24 C96 53 67 83 36 72 C20 68 9 55 9 39 Z"),
            plate(iris, "M20 89 L32 73 L43 60 L67 54 L59 75 L83 89 L61 97 L30 96 Z"),
            plate(shade, "M36 62 L26 50 L35 18 L61 16 L70 27 L49 44 L60 73 L44 82 L34 82 L21 91 Z"),
            plate(plaster, "M43 18 L65 21 L71 30 L70 36 L81 48 L73 50 L75 54 L72 56 L74 59 L70 60 C73 70 66 70 58 68 L53 82 L75 88 L64 94 L34 91 L46 77 L45 58 L35 46 Z"),
            plate(peach, "M42 31 L46 28 L55 38 L49 50 L57 65 L70 66 L59 69 L52 82 L43 86 L46 73 L41 49 Z"),
            plate(lilac, "M49 50 L57 65 L67 66 L49 61 Z M70 36 L68 45 L73 50 L65 48 Z M58 41 L61 34 L70 34 L65 39 Z M55 75 L54 82 L76 89 L62 90 L49 85 Z"),
            plate(shade, "M55 31 C61 29 64 28 70 31 L65 31 Z M57 35 L68 34 L62 37 Z M64 48 L70 49 L68 50 Z M66 55 L75 54 L72 56 Z M70 57 L74 58 L70 59 Z M48 62 L63 69 L57 72 L51 80 Z"),
            plate(mint, "M23 22 C28 2 60 -1 67 16 C76 14 77 28 69 29 C67 23 62 25 57 22 L56 28 L48 27 L47 39 L40 41 L41 53 L32 58 L21 49 L19 41 L16 35 Z"),
            plate(violet, "M23 22 C29 10 39 7 55 10 C44 12 29 19 30 31 Z M49 25 C49 20 56 16 63 20 L58 21 L56 28 Z M27 23 C36 22 42 24 42 32 L35 29 L45 36 L39 43 L40 51 L32 57 L17 41 Z"),
            plate(iris, "M31 20 C37 8 57 7 65 15 C52 13 48 17 43 22 Z M46 28 L46 40 L41 43 L33 33 L39 30 L44 33 Z M25 26 L29 46 L39 49 L30 54 L18 40 Z"),
            plate(plaster, "M42 40 C34 35 32 45 39 51 L43 51 L40 45 L37 42 Z M17 91 L30 84 L46 86 L52 92 L48 96 L24 96 Z"),
            plate(shade, "M9 54 L65 53 L64 55 L9 57 Z M30 72 L40 70 L40 73 L29 74 Z"),
            plate(mint, "M20 55 L60 55 L57 56 L16 57 Z M61 63 L95 61 L88 63 Z M6 78 L53 78 L36 80 L9 80 Z")
        )
        Room.THEATRE -> listOf(
            plate(rose, "M7 82 L7 44 C7 -7 93 -7 93 44 L93 82 L83 82 L83 44 C83 5 17 5 17 44 L17 82 Z"),
            plate(violet, "M17 82 L17 44 C17 5 83 5 83 44 L83 82 L74 82 L74 44 C74 13 26 13 26 44 L26 82 Z"),
            plate(mint, "M24 72 L24 43 C24 12 76 12 76 43 L76 72 L73 72 L73 43 C73 15 27 15 27 43 L27 72 Z"),
            plate(lilac, "M1 80 L25 67 L75 67 L99 80 L99 86 L1 86 Z"),
            plate(shade, "M1 80 L99 80 L99 85 L1 85 Z M7 88 L93 88 L93 91 L7 91 Z"),
            plate(peach, "M49 30 C78 30 78 69 49 69 C22 69 22 30 49 30 Z"),
            plate(mint, "M31 60 C44 70 67 54 68 42 C80 78 33 80 31 60 Z"),
            plate(plaster, "M31 43 C36 29 52 27 61 33 C49 31 40 33 31 43 Z"),
            plate(iris, "M16 58 L35 54 L35 58 L24 63 L46 60 L68 51 L70 45 L86 41 L91 48 L67 62 L35 72 L14 69 Z"),
            plate(plaster, "M19 57 L33 52 L33 54 L23 59 C33 62 74 48 79 41 L68 42 L67 40 L84 37 L89 41 C81 55 25 74 12 64 Z"),
            plate(rose, "M0 92 L100 92 L100 95 L0 95 Z")
        )
    }
}
