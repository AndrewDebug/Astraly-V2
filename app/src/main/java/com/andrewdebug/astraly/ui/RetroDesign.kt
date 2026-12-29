package com.andrewdebug.astraly.ui

import android.content.*
import android.os.PowerManager
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.ui.RetroKind.*

// Reference grid and palette studies: SonicPod fa7ba95, RetroAnimatedParts.
// The compact navigation skin is independent of the selected Wheel Studio preset.
internal enum class RetroKind(
    val title: String, val code: String, val finish: Long, val display: Long, val signal: Long,
    val font: Int, val navigation: WheelKind, val radius: Float, val ratio: Float
) {
    TAPE("Cassette Portable","K7 • 01",0xff213b5a,0xff101c29,0xffffac54,1,WheelKind.CARBON,.075f,1.65f),
    MD("MiniDisc Y2K","MD • 02",0xffb6d1e0,0xff102a46,0xff74e1ff,2,WheelKind.CLEAR,.112f,1.55f),
    VINYL("Vinyl Experience","LP • 03",0xff583629,0xff21191a,0xffffc078,3,WheelKind.MINIMAL,.048f,1.32f),
    REELS("Reel to Reel","RT • 04",0xffc9c7bd,0xff181b1c,0xffffa25b,2,WheelKind.HIFI,.035f,1.88f),
    BOOM("Boombox","BX • 05",0xff353941,0xff101419,0xffff7264,1,WheelKind.PIXEL,.04f,2.03f),
    RACK("Hi-Fi Rack","HF • 06",0xff24292c,0xff090f11,0xff87eabe,2,WheelKind.HIFI,.022f,2.35f),
    CRT("Retro CRT","VT • 07",0xffc0bba8,0xff081910,0xff84f5aa,2,WheelKind.TERMINAL,.09f,2.1f),
    JUKE("Jukebox","JB • 08",0xff501e32,0xff260f1c,0xffffcb75,3,WheelKind.GOLD,.068f,2.5f);

    val id get()="retro-"+name.lowercase()
}

internal val retroColors=listOf(0xffffbf65,0xff76ebaa,0xffff727d,0xff6edbff,0xffd4b1ff,0xfffff1ce)
internal data class DeckPalette(val ground: Long,val top: Long,val bottom: Long,
    val display: Long,val accent: Long,val dock: Long)

// SonicPod fa7ba95 dark-mode tokens. Keep the original illustration palette
// for the standalone retroDeck element in previously installed UI packages.
internal class RetroKit(val kind: RetroKind,val style: RetroStyle,val motion: Boolean,port: Boolean=false) {
    val palette=when(kind) {
        TAPE -> DeckPalette(0xff141a24,0xff233b5c,0xff132036,0xff0f172a,0xfff97316,0xff1b2c47)
        MD -> DeckPalette(0xff0d1829,0xff334155,0xff0f172a,0xff1a2922,0xff38bdf8,0xff10213a)
        VINYL -> DeckPalette(0xff16110d,0xff4a2e1b,0xff26160c,0xff201914,0xfffbbf24,0xff2c1a0f)
        REELS -> DeckPalette(0xff1a1816,0xffe4e4e7,0xffa1a1aa,0xff181615,0xfff59e0b,0xff282421)
        BOOM -> DeckPalette(0xff1c1816,0xff3f3f46,0xff18181b,0xff09090b,0xffef4444,0xff18181b)
        RACK -> DeckPalette(0xff13161d,0xff232834,0xff232834,0xff060908,0xff34d399,0xff1d222d)
        CRT -> DeckPalette(0xff040a08,0xff06120e,0xff06120e,0xff06120e,0xff34d399,0xff040e0a)
        JUKE -> DeckPalette(0xff140a10,0xff451428,0xff1a080f,0xff211018,0xfffcd34d,0xff290d18)
    }
    val body=when(style.finish) {
        1 -> Color(0xff262932)
        2 -> Color(0xffddd8c9)
        3 -> Color(0xff223c50)
        else -> Color(if(port) palette.top else kind.finish)
    }
    val glass=when(style.screen) {
        1 -> Color(0xff090a0d)
        2 -> Color(0xffecede4)
        3 -> Color(0xff122733)
        else -> Color(if(port) palette.display else kind.display)
    }
    val accent=Color(retroColors.getOrNull(style.color-1) ?: if(port) palette.accent else kind.signal)
    val light=lerp(body,accent,style.light/100f)
    val ink=contrast(body)
    val edge=lerp(body,ink,.31f)
    val skin=WheelStyle(body=body.toArgb(),glass=glass.toArgb(),accent=accent.toArgb(),
        type=kind.font,menuMode=2,feedback=style.feedback,animate=motion)
    val face=Face(kind.navigation,skin,motion)
    val phosphor=if(kind==CRT && glass.luminance()<.15f) face.signal else face.text
    val moving get()=motion && style.speed>0
    val duration get()=if(moving) 30000/style.speed else 0
}

@Composable
internal fun retroMotion(): Boolean {
    val context=LocalContext.current
    val power=remember(context) { context.getSystemService(PowerManager::class.java) }
    var saving by remember(power) { mutableStateOf(power?.isPowerSaveMode==true) }
    DisposableEffect(context) {
        val watch=object : BroadcastReceiver() {
            override fun onReceive(context: Context,intent: Intent) { saving=power?.isPowerSaveMode==true }
        }
        ContextCompat.registerReceiver(context,watch,IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        saving=power?.isPowerSaveMode==true
        onDispose { context.unregisterReceiver(watch) }
    }
    return playerMotionEnabled() && LocalMotion.current==Motion.NORMAL && !saving
}

@Composable
internal fun RetroExperience(model: MusicViewModel,kind: RetroKind) {
    val style=LocalShelves.current[kind.id]?.retro ?: RetroStyle()
    val motion=retroMotion() && style.speed>0
    val kit=remember(kind,style,motion) { RetroKit(kind,style,motion,true) }
    WheelExperience(model,kind.navigation,retro=kit)
}
