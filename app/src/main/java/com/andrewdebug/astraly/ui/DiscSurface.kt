package com.andrewdebug.astraly.ui

import android.app.ActivityManager
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.graphics.drawable.BitmapDrawable
import android.opengl.EGL14.*
import android.opengl.EGLConfig
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.view.Choreographer
import android.view.TextureView
import android.view.Surface
import android.opengl.GLES20
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.imageLoader
import coil.ImageLoader
import coil.request.SuccessResult
import coil.request.ErrorResult
import coil.request.CachePolicy
import kotlinx.coroutines.CancellationException
import coil.request.ImageRequest
import com.andrewdebug.astraly.data.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlinx.coroutines.delay
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.exp
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.isActive
import java.util.concurrent.atomic.AtomicBoolean

// The window and GL objects are owned exclusively by this render thread.
// Frame requests coalesce when the GPU is busy. There is no idle render loop.
private class DiscWindow(
    private val target: SurfaceTexture, private var form: CaseGeometry,
    private val design: StudioDesign, private val dye: Int, private val motion: Boolean, private val onUpload: (Panel, Bitmap) -> Unit, private val onFailure: (String) -> Unit
) {
    private val thread = HandlerThread("Disc surface").apply { start() }
    private val handler = Handler(thread.looper)
    private val queued = AtomicBoolean(false)
    @Volatile private var closed = false
    @Volatile private var pose = ObjectPose()
    @Volatile private var width = 0
    @Volatile private var height = 0
    private var display = EGL_NO_DISPLAY
    private var surface = EGL_NO_SURFACE
    private var context = EGL_NO_CONTEXT
    private var scene: DiscObject? = null
    private var failed = false
    private var gpu = "EGL"
    private var phase = "EGL"
    private var bridge: Surface? = null
    private lateinit var vsync: Choreographer
    private val callback = Choreographer.FrameCallback { time -> guarded { draw(time) } }
    private var previous = 0L
    private var velocity = 0.0
    private var rotation = 0.0

    private inline fun guarded(action: () -> Unit) {
        if (closed || failed) return
        try { action() }
        catch (cancel: CancellationException) { throw cancel }
        catch (error: RuntimeException) { fail(error.javaClass.simpleName) }
        catch (_: LinkageError) { fail("API indisponível") }
        catch (_: OutOfMemoryError) { fail("memória") }
    }

    private fun fail(error: String) {
        failed = true
        onFailure("$phase · $error · EGL ${eglGetError().toString(16)}")
    }
    fun chip() = gpu

    init {
        handler.post {
            guarded {
                vsync = Choreographer.getInstance()
                display = eglGetDisplay(EGL_DEFAULT_DISPLAY)
                check(display != EGL_NO_DISPLAY && eglInitialize(display, IntArray(1), 0, IntArray(1), 0))
                val attrs = intArrayOf(EGL_SURFACE_TYPE,EGL_WINDOW_BIT,EGL_RENDERABLE_TYPE,EGL_OPENGL_ES2_BIT,
                    EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_ALPHA_SIZE,8,EGL_DEPTH_SIZE,16,EGL_NONE)
                val configs = arrayOfNulls<EGLConfig>(1)
                check(eglChooseConfig(display,attrs,0,configs,0,1,IntArray(1),0))
                val config = checkNotNull(configs[0])
                context = eglCreateContext(display,config,EGL_NO_CONTEXT,intArrayOf(EGL_CONTEXT_CLIENT_VERSION,2,EGL_NONE),0)
                check(context != EGL_NO_CONTEXT)
                phase = "Janela"
                val endpoint = Surface(target)
                bridge = endpoint
                surface = eglCreateWindowSurface(display,config,endpoint,intArrayOf(EGL_NONE),0)
                check(surface != EGL_NO_SURFACE && eglMakeCurrent(display,surface,surface,context))
                phase = "Programa gráfico"
                gpu = GLES20.glGetString(GLES20.GL_RENDERER) ?: "OpenGL ES"
                scene = DiscObject().also { it.blend = motion }
                phase = "Desenho"
            }
        }
    }
    fun resize(w: Int, h: Int) { width = w; height = h; request() }
    fun update(value: ObjectPose) { pose = value; request() }
    fun image(panel: Panel, bitmap: Bitmap?) {
        handler.post { guarded {
            if (bitmap == null) scene?.clear(panel) else {
                phase = "Textura $panel"
                checkNotNull(scene).upload(panel, bitmap)
                phase = "Desenho"
                if (panel != Panel.CLOCK && panel != Panel.LEGEND) onUpload(panel, bitmap)
            }
            request()
        } }
    }
    fun shape(value: CaseGeometry, wrap: Boolean) {
        handler.post { guarded { form = value; scene?.wrapBack = wrap; request() } }
    }
    // Only pose changes cross from Compose. One display callback owns both
    // the spindle and texture fades, even when uploads coincide with a gesture.
    private fun request() {
        if (closed || !queued.compareAndSet(false,true)) return
        if (android.os.Looper.myLooper() == handler.looper) vsync.postFrameCallback(callback)
        else handler.post { guarded { vsync.postFrameCallback(callback) } }
    }

    private fun draw(time: Long) {
        queued.set(false)
        val w = width
        val h = height
        val p = pose
        val renderer = scene ?: return
        if (w <= 0 || h <= 0) { previous = 0L; return }
        val seated = if (p.deck) !p.empty && p.eject < .012f else p.dock >= .999f
        val active = motion && p.focused
        val targetSpeed = if (active && seated && p.lit) 71.0 else 0.0
        val dt = if (previous == 0L) 0.0 else (time - previous).coerceIn(0L,100_000_000L) / 1e9
        // Exact integral of a first-order motor, independent of the refresh rate.
        val tau = if (!seated) .055 else if (targetSpeed == 0.0) .105 else .16
        val decay = exp(-dt / tau)
        rotation = (rotation + targetSpeed*dt + (velocity-targetSpeed)*tau*(1.0-decay)) % 360.0
        velocity = targetSpeed + (velocity-targetSpeed)*decay
        if (!active || velocity < .08 && targetSpeed == 0.0) velocity = 0.0
        renderer.frame(w,h,p,form,design.disc,design.finish,dye,rotation.toFloat(),
            if (targetSpeed > 0.0) dt.toFloat() else 0f)
        check(eglSwapBuffers(display,surface))
        val moving = targetSpeed > 0.0 || velocity > 0.0
        previous = if (moving) time else 0L
        if (moving || renderer.blending) request()
    }
    fun close() {
        if (closed) return
        closed = true
        handler.post {
            try {
                if (::vsync.isInitialized) vsync.removeFrameCallback(callback)
                if (display != EGL_NO_DISPLAY) {
                    eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT)
                    if (surface != EGL_NO_SURFACE) eglDestroySurface(display,surface)
                    if (context != EGL_NO_CONTEXT) eglDestroyContext(display,context)
                    eglReleaseThread()
                    eglTerminate(display)
                }
            } finally {
                scene = null
                bridge?.release()
                target.release()
                thread.quitSafely()
            }
        }
    }
}

private class AlbumSurface(context: Context, var form: CaseGeometry, val design: StudioDesign, val dye: Int, var wrap: Boolean,
    val motion: Boolean, val loaded: (Panel, Boolean) -> Unit, val failure: (String) -> Unit, val ready: (String) -> Unit) : TextureView(context), TextureView.SurfaceTextureListener {
    private var window: DiscWindow? = null
    private var pose = ObjectPose()
    private val images = mutableMapOf<Panel,Bitmap>()
    fun display(value: ObjectPose) { pose = value; window?.update(value) }
    fun upload(panel: Panel, image: Bitmap?) {
        if (images[panel] === image) return
        if (image != null) images[panel] = image else { images.remove(panel); loaded(panel,false) }
        window?.image(panel,image)
    }
    fun shape(value: CaseGeometry, folds: Boolean) {
        form = value; wrap = folds; window?.shape(value, folds)
    }
    private var announced = false
    private var generation = 0
    init { isOpaque = false; surfaceTextureListener = this }
    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        announced = false
        val epoch = ++generation
        val next = DiscWindow(surface,form,design,dye,motion,{ face, bitmap ->
            post { if (generation == epoch && images[face] === bitmap) loaded(face,true) }
        }) { reason -> post { if (generation == epoch) failure(reason) } }
        next.shape(form,wrap)
        window = next
        next.update(pose)
        images.forEach { (key, bitmap) -> next.image(key,bitmap) }
        next.resize(width,height)
    }
    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        window?.resize(width,height)
    }
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
        if (!announced) {
            announced = true
            ready(window?.chip() ?: "OpenGL ES")
        }
    }
    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        val old = window ?: return true
        generation++
        window = null
        images.keys.forEach { if (it != Panel.CLOCK && it != Panel.LEGEND) loaded(it,false) }
        old.close()
        return false
    }
}

@Composable
private fun discPower(): Pair<Boolean, Boolean> {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var saving by remember { mutableStateOf(power?.isPowerSaveMode == true) }
    DisposableEffect(context) {
        val observer = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) { saving = power?.isPowerSaveMode == true }
        }
        ContextCompat.registerReceiver(context, observer, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(observer) }
    }
    var hot by remember { mutableStateOf(false) }
    if (Build.VERSION.SDK_INT >= 29 && power != null) {
        DisposableEffect(power) {
            val listener = PowerManager.OnThermalStatusChangedListener { level ->
                hot = level >= PowerManager.THERMAL_STATUS_SEVERE
            }
            val watching = runCatching { power.addThermalStatusListener(listener) }.isSuccess
            onDispose { if (watching) runCatching { power.removeThermalStatusListener(listener) } }
        }
    }
    return saving to hot
}

@Composable
internal fun discEconomy() = discPower().let { it.first || it.second }

@Composable
internal fun PhysicalObject(record: DiscRecord?, edition: DiscEdition?, pose: () -> ObjectPose, modifier: Modifier,
    deck: Boolean = false, deckRecord: DiscRecord? = null, closedPreview: Boolean = false,
    onMode: (Boolean) -> Unit = {}, onStatus: (String) -> Unit = {},
    pages: List<PrintScan> = emptyList(), pageIndex: Int = 0,
    refresh: Int = 0, missingBack: () -> Unit = {}, preview: Map<Panel, Bitmap> = emptyMap(), onTextures: (Set<Panel>) -> Unit = {}, fallback: @Composable () -> Unit) {
    val design = LocalDesign.current
    val options = design.disc
    val context = LocalContext.current
    val activity = remember(context) { context.getSystemService(ActivityManager::class.java) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    var visible by remember { mutableStateOf(false) }
    // Window focus and GL version hints can be absent inside a Compose dialog.
    // Attempt the actual EGL surface, then report its first presented frame.
    val power = discPower()
    val motion = discTime(200) > 0 && !power.first
    val small = power.first || activity?.isLowRamDevice == true
    val show = visible && lifecycle.isAtLeast(Lifecycle.State.RESUMED) && LocalTabVisible.current
    var fault by remember(show,options.rendering) { mutableStateOf<String?>(null) }
    val reason = when {
        options.rendering == 1 -> "Vista leve · escolha do Studio"
        power.second -> "Vista leve · temperatura alta"
        fault != null -> "Vista leve · $fault"
        !show -> "Prévia em pausa"
        else -> null
    }
    val render = reason == null
    val trace = remember(record?.key,deck) { if (!deck && record != null) ArtTrace.album(record.key) else null }
    val custom = localPrints(record,edition).firstOrNull { it.designed }
    val shape = custom?.box?.let(::caseForm) ?: edition.geometry(options.box)
    val dye = record?.print?.finish ?: design.detail
    val localArt = record?.coverTrack?.let { LocalCovers.current[it] }
    val own = localPrints(record,edition)
    val photos = remember(own,record?.key,edition) { own + edition?.archive?.scans.orEmpty() }
    val reverse = photos.firstOrNull { "Back" in it.faces }
    val wrap = shape == JewelBox && reverse?.personal == false &&
        ("Spine" in reverse.faces || photos.none { "Spine" in it.faces || "Left" in it.faces || "Right" in it.faces })
    val sources = remember(edition?.pressing?.id,record?.key,record?.cover,record?.print,record?.songs?.firstOrNull()?.id,photos,localArt,deck) {
        fun match(face: String) = photos.firstOrNull { face in it.faces }
        buildMap<Panel,List<String>> {
            fun add(face: Panel, scan: PrintScan?) {
                if (scan != null) put(face,listOf(scan.large,scan.url,scan.original).distinct())
            }
            if (!deck) {
                add(Panel.FRONT,match("Front"))
                if (edition == null && !containsKey(Panel.FRONT)) put(Panel.FRONT,listOfNotNull(localArt,record?.cover))
                add(Panel.BACK, match("Back"))
                add(Panel.LEFT, match("Left"))
                add(Panel.RIGHT, match("Right"))
                add(Panel.LINER, match("Liner") ?: match("Inside"))
                add(Panel.TRAY, photos.firstOrNull { "Tray" in it.faces && "Front" !in it.faces && "Back" !in it.faces })
                add(Panel.LEAF, match("Booklet"))
            }
            add(Panel.LABEL, labelPhoto(record,edition,photos))
            if (custom == null) record?.print?.image?.let { put(Panel.LABEL,listOf(it)) }
        }
    }
    Box(modifier.onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }) {
        key(record?.key,design,dye,render,motion,custom?.material) {
            var chip by remember { mutableStateOf<String?>(null) }
            val ready = chip != null
            var surfaces by remember { mutableStateOf(emptySet<Panel>()) }
            LaunchedEffect(surfaces) { onTextures(surfaces) }
            val currentPose by rememberUpdatedState(pose)
            LaunchedEffect(chip,reason) {
                onMode(ready)
                val status = reason ?: chip?.let { "3D · $it" } ?: "Preparando 3D…"
                onStatus(status)
                trace?.note("Renderizador",status)
                if (reason != null) trace?.note("Textura traseira","Sem textura · $reason")
            }
            if (!ready) fallback()
            if (render) {
                var output by remember { mutableStateOf<AlbumSurface?>(null) }
                AndroidView(modifier = Modifier.fillMaxSize(),
                    factory = { owner -> AlbumSurface(owner,shape,design.copy(finish=custom?.material ?: design.finish),dye,wrap,motion,{ panel,loaded ->
                        if (panel == Panel.BACK) trace?.note("Textura traseira",
                            if (loaded) "Upload GL concluído · BACK ativa" else "Invalidada · verso ilustrativo")
                        surfaces = if (loaded) surfaces+panel else surfaces-panel
                    },{ fault = it },{ chip = it }).also { output = it } })
                val focused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
                val latestFocus by rememberUpdatedState(focused)
                LaunchedEffect(output) {
                    val target = output ?: return@LaunchedEffect
                    snapshotFlow { currentPose().copy(focused=latestFocus) }.collect { target.display(it) }
                }
                if (focused && deckRecord != null) output?.let { display ->
                    key(display) { DeckReadout(deckRecord,edition,display::upload) }
                }
                LaunchedEffect(output,ready) {
                    if (output != null && !ready) {
                        delay(4800)
                        if (chip == null) fault = if (output?.isHardwareAccelerated == false) "aceleração desligada" else "janela sem quadro"
                    }
                }
                LaunchedEffect(output,shape,wrap) { output?.shape(shape,wrap) }
                // During a pan or pinch, only the changed proof crosses the GL boundary.
                preview.forEach { (panel,img) -> key(panel) {
                    LaunchedEffect(output,img) { output?.upload(panel,img) }
                } }
                // Only three changing sheet slots. The current sheet never
                // evicts itself on a swipe or invalidates the case textures.
                val slots = remember { Semaphore(if (small) 2 else 3) }
                for (i in listOf(pageIndex,pageIndex+1,pageIndex-1)) {
                    val scan = pages.getOrNull(i) ?: continue
                    val panel = pagePanel(i)
                    key(panel) {
                        LaunchedEffect(output,scan,refresh,small) {
                            val target = output ?: return@LaunchedEffect
                            target.upload(panel,null)
                            if (record?.key == "studio:proof") {
                                target.upload(panel,withContext(Dispatchers.Default) { studioProof(i+1) })
                                return@LaunchedEffect
                            }
                            val limit = if (small) 640 else 1280
                            for (uri in listOf(scan.large,scan.original,scan.url).distinct()) {
                                val image = loadPrint(context,uri,limit,panel,trace,refresh>0,slots) {} ?: continue
                                if (isActive) target.upload(panel,image)
                                break
                            }
                        }
                    }
                }
                var front by remember(sources,edition?.pressing?.id) { mutableStateOf<Bitmap?>(null) }
                if (!deck && !closedPreview && record != null && Panel.BACK !in preview && Panel.BACK !in surfaces) {
                    LaunchedEffect(output,record,edition,front,small,shape) {
                        val cover = front
                        val sheet = withContext(Dispatchers.Default) { readingCopy(record,edition,shape,cover,small) }
                        output?.upload(Panel.PROOF,sheet)
                    }
                }
                val latestMissing by rememberUpdatedState(missingBack)
                // Keep a good texture visible on refresh. A different pressing or
                // a changed photograph invalidates only the affected panel.
                // The shelf turns through a narrow arc. Don't compete for the
                // cover's network/decoder slots with a tray or a closed booklet.
                val faces = when {
                    deck -> listOf(Panel.LABEL)
                    closedPreview -> listOf(Panel.FRONT,Panel.LEFT,Panel.RIGHT,Panel.BACK)
                    else -> listOf(Panel.FRONT,Panel.BACK,Panel.LABEL,Panel.LEFT,Panel.RIGHT,Panel.LINER,Panel.TRAY,Panel.LEAF)
                }
                for (face in faces.filterNot { it in preview }) key(face) {
                    val links = sources[face].orEmpty()
                    DisposableEffect(output,edition?.pressing?.id,links) {
                        val target = output
                        onDispose { target?.upload(face,null) }
                    }
                    LaunchedEffect(output,edition?.pressing?.id,links,refresh) {
                        val target = output ?: return@LaunchedEffect
                        if (face == Panel.BACK && links.isEmpty())
                            trace?.note("Textura traseira","Sem arte Back · verso ilustrativo")
                        if (record?.key == "studio:proof" && !deck && (face == Panel.FRONT || face == Panel.LEAF)) {
                            target.upload(face, withContext(Dispatchers.Default) { studioProof(if (face == Panel.LEAF) 1 else 0) })
                            return@LaunchedEffect
                        }
                        val limit = if (small) 480 else if (!deck && (face == Panel.FRONT || face == Panel.BACK)) 1024 else 640
                        var misses = 0
                        for (link in links) {
                            val bitmap = loadPrint(context,link,limit,face,trace,refresh>0,slots) { misses++ } ?: continue
                            if (isActive) {
                                if (face == Panel.FRONT) front = bitmap
                                target.upload(face,bitmap)
                            }
                            return@LaunchedEffect
                        }
                        if (face == Panel.BACK && isActive && misses>0 && misses==links.size && face !in surfaces)
                            latestMissing()
                    }
                }
            }
        }
    }
}

// Reuse Coil's caches and decoders. Only public archive URLs use the archive transport.
internal fun printLoader(context: Context, url: String): ImageLoader =
    if (url.startsWith("https://coverartarchive.org/")) PrintLoader.get(context) else context.imageLoader

private object PrintLoader {
    private var loader: ImageLoader? = null
    @Synchronized fun get(context: Context): ImageLoader = loader ?: context.applicationContext.imageLoader
        .newBuilder().callFactory(PhysicalEditions.artwork.client).build().also { loader=it }
}

private suspend fun loadPrint(context: Context, link: String, limit: Int, face: Panel,
    trace: ArtTrace?, refresh: Boolean, slots: Semaphore, missing: () -> Unit): Bitmap? {
    val remote = link.startsWith("https://coverartarchive.org/")
    val watch = ArtProbe(trace,"Imagem · $face")
    val builder = ImageRequest.Builder(context).data(link).size(limit).scale(coil.size.Scale.FIT)
        .allowHardware(false).bitmapConfig(Bitmap.Config.ARGB_8888)
    if (remote) {
        builder.tag(ArtProbe::class.java,watch)
        if (refresh) builder.memoryCachePolicy(CachePolicy.WRITE_ONLY).diskCachePolicy(CachePolicy.WRITE_ONLY)
    }
    try {
        val loader = printLoader(context,link)
        val result = resumeArt(trace, "Imagem · $face") {
            // A scan can serve two faces, or a sleeve and its opened page.
            // Let Coil see the first request's warmed cache before decoding again.
            val response = if (remote) PhysicalEditions.artwork.forUrl(link.toHttpUrl()) {
                slots.withPermit { loader.execute(builder.build()) }
            } else slots.withPermit { loader.execute(builder.build()) }
            if (response is ErrorResult) throw response.throwable
            response
        }
        val source = (result.drawable as? BitmapDrawable)?.bitmap
        if (source == null) {
            watch.finish("SKIPPED_TRANSIENT · sem bitmap")
            return null
        }
        val bitmap = if (source.config == Bitmap.Config.ARGB_8888) source else withContext(Dispatchers.Default) {
            requireNotNull(source.copy(Bitmap.Config.ARGB_8888,false))
        }
        val origin = (result as SuccessResult).dataSource
        val state = when (origin) {
            coil.decode.DataSource.NETWORK -> "MISS"
            else -> if (remote) "HIT_POS" else "local / cache"
        }
        watch.finish("$state · $origin · ${bitmap.width} × ${bitmap.height} · ${bitmap.config}")
        return bitmap
    } catch (cancel: CancellationException) { throw cancel }
    catch (e: Exception) {
        // Never reject an edition for a local decoder failure, GL issue or provider cooldown.
        if (remote && watch.missing) missing()
        watch.finish("SKIPPED_TRANSIENT · ${e.javaClass.simpleName}")
        return null
    }
}

// Original jacket for the empty Studio sample only. Never attached to a catalogue release.
internal fun studioProof(sheet: Int = 0): Bitmap {
    val width = if (sheet == 0) 512 else 1024
    val proof = Bitmap.createBitmap(width,512,Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(proof)
    val ink = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    val ground = intArrayOf(0xff222220.toInt(),0xffE1E0D8.toInt(),0xff333D36.toInt(),0xff302B33.toInt())
    canvas.drawColor(ground[sheet])
    ink.color = if (sheet==1) 0xff20221E.toInt() else 0xffEAE9E1.toInt()
    ink.textSize = 16f
    canvas.drawText("A S T R A L Y     /     N O S T A L G I A",38f,54f,ink)
    canvas.drawLine(38f,80f,width-38f,80f,ink)
    ink.typeface = android.graphics.Typeface.SERIF
    ink.textSize = 72f
    canvas.drawText(listOf("Nocturne","Ouvir","Colecionar","Criar")[sheet],38f,205f,ink)
    if (sheet!=0) {
        ink.textSize = 26f
        canvas.drawText("Disc Studio    /    $sheet",38f,458f,ink)
    }
    val start = if (sheet==0) 40f else 558f
    for (i in 0..80) {
        val x = start + 5.2f*i
        val curve = kotlin.math.sin(i*.076+sheet).toFloat()
        ink.strokeWidth = 1.5f
        canvas.drawLine(x, (if(sheet==0) 300f else 239f)+curve*60f,x,425f+curve*28f,ink)
    }
    return proof
}
