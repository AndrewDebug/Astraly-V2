package com.andrewdebug.astraly.data

import kotlinx.serialization.Serializable

// Values are relative to the trim rectangle, independent of screen or print resolution.
@Serializable
internal data class PrintLayout(
    val face: String, val image: String? = null, val zoom: Float = 1f, val turn: Float = 0f,
    val x: Float = 0f, val y: Float = 0f, val shade: Float = .28f,
    val title: Boolean = false, val text: String = "", val tracks: Boolean = false,
    val type: Int = 0, val size: Float = 1f, val top: Float = .11f,
    val palette: Int = 0, val motif: Int = 0, val lightInk: Boolean = true,
    val crop: PrintCrop? = null
)

@Serializable
internal data class Jacket(
    val title: String, val artist: String, val box: Int, val finish: Int,
    val pieces: List<PrintLayout>, val scans: List<PrintScan> = emptyList()
)

// Fractions of the untouched, EXIF-oriented photo. A null rectangle keeps
// the original fill transform for jackets saved before build 22.
@Serializable
internal data class PrintCrop(
    val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f
) {
    val width get() = right-left
    val height get() = bottom-top
}
