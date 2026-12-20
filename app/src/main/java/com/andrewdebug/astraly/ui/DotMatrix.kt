package com.andrewdebug.astraly.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.text.Normalizer
import kotlin.math.floor

// Five-bit scanlines, top to bottom. Keep text selectable by screen readers;
// names and lyrics use native type with the full system glyph repertoire.
private val letters = mapOf(
    'A' to "0E11111F111111", 'B' to "1E11111E11111E", 'C' to "0F10101010100F",
    'D' to "1E11111111111E", 'E' to "1F10101E10101F", 'F' to "1F10101E101010",
    'G' to "0F10101711110F", 'H' to "1111111F111111", 'I' to "0E04040404040E",
    'J' to "0702020212120C", 'K' to "11121418141211", 'L' to "1010101010101F",
    'M' to "111B1515111111", 'N' to "11191915131311", 'O' to "0E11111111110E",
    'P' to "1E11111E101010", 'Q' to "0E11111115120D", 'R' to "1E11111E141211",
    'S' to "0F10100E01011E", 'T' to "1F040404040404", 'U' to "1111111111110E",
    'V' to "11111111110A04", 'W' to "11111115151B11", 'X' to "11110A040A1111",
    'Y' to "11110A04040404", 'Z' to "1F01020408101F", ' ' to "00000000000000",
    '0' to "0E11131519110E", '1' to "040C040404040E", '2' to "0E11010204081F",
    '3' to "1E01010601011E", '4' to "02060A121F0202", '5' to "1F10101E01011E",
    '6' to "0E10101E11110E", '7' to "1F010204040808", '8' to "0E11110E11110E",
    '9' to "0E11110F01010E", ':' to "00040400040400", '/' to "01010204081010",
    '-' to "0000001F000000", '.' to "00000000000606", ',' to "00000000000604", '+' to "0004041F040400"
).mapValues { (_, hex) -> hex.chunked(2).map { it.toInt(16) }.toIntArray() }

private fun dotRows(value: String): List<IntArray>? {
    if (value.length !in 1..30) return null
    return value.uppercase().map { char ->
        val text = Normalizer.normalize(char.toString(), Normalizer.Form.NFD)
        val body = letters[text.first()] ?: return null
        val mark = when (text.getOrNull(1)) {
            null -> intArrayOf(0, 0)
            '\u0301' -> intArrayOf(2, 4)
            '\u0300' -> intArrayOf(8, 4)
            '\u0302' -> intArrayOf(4, 10)
            '\u0303' -> intArrayOf(13, 18)
            '\u0327' -> intArrayOf(0, 0)
            else -> return null
        }
        mark + 0 + body + if (char == 'Ç') intArrayOf(4, 8) else intArrayOf(0, 0)
    }
}

@Composable
internal fun DotLabel(value: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary,
    scale: TextUnit = 2.sp) {
    val matrix = LocalDesign.current.detail
    val rows = remember(value) { dotRows(value) }
    val cell = with(LocalDensity.current) { scale.toDp() }
    // Select the glyph run in the measurement pass. This also supports intrinsic
    // measurement in menus, without composing a sub-layout for every label.
    val span = rows?.let { cell * (it.size * 6 - 1) }
    androidx.compose.ui.layout.Layout(modifier = modifier, content = {
        Text(value.uppercase(), color = color, style = MaterialTheme.typography.labelLarge,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (rows != null && span != null) {
            Canvas(Modifier.size(span, cell * 12)
                .semantics { text = androidx.compose.ui.text.AnnotatedString(value) }) {
                val pitch = cell.toPx()
                val pixel = Size(pitch * .94f, pitch * .94f)
                rows.forEachIndexed { i, column ->
                    column.forEachIndexed { y, mask ->
                        for (x in 0..4) if (mask and (16 shr x) != 0)
                            matrixDot(matrix, color, Offset((6 * i + x) * pitch, y * pitch), pixel)
                    }
                }
            }
        }
    }) { children, bounds ->
        val fits = span != null && span.roundToPx() <= bounds.maxWidth && (cell * 12).roundToPx() <= bounds.maxHeight
        val label = children[if (fits) 1 else 0].measure(bounds.copy(minWidth = 0, minHeight = 0))
        layout(bounds.constrainWidth(label.width), bounds.constrainHeight(label.height)) {
            label.placeRelative(0, 0)
        }
    }
}

internal enum class Sprite(vararg val lines: Int) {
    HOUSE(16,56,124,238,455,130,186,170,238),
    LENS(120,132,258,258,258,132,122,6,3),
    CASE(0,448,320,511,257,257,257,257,511),
    LIST(0,508,0,504,3,497,3,0,508),
    SWITCH(0,64,511,64,0,8,511,8,0),
    NOTE(31,17,31,17,17,113,119,103,0),
    ALBUM(124,130,257,273,297,273,257,130,124),
    LOVE(198,297,273,257,257,130,68,40,16),
    FULL(198,495,511,511,511,254,124,56,16),
    SAVE(16,16,16,146,84,56,16,257,511),
    PLUS(0,16,16,16,254,16,16,16,0),
    DOTS(0,0,0,438,438,0,0,0,0),
    BACK(16,32,64,128,511,128,64,32,16),
    CLOSE(0,130,68,40,16,40,68,130,0),
    DOWN(0,0,0,257,130,68,40,16,0),
    TEXT(511,257,381,257,381,257,369,257,511),
    RADIO(16,42,69,146,146,16,56,40,108),
    MIX(0,6,451,44,16,44,451,6,0),
    LOOP(4,254,261,256,0,1,321,254,64),
    SOUND(0,16,20,84,341,84,20,16,0),
    STAR(16,16,56,124,511,124,56,16,16),
    RIGHT(0,64,32,16,8,16,32,64,0),
    HANDLE(0,0,254,0,254,0,254,0,0),
    HOUR(254,130,68,40,16,40,84,186,254),
    CLOCK(124,130,273,273,281,257,257,130,124),
    FACE(124,130,325,325,257,325,313,130,124),
    PLAY(0,64,112,124,126,124,112,64,0),
    PAUSE(0,198,198,198,198,198,198,198,0),
    NEXT(0,130,194,242,250,242,194,130,0),
    PREV(0,130,134,158,190,158,134,130,0),
    CHECK(0,0,1,2,4,264,144,96,0),
    MINUS(0,0,0,0,254,0,0,0,0),
    TRASH(56,511,130,170,170,170,170,130,124),
    EXPAND(455,257,257,0,0,0,257,257,455),
    COLLAPSE(68,68,455,0,0,0,455,68,68),
    LOCK(124,68,68,254,130,146,146,130,254),
    USER(56,68,68,68,56,0,254,257,511),
    EDIT(2,5,10,20,40,80,160,192,0),
    COPY(127,65,509,261,261,261,263,260,508),
    UP(0,0,56,68,130,257,0,0,0),
    PIN(56,56,40,68,254,16,16,16,16),
    LINK(31,3,5,9,465,288,257,257,511),
    MATRIX(495,297,297,495,0,495,297,297,495),
    HEADSET(124,130,257,257,455,325,325,455,0),
    VOL(16,50,81,405,277,405,81,50,16),
    INFO(56,130,273,257,305,273,313,130,56),
    ORDER(0,511,0,508,0,496,0,448,0),
    STARBOX(511,273,273,313,511,313,273,273,511),
    FOCUS(455,257,257,56,56,56,257,257,455),
    LEVEL(8,8,9,73,73,73,73,73,73),
    MOON(112,144,288,288,272,271,129,66,60),
    ONCE(4,254,260,272,48,17,81,254,64),
    BOX(0,254,130,186,170,186,130,254,0)
}

@Composable
internal fun DotSymbol(sprite: Sprite, description: String? = null, modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current) {
    val matrix = LocalDesign.current.detail
    Canvas(modifier.size(23.dp).then(if (description == null) Modifier else Modifier.semantics {
        contentDescription = description
    })) {
        val step = floor(size.minDimension / 10f).coerceAtLeast(1f)
        val left = center.x - 4.5f * step
        val top = center.y - 4.5f * step
        val block = Size(step, step)
        sprite.lines.forEachIndexed { y, mask ->
            for (x in 0..8) if (mask and (256 shr x) != 0)
                matrixDot(matrix, color, Offset(left + step * x, top + step * y), block)
        }
    }
}

@Composable
internal fun IdentityIcon(imageVector: ImageVector, contentDescription: String?,
    modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    val sprite = if (LocalIdentity.current != Identity.PIXEL) null else remember(imageVector) {
        when (imageVector.name.substringAfterLast('.')) {
            "Home" -> Sprite.HOUSE
            "Search" -> Sprite.LENS
            "LibraryMusic", "Folder", "LibraryBooks" -> Sprite.CASE
            "QueueMusic", "PlaylistPlay", "ViewList" -> Sprite.LIST
            "Settings", "Tune" -> Sprite.SWITCH
            "Equalizer" -> Sprite.LEVEL
            "MusicNote", "Audiotrack" -> Sprite.NOTE
            "Album" -> Sprite.ALBUM
            "Favorite" -> Sprite.FULL
            "FavoriteBorder" -> Sprite.LOVE
            "FileDownload", "Download", "Downloading", "CloudDownload" -> Sprite.SAVE
            "Add", "PlaylistAdd", "LibraryAdd" -> Sprite.PLUS
            "MoreVert", "MoreHoriz", "Menu" -> Sprite.DOTS
            "ArrowBack", "KeyboardArrowLeft", "ArrowBackIosNew", "ChevronLeft" -> Sprite.BACK
            "Close", "Clear" -> Sprite.CLOSE
            "ExpandMore", "KeyboardArrowDown", "ArrowDropDown", "ArrowDownward" -> Sprite.DOWN
            "Lyrics", "Subtitles", "Description" -> Sprite.TEXT
            "Radio", "Podcasts" -> Sprite.RADIO
            "Shuffle" -> Sprite.MIX
            "Repeat", "Refresh", "Restore", "AllInclusive", "Sync" -> Sprite.LOOP
            "GraphicEq", "MultitrackAudio" -> Sprite.SOUND
            "History", "Schedule", "Timer" -> Sprite.CLOCK
            "ChevronRight", "KeyboardArrowRight" -> Sprite.RIGHT
            "DragHandle", "Reorder" -> Sprite.HANDLE
            "PlayArrow" -> Sprite.PLAY
            "Pause" -> Sprite.PAUSE
            "SkipNext" -> Sprite.NEXT
            "SkipPrevious" -> Sprite.PREV
            "Check", "CheckCircle", "DownloadDone", "OfflinePin", "Checklist" -> Sprite.CHECK
            "Remove", "RemoveCircleOutline" -> Sprite.MINUS
            "Delete", "DeleteOutline" -> Sprite.TRASH
            "Fullscreen" -> Sprite.EXPAND
            "FullscreenExit" -> Sprite.COLLAPSE
            "Lock" -> Sprite.LOCK
            "Person" -> Sprite.USER
            "Edit" -> Sprite.EDIT
            "ContentCopy" -> Sprite.COPY
            "ExpandLess", "ArrowUpward" -> Sprite.UP
            "PushPin" -> Sprite.PIN
            "OpenInNew", "ArrowOutward", "Share" -> Sprite.LINK
            "GridView", "Dashboard", "SelectAll" -> Sprite.MATRIX
            "Headphones", "Hearing" -> Sprite.HEADSET
            "VolumeUp" -> Sprite.VOL
            "Info" -> Sprite.INFO
            "Sort" -> Sprite.ORDER
            "AutoAwesome", "Flare" -> Sprite.STAR
            "Palette", "Gradient" -> Sprite.STARBOX
            "CenterFocusStrong" -> Sprite.FOCUS
            "Bedtime", "DarkMode" -> Sprite.MOON
            "RepeatOne" -> Sprite.ONCE
            "Inventory2", "Save" -> Sprite.BOX
            "HourglassEmpty" -> Sprite.HOUR
            else -> null
        }
    }
    if (sprite != null) DotSymbol(sprite, contentDescription, modifier, tint)
    else Icon(imageVector, contentDescription, modifier, tint)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.matrixDot(
    matrix: Int, ink: Color, origin: Offset, cell: Size
) {
    when (matrix) {
        1 -> drawCircle(ink, cell.width * .47f, origin + Offset(cell.width / 2f, cell.height / 2f))
        2 -> drawRect(ink, origin, Size(cell.width, cell.height * .74f))
        else -> drawRect(ink, origin, cell)
    }
}
