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
import android.os.SystemClock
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.exp
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.andrewdebug.astraly.playback.PlaybackState

internal fun PlaybackState.drives(record: DiscRecord): Boolean {
    val id = current?.id ?: return false
    // advancing is Media3 isPlaying, including suppression, buffering and end-of-stream.
    return advancing && record.songs.any { it.id == id }
}

// The window and GL objects are owned exclusively by this render thread.
// Frame requests coalesce when the GPU is busy. There is no idle render loop.
private class DiscWindow(
    private val trace: ArtTrace?, private val target: SurfaceTexture, private var form: CaseGeometry,
    initialAngle: Double, private val motor: (Boolean) -> Unit,
    private var design: StudioDesign, private var dye: Int, initialPose: ObjectPose,
    private val onUpload: (Panel, Bitmap) -> Unit,
    private val firstBuffer: () -> Unit, private val onFailure: (String, Boolean) -> Unit
) {
    private val thread = HandlerThread("Disc surface").apply { start() }
    private val handler = Handler(thread.looper)
    // Callback ownership never crosses loopers. A missed vsync cannot
    // leave an atomic flag latched across a stop / start of the window.
    private var queued = false
    private var foreground = false
    private var activeWindow = false
    @Volatile var presented = false
        private set
    private var spinning = false
    private var saving = false
    private var remaining = 0.0
    private var config: EGLConfig? = null
    private val textures = mutableMapOf<Panel,Bitmap>()
    @Volatile private var closed = false
    private var pose = initialPose
    @Volatile private var width = 0
    @Volatile private var height = 0
    private var display = EGL_NO_DISPLAY
    private var surface = EGL_NO_SURFACE
    private var context = EGL_NO_CONTEXT
    private var scene: DiscObject? = null
    private var failed = false
    private var gpu = "EGL"
    @Volatile private var phase = "EGL"
    private var bridge: Surface? = null
    private lateinit var vsync: Choreographer
    // A single outstanding frame can get stranded across display sleep.
    // Recover that request once, without a polling loop or idle renders.
    private var retryPending = false
    private val recoverFrame: Runnable = Runnable {
        guarded {
            if (activeWindow && queued && !retryPending) {
                retryPending = true
                trace?.note("Callback EGL","Reagendado após atraso")
                rearm()
            }
        }
    }
    private val callback = Choreographer.FrameCallback { time ->
        handler.removeCallbacks(recoverFrame)
        retryPending = false
        guarded { draw(time) }
    }
    private var previous = 0L
    private var velocity = 0.0
    @Volatile var rotation = initialAngle
        private set

    private inline fun guarded(action: () -> Unit) {
        if (closed || failed) return
        try { action() }
        catch (cancel: CancellationException) { throw cancel }
        catch (error: DiscGlFailure) {
            trace?.note("OpenGL ES", "$gpu · ${error.detail}")
            fail(error.message.orEmpty(), false)
        }
        catch (error: RuntimeException) { fail(error.javaClass.simpleName, phase == "EGL" || phase == "Janela") }
        catch (_: LinkageError) { fail("API indisponível", false) }
        catch (_: OutOfMemoryError) { fail("memória", false) }
    }

    private fun fail(error: String, retry: Boolean, code: Int = eglGetError()) {
        failed = true
        val detail = if (code == EGL_SUCCESS) "" else " · EGL 0x${code.toString(16)}"
        onFailure("$phase · $error$detail", retry && code != EGL_BAD_ALLOC)
    }
    fun startup() = if (presented) "quadro enviado" else phase
    fun chip() = gpu
    @Volatile var maxTexture = 1024
        private set
    private val seams = FloatArray(Panel.entries.size)

    init {
        handler.post {
            guarded {
                vsync = Choreographer.getInstance()
                display = eglGetDisplay(EGL_DEFAULT_DISPLAY)
                check(display != EGL_NO_DISPLAY && eglInitialize(display, IntArray(1), 0, IntArray(1), 0))
                val attrs = intArrayOf(EGL_SURFACE_TYPE,EGL_WINDOW_BIT,EGL_RENDERABLE_TYPE,EGL_OPENGL_ES2_BIT,
                    EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_ALPHA_SIZE,8,EGL_DEPTH_SIZE,16,EGL_NONE)
                val count = IntArray(1)
                val configs = arrayOfNulls<EGLConfig>(32)
                check(eglChooseConfig(display,attrs,0,configs,0,configs.size,count,0) && count[0] > 0)
                // Prefer a standard non-MSAA TextureView format. Some drivers
                // advertise higher precision window formats ahead of RGBA8888.
                val value = IntArray(1)
                fun attribute(c: EGLConfig, key: Int): Int {
                    check(eglGetConfigAttrib(display,c,key,value,0))
                    return value[0]
                }
                val config = configs.filterNotNull().firstOrNull {
                    attribute(it,EGL_NATIVE_VISUAL_ID) == android.graphics.PixelFormat.RGBA_8888 &&
                        attribute(it,EGL_SAMPLE_BUFFERS) == 0
                } ?: checkNotNull(configs[0])
                this.config = config
                context = eglCreateContext(display,config,EGL_NO_CONTEXT,intArrayOf(EGL_CONTEXT_CLIENT_VERSION,2,EGL_NONE),0)
                check(context != EGL_NO_CONTEXT)
                phase = "Janela"
                val endpoint = Surface(target)
                bridge = endpoint
                surface = eglCreateWindowSurface(display,config,endpoint,intArrayOf(EGL_NONE),0)
                check(surface != EGL_NO_SURFACE && eglMakeCurrent(display,surface,surface,context))
                phase = "Programa gráfico"
                gpu = GLES20.glGetString(GLES20.GL_RENDERER) ?: "OpenGL ES"
                val caps = IntArray(1)
                GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE,caps,0)
                maxTexture = caps[0].coerceAtLeast(1)
                trace?.note("EGL · configuração", "$gpu · ES 2 · config ${attribute(config,EGL_CONFIG_ID)} · textura até $maxTexture")
                scene = DiscObject()
                phase = "Desenho"
            }
        }
    }
    fun resize(w: Int, h: Int) { width = w; height = h; request() }
    // Serialize transport, visibility and callback ownership on the EGL looper.
    fun update(value: ObjectPose, economy: Boolean) {
        handler.post { guarded {
            val old = pose
            val wake = old.lit != value.lit || old.motion != value.motion ||
                old.braking != value.braking || saving != economy
            pose = value
            saving = economy
            if (wake) rearm() else request()
        } }
    }
    fun activate(visible: Boolean, focused: Boolean) {
        handler.post { guarded {
            if (foreground == visible && activeWindow == focused) return@guarded
            foreground = visible
            activeWindow = focused
            retryPending = false
            previous = 0L
            if (!focused) {
                velocity = 0.0
                remaining = 0.0
                report(false)
            }
            rearm()
            if (!focused) diagnose("janela inativa",0.0,true)
        } }
    }
    private var lastReport = 0L
    private var lastReason = ""
    private fun diagnose(reason: String, target: Double, force: Boolean = false) {
        if (trace == null) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && reason == lastReason && now-lastReport < 750L) return
        lastReport = now
        lastReason = reason
        trace.note(if (pose.deck || pose.dock > 0f) "EGL · motor" else "EGL · estojo","foco=$activeWindow · $reason · ${(velocity/6).toInt()} / ${(target/6).toInt()} RPM · " +
            "callback=${if (queued) "agendado" else "ocioso"} · economia=$saving")
    }
    private fun report(moving: Boolean) {
        if (moving!=spinning) {
            spinning=moving
            motor(moving)
        }
    }
    private fun rearm() {
        vsync.removeFrameCallback(callback)
        handler.removeCallbacks(recoverFrame)
        queued=false
        request()
    }
    fun image(panel: Panel, bitmap: Bitmap?, fold: Float = 0f) {
        handler.post { guarded {
            seams[panel.ordinal] = fold
            scene?.folds?.set(panel.ordinal,fold)
            if (bitmap == null) {
                textures.remove(panel)
                scene?.clear(panel)
            } else {
                textures[panel]=bitmap
                phase = "Textura $panel"
                checkNotNull(scene).apply { blend = pose.motion; upload(panel, bitmap) }
                phase = "Desenho"
                if (panel != Panel.CLOCK && panel != Panel.LEGEND) onUpload(panel, bitmap)
            }
            request()
        } }
    }
    fun shape(value: CaseGeometry, wrap: Boolean) {
        handler.post { guarded { form = value; scene?.wrapBack = wrap; request() } }
    }
    fun appearance(value: StudioDesign, finish: Int) {
        handler.post { guarded {
            design = value
            dye = finish
            request()
        } }
    }
    // Only pose changes cross from Compose. One display callback owns both
    // the spindle and texture fades, even when uploads coincide with a gesture.
    private fun request() {
        if (closed) return
        if (android.os.Looper.myLooper()!=handler.looper) {
            handler.post { guarded { request() } }
            return
        }
        if (queued || !foreground || width <= 0 || height <= 0) return
        // The window may become drawable before focus or the first vsync.
        // Submit one real buffer on the EGL looper. Animation still requires
        // focus, and all subsequent frames still use the Choreographer.
        if (!presented) {
            draw(System.nanoTime())
            return
        }
        if (!activeWindow) return
        queued=true
        if (!retryPending) handler.postDelayed(recoverFrame,600L)
        if (saving && spinning) vsync.postFrameCallbackDelayed(callback, 30L)
        else vsync.postFrameCallback(callback)
    }

    private fun restoreContext() {
        val wrap = scene?.wrapBack == true
        eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT)
        eglDestroyContext(display,context)
        context = eglCreateContext(display,checkNotNull(config),EGL_NO_CONTEXT,
            intArrayOf(EGL_CONTEXT_CLIENT_VERSION,2,EGL_NONE),0)
        check(context!=EGL_NO_CONTEXT && eglMakeCurrent(display,surface,surface,context))
        scene=DiscObject().also { next ->
            next.wrapBack=wrap
            seams.copyInto(next.folds)
            next.blend=false
            textures.forEach { (panel,bitmap) -> next.upload(panel,bitmap) }
            next.blend=pose.motion
        }
        previous=0L
    }
    private var recovering = false
    private fun draw(time: Long) {
        queued=false
        if (!foreground || (!activeWindow && presented)) return
        val w = width
        val h = height
        val p = pose
        val renderer = scene ?: return
        if (w <= 0 || h <= 0) { previous = 0L; return }
        val seated = if (p.deck) !p.empty && p.eject < .012f else p.dock >= .999f
        val active = activeWindow && p.motion
        val targetSpeed = if (active && seated && p.lit && !p.braking) p.rpm * 6.0 else 0.0
        val dt = if (previous == 0L) 0.0 else (time - previous).coerceIn(0L,100_000_000L) / 1e9
        if (!active) {
            velocity=0.0
            remaining=0.0
        } else if (targetSpeed>0.0) {
            remaining=0.0
            val decay = exp(-dt/.16)
            rotation += targetSpeed*dt + (velocity-targetSpeed)*.16*(1.0-decay)
            velocity = targetSpeed + (velocity-targetSpeed)*decay
        } else if (velocity>0.0) {
            // Quadratic coast to exact rest. Integrate only the remaining
            // interval, so a pause never leaves an asymptotic spinning tail.
            if (remaining<=0.0) remaining=.75
            val fraction = (1.0-dt/remaining).coerceAtLeast(0.0)
            rotation += velocity*remaining*(1.0-fraction*fraction*fraction)/3.0
            velocity *= fraction*fraction
            remaining = (remaining-dt).coerceAtLeast(0.0)
            if (remaining<.000001) velocity=0.0
        }
        rotation %= 360.0
        renderer.frame(w,h,p,form,design.disc,design.finish,dye,rotation.toFloat(),
            if (targetSpeed > 0.0) dt.toFloat() else 0f)
        if (!eglSwapBuffers(display,surface)) {
            val error=eglGetError()
            if (error != EGL_CONTEXT_LOST || recovering) {
                fail("troca de buffers", error == EGL_BAD_SURFACE || error == EGL_BAD_NATIVE_WINDOW || error == EGL_CONTEXT_LOST, error)
                return
            }
            recovering=true
            restoreContext()
            request()
            return
        }
        recovering=false
        if (!presented) {
            presented = true
            firstBuffer()
        }
        val moving = targetSpeed > 0.0 || velocity > 0.0
        report(moving)
        previous = if (moving) time else 0L
        if (moving || renderer.blending) request()
        diagnose(when {
            !activeWindow -> "aguardando foco"
            !active -> "movimento reduzido"
            !seated -> "sem mídia encaixada"
            targetSpeed > 0 -> "girando"
            moving -> "freando"
            p.braking -> "ejeção"
            else -> "sem reprodução ativa"
        },targetSpeed)
    }
    fun close() {
        if (closed) return
        closed = true
        handler.post {
            try {
                handler.removeCallbacks(recoverFrame)
                if (::vsync.isInitialized) vsync.removeFrameCallback(callback)
                if (display != EGL_NO_DISPLAY) {
                    eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT)
                    if (surface != EGL_NO_SURFACE) eglDestroySurface(display,surface)
                    if (context != EGL_NO_CONTEXT) eglDestroyContext(display,context)
                    eglReleaseThread()
                    eglTerminate(display)
                }
            } finally {
                textures.clear()
                scene = null
                bridge?.release()
                target.release()
                thread.quitSafely()
            }
        }
    }
}

private enum class DiscPhase { INITIALIZING, READY, RECOVERING, FALLBACK }

// UI-thread state for one scene. Only a verified first frame, actual loss
// of its surface or a renderer failure can change the presentation.
private class DiscPresentation(lightReason: String?) {
    var phase by mutableStateOf(if (lightReason == null) DiscPhase.INITIALIZING else DiscPhase.FALLBACK)
        private set
    var restartPending by mutableStateOf(false)
        private set
    private var retried = false
    private var reason = lightReason
    private var chip = ""

    val status get() = when (phase) {
        DiscPhase.INITIALIZING, DiscPhase.RECOVERING -> "Preparando 3D…"
        DiscPhase.READY -> "3D · $chip"
        DiscPhase.FALLBACK -> "Vista leve · $reason"
    }

    fun presented(gpu: String) {
        if (restartPending || phase == DiscPhase.FALLBACK) return
        chip = gpu
        phase = DiscPhase.READY
    }
    fun surfaceLost() {
        if (phase == DiscPhase.READY) phase = DiscPhase.RECOVERING
    }
    fun failed(detail: String, transient: Boolean) {
        if (restartPending || phase == DiscPhase.FALLBACK) return
        reason = detail
        if (transient && !retried) {
            retried = true
            restartPending = true
            phase = DiscPhase.RECOVERING
        } else {
            phase = DiscPhase.FALLBACK
        }
    }
    fun retry() { restartPending = false }
}

private class AlbumSurface(context: Context, val trace: ArtTrace?, var form: CaseGeometry,
    private var design: StudioDesign, private var dye: Int, var wrap: Boolean, initialPose: ObjectPose,
    private val presentation: DiscPresentation, val motor: (Boolean) -> Unit,
    val loaded: (Panel, Boolean) -> Unit) : TextureView(context), TextureView.SurfaceTextureListener {
    private var bound: SurfaceTexture? = null
    private var released = false
    private var window: DiscWindow? = null
    private var angle = 0.0
    private var hostResumed = false
    var windowActive by mutableStateOf(false)
        private set
    var focused by mutableStateOf(false)
        private set
    private fun sync(hasFocus: Boolean = hasWindowFocus()) {
        windowActive = hostResumed && isAttachedToWindow && windowVisibility == VISIBLE && isShown
        focused = windowActive && hasFocus
        window?.activate(windowActive,focused)
    }
    fun setResumed(value: Boolean) {
        hostResumed = value
        sync()
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        sync()
        post { if (isAttachedToWindow) sync() }
    }
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        sync(hasWindowFocus)
    }
    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        sync()
    }
    override fun onDetachedFromWindow() {
        windowActive = false
        focused = false
        window?.activate(false,false)
        super.onDetachedFromWindow()
    }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        sync()
    }
    private var economy = false
    private var pose = initialPose
    private val images = mutableMapOf<Panel,Bitmap>()
    private val drafts = mutableMapOf<Panel,Bitmap>()
    fun draft(panel: Panel, bitmap: Bitmap?) {
        if (drafts[panel] === bitmap) return
        if (bitmap==null) drafts.remove(panel) else drafts[panel]=bitmap
        if (images[panel]==null) window?.image(panel,bitmap)
    }
    fun display(value: ObjectPose, saving: Boolean) {
        pose = value
        economy = saving
        window?.update(value,saving)
    }
    private val folds = FloatArray(Panel.entries.size)
    val textureLimit get() = window?.maxTexture ?: 1024
    fun upload(panel: Panel, image: Bitmap?, fold: Float = 0f) {
        if (images[panel] === image && folds[panel.ordinal]==fold) return
        folds[panel.ordinal] = fold
        if (image != null) images[panel] = image else { images.remove(panel); loaded(panel,false) }
        window?.image(panel,image ?: drafts[panel],fold)
    }
    fun shape(value: CaseGeometry, folds: Boolean) {
        form = value; wrap = folds; window?.shape(value, folds)
    }
    fun appearance(value: StudioDesign, finish: Int) {
        if (design == value && dye == finish) return
        design = value
        dye = finish
        window?.appearance(value,finish)
    }
    // Invalidate queued callbacks as soon as Compose retires this scene.
    // TextureView hands surface ownership to DiscWindow.close on destruction.
    fun releaseScene() {
        released = true
        generation++
        setResumed(false)
    }
    private var consumed = false
    private var announced = false
    private var generation = 0
    init { isOpaque = false; surfaceTextureListener = this }
    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        if (released || surface !== surfaceTexture || surface === bound) return
        // A replacement must retire the previous EGL owner before any
        // callback for the new surface can be accepted.
        window?.let { old ->
            angle = old.rotation
            old.close()
            presentation.surfaceLost()
        }
        bound = surface
        consumed = false
        announced = false
        val epoch = ++generation
        val next = DiscWindow(trace,surface,form,angle,{ moving ->
            post { if (generation==epoch) motor(moving) }
        },design,dye,pose,{ face, bitmap ->
            post { if (generation == epoch && images[face] === bitmap) loaded(face,true) }
        },{
            post {
                if (generation == epoch && !announced) {
                    if (consumed) announceFrame() else postInvalidateOnAnimation()
                }
            }
        }) { reason, retry -> post {
            if (generation == epoch) {
                trace?.note("EGL · falha",reason)
                presentation.failed(reason,retry)
            }
        } }
        next.shape(form,wrap)
        window = next
        next.update(pose,economy)
        (drafts+images).forEach { (key, bitmap) -> next.image(key,bitmap,folds[key.ordinal]) }
        next.resize(width,height)
        setResumed(hostResumed)
    }
    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        if (!released && surface === bound) window?.resize(width,height)
    }
    fun startup() = window?.startup() ?: "sem superfície"
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
        if (released || surface !== bound || announced) return
        consumed = true
        announceFrame()
    }
    private fun announceFrame() {
        val current = window ?: return
        if (!announced && current.presented) {
            announced = true
            presentation.presented(current.chip())
        }
    }
    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        if (surface !== bound) return true
        val old = window ?: return true
        generation++
        bound = null
        window = null
        angle = old.rotation
        old.close()
        if (!released) {
            presentation.surfaceLost()
            motor(false)
            images.keys.forEach { if (it != Panel.CLOCK && it != Panel.LEGEND) loaded(it,false) }
        }
        return false
    }
}

@Composable
private fun discPower(): Pair<Boolean, Boolean> {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var saving by remember { mutableStateOf(power?.isPowerSaveMode == true) }
    var hot by remember(power) { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(context,owner) {
        val resume = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                saving = power?.isPowerSaveMode == true
                if (Build.VERSION.SDK_INT >= 29 && power != null) {
                    runCatching { power.currentThermalStatus }.onSuccess {
                        hot = it >= PowerManager.THERMAL_STATUS_SEVERE
                    }
                }
            }
        }
        owner.lifecycle.addObserver(resume)
        val observer = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) { saving = power?.isPowerSaveMode == true }
        }
        ContextCompat.registerReceiver(context, observer, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        saving = power?.isPowerSaveMode == true
        onDispose { owner.lifecycle.removeObserver(resume); context.unregisterReceiver(observer) }
    }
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
internal fun PhysicalObject(record: DiscRecord?, edition: DiscEdition?, pose: () -> ObjectPose, modifier: Modifier,
    deck: Boolean = false, medium: DiscRecord? = record, deckRecord: DiscRecord? = null, closedPreview: Boolean = false,
    onMotor: (Boolean) -> Unit = {}, onMode: (Boolean) -> Unit = {}, onStatus: (String) -> Unit = {},
    pages: List<PrintScan> = emptyList(), pageIndex: Int = 0,
    refresh: Int = 0, missingBack: () -> Unit = {}, preview: Map<Panel, Bitmap> = emptyMap(), onTextures: (Set<Panel>) -> Unit = {}, fallback: @Composable () -> Unit) {
    val design = LocalDesign.current
    val options = design.disc
    val context = LocalContext.current
    val activity = remember(context) { context.getSystemService(ActivityManager::class.java) }
    val owner = LocalLifecycleOwner.current
    var visible by remember { mutableStateOf(false) }
    // Window focus and GL version hints can be absent inside a Compose dialog.
    // Attempt the actual EGL surface, then report its first presented frame.
    val power = discPower()
    val motion = discSpinAllowed()
    val small = power.first || activity?.isLowRamDevice == true
    // Studio deliberately hides the navigation tab in its scaled preview.
    val show = visible && (LocalTabVisible.current || LocalStudioMotion.current)
    val resumed by owner.lifecycle.currentStateFlow.collectAsState()
    val foreground = resumed.isAtLeast(Lifecycle.State.RESUMED)
    val trace = remember(record?.key) { if (record != null) ArtTrace.album(record.key) else null }
    val lightReason = when {
        options.rendering == 1 -> "escolha do Studio"
        power.second -> "temperatura alta"
        else -> null
    }
    val custom = localPrints(record,edition).firstOrNull { it.designed }
    val shape = custom?.box?.let(::caseForm) ?: edition.geometry(options.box)
    val dye = record?.print?.finish ?: design.detail
    val localArt = record?.coverTrack?.let { LocalCovers.current[it] }
    val own = localPrints(record,edition)
    val photos = remember(own,record?.key,edition) { own + edition?.archive?.scans.orEmpty() }
    val reverse = photos.firstOrNull { "Back" in it.faces }
    val wrap = shape == JewelBox && reverse?.personal == false &&
        ("Spine" in reverse.faces || photos.none { "Spine" in it.faces || "Left" in it.faces || "Right" in it.faces })
    val sources = remember(edition?.pressing?.id,record?.key,record?.cover,record?.print,medium?.songs?.firstOrNull()?.id,photos,localArt,deck) {
        buildMap<Panel,List<PrintScan>> {
            fun add(panel: Panel, role: String) {
                val matches = photos.filter { role in it.roles() }
                // A user's choice stays exclusive, even if temporarily unreadable.
                val selected = matches.firstOrNull { it.personal || it.sourceEdition.isNotEmpty() }
                val ranked = if (selected != null) listOf(selected)
                    else matches.sortedBy { it.faces.size }.distinctBy { it.original }
                if (ranked.isNotEmpty()) put(panel,ranked)
            }
            if (!deck) {
                add(Panel.FRONT,"Front")
                add(Panel.BACK,"Back")
                add(Panel.LEFT,"Left")
                add(Panel.RIGHT,"Right")
                add(Panel.LINER,"Liner")
                add(Panel.TRAY,"Tray")
                // Show the inside print when present. The booklet is still
                // available to pull out in its own three page slots.
                if (!containsKey(Panel.LINER) || custom!=null || own.any { "Booklet" in it.faces })
                    add(Panel.LEAF,"Booklet")
            }
            val label = labelPhoto(medium,edition,photos)
            if (label!=null) {
                add(Panel.LABEL,"Medium")
                if (edition?.archive?.media.orEmpty().size>1)
                    put(Panel.LABEL,photos.filter { "Medium" in it.roles() && it.discNumber==label.discNumber }
                        .let { if (label.personal || label.sourceEdition.isNotEmpty()) listOf(label) else it })
            }
            if (custom==null && label?.personal!=true && label?.sourceEdition.isNullOrBlank())
                record?.print?.image?.let { put(Panel.LABEL,listOf(PrintScan(listOf("Medium"),it,personal=true))) }
        }
    }
    Box(modifier.onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }) {
        // The caller keys real scene changes. Do not replace the TextureView
        // when readiness, focus, a material, a texture or the pose changes.
        key(record?.key,lightReason) {
            val presentation = remember { DiscPresentation(lightReason) }
            val phase = presentation.phase
            val ready = phase == DiscPhase.READY
            val status = presentation.status
            val currentPose by rememberUpdatedState(pose)
            val reportMotor by rememberUpdatedState(onMotor)
            val pending = presentation.restartPending
            LaunchedEffect(pending,foreground,show) {
                if (pending && foreground && show) {
                    delay(400)
                    presentation.retry()
                }
            }
            LaunchedEffect(phase,pending) {
                onMode(ready)
                if (!ready) reportMotor(false)
                onStatus(status)
                trace?.note("Renderizador",status)
                if (phase == DiscPhase.FALLBACK || pending) onTextures(emptySet())
            }

            // The transparent EGL surface must never have a second model
            // behind it. Keep its slot unchanged from the first draw to READY.
            if (phase == DiscPhase.FALLBACK) {
                fallback()
            } else if (!pending && (show || ready)) {
                var output by remember { mutableStateOf<AlbumSurface?>(null) }
                var surfaces by remember { mutableStateOf(emptySet<Panel>()) }
                LaunchedEffect(surfaces) {
                    onTextures(surfaces)
                    trace?.note(if(deck) "Texturas do aparelho" else "Texturas do estojo",
                        surfaces.joinToString().ifBlank { "Aguardando imagens" })
                }
                val appearance = remember(design,custom?.material) {
                    design.copy(finish=custom?.material ?: design.finish)
                }
                AndroidView(modifier = Modifier.fillMaxSize(),
                    factory = { host ->
                        // The first EGL swap can beat the pose collector. The
                        // initial geometry must already match the selected tab.
                        val initial = currentPose().copy(motion=motion,rpm=options.rpm)
                        AlbumSurface(host,trace,shape,appearance,dye,wrap,initial,presentation,{ reportMotor(it) }) { panel,loaded ->
                            trace?.note("GL · $panel",if (loaded) "Upload confirmado" else "Textura liberada")
                            if (panel == Panel.BACK) trace?.note("Textura traseira",
                                if (loaded) "Upload GL concluído · BACK ativa" else "Invalidada · verso ilustrativo")
                            surfaces = if (loaded) surfaces+panel else surfaces-panel
                        }.also { output = it }
                    },
                    onReset = null,
                    onRelease = { it.releaseScene() },
                    update = {
                        it.appearance(appearance,dye)
                        it.setResumed(foreground && show)
                    })
                val focused = output?.focused == true
                val audio = LocalDiscDesk.current?.model?.playback
                LaunchedEffect(output,options.rpm,motion,focused,power.first,deckRecord,audio) {
                    val target = output ?: return@LaunchedEffect
                    val changes = snapshotFlow { currentPose().copy(motion=motion,rpm=options.rpm) }
                    if (audio!=null && deckRecord!=null && deckRecord.key!="studio:proof") {
                        // Transport events can come from the headset, notification or
                        // another UI. Never depend on a captured function reference.
                        val running = audio.state.map {
                            val drives = it.drives(deckRecord)
                            trace?.note("Transporte","isPlaying=${it.advancing} · intenção=${it.playing} · buffer=${it.buffering} · neste disco=$drives")
                            drives
                        }.distinctUntilChanged()
                        changes.combine(running) { next,advancing -> next.copy(lit=advancing && !next.braking) }
                            .distinctUntilChanged().collect { target.display(it,power.first) }
                    } else changes.collect { target.display(it,power.first) }
                }
                if (focused && deckRecord != null) output?.let { display ->
                    key(display) { DeckReadout(deckRecord,edition) { p, b -> display.upload(p,b) } }
                }
                LaunchedEffect(focused,motion,power,options.rpm,deckRecord?.key) {
                    if (deckRecord != null) trace?.note("Motor visual",when {
                        !focused -> "Sem foco"
                        power.first && motion -> "Economia · cadência reduzida"
                        !motion -> "Movimento reduzido"
                        else -> "${options.rpm} RPM ao reproduzir · sincronização vertical"
                    })
                }
                val drawable = output?.windowActive == true
                LaunchedEffect(output,drawable,focused,ready) {
                    trace?.note("EGL · janela","visível=$drawable · foco=$focused · quadro=$ready")
                }
                LaunchedEffect(output,ready,drawable) {
                    val target = output ?: return@LaunchedEffect
                    if (!drawable || ready) return@LaunchedEffect
                    delay(4800)
                    if (target === output && target.windowActive && presentation.phase != DiscPhase.READY) {
                        val accelerated = target.isHardwareAccelerated
                        val detail = if (accelerated) "janela sem quadro · ${target.startup()}" else "aceleração desligada"
                        trace?.note("EGL · falha",detail)
                        presentation.failed(detail,accelerated)
                    }
                }
                LaunchedEffect(output,shape,wrap) { output?.shape(shape,wrap) }
                // During a pan or pinch, only the changed proof crosses the GL boundary.
                preview.forEach { (panel,img) -> key(panel) {
                    LaunchedEffect(output,img) { output?.upload(panel,img) }
                } }
                // Only three changing sheet slots. The current sheet never
                // evicts itself on a swipe or invalidates the case textures.
                val slots = remember(small) { Semaphore(if (small) 2 else 3) }
                val fullRecord = deckRecord ?: record
                var front by remember(edition?.pressing?.id,record?.cover) { mutableStateOf<Bitmap?>(null) }
                // Catalog cover remains a separate proof and can never win over a scan.
                var catalog by remember(record?.cover,localArt) { mutableStateOf<Bitmap?>(null) }
                if (record!=null) {
                    LaunchedEffect(localArt,record.cover,small) {
                        val uri = localArt ?: record.cover ?: return@LaunchedEffect
                        if (localArt == null && withContext(Dispatchers.IO) {
                                sources[if (deck) Panel.LABEL else Panel.FRONT].orEmpty().any { PhysicalArtVault.present(context,it) }
                            }) return@LaunchedEffect
                        catalog = loadPrint(context,uri,if(small) 480 else 1024,Panel.FRONT,null,false,slots) {}
                    }
                }
                val print = front ?: catalog
                for (i in listOf(pageIndex,pageIndex+1,pageIndex-1)) {
                    val scan = pages.getOrNull(i) ?: continue
                    val panel = pagePanel(i)
                    key(panel) {
                        if (fullRecord!=null && fullRecord.key!="studio:proof") {
                            LaunchedEffect(output,i,scan,print,fullRecord,edition,small) {
                                val sheet = withContext(Dispatchers.Default) {
                                    digitalPrint(fullRecord,edition,shape,"Booklet",print,i,if (small) 480 else 864)
                                }
                                output?.draft(panel,sheet)
                            }
                        }
                        DisposableEffect(output,scan.original,i) {
                            val target = output
                            onDispose { target?.upload(panel,null); target?.draft(panel,null) }
                        }
                        LaunchedEffect(output,scan,refresh,i) {
                            val target = output ?: return@LaunchedEffect
                            if (record?.key == "studio:proof") {
                                target.upload(panel,withContext(Dispatchers.Default) { studioProof(i+1) })
                                return@LaunchedEffect
                            }
                            if (scan.url.isBlank()) return@LaunchedEffect
                            if (i!=pageIndex) delay(160)
                            val limit = minOf(target.textureLimit,if (small) 640 else 1536)
                            val role = if ("Booklet" in scan.roles()) "Booklet" else "Liner"
                            val found = preparedScan(context,scan,role,panel,limit,trace,refresh>0,slots)
                            if (found!=null && isActive) target.upload(panel,found.first,found.second)
                        }
                    }
                }
                if (fullRecord!=null) {
                    val illustrated = when {
                        deck -> listOf(Panel.LABEL)
                        closedPreview -> listOf(Panel.FRONT,Panel.LEFT,Panel.RIGHT)
                        else -> listOf(Panel.LABEL,Panel.FRONT,Panel.LEFT,Panel.RIGHT,Panel.LINER)
                    }
                    for (face in illustrated) key("prova",face) {
                        val folds = wrap && Panel.BACK in surfaces && (face==Panel.LEFT || face==Panel.RIGHT)
                        if (face !in surfaces && !folds) {
                            LaunchedEffect(output,fullRecord,edition,shape,print,small) {
                                val name = when (face) {
                                    Panel.LABEL -> "Medium"
                                    Panel.LEFT -> "Left"
                                    Panel.RIGHT -> "Right"
                                    Panel.LINER -> "Liner"
                                    else -> "Front"
                                }
                                val draft = withContext(Dispatchers.Default) {
                                    digitalPrint(fullRecord,edition,shape,name,print,limit=if (small) 320 else 576)
                                }
                                output?.draft(face,draft)
                                trace?.note("Base · $face",if (face==Panel.FRONT && print!=null) "Capa do catálogo" else "Ilustração")
                            }
                        } else LaunchedEffect(output) { output?.draft(face,null) }
                    }
                }
                if (!deck && !closedPreview && record != null && Panel.BACK !in preview && Panel.BACK !in surfaces) {
                    LaunchedEffect(output,fullRecord,edition,print,small,shape) {
                        val cover = print
                        val sheet = withContext(Dispatchers.Default) { readingCopy(fullRecord ?: record,edition,shape,cover,small) }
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
                    DisposableEffect(output,edition?.pressing?.id,links.firstOrNull()?.original) {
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
                        val local = if (links.isEmpty()) emptyList() else withContext(Dispatchers.IO) {
                            links.filter { it.personal || PhysicalArtVault.present(context,it) }
                        }
                        if (links.isNotEmpty() && local.isEmpty() && face!=Panel.FRONT && !deck) {
                            // Wake immediately when the user exposes this side. Otherwise let
                            // the cover, visible spread and label take the decoder slots first.
                            val wait = when (face) { Panel.BACK -> 270L; Panel.LABEL -> 480L; else -> 800L }
                            withTimeoutOrNull(wait) {
                                snapshotFlow {
                                    val view = currentPose()
                                    val side = (view.yaw.toInt()+45).mod(360)/90
                                    when(face) {
                                        Panel.BACK -> side==2
                                        Panel.LEFT -> side==1
                                        Panel.RIGHT -> side==3
                                        else -> view.open>.02f || view.dock>0f || view.paper>0f
                                    }
                                }.first { it }
                            }
                        }
                        val limit = minOf(target.textureLimit,if (small) 640 else if (face==Panel.LEAF) 1280 else 1024)
                        if (links.isNotEmpty()) trace?.note("Imagem · $face","Carregando…")
                        var misses = 0
                        val role = when(face) {
                            Panel.LABEL -> "Medium"
                            Panel.LEAF -> "Booklet"
                            else -> face.name.lowercase(java.util.Locale.ROOT).replaceFirstChar { it.uppercaseChar() }
                        }
                        for (scan in local + (links - local.toSet())) {
                            val found = preparedScan(context,scan,role,face,limit,trace,refresh>0,slots) { misses++ }
                                ?: continue
                            if (isActive) {
                                if (face == Panel.FRONT) front = found.first
                                target.upload(face,found.first,found.second)
                            }
                            return@LaunchedEffect
                        }
                        if (links.isNotEmpty()) trace?.note("Mapeamento · $face","Sem textura compatível · ilustração")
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

internal suspend fun preparedScan(context: Context, scan: PrintScan, role: String, face: Panel,
    limit: Int, trace: ArtTrace?, refresh: Boolean, slots: Semaphore, missing: () -> Unit = {}): Pair<Bitmap,Float>? {
    val links = listOf(scan.large,scan.url,scan.original).distinct().filter { it.isNotBlank() }
    var absent = 0
    for (link in links) {
        val bitmap = loadPrint(context,link,limit,face,trace,refresh,slots) { absent++ } ?: continue
        try {
            val start = SystemClock.elapsedRealtime()
            val fit = if (scan.personal || scan.designed) null
                else PhysicalArtVault.fit(context,scan,role,bitmap,trace,refresh)
            val mapped = if (fit?.accepted == true) ScanNormalizer.apply(bitmap,fit,limit) else bitmap
            trace?.note("Normalização · $face","${SystemClock.elapsedRealtime()-start} ms")
            if (fit?.accepted==false) return null
            val source = when {
                scan.designed -> "Disc Creator"
                scan.personal -> "Foto pessoal"
                scan.sourceEdition.isNotBlank() -> "Complementar · ${scan.sourceLabel} · ${scan.sourceEdition}"
                fit?.changed==true -> "Original normalizada"
                else -> "Original da edição"
            }
            trace?.note("Mapeamento · $face","$source · ${mapped.width} × ${mapped.height} · ${mapped.config}")
            return mapped to (fit?.fold ?: 0f)
        } catch (cancel: CancellationException) { throw cancel }
        catch (e: Exception) {
            trace?.note("Análise · $face","Falha local · ${e.javaClass.simpleName}")
            return null
        }
    }
    if (links.isNotEmpty() && absent==links.size) missing()
    return null
}

private val transfers = Semaphore(3)

internal suspend fun loadPrint(context: Context, link: String, limit: Int, face: Panel,
    trace: ArtTrace?, refresh: Boolean, slots: Semaphore, persist: Boolean = true,
    missing: () -> Unit): Bitmap? {
    val id = PhysicalArtVault.key(link)
    val loader = printLoader(context,link)
    val watch = ArtProbe(trace,"Imagem · $face")
    fun request(data: Any) = ImageRequest.Builder(context).data(data).size(limit).scale(coil.size.Scale.FIT)
        .allowHardware(false).bitmapConfig(Bitmap.Config.ARGB_8888)
    suspend fun decoded(result: SuccessResult): Bitmap? {
        val source = (result.drawable as? BitmapDrawable)?.bitmap ?: return null
        return if (source.config == Bitmap.Config.ARGB_8888) source else withContext(Dispatchers.Default) {
            source.copy(Bitmap.Config.ARGB_8888,false)
        }
    }
    suspend fun read(local: java.io.File?, epoch: Long): Bitmap? {
        if (local != null) {
            val start = SystemClock.elapsedRealtime()
            val result = loader.execute(request(local).build())
            if (result is ErrorResult && result.throwable is CancellationException) throw result.throwable
            val bitmap = (result as? SuccessResult)?.let { decoded(it) }
            if (bitmap != null) {
                trace?.note("Imagem · $face","arquivo local · ${bitmap.width} × ${bitmap.height}")
                trace?.note("Tempo · $face","download 0 ms · decodificação ${SystemClock.elapsedRealtime()-start} ms")
                return bitmap
            }
            trace?.note("Arquivo · $face","$id · falha de leitura")
        }
        val builder = if (link.startsWith("connect-art:")) {
            val data = (context.applicationContext as com.andrewdebug.astraly.Astraly).connect.image(link) ?: return null
            request(data).diskCachePolicy(CachePolicy.DISABLED)
        } else request(link)
        if (id != null) {
            builder.tag(ArtProbe::class.java,watch)
            if (refresh) builder.memoryCachePolicy(CachePolicy.WRITE_ONLY).diskCachePolicy(CachePolicy.WRITE_ONLY)
        }
        var elapsed = 0L
        suspend fun execute(): SuccessResult {
            val start = SystemClock.elapsedRealtime()
            val result = loader.execute(builder.build())
            elapsed = SystemClock.elapsedRealtime()-start
            if (result is ErrorResult) throw result.throwable
            return result as SuccessResult
        }
        val result = resumeArt(trace,"Imagem · $face") {
            if (id != null) transfers.withPermit { slots.withPermit { execute() } }
            else slots.withPermit { execute() }
        }
        val bitmap = decoded(result) ?: return null
        watch.finish("${result.dataSource} · ${bitmap.width} × ${bitmap.height}")
        trace?.note("Tempo · $face","download ${watch.transferMs} ms · decodificação/Coil ${(elapsed-watch.transferMs).coerceAtLeast(0)} ms")
        if (persist && id != null) {
            val snapshot = try { result.diskCacheKey?.let { loader.diskCache?.openSnapshot(it) } }
                catch (_: java.io.IOException) { null }
            snapshot.use {
                PhysicalArtVault.save(context,id,epoch,bitmap,it?.data?.toFile(),trace,face.name)
            }
        }
        return bitmap
    }
    return try {
        if (id != null) PhysicalArtVault.access(context,id,trace,face.name) { file,epoch -> read(file,epoch) }
        else read(null,0L)
    } catch (cancel: CancellationException) { throw cancel }
    catch (e: Exception) {
        if (id != null && watch.missing) missing()
        watch.finish("SKIPPED_TRANSIENT · ${e.javaClass.simpleName}")
        null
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
