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
internal enum class Panel { FRONT, BACK, LEFT, RIGHT, LINER, TRAY, LABEL, LEAF }
internal data class ObjectPose(
    val yaw: Float = 0f, val pitch: Float = -8f, val zoom: Float = 1f,
    val open: Float = 0f, val lift: Float = 0f, val flip: Float = 0f,
    val paper: Float = 0f, val spin: Float = 0f, val deck: Boolean = false,
    val eject: Float = 0f, val lit: Boolean = false
)

private const val VERTEX = """
precision mediump float;
uniform mat4 model;
uniform mat4 projection;
attribute vec3 position;
attribute vec3 normal;
attribute vec2 coord;
varying vec3 p;
varying vec3 n;
varying vec2 uv;
void main(){
    vec4 w = model * vec4(position,1.);
    p=w.xyz;
    n=normalize(mat3(model)*normal);
    uv=coord;
    gl_Position=projection*w;
}
"""
private const val FRAGMENT = """
precision mediump float;
varying vec3 p;
varying vec3 n;
varying vec2 uv;
uniform sampler2D art;
uniform vec4 ink;
uniform vec4 surface; // polish, optical coating, image aspect correction, brushed metal
uniform vec3 lamp;
uniform vec2 crop;
uniform vec3 finish;
void main(){
    vec3 eye=normalize(vec3(0.,0.,6.)-p);
    vec3 N=normalize(n);
    vec3 L=normalize(lamp);
    vec3 R=reflect(-eye,N);
    vec3 base=ink.rgb;
    vec2 q=uv-.5;
    if(surface.z>0.){
        vec2 t=q*max(vec2(1.),vec2(surface.z,1./surface.z))+.5;
        if(min(t.x,t.y)>=0. && max(t.x,t.y)<=1.){
            t.x=crop.x+t.x*crop.y;
            vec4 printColor=texture2D(art,t);
            base=printColor.rgb+base*(1.-printColor.a);
        }
    }
    float radius=length(q);
    float side=dot(R,vec3(.84,.36,.18));
    float edge=pow(1.-clamp(dot(eye,N),0.,1.),3.);
    float strip=smoothstep(.0,.025,side+.16)*(1.-smoothstep(-.11,.19,side));
    float spot=pow(max(dot(R,L),0.),38.);
    float light=.68+.33*max(dot(N,L),0.)+.10*N.y;
    vec3 color=base*light;
    if(surface.y>.5){
        vec2 tangent=normalize(q);
        float ray=dot(tangent,normalize(R.xy+vec2(.35,-.20)));
        float fan=pow(abs(ray),8.);
        vec3 prism=.55+.45*cos(vec3(0.,2.1,4.2)+ray*11.+radius*4.+p.y*.55);
        color=base*(.32+.44*abs(ray)) + fan*prism*.53 + .17*prism;
        color+=.035*cos(radius*485.);
    }
    if(surface.w>.5){
        color*=.968+.032*sin(uv.y*460.+sin(uv.y*121.));
        color+=vec3(.14,.15,.16)*pow(max(0.,1.-abs(side-.22)),5.);
    }
    float polish=surface.x*finish.x;
    color+=vec3(.88,.96,1.)*polish*(strip*.25+edge*.42+spot*.74);
    color+=vec3(1.,.88,.72)*polish*.13*pow(max(0.,dot(R,normalize(vec3(.65,-.65,.2)))),10.);
    if(finish.y>.0 && polish>.0){
        float scuff=fract(uv.x*8.+uv.y*1.9);
        color+=.085*finish.y*step(.992,scuff)*smoothstep(.84,.94,cos(uv.y*43.+uv.x*12.));
    }
    color*=finish.z;
    gl_FragColor=vec4(color,ink.a);
}
"""

private class Mesh(values: List<Float>) {
    private val count = values.size / 8
    private val vertices = ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder())
        .asFloatBuffer().apply { put(values.toFloatArray()); position(0) }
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

internal class DiscObject {
    private val plane = geometry(8, corner = 0f)
    private val rounded = geometry(40, corner = .16f)
    private val edge = geometry(40, corner = .16f, walls = true)
    private val media = geometry(96, .124f)
    private val rim = geometry(96, .124f, walls = true)
    private val hub = geometry(64, .53f)
    private val rimLight = geometry(96, .989f)
    private val groove = geometry(96, .954f)
    private val circle = geometry(64)
    private val program = glCreateProgram()
    private val tex = IntArray(Panel.entries.size)
    private val ratios = FloatArray(tex.size)
    private val stack = Array(12) { FloatArray(16) }
    private var level = 0
    private val m get() = stack[level]
    private val projection = FloatArray(16)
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
            check(status[0] == GL_TRUE)
            glAttachShader(program, shader); glDeleteShader(shader)
        }
        attach(GL_VERTEX_SHADER, VERTEX); attach(GL_FRAGMENT_SHADER, FRAGMENT)
        glBindAttribLocation(program,0,"position"); glBindAttribLocation(program,1,"normal")
        glBindAttribLocation(program,2,"coord"); glLinkProgram(program)
        glGetProgramiv(program, GL_LINK_STATUS, status, 0)
        check(status[0] == GL_TRUE)
        glUseProgram(program)
        for (i in 0..2) glEnableVertexAttribArray(i)
        glEnable(GL_DEPTH_TEST); glDepthFunc(GL_LEQUAL)
        glEnable(GL_CULL_FACE)
        glBlendFuncSeparate(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA,GL_ONE,GL_ONE_MINUS_SRC_ALPHA)
        glClearColor(0f,0f,0f,0f)
        glGenTextures(tex.size, tex, 0)
        crop = glGetUniformLocation(program,"crop")
        model = glGetUniformLocation(program,"model")
        surface = glGetUniformLocation(program,"surface")
        ink = glGetUniformLocation(program,"ink")
        light = glGetUniformLocation(program,"lamp")
        finish = glGetUniformLocation(program,"finish")
        camera = glGetUniformLocation(program,"projection")
    }

    fun upload(panel: Panel, image: Bitmap) {
        val i = panel.ordinal
        glBindTexture(GL_TEXTURE_2D, tex[i])
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GL_TEXTURE_2D,0,image,0)
        check(glGetError() == GL_NO_ERROR)
        ratios[i] = image.width.toFloat() / image.height
    }

    var wrapBack = false
    private fun push() { stack[level].copyInto(stack[level + 1]); level++ }
    private fun pop() { level-- }
    private fun move(x: Float,y: Float,z: Float) = Matrix.translateM(m,0,x,y,z)
    private fun size(x: Float,y: Float,z: Float) = Matrix.scaleM(m,0,x,y,z)
    private fun turn(deg: Float,x: Float,y: Float,z: Float) = Matrix.rotateM(m,0,deg,x,y,z)
    private fun face(mesh: Mesh, w: Float,h: Float,z: Float, rgb: Int, gloss: Float = .4f,
        panel: Panel? = null, depth: Float = 1f, foil: Boolean = false, metal: Boolean = false, alpha: Float = 1f) {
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
        val band = if (fold) margin else if (centre) 1f - 2f*margin else 1f
        glUniform2f(crop, if (fold && panel == Panel.LEFT) 1f-band else if (centre) margin else 0f,band)
        glUniform4f(ink, (rgb shr 16 and 255)/255f,(rgb shr 8 and 255)/255f,(rgb and 255)/255f,alpha)
        glUniform4f(surface,gloss,if (foil) 1f else 0f,if (image) (w / h) / (band * ratios[source!!.ordinal]) else 0f,if (metal) 1f else 0f)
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
        face(rim,1.69f,1.69f,0f,0xA8AFC4,1f,depth=.019f)
        for (side in 0..1) {
            if (side == 1) turn(180f,0f,1f,0f)
            val printed = side == 0 && ratios[Panel.LABEL.ordinal] > 0f
            face(media,1.69f,1.69f,.010f,tint,.78f,if (printed) Panel.LABEL else null, foil = !printed)
            face(rimLight,1.69f,1.69f,.011f,0xECEAF2,1f)
            face(hub,.39f,.39f,.0115f,0x9299A0,.88f)
            face(groove,.318f,.318f,.012f,0xF4F8FB,1f)
            if (!printed) face(rimLight,1.55f,1.55f,.011f,tint,.9f)
        }
        pop()
    }

    private fun deck(p: ObjectPose, d: DiscArt, dye: Int) {
        val transport = when (d.transport) { 1 -> 0x83573F; 2 -> 0x39415E; else -> 0x3F494D }
        val lamp = if (p.lit) 0xADFFE0 else 0xC89462
        val a = p.eject
        move(0f,.14f + a*.13f,0f)
        turn(-23f,1f,0f,0f)
        // Floating top plate, a recessed rubber gasket and two pairs of isolators.
        for (side in -1..1 step 2) {
            push(); move(side*1.06f,0f,-.21f)
            for (end in -1..1 step 2) {
                push(); move(0f,end*.91f,0f); block(.31f,.28f,.10f,0x14171A,true); pop()
            }
            pop()
        }
        block(2.73f,2.26f,.32f,transport,true)
        push(); move(0f,0f,.078f); block(2.737f,2.267f,.016f,0x161B20,true); pop()
        push(); move(0f,0f,.14f); block(2.736f,2.266f,.009f,0x9BA3A7,true); pop()
        face(rounded,2.66f,2.18f,.163f,0x15191D,.7f)
        face(rounded,2.61f,2.14f,.167f,transport,.5f,metal=true)
        push(); move(0f,-1.14f,0f); turn(90f,1f,0f,0f)
        face(plane,2.28f,.165f,0f,0x10141A)
        for (i in 0..3) {
            push(); move(-.84f+i*.17f,0f,.004f)
            face(plane,.12f,.035f,0f,if (i == 0) lamp else 0x39434A); pop()
        }
        pop()
        // The transport reveals the empty well and guide rails as it leaves the cabinet.
        face(rounded,2.24f,2.094f,.169f,0x101519)
        for (side in -1..1 step 2) {
            push(); move(side*.93f,0f,.177f)
            block(.046f,1.91f,.012f,0x818991,true)
            face(plane,.017f,1.88f,.007f,0x393E40)
            pop()
        }
        push(); move(0f,-a*.78f,.195f+a*.025f)
        block(2.18f,2.065f,.036f,0x0D1115,true)
        face(circle,1.94f,1.94f,.02f,0x343537)
        face(rimLight,1.94f,1.94f,.022f,0x788084,.86f)
        push(); move(0f,-.99f,.002f)
        block(1.86f,.07f,.06f,transport,true)
        face(rounded,.52f,.021f,.032f,0x080A0B)
        pop()
        face(circle,1.80f,1.80f,.023f,0x08090B)
        face(circle,.197f,.197f,.09f,0xB5B4AF,.9f)
        push(); move(.12f*a, .31f*a,.056f+.53f*a*a)
        turn(18f*a,1f,0f,0f); turn(a*29f,0f,0f,1f); disc(p.spin,dye); pop()
        pop()
        for (i in -1..1 step 2) {
            push(); move(i*1.186f,.88f,.18f)
            face(circle,.077f,.077f,0f,0x111615); face(plane,.048f,.009f,.001f,0xA2A8AA); pop()
        }
        push(); move(1.19f,-.88f,.185f); face(circle,.059f,.059f,0f,lamp,.9f); pop()
    }

    private fun jacket(p: ObjectPose, form: CaseGeometry, body: Int, dye: Int) {
        val w = form.width / 71f
        val h = form.height / 71f
        val depth = form.thickness / 71f
        val hinge = -w*.5f + form.hinge/71f
        val paper = form == Digi || form == BoxSet
        val border = if (paper) .012f else .047f
        val base = if (paper) 0xBCA98A else body
        val gloss = if (paper) .12f else .74f
        val angle = p.open
        val take = max(p.lift,p.paper)
        push()
        move(.45f*angle,0f,0f)
        val k = 1f - .45f*angle
        size(k,k,k)
        block(w,h,depth*.65f,base)
        push(); turn(180f,0f,1f,0f)
        face(plane,w-border,h-border,depth*.33f,0x24272A,gloss,Panel.BACK)
        pop()
        for (side in -1..1 step 2) {
            push(); turn(side*90f,0f,1f,0f)
            face(plane,depth*.64f,h-border,w*.501f,base,gloss,if(side<0) Panel.LEFT else Panel.RIGHT)
            pop()
        }
        move(0f,0f,depth*.33f)
        face(plane,w-border,h-border,.002f,0x24282B,gloss,Panel.TRAY)
        face(groove,1.74f,1.74f,.006f,0x91979B,.6f)
        face(circle,.19f,.19f,.05f,0x949EA3)
        face(circle,.146f,.146f,.051f,0x34383C)
        face(groove,.136f,.136f,.052f,0xC5C8CE)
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
        if (p.lift < .001f) { push(); move(0f,0f,.024f); disc(0f,dye); pop() }
        if (!paper) for (s in -1..1 step 2) {
            push(); move(hinge-.045f,s*(h*.46f),.034f); block(.089f,.12f,.07f,base); pop()
        }
        push(); move(hinge,0f,.039f)
        turn(-169f*angle,0f,1f,0f)
        val lid = w*.5f-hinge
        move(lid*.5f,0f,.015f)
        block(lid,h,.026f,base)
        face(plane,lid-border,h-border,.014f,0x1B1F22,gloss,Panel.FRONT)
        if (!paper) {
            glEnable(GL_BLEND); glDepthMask(false)
            face(plane,lid,h,.024f,0xE6F4FF,2.8f,alpha=.095f)
            glDepthMask(true); glDisable(GL_BLEND)
        }
        if (!paper) for (s in -1..1 step 2) {
            push(); move(s*lid*.473f,h*.31f,.023f)
            face(plane,.016f,.113f,0f,0xD0DBDF,.85f); pop()
            push(); move(s*lid*.473f,-h*.31f,.023f)
            face(plane,.016f,.113f,0f,0xD0DBDF,.85f); pop()
        }
        turn(180f,0f,1f,0f)
        face(plane,lid-border,h-border,.014f,0xE8E1CF,.18f,Panel.LINER)
        if (p.paper < .001f && ratios[Panel.LEAF.ordinal] > 0f)
            face(plane,lid-.09f,min(lid,h)-.09f,.015f,0xF8F4EC,.12f,Panel.LEAF)
        pop(); pop()
        if (take > .0f) {
            push()
            val side = if (p.lift > 0f) 1 else -1
            move(side * .45f*(1f-take), .09f*take, .06f + .68f*take)
            val s = .55f + .59f*take
            size(s,s,s)
            if (side == 1) {
                turn(-p.flip,0f,1f,0f); turn(22f*take,0f,0f,1f); disc(0f,dye)
            } else {
                turn(-6f*take,0f,0f,1f)
                block(1.6f,1.6f,.033f,0xD5CCB9)
                face(plane,1.59f,1.59f,.018f,0xF8F4EC,.1f,Panel.LEAF)
            }
            pop()
        }
    }

    fun frame(width: Int, height: Int, p: ObjectPose, shape: CaseGeometry, design: DiscArt,
        finishIndex: Int, dye: Int) {
        glViewport(0,0,width,height)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        val aspect = width.toFloat()/height
        val half = max(1.45f,1.52f/aspect) * (if (p.deck) 1.04f else if (shape == KeepCase) 1.02f else .84f)
        // Keep the depth range tight on 16-bit EGL surfaces (thin printed layers).
        val near = 1.8f
        val top = half * near / 6f
        Matrix.frustumM(projection,0,-top*aspect,top*aspect,-top,top,near,14f)
        Matrix.translateM(projection,0,0f,0f,-6f)
        glUniformMatrix4fv(camera,1,false,projection,0)
        glUniform3f(light, when (design.stage) { 1 -> -.93f; 2 -> .4f; else -> -.63f },.71f,1f)
        glUniform3f(finish,.56f+design.glare*.47f,design.wear.toFloat(),.86f+design.light*.12f)
        Matrix.setIdentityM(m,0)
        val scale = p.zoom * when(design.framing) { 1 -> .88f; 2 -> 1.09f; else -> 1f }
        size(scale,scale,scale)
        turn(p.pitch,1f,0f,0f); turn(p.yaw,0f,1f,0f)
        val body = when(finishIndex) { 1 -> 0x343232; 2 -> 0x284579; else -> 0xA9B6BA }
        if (p.deck) deck(p,design,dye) else jacket(p,shape,body,dye)
        check(glGetError()==GL_NO_ERROR)
    }
}
