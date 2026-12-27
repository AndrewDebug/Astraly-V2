package com.andrewdebug.astraly.ui

import android.content.*
import android.database.ContentObserver
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.andrewdebug.astraly.playback.PlaybackState

// Only the foreground device has observers. Gallery tiles and Studio samples
// never register callbacks or read unrelated settings.
@Composable
private fun DeviceReadout(f: Face, volumeMode: Boolean, ink: Color, toggle: (() -> Unit)?) {
    val context = LocalContext.current.applicationContext
    var level by remember { mutableStateOf<Int?>(null) }
    var battery by remember { mutableStateOf<Int?>(null) }
    var connected by remember { mutableStateOf<Boolean?>(null) }
    LifecycleResumeEffect(context) {
        val handler = Handler(Looper.getMainLooper())
        val sound = context.getSystemService(AudioManager::class.java)
        val network = context.getSystemService(ConnectivityManager::class.java)
        fun updateSound() {
            level = sound?.let {
                val max = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                if(max>0) it.getStreamVolume(AudioManager.STREAM_MUSIC)*100/max else null
            }
        }
        val volumeObserver = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) = updateSound()
        }
        val charge = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                val n = intent.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)
                val max = intent.getIntExtra(BatteryManager.EXTRA_SCALE,0)
                battery = if(max>0 && n in 0..max) n*100/max else null
            }
        }
        val connectivity = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(n: Network, caps: NetworkCapabilities) {
                connected = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }
            override fun onLost(n: Network) { connected=false }
        }
        updateSound()
        val observed = try {
            context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI,true,volumeObserver)
            true
        } catch(_: SecurityException) { false }
        val listening = if(network==null) false else try {
            connected = network.getNetworkCapabilities(network.activeNetwork)
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ?: false
            network.registerDefaultNetworkCallback(connectivity,handler)
            true
        } catch(_: RuntimeException) { connected=null; false }
        ContextCompat.registerReceiver(context,charge,IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        onPauseOrDispose {
            if(observed) context.contentResolver.unregisterContentObserver(volumeObserver)
            if(listening) network?.unregisterNetworkCallback(connectivity)
            context.unregisterReceiver(charge)
        }
    }
    val carbon = f.kind==WheelKind.CARBON
    val live = if(carbon) Color(0xff30d69d) else f.accent
    val badge = if(volumeMode) f.accent else lerp(f.glass,ink,.13f)
    val glyph = contrast(badge)
    level?.let { percent ->
        val touch = if(toggle==null) Modifier else Modifier.clickable(role=Role.Button,
            onClickLabel=if(volumeMode) "Navegar com a roda" else "Ajustar volume com a roda",onClick=toggle)
        Row(touch.heightIn(min=24.dp).padding(vertical=2.dp)
            .background(badge,RoundedCornerShape(3.dp)).padding(horizontal=4.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(3.dp)) {
            Canvas(Modifier.size(11.dp).semantics { contentDescription="Volume" }) {
                val u=size.width/12
                drawPath(Path().apply {
                    moveTo(u,4*u); lineTo(3*u,4*u); lineTo(6*u,u); lineTo(6*u,11*u)
                    lineTo(3*u,8*u); lineTo(u,8*u); close()
                },glyph)
                if(percent>0) drawArc(glyph,-50f,100f,false,Offset(5*u,3*u),Size(5*u,6*u),style=Stroke(u))
            }
            Letter(f,"$percent%",size=10,ink=glyph,strong=true)
        }
    }
    connected?.let { online ->
        Canvas(Modifier.size(13.dp).semantics { contentDescription=if(online) "Online" else "Sem conexão" }) {
            val u=size.width/16
            val color=if(online) live else ink
            for(i in 1..3) {
                val r=i*4*u
                drawArc(color,230f,80f,false,Offset(8*u-r,14*u-r),Size(2*r,2*r),style=Stroke(1.5f*u))
            }
            drawCircle(color,1.3f*u,Offset(8*u,14*u))
            if(!online) drawLine(color,Offset(2*u,u),Offset(14*u,14*u),1.6f*u)
        }
    }
    battery?.let { percent ->
        Canvas(Modifier.size(15.dp,10.dp).semantics { contentDescription="Bateria $percent%" }) {
            val color=if(carbon) f.accent else if(ink==Color.White) Color(0xff30d69d) else Color(0xff087c56)
            val u=size.width/16
            drawRoundRect(color,Offset(u,u),Size(12*u,8*u),CornerRadius(1.4f*u),style=Stroke(u))
            drawRect(color,Offset(14*u,3*u),Size(u,4*u))
            drawRect(color,Offset(2.5f*u,2.5f*u),Size(9*u*percent/100,5*u))
        }
    }
}

@Composable
internal fun ClassicReadout(f: Face, name: String, home: Boolean, state: PlaybackState,
                            back: ()->Unit, now: ()->Unit, preview: Boolean, mode: String,
                            toggle: (() -> Unit)?) {
    val carbon = f.kind==WheelKind.CARBON
    val dark = f.text==Color.White
    val zinc = if(dark) Color(0xff18181b) else Color(0xffe4e4e7)
    val fill = if(f.style.glass!=0) lerp(f.glass,f.text,.09f) else zinc
    val surface = if(!carbon && !dark && f.style.glass==0)
        Modifier.background(Brush.verticalGradient(listOf(Color(0xfff4f4f5),fill,Color(0xffd4d4d8))))
        else Modifier.background(fill)
    val ink = contrast(fill)
    val nameColor = if(carbon && dark && f.style.accent==0) Color(0xffff4956)
        else if(carbon) f.signal else lerp(fill,ink,.88f)
    val height = if(carbon) 28.dp else 24.dp
    Row(Modifier.fillMaxWidth().then(surface).heightIn(min=height).padding(horizontal=8.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        Row(Modifier.weight(1f).heightIn(min=height)
            .clickable(role=Role.Button,onClickLabel=if(home) "Reprodução" else "Voltar",onClick=if(home) now else back),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
            if(!home) Letter(f,"‹",size=15,ink=nameColor)
            else if(!carbon) Canvas(Modifier.size(6.dp)) {
                drawCircle(if(state.playing) f.accent else Color(0xffa1a1aa))
            }
            val label = if(carbon) name.uppercase()+" // "+mode else name
            Letter(f,label,size=if(carbon) 11 else 12,ink=nameColor,strong=true)
        }
        if(!preview) {
            val source=state.remote?.via
            Box(Modifier.widthIn(min=24.dp,max=66.dp).heightIn(min=height)
                .clickable(role=Role.Button,onClickLabel=if(state.current==null || name==WheelPage.NOW.title)
                    "Astraly Connect" else "Tocando agora",onClick=now),Alignment.Center) {
                if(source!=null) Letter(f,source,size=10,ink=ink)
                else if(state.current!=null) Letter(f,if(state.playing) "▶" else "Ⅱ",size=10,ink=ink)
                else Letter(f,"♫",size=12,ink=ink)
            }
            DeviceReadout(f,mode=="VOL",ink,toggle)
        }
    }
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(f.edge))
}
