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
    CRT("Retro CRT","VT • 07",0xff545b54,0xff081910,0xff84f5aa,2,WheelKind.TERMINAL,.09f,2.1f),
    JUKE("Jukebox","JB • 08",0xff501e32,0xff260f1c,0xffffcb75,3,WheelKind.GOLD,.068f,2.5f);

    val id get()="retro-"+name.lowercase()
}

internal val retroColors=listOf(0xffffbf65,0xff76ebaa,0xffff727d,0xff6edbff,0xffd4b1ff,0xfffff1ce)
internal class RetroKit(val kind: RetroKind,val style: RetroStyle,val motion: Boolean) {
    val body=when(style.finish) {
        1 -> Color(0xff262932)
        2 -> Color(0xffddd8c9)
        3 -> Color(0xff223c50)
        else -> Color(kind.finish)
    }
    val glass=when(style.screen) {
        1 -> Color(0xff090a0d)
        2 -> Color(0xffecede4)
        3 -> Color(0xff122733)
        else -> Color(kind.display)
    }
    val accent=Color(retroColors.getOrNull(style.color-1) ?: kind.signal)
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
    val kit=remember(kind,style,motion) { RetroKit(kind,style,motion) }
    WheelExperience(model,kind.navigation,retro=kit)
}
