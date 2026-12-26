package com.andrewdebug.astraly.ui

import android.graphics.Bitmap
import android.opengl.GLES20.*
import android.opengl.GLUtils
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import com.andrewdebug.astraly.data.DiscArt

// Object coordinates: x across the jacket, y up, z toward the viewer. A CD is 1.69 units wide.
internal enum class Panel { FRONT, BACK, LEFT, RIGHT, LINER, TRAY, LABEL, LEAF, PROOF, PAGE_A, PAGE_B, PAGE_C, LEGEND, CLOCK }
internal fun pagePanel(index: Int) = Panel.entries[Panel.PAGE_A.ordinal + index.mod(3)]
internal data class ObjectPose(
    val yaw: Float = 0f, val pitch: Float = -8f, val zoom: Float = 1f,
    val open: Float = 0f, val lift: Float = 0f, val flip: Float = 0f,
    val paper: Float = 0f, val deck: Boolean = false,
    val eject: Float = 0f, val lit: Boolean = false, val press: Int = 2,
    val position: Float = 0f, val reading: Boolean = false, val twist: Float = 0f,
    val incline: Float = 0f, val dock: Float = 0f, val empty: Boolean = false,
    val loose: Float = 0f, val rpm: Int = 60, val motion: Boolean = true, val braking: Boolean = false
)

private fun deckHalf(aspect: Float, open: Float) = max(1.29f,1.62f/aspect) + .10f*open
private fun frameScale(framing: Int) = when(framing) { 1 -> .88f; 2 -> 1.055f; else -> 1f }

// Hit-test in the very same perspective projection used for the mechanical keys.
internal fun deckButton(p: ObjectPose, framing: Int, width: Int, height: Int, x: Float, y: Float): Int? {
    if (p.eject > .05f || height == 0) return null
    val scale = frameScale(framing)
    val yaw = Math.toRadians(p.yaw.toDouble())
    val pitch = Math.toRadians(p.pitch.toDouble())
    val px = x-width/2f
    val py = height/2f-y
    var nearest = .237f * height / (2f * deckHalf(width.toFloat()/height,0f))
    var key: Int? = null
    for (index in -1..1) {
        val u =  .964
        val v = -index*.356
        val z = .166*cos(yaw)-u*sin(yaw)
        val factor = scale*height*3.0 / (deckHalf(width.toFloat()/height,0f)*(6.0-scale*(v*sin(pitch)+z*cos(pitch))))
        val dx = (u*cos(yaw)+.166*sin(yaw))*factor - px
        val dy = (v*cos(pitch)-z*sin(pitch))*factor - py
        val distance = hypot(dx,dy).toFloat()
        if (distance < nearest) { nearest=distance; key=index }
    }
    return key
}

private const val VERTEX = """
precision highp float;
uniform mat4 model;
uniform mat4 projection;
attribute vec3 position;
attribute vec3 normal;
attribute vec2 coord;
varying mediump vec3 p;
varying mediump vec3 n;
varying mediump vec2 uv;
varying mediump vec3 radial;
void main(){
    vec4 w = model * vec4(position,1.);
    p=w.xyz;
    n=normalize(mat3(model)*normal);
    radial=mat3(model)*vec3(position.xy,0.);
    uv=coord;
    gl_Position=projection*w;
}
"""
private const val FRAGMENT = """
precision mediump float;
varying mediump vec3 p;
varying mediump vec3 n;
varying mediump vec2 uv;
varying mediump vec3 radial;
uniform sampler2D art;
uniform vec4 ink;
uniform vec4 surface; // polish, optical coating, image aspect correction, brushed metal
uniform vec3 lamp;
uniform vec2 crop;
uniform vec3 finish;
uniform vec2 paper;
void main(){
    vec3 eye=normalize(vec3(0.,0.,6.)-p);
    vec3 N=normalize(n);
    if(!gl_FrontFacing) N=-N;
    vec3 L=normalize(lamp);
    vec3 R=reflect(-eye,N);
    if(paper.x>3.5){
        vec3 signal=texture2D(art,vec2(crop.x+uv.x*crop.y,uv.y)).rgb;
        float reflection=smoothstep(.45,.97,dot(R,L));
        gl_FragColor=vec4(signal*(.94+.06*abs(N.z))+vec3(.036,.044,.040)*reflection,1.);
        return;
    }
    vec3 base=ink.rgb;
    vec2 q=uv-.5;
    if(paper.x>0. && paper.y<1.){
        float grain=fract(sin(dot(floor(uv*320.),vec2(.731,1.117)))*147.);
        base=mix(ink.rgb*(.73+.23*uv.x+.12*uv.y+.046*grain),ink.rgb,paper.y);
    }
    if(surface.z>0. && paper.y>0.){
        vec2 t=q*max(vec2(1.),vec2(surface.z,1./surface.z))+.5;
        if(min(t.x,t.y)>=0. && max(t.x,t.y)<=1.){
            t.x=crop.x+t.x*crop.y;
            vec4 printColor=texture2D(art,t);
            base=mix(base,printColor.rgb+base*(1.-printColor.a),paper.y);
        }
    }
    float side=dot(R,vec3(.84,.36,.18));
    float edge=pow(1.-clamp(dot(eye,N),0.,1.),3.);
    float strip=smoothstep(.0,.025,side+.16)*(1.-smoothstep(-.11,.19,side));
    float spot=pow(max(dot(R,L),0.),38.);
    float light=.57+.43*max(dot(N,L),0.)+.12*N.y;
    if(paper.x<.5 && surface.y<.5) {
        // Grazing light at machined edges and a soft falloff away from the lamp.
        light+=.09*(p.y-p.x);
        float bevel=smoothstep(.43,.5,max(abs(q.x),abs(q.y)));
        light+=.24*bevel*(-q.x-q.y);
    }
    vec3 color=base*light;
    if (paper.x>0.) {
        float inset=min(.5-abs(q.x),.5-abs(q.y));
        color*=.76+.24*smoothstep(.0,.032,inset);
    }
    if(surface.y<-.5){
        vec2 d=abs(q)*2.-vec2(.70,.66);
        float shade=1.-smoothstep(.0,.32,length(max(d,vec2(0.))));
        gl_FragColor=vec4(.0,.0,.0,shade*ink.a);
        return;
    }
    if(surface.y>.5){
        // Smooth aluminium with a broad softbox reflection. The diffraction
        // axis follows the local radius in view space, not a painted hue wheel.
        vec3 axis=normalize(radial);
        vec3 slit=cross(N,axis);
        float order=dot(L+eye,axis);
        float spread=dot(L+eye,slit);
        float fan=exp(-6.*spread*spread);
        float sky=smoothstep(-.55,.68,dot(R,normalize(vec3(-.8,.5,.24))));
        float gloss=pow(max(0.,dot(R,normalize(vec3(.22,.72,.66)))),9.);
        vec3 dispersion=.5+.5*cos(vec3(.15,2.24,4.34)+order*11.+R.y*2.);
        float tilt=dot(normalize(q),vec2(.58,.81));
        color=base*(.56+.32*sky+.06*tilt)+vec3(.14*gloss);
        color+=fan*(dispersion-.28)*.22;
    }
    if(surface.w>.5){
        color*=.968+.032*sin(uv.y*460.+sin(uv.y*121.));
        color+=vec3(.14,.15,.16)*pow(max(0.,1.-abs(side-.22)),5.);
    }
    if(paper.x>2.5){
        color*=.82+.18*smoothstep(.0,.095,uv.x);
        color+=.012*fract(sin(dot(floor(uv*512.),vec2(.723,1.217)))*122.);
    }
    float polish=surface.x*finish.x;
    color+=vec3(.88,.96,1.)*polish*(strip*.25+edge*.42+spot*.74);
    color+=vec3(1.,.88,.72)*polish*.13*pow(max(0.,dot(R,normalize(vec3(.65,-.65,.2)))),10.);
    if(finish.y>.0 && polish>.0){
        float scuff=fract(uv.x*8.+uv.y*1.9);
        color+=.085*finish.y*step(.992,scuff)*smoothstep(.84,.94,cos(uv.y*43.+uv.x*12.));
    }
    // The edges of the clear lid catch the room lights at grazing angles.
    float opacity=ink.a;
    if(paper.x>2.1 && paper.x<2.5){
        // Let the tray show through clear polycarbonate. Keep printed
        // lettering and coloured rings under the label at full density.
        float clear=(1.-smoothstep(.084,.114,length(q)))*smoothstep(.69,.96,min(base.r,min(base.g,base.b)));
        opacity*=1.-.68*clear;
    }
    if(opacity<.99){
        float reflection=smoothstep(.25,.27,side)*(1.-smoothstep(.28,.54,side));
        opacity+=.26*edge+.135*reflection+.17*spot;
        color+=vec3(.40,.46,.48)*reflection;
    }
    color*=finish.z;
    gl_FragColor=vec4(color,clamp(opacity,0.,1.));
}
"""

private class Mesh(values: List<Float>) {
    private val count = values.size / 8
    private val vertices = ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder())
        .asFloatBuffer().apply { put(values.toFloatArray()); position(0) }
    // The paper is inextensible. Integrate unit tangents across its width,
    // retaining the same buffer and arc length when a finger reverses direction.
    fun curl(progress: Float) {
        vertices.position(0)
        val segments = count / 6
        val sweep = PI * progress
        val bend = 1.14 * sin(sweep)
        var x = -.5f
        var z = 0f
        fun vertex(u: Float, y: Float, px: Float, pz: Float) {
            val a = sweep + bend * (.5 - u)
            vertices.put(px).put(y).put(pz)
                .put(-sin(a).toFloat()).put(0f).put(cos(a).toFloat())
                .put(u).put(.5f-y)
        }
        for (i in 0 until segments) {
            val u = i.toFloat()/segments
            val v = (i+1f)/segments
            val a = sweep + bend * (.5 - (u+v)*.5)
            val nx = x + cos(a).toFloat()/segments
            val nz = z + sin(a).toFloat()/segments
            vertex(u,-.5f,x,z); vertex(v,-.5f,nx,nz); vertex(v,.5f,nx,nz)
            vertex(u,-.5f,x,z); vertex(v,.5f,nx,nz); vertex(u,.5f,x,z)
            x = nx; z = nz
        }
    }

    fun draw() {
        for (i in 0..2) {
            vertices.position(i * 3)
            glVertexAttribPointer(i, if (i == 2) 2 else 3, GL_FLOAT, false, 32, vertices)
        }
        glDrawArrays(GL_TRIANGLES, 0, count)
    }
}

// A rounded extruded outline or a bored cylinder. Front, rear and edge
// triangles have independent normals, and the bore has an inward-facing wall.
private fun geometry(segments: Int, hole: Float = 0f, corner: Float = 1f, walls: Boolean = false): Mesh {
    val values = ArrayList<Float>()
    fun point(i: Int, radius: Float, z: Float, inward: Boolean = false) {
        val sector = i % segments
        val quadrant = sector * 4 / segments
        val a = if (corner == 1f) sector * 2.0 * PI / segments else
            (quadrant + (sector % (segments / 4)).toDouble() / (segments / 4 - 1)) * PI * .5
        val dx = cos(a).toFloat()
        val dy = sin(a).toFloat()
        val x = radius * .5f * (dx * corner + if (quadrant == 0 || quadrant == 3) 1f - corner else corner - 1f)
        val y = radius * .5f * (dy * corner + if (quadrant < 2) 1f - corner else corner - 1f)
        val sign = if (inward) -1f else 1f
        values.add(x); values.add(y); values.add(z)
        values.add(if (walls) dx * sign else 0f); values.add(if (walls) dy * sign else 0f)
        values.add(if (walls) 0f else 1f); values.add(x + .5f); values.add(.5f - y)
    }
    for (i in 0 until segments) {
        val j = i + 1
        if (!walls) {
            point(i,hole,0f); point(i,1f,0f); point(j,1f,0f)
            if (hole != 0f) { point(j,1f,0f); point(j,hole,0f); point(i,hole,0f) }
        } else {
            point(i,1f,-.5f); point(j,1f,-.5f); point(i,1f,.5f)
            point(j,1f,-.5f); point(j,1f,.5f); point(i,1f,.5f)
            if (hole > 0f) {
                point(i,hole,.5f,true); point(j,hole,.5f,true); point(i,hole,-.5f,true)
                point(j,hole,.5f,true); point(j,hole,-.5f,true); point(i,hole,-.5f,true)
            }
        }
    }
    return Mesh(values)
}

// One continuous top skin with a real opening. Trace rays from the offset
// spindle to the rounded outline so the inner edge stays perfectly circular.
private fun topSkin(): Mesh {
    val values = ArrayList<Float>()
    fun point(i: Int, outside: Boolean) {
        val a = (i % 144)*PI/72
        val dx = cos(a).toFloat()
        val dy = sin(a).toFloat()
        var r = .936f
        if (outside) {
            var high = 2f
            repeat(14) {
                val mid = (r+high)*.5f
                val x = max(0f,abs((dx*mid-.17f)/1.21f)-.84f)
                val y = max(0f,abs(dy*mid/1.035f)-.84f)
                if (x*x+y*y > .16f*.16f) high = mid else r = mid
            }
        }
        val x = (dx*r-.17f)/2.42f
        val y = dy*r/2.07f
        values.addAll(listOf(x,y,0f,0f,0f,1f,x+.5f,.5f-y))
    }
    for (i in 0 until 144) {
        point(i,false); point(i,true); point(i+1,true)
        point(i+1,true); point(i+1,false); point(i,false)
    }
    return Mesh(values)
}

internal class DiscGlFailure(stage: String, val detail: String) : IllegalStateException(stage)

private fun checkDiscGl(stage: String) {
    val code = glGetError()
    if (code != GL_NO_ERROR) throw DiscGlFailure(stage, "$stage · GL 0x${code.toString(16)}")
}

internal class DiscObject {
    private val leaf by lazy { Mesh(List(36*6*8) { 0f }) }
    private val plate by lazy { topSkin() }
    private val well by lazy { geometry(144,.991f,walls=true) }
    private val plane = geometry(8, corner = 0f)
    private val rounded = geometry(40, corner = .16f)
    private val edge = geometry(40, corner = .16f, walls = true)
    private val media = geometry(96, .124f)
    private val silver = geometry(96, .230f)
    private val rim = geometry(96, .124f, walls = true)
    private val hub = geometry(64, .53f)
    private val rimLight = geometry(96, .989f)
    private val groove = geometry(96, .954f)
    private val circle = geometry(96)
    private val barrel = geometry(96, walls = true)
    private val bezel = geometry(96,.897f)
    private val ring = geometry(96,.897f,walls=true)
    private val arrow = Mesh(listOf(
        -.42f,-.5f,0f,0f,0f,1f,0f,1f, .58f,0f,0f,0f,0f,1f,1f,.5f, -.42f,.5f,0f,0f,0f,1f,0f,0f
    ))
    private val program = glCreateProgram()
    private val tex = IntArray(Panel.entries.size)
    private val ratios = FloatArray(tex.size)
    val folds = FloatArray(tex.size)
    private val stack = Array(12) { FloatArray(16) }
    private var level = 0
    private val m get() = stack[level]
    private val projection = FloatArray(16)
    private val paperUniform: Int
    private val arrived = LongArray(tex.size)
    private var now = 0L
    private var spindle = 0f
    private var scrollTime = 0f
    var blend = true
    var blending = false
        private set
    private val crop: Int
    private val model: Int
    private val ink: Int
    private val surface: Int
    private val light: Int
    private val finish: Int
    private val camera: Int
    private val status = IntArray(1)

    init {
        fun attach(type: Int, src: String) {
            val shader = glCreateShader(type)
            glShaderSource(shader,src); glCompileShader(shader)
            glGetShaderiv(shader, GL_COMPILE_STATUS, status, 0)
            if (status[0] != GL_TRUE) {
                val stage = if (type == GL_VERTEX_SHADER) "shader de vértices" else "shader de fragmentos"
                throw DiscGlFailure(stage, "$stage · ${glGetShaderInfoLog(shader).orEmpty().take(240)}")
            }
            glAttachShader(program, shader); glDeleteShader(shader)
        }
        attach(GL_VERTEX_SHADER, VERTEX); attach(GL_FRAGMENT_SHADER, FRAGMENT)
        glBindAttribLocation(program,0,"position"); glBindAttribLocation(program,1,"normal")
        glBindAttribLocation(program,2,"coord"); glLinkProgram(program)
        glGetProgramiv(program, GL_LINK_STATUS, status, 0)
        if (status[0] != GL_TRUE)
            throw DiscGlFailure("vínculo dos shaders", glGetProgramInfoLog(program).orEmpty().take(240))
        glUseProgram(program)
        for (i in 0..2) glEnableVertexAttribArray(i)
        glEnable(GL_DEPTH_TEST); glDepthFunc(GL_LEQUAL)
        glEnable(GL_CULL_FACE)
        glBlendFuncSeparate(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA,GL_ONE,GL_ONE_MINUS_SRC_ALPHA)
        glClearColor(0f,0f,0f,0f)
        glGenTextures(tex.size, tex, 0)
        paperUniform = glGetUniformLocation(program,"paper")
        crop = glGetUniformLocation(program,"crop")
        model = glGetUniformLocation(program,"model")
        surface = glGetUniformLocation(program,"surface")
        ink = glGetUniformLocation(program,"ink")
        light = glGetUniformLocation(program,"lamp")
        finish = glGetUniformLocation(program,"finish")
        camera = glGetUniformLocation(program,"projection")
        checkDiscGl("inicialização")
    }

    fun upload(panel: Panel, image: Bitmap) {
        val i = panel.ordinal
        glBindTexture(GL_TEXTURE_2D, tex[i])
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
        if (panel == Panel.CLOCK && ratios[i] > 0f)
            GLUtils.texSubImage2D(GL_TEXTURE_2D,0,0,0,image)
        else GLUtils.texImage2D(GL_TEXTURE_2D,0,image,0)
        if (panel == Panel.LEGEND) scrollTime = 0f
        checkDiscGl("envio da textura")
        arrived[i] = if (blend && panel != Panel.CLOCK && panel != Panel.LEGEND && (ratios[i]==0f || panel==Panel.LABEL || panel==Panel.LINER)) android.os.SystemClock.uptimeMillis() else 0L
        ratios[i] = image.width.toFloat() / image.height
    }

    fun clear(panel: Panel) { ratios[panel.ordinal] = 0f }

    var wrapBack = false
    private fun push() { stack[level].copyInto(stack[level + 1]); level++ }
    private fun pop() { level-- }
    private fun move(x: Float,y: Float,z: Float) = Matrix.translateM(m,0,x,y,z)
    private fun size(x: Float,y: Float,z: Float) = Matrix.scaleM(m,0,x,y,z)
    private fun turn(deg: Float,x: Float,y: Float,z: Float) = Matrix.rotateM(m,0,deg,x,y,z)
    private fun face(mesh: Mesh, w: Float,h: Float,z: Float, rgb: Int, gloss: Float = .4f,
        panel: Panel? = null, depth: Float = 1f, foil: Boolean = false, metal: Boolean = false, alpha: Float = 1f,
        cropStart: Float = 0f, cropWidth: Float = 1f, page: Boolean = false, shade: Boolean = false) {
        push()
        move(0f,0f,z); size(w,h,depth)
        // A single rear inlay often carries both printed folds. Project the outer
        // margins only on jewel cases, while the viewer retains the complete scan.
        val inlay = wrapBack && ratios[Panel.BACK.ordinal] in 1.2f..1.4f
        val fold = inlay && panel != null && (panel == Panel.LEFT || panel == Panel.RIGHT) &&
            ratios[panel.ordinal] == 0f
        val source = if (fold) Panel.BACK else panel
        val image = source != null && ratios[source.ordinal] > 0f
        if (image) glBindTexture(GL_TEXTURE_2D,tex[source!!.ordinal])
        val margin = 6f / 150f // nominal fold width of a standard jewel case inlay
        val centre = inlay && panel == Panel.BACK
        val band = if (fold) margin else if (centre) 1f - 2f*margin else cropWidth
        glUniform2f(crop, if (fold && panel == Panel.LEFT) 1f-band else if (centre) margin else cropStart,band)
        glUniform4f(ink, (rgb shr 16 and 255)/255f,(rgb shr 8 and 255)/255f,(rgb and 255)/255f,alpha)
        val mix = if (page && image) 1f else if (!image) 0f else ((now-arrived[source!!.ordinal])/310f).coerceIn(0f,1f)
        if (image && mix < 1f) blending = true
        val sheet = if (page) 3f else when(panel) {
            Panel.LEGEND, Panel.CLOCK -> if (image) 4f else 0f
            Panel.LABEL -> 2.25f
            Panel.FRONT, Panel.LEAF -> 1f
            null -> 0f
            else -> 2f
        }
        glUniform2f(paperUniform,sheet,mix)
        glUniform4f(surface,gloss,if (shade) -1f else if (foil) 1f else 0f,if (image) (w / h) / (abs(band) * ratios[source!!.ordinal]) else w/h,if (metal) 1f else 0f)
        glUniformMatrix4fv(model,1,false,m,0)
        mesh.draw()
        pop()
    }

    private fun block(w: Float,h: Float,d: Float,color: Int, roundedEdges: Boolean = false) {
        val cap = if (roundedEdges) rounded else plane
        face(cap,w,h,d*.5f,color,.5f,metal = roundedEdges)
        push(); turn(180f,0f,1f,0f); face(cap,w,h,d*.5f,color); pop()
        if (roundedEdges) face(edge,w,h,0f,color,.65f,depth = d)
        else for (side in -1..1 step 2) {
            push(); turn(side*90f,0f,1f,0f); face(plane,d,h,w*.5f,color); pop()
            push(); turn(side*90f,1f,0f,0f); face(plane,w,d,h*.5f,color); pop()
        }
    }

    private fun disc(spin: Float, finish: Int) {
        val tint = when (finish) { 1 -> 0xEDC786; 2 -> 0xB3ABED; else -> 0xC5D0D6 }
        push()
        turn(-spin,0f,0f,1f)
        face(rim,1.69f,1.69f,0f,0xA8ADB1,.78f,depth=.017f)
        for (side in 0..1) {
            if (side == 1) turn(180f,0f,1f,0f)
            val printed = side == 0 && ratios[Panel.LABEL.ordinal] > 0f
            if (printed) {
                glEnable(GL_BLEND)
                face(media,1.69f,1.69f,.009f,tint,.47f,Panel.LABEL)
                glDisable(GL_BLEND)
            } else {
                face(silver,1.69f,1.69f,.009f,if (side == 1) 0xD0D2D4 else tint,.52f,foil=true)
                glEnable(GL_BLEND)
                face(hub,.39f,.39f,.009f,0xC7D1D5,.73f,alpha=.29f)
                glDisable(GL_BLEND)
            }
            face(rimLight,1.69f,1.69f,.0095f,0xC8CED0,.68f)
        }
        pop()
    }

    private fun drum(w: Float, h: Float, depth: Float, paint: Int, satin: Boolean = false) {
        face(barrel,w,h,0f,paint,.72f,depth=depth)
        face(circle,w,h,depth*.5f,paint,.48f,metal=satin)
        push(); turn(180f,0f,1f,0f); face(circle,w,h,depth*.5f,paint,.24f); pop()
    }

    private fun button(index: Int, p: ObjectPose, paint: Int) {
        push()
        move(.964f,-index*.356f,.103f)
        face(rounded,.272f,.224f,.004f,0x080808,.1f)
        move(0f,0f,if (p.press == index) .008f else .029f)
        block(.25f,.20f,.059f,paint,true)
        val ink = if (paint == 0x403F3E) 0xF5F2E9 else 0x252422
        if (index == 0 && p.lit) {
            for (side in -1..1 step 2) {
                push(); move(side*.019f,0f,0f); face(plane,.020f,.077f,.034f,ink); pop()
            }
        } else {
            if (index < 0) turn(180f,0f,0f,1f)
            if (index != 0) {
                push(); move(.038f,0f,0f); face(plane,.014f,.071f,.034f,ink); pop()
                move(-.018f,0f,0f)
            }
            face(arrow,.066f,.078f,.034f,ink,.08f)
        }
        pop()
    }

    private fun shadow(w: Float,h: Float,z: Float,amount: Float) {
        glEnable(GL_BLEND); glDepthMask(false)
        face(plane,w,h,z,0,.0f,alpha=amount,shade=true)
        glDepthMask(true); glDisable(GL_BLEND)
    }

    // A shallow, inclined window on the front edge of the chassis. Both
    // emissive strips stay in model space and share its depth and occlusion.
    private fun readout() {
        push()
        move(-.08f,-1.035f,-.027f)
        turn(68f,1f,0f,0f)
        block(1.93f,.208f,.094f,0x20211F,true)
        face(rounded,1.89f,.184f,.049f,0x080E0C,.22f)
        val width = ratios[Panel.LEGEND.ordinal]
        val span = max(0f,width-LEGEND_ASPECT)
        val travel = span/1.42f
        val cycle = 2f*(travel+1.25f)
        val phase = scrollTime % cycle
        val x = (min(phase,cycle-phase)-.625f).coerceIn(0f,travel)
        val offset = if (span > 0f) x*1.42f/width else 0f
        push(); move(-.294f,0f,0f)
        face(plane,1.275f,.15f,.051f,0x080E0C,0f,Panel.LEGEND,
            cropStart=offset,cropWidth=LEGEND_ASPECT/max(width,LEGEND_ASPECT))
        pop()
        move(.644f,0f,0f)
        face(plane,.575f,.15f,.051f,0x080E0C,0f,Panel.CLOCK)
        pop()
    }

    private fun deck(p: ObjectPose, d: DiscArt, dye: Int) {
        val alloy = d.transport == 1
        val ivory = d.transport == 2
        val shell = if (alloy) 0xA7A69F else if (ivory) 0xE5E0D2 else 0x393837
        val trim = if (alloy) 0xD4D2CA else if (ivory) 0xB9B6AD else 0x63625F
        val keyColor = if (alloy) 0x403F3E else if (ivory) 0xF4F1E6 else 0x403F3E
        val lamp = if (p.lit) 0xCAECCB else 0x6B6B66
        val lift = p.eject
        push(); move(.018f,-.035f,0f)
        shadow(2.96f,2.56f,-.188f,.62f)
        pop()
        push(); move(0f,0f,-.127f)
        block(2.32f,1.974f,.093f,0x141412,true)
        pop()
        push(); move(0f,0f,-.053f)
        block(2.41f,2.06f,.061f,0x242422,true)
        pop()
        face(edge,2.42f,2.07f,.039f,shell,.39f,depth=.126f)
        face(edge,2.42f,2.07f,.1f,trim,.74f,depth=.009f)
        face(plate,2.42f,2.07f,.105f,shell,.36f,metal=alloy)
        if (alloy) {
            for (j in -2..2) {
                push(); move(.964f+j*.04f,.79f,.108f)
                face(rounded,.018f,.157f,0f,0x343430,.1f); pop()
            }
        }
        readout()
        for (i in -1..1) button(i,p,if (i == 0 && !ivory) 0xE0DED6 else keyColor)
        push(); move(.964f,-.776f,.108f)
        face(rounded,.114f,.021f,0f,0x101010)
        face(rounded,.091f,.012f,.002f,lamp)
        pop()
        push(); move(-.17f,0f,0f)
        face(well,1.882f,1.882f,.042f,0x171715,.28f,depth=.128f)
        face(rimLight,1.889f,1.889f,.106f,trim,.62f)
        face(circle,1.88f,1.88f,-.016f,0x111110,.18f)
        face(groove,1.78f,1.78f,-.012f,0x30302E,.25f)
        push(); move(0f,0f,.002f)
        drum(.44f,.44f,.052f,0x080808)
        move(0f,0f,.047f)
        drum(.19f,.19f,.128f,0x242422)
        face(circle,.145f,.145f,.066f,trim,.64f,metal=true)
        face(groove,.091f,.091f,.068f,0x121212)
        pop()
        if (!p.empty) {
            push()
            move(.20f*lift*lift,-.16f*lift*lift,.048f+.56f*lift)
            turn(18f*lift*lift,1f,0f,0f); turn(-13f*lift*lift,0f,1f,0f)
            disc(spindle+lift*14f,dye)
            pop()
        }
        pop()
    }

    private fun jacket(p: ObjectPose, form: CaseGeometry, body: Int, dye: Int) {
        val w = form.width / 71f
        val h = form.height / 71f
        val depth = form.thickness / 58f
        val hinge = -w*.5f + form.hinge/71f
        val paper = form == Digi || form == BoxSet
        val border = if (paper) .012f else .036f
        val base = if (paper) 0xA6A296 else if (form == KeepCase) 0x282827 else body
        val gloss = if (paper) .12f else .74f
        val angle = p.open
        val take = max(p.lift,p.paper)
        push()
        val center = -hinge*angle
        val slide = ((p.dock-.15f)/.7f).coerceIn(0f,1f)
        move(center-4.5f*slide*slide*(3f-2f*slide),-.12f*take-3.6f*p.paper*p.paper,-.38f*take)
        shadow(w*1.26f,h*1.31f,-depth*.38f,.63f)
        block(w,h,depth*.65f,base)
        push(); turn(180f,0f,1f,0f)
        val proof = ratios[Panel.PROOF.ordinal] > 0f
        val back = ratios[Panel.BACK.ordinal] > 0f
        val fade = ((now-arrived[Panel.BACK.ordinal])/310f).coerceIn(0f,1f)
        if (proof && (!back || fade < 1f))
            face(plane,w-border,h-border,depth*.33f,0x262525,.19f,Panel.PROOF)
        if (back || !proof) {
            if (proof && fade < 1f) glEnable(GL_BLEND)
            face(plane,w-border,h-border,depth*.33f+.002f,0x242423,gloss,Panel.BACK,alpha=if(proof) fade else 1f)
            glDisable(GL_BLEND)
        }
        if (!paper) {
            glEnable(GL_BLEND); glDepthMask(false)
            face(plane,w,h,depth*.33f+.005f,0xECECE9,1.13f,alpha=.038f)
            glDepthMask(true); glDisable(GL_BLEND)
        }
        pop()
        for (side in -1..1 step 2) {
            push(); turn(side*90f,0f,1f,0f)
            face(plane,depth*.64f,h-border,w*.501f,base,gloss,if(side<0) Panel.LEFT else Panel.RIGHT)
            pop()
        }
        move(0f,0f,depth*.33f)
        face(plane,w-border,h-border,.002f,0x24282B,gloss,Panel.TRAY)
        face(rimLight,1.74f,1.74f,.006f,0x989897,.66f)
        face(rimLight,1.71f,1.71f,.008f,0x383838,.32f)
        for (i in 0..9) {
            push(); turn(36f*i,0f,0f,1f); move(0f,.081f,.043f)
            block(.022f,.033f,.042f,0xACACA8); pop()
        }
        face(circle,.19f,.19f,.05f,0x949EA3)
        face(circle,.146f,.146f,.051f,0x34383C)
        face(groove,.136f,.136f,.052f,0xC5C8CE)
        // Raised rails retain the tray. Cardboard has exposed folded edges instead of moulded teeth.
        for (s in -1..1 step 2) {
            push(); move(0f,s*(h*.5f-.018f),.023f)
            block(w-.016f,.033f,if (paper) .022f else .055f,base); pop()
            if (!paper) {
                push(); move(s*(w*.5f-.013f),0f,.027f)
                block(.028f,h-.045f,.062f,base); pop()
            }
        }
        if (form == JewelBox) {
            for (rib in 1..7) {
                push(); move(-w*.5f+rib*.018f,0f,.025f)
                face(plane,.008f,h*.83f,.018f,0x616D71,.85f)
                pop()
            }
        }
        if (form == BoxSet) {
            push(); move(0f,0f,-depth*.26f)
            for (n in 0..2) {
                move(0f,0f,.066f)
                face(edge,w+.012f,h+.012f,0f,0x534B43,.12f,depth=.01f)
            }
            pop()
        }
        // The loose disc rests on the spring fingers (.043 + .042/2).
        // Only an explicit press lowers it to the locked position.
        val rest = .024f + .049f*p.loose
        if (p.lift < .001f && p.dock == 0f) {
            push(); move(0f,0f,rest); disc(spindle,dye); pop()
        }
        if (!paper) for (s in -1..1 step 2) {
            push(); move(hinge-.045f,s*(h*.46f),.034f); block(.089f,.12f,.07f,base); pop()
        }
        push(); move(hinge,0f,.039f)
        turn(-169f*angle,0f,1f,0f)
        val lid = w*.5f-hinge
        move(lid*.5f,0f,.015f)
        block(lid,h,.026f,base)
        if (!paper) for (side in -1..1 step 2) {
            push(); move(0f,side*(h*.5f-.013f),.001f)
            block(lid,.024f,.052f,base); pop()
        }
        face(plane,lid-border,h-border,.016f,0x1B1F22,gloss,Panel.FRONT)
        if (!paper) {
            glEnable(GL_BLEND); glDepthMask(false)
            face(plane,lid,h,.024f,0xE6F4FF,1.43f,alpha=.047f)
            glDepthMask(true); glDisable(GL_BLEND)
        }
        if (!paper) for (s in -1..1 step 2) {
            push(); move(s*lid*.473f,h*.31f,.023f)
            face(plane,.016f,.113f,0f,0xD0DBDF,.85f); pop()
            push(); move(s*lid*.473f,-h*.31f,.023f)
            face(plane,.016f,.113f,0f,0xD0DBDF,.85f); pop()
        }
        turn(180f,0f,1f,0f)
        face(plane,lid-border,h-border,.016f,0x343434,.18f,Panel.LINER)
        if (p.paper < .001f && ratios[Panel.LEAF.ordinal] > 0f)
            face(plane,lid-.09f,min(lid,h)-.09f,.019f,0x373634,.12f,Panel.LEAF,
                cropWidth=if (ratios[Panel.LEAF.ordinal]>1.38f) seam(Panel.LEAF) else 1f)
        pop(); pop()
        if (p.lift >= .001f || p.dock > 0f) {
            // No scale transform on the CD. The case retreats behind it. The
            // first third clears the hub before translation or rotation begins.
            val t = ((p.lift-.28f)/.72f).coerceIn(0f,1f)
            val out = t*t*(3f-2f*t)
            push()
            // Lift vertically before the case and machine exchange places.
            // The same rigid mesh travels backwards on reinsertion.
            val path = ((p.dock-.18f)/.64f).coerceIn(0f,1f)
            val travel = path*path*(3f-2f*path)
            val arc = sin(PI*p.dock).toFloat()
            val z = depth*.33f+rest+.17f*p.lift+.30f*out
            move(center*(1f-out)*(1f-travel)-.17f*travel, .061f*arc,
                z+(.048f-z)*travel+.37f*arc)
            turn(-7f*arc,1f,0f,0f)
            turn(-p.flip*out,0f,1f,0f)
            turn(p.twist*out,0f,1f,0f)
            turn(p.incline*out,1f,0f,0f)
            disc(spindle,dye)
            pop()
        }
        if (p.paper > 0f) {
            val t = p.paper
            push()
            move(hinge*(1f-t),.04f*t,.19f+.45f*t)
            turn(11f*(1f-t),0f,1f,0f)
            turn(p.twist*t,0f,1f,0f)
            turn(p.incline*t,1f,0f,0f)
            if (p.reading) publication(p) else {
                block(1.6f,1.6f,.033f,0xD5CCB9)
                face(plane,1.59f,1.59f,.018f,0xF8F4EC,.1f,Panel.LEAF)
            }
            pop()
        }
    }

    private fun seam(panel: Panel) = folds[panel.ordinal].takeIf { it in .45f.. .55f } ?: .5f

    // A wide scan is one open spread, split exactly once at its fold.
    // A single scan occupies the recto; the unprinted side is plain paper.
    private fun publication(p: ObjectPose) {
        val index = floor(p.position).toInt()
        val first = pagePanel(index)
        val next = pagePanel(index+1)
        val step = p.position-index
        val wide = ratios[first.ordinal] > 1.38f
        val spread = ratios[next.ordinal] > 1.38f
        // A single scan says nothing about its verso. Do not print it again
        // there. Centre that page and show both halves only on actual spreads.
        val handoff = step*step*(3f-2f*step)
        val start = (1f-step*3f).coerceIn(0f,1f)
        val end = ((step-.82f)/.18f).coerceIn(0f,1f)
        val offset = (if (wide) 0f else .80f)*start*start*(3f-2f*start) +
            (if (spread) 0f else .80f)*end*end*(3f-2f*end)
        val fold = p.paper*p.paper
        move(.8f*(1f-fold)-offset*fold,0f,0f)
        if (wide) {
            val shrink = if (spread) 1f else 1f-handoff
            push(); turn(-165f*(1f-shrink),0f,1f,0f); move(-.80f,0f,0f)
            block(1.61f,1.61f,.031f,0xBBB8AF)
            face(plane,1.6f,1.6f,.018f,0xDFDCD5,.16f,first,
                cropWidth=seam(first),page=true)
            pop()
        }
        push()
        turn(-174f*(1f-fold),0f,1f,0f)
        move(.80f,0f,0f)
        block(1.61f,1.61f,.026f,0xBBB8AF)
        push(); turn(180f,0f,1f,0f)
        face(plane,1.60f,1.60f,.015f,0xD8D6CD,.15f,Panel.LEAF,
            cropWidth=if (ratios[Panel.LEAF.ordinal]>1.38f) seam(Panel.LEAF) else 1f)
        pop()
        if (step > .001f) {
            face(plane,1.60f,1.60f,.016f,0xE5E3DA,.12f,next,
                cropStart=if (spread) seam(next) else 0f,cropWidth=if (spread) 1f-seam(next) else 1f,page=true)
            glEnable(GL_BLEND)
            face(plane,1.6f,1.6f,.019f,0x191815,0f,alpha=.18f*(1f-step))
            glDisable(GL_BLEND)
        }
        leaf.curl(step)
        face(leaf,1.6f,1.6f,.023f,0xF0EDE7,.14f,first,depth=1.6f,
            cropStart=if (wide) seam(first) else 0f,cropWidth=if(wide) 1f-seam(first) else 1f,page=true)
        if (step > 0f) {
            glCullFace(GL_FRONT)
            val span = if (spread) seam(next) else 1f
            if (!spread) glEnable(GL_BLEND)
            face(leaf,1.6f,1.6f,.023f,0xDFDCD5,.12f,if (spread) next else null,depth=1.6f,
                cropStart=span,cropWidth=-span,page=true,
                alpha=if (spread) 1f else ((.82f-step)*4f).coerceIn(0f,1f))
            if (!spread) glDisable(GL_BLEND)
            glCullFace(GL_BACK)
        }
        pop()
    }

    // Project the corners through the same Y then X rotations as jacket().
    // Fit the opened lid at every hinge angle, before applying the user's zoom.
    private fun caseFit(p: ObjectPose, form: CaseGeometry, aspect: Float, scale: Float): Float {
        val x = form.width/142f
        val y = form.height/142f
        val depth = form.thickness/58f
        val hinge = -x+form.hinge/71f
        val center = -hinge*p.open
        val take = max(p.lift,p.paper)
        val a = p.yaw*PI/180
        val b = p.pitch*PI/180
        val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
        val cb = cos(b).toFloat(); val sb = sin(b).toFloat()
        var fit = 0f
        fun include(u: Float,v: Float,z: Float) {
            val lateral = ca*u+sa*z
            val depthAfterYaw = ca*z-sa*u
            val up = cb*v-sb*depthAfterYaw
            val distance = 6f-scale*(sb*v+cb*depthAfterYaw)
            fit = max(fit, max(abs(lateral)/aspect,abs(up))*scale*6f/distance.coerceAtLeast(1.8f))
        }
        val lid = -169*p.open*PI/180
        val co = cos(lid).toFloat(); val si = sin(lid).toFloat()
        // Do not chase the departing box down the screen when the reader opens.
        for (side in -1..1 step 2) for (vertical in -1..1 step 2) for (back in -1..1 step 2) {
            val v = vertical*(y+.012f)-.12f*take
            include(center+side*(x+.012f),v,back*(depth*.34f+.02f)-.38f*take)
            val arm = if (side<0) -.01f else x-hinge+.01f
            val offset = .015f+back*.03f
            include(center+hinge+co*arm+si*offset,v,depth*.33f+.039f-si*arm+co*offset-.38f*take)
        }
        val box = max(fit/.925f,max(1.08f,1.17f/aspect))
        if (p.paper<=0f) return box
        // The open spread pivots at its gutter. Bound the full leaf arc,
        // including raised paper during a turn, without pumping on each swipe.
        fit=0f
        val twist=p.twist*PI/180
        val incline=p.incline*PI/180
        val ct=cos(twist).toFloat(); val st=sin(twist).toFloat()
        val ci=cos(incline).toFloat(); val si2=sin(incline).toFloat()
        for (i in 0..16) for (edge in -1..1 step 2) {
            val u=1.62f*cos(i*PI/16).toFloat()
            val v=.82f*edge
            val z=1.62f*sin(i*PI/16).toFloat()
            val d=si2*v+ci*z
            include(ct*u+st*d,.04f+ci*v-si2*z,.67f-st*u+ct*d)
        }
        val t=p.paper*p.paper*(3f-2f*p.paper)
        return box*(1f-t)+fit/.93f*t
    }

    fun frame(width: Int, height: Int, p: ObjectPose, shape: CaseGeometry, design: DiscArt,
        finishIndex: Int, dye: Int, rotation: Float, elapsed: Float) {
        spindle = rotation
        scrollTime += elapsed
        glViewport(0,0,width,height)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        val aspect = width.toFloat()/height
        now = android.os.SystemClock.uptimeMillis()
        blending = false
        val caseHalf = if (p.deck) 0f else caseFit(p,shape,aspect,frameScale(design.framing))
        val half = (if (p.deck) deckHalf(aspect,p.eject)
            else caseHalf*(1f-p.dock)+deckHalf(aspect,0f)*p.dock) / p.zoom
        // Keep the depth range tight on 16-bit EGL surfaces (thin printed layers).
        val near = 1.8f
        val top = half * near / 6f
        Matrix.frustumM(projection,0,-top*aspect,top*aspect,-top,top,near,14f)
        Matrix.translateM(projection,0,0f,0f,-6f)
        glUniformMatrix4fv(camera,1,false,projection,0)
        glUniform3f(light, when (design.stage) { 1 -> -.93f; 2 -> .4f; else -> -.63f },.71f,1f)
        glUniform3f(finish,.56f+design.glare*.47f,design.wear.toFloat(),.86f+design.light*.12f)
        Matrix.setIdentityM(m,0)
        val scale = frameScale(design.framing)
        size(scale,scale,scale)
        turn(p.pitch,1f,0f,0f); turn(p.yaw,0f,1f,0f)
        val body = when(finishIndex) { 1 -> 0x373735; 2 -> 0x797D75; else -> 0xA8AAA8 }
        if (p.deck || p.dock >= 1f) deck(p,design,dye) else {
            if (p.dock > 0f) {
                val slide = ((1f-p.dock-.15f)/.7f).coerceIn(0f,1f)
                push(); move(3.8f*slide*slide*(3f-2f*slide),0f,0f); deck(p.copy(empty=true),design,dye); pop()
            }
            jacket(p,shape,body,dye)
        }
        checkDiscGl("quadro")
    }
}
