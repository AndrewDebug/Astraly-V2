package com.andrewdebug.astraly.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.text.TextUtils
import android.text.TextPaint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.DiscEdition
import com.andrewdebug.astraly.data.DiscRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

// The bezel exposes 408 x 48 units of the inscription. Only the UVs move.
internal const val LEGEND_ASPECT = 408f / 48f
private const val PHOSPHOR = 0xFFE0F3E1.toInt()
private const val GLASS = 0xFF090F0D.toInt()

private fun inscription(text: String): Bitmap {
    val ink = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        color = PHOSPHOR
        textSize = 36f
    }
    val line = TextUtils.ellipsize(text.replace('\n',' '),ink,2040f,TextUtils.TruncateAt.END).toString()
    val width = (ink.measureText(line).toInt()+8).coerceIn(408,2048)
    val plate = Bitmap.createBitmap(width,48,Bitmap.Config.ARGB_8888)
    Canvas(plate).apply {
        drawColor(GLASS)
        drawText(line,4f,24f-(ink.ascent()+ink.descent())/2f,ink)
    }
    return plate
}

private fun counter(seconds: Long?, playing: Boolean, waiting: Boolean): Bitmap {
    val plate = Bitmap.createBitmap(184,48,Bitmap.Config.ARGB_8888)
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        color = PHOSPHOR
        textSize = 37f
    }
    Canvas(plate).apply {
        drawColor(GLASS)
        if (seconds != null) when {
            waiting -> drawRect(9f,22f,32f,26f,ink)
            playing -> drawPath(Path().apply { moveTo(10f,11f); lineTo(32f,24f); lineTo(10f,37f); close() },ink)
            else -> {
                drawRect(9f,12f,16f,36f,ink)
                drawRect(24f,12f,31f,36f,ink)
            }
        }
        val time = if (seconds == null) "–:––" else
            (seconds/60).toString().padStart(2,'0') + ":" + (seconds%60).toString().padStart(2,'0')
        ink.textAlign = Paint.Align.RIGHT
        ink.textSize *= minOf(1f,138f/ink.measureText(time))
        drawText(time,180f,24f-(ink.ascent()+ink.descent())/2f,ink)
    }
    return plate
}

@Composable
internal fun DeckReadout(record: DiscRecord, edition: DiscEdition?, upload: (Panel,Bitmap) -> Unit) {
    val audio = LocalDiscDesk.current?.model?.playback
    val state = audio?.state?.collectAsStateWithLifecycle()?.value
    val track = state?.current?.takeIf { current -> record.songs.any { it.id == current.id } }
    val number = if (track != null && state?.external == true) state.remote?.trackNumber?.toString() else track?.let { song ->
        edition?.archive?.media?.asSequence()?.flatMap { it.tracks.asSequence() }
            ?.singleOrNull { it.playableId == song.id }?.number?.takeIf { it.isNotBlank() }
            ?: if (record.ordered || record.print != null)
                (record.songs.indexOfFirst { it.id == song.id }+1).toString() else null
    }
    val line = listOfNotNull(number?.padStart(2,'0'),track?.title ?: record.title,
        track?.artist ?: record.artist).filter { it.isNotBlank() }.joinToString("   ·   ")
    LaunchedEffect(line) {
        upload(Panel.LEGEND,withContext(Dispatchers.Default) { inscription(line) })
    }
    val playing = state?.drives(record) == true
    val waiting = state?.buffering == true
    val known = state?.remote?.positionKnown != false
    LaunchedEffect(audio,track?.id,playing,waiting,known) {
        if (audio == null || track == null || !known) {
            upload(Panel.CLOCK,counter(null,false,false))
        } else {
            audio.position.map { it / 1000L }.distinctUntilChanged().collect { elapsed ->
                upload(Panel.CLOCK,withContext(Dispatchers.Default) { counter(elapsed,playing,waiting) })
            }
        }
    }
}
