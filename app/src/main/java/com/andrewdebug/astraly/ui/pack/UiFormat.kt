package com.andrewdebug.astraly.ui.pack

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import java.io.*
import java.util.zip.*

@Serializable
internal data class UiManifest(
    val id: String, val name: String, val author: String, val description: String,
    val version: String, val formatVersion: Int, val minEngine: Int, val category: String,
    val requires: List<String>, val preview: String? = null
)

@Serializable
internal data class UiNode(
    val type: String, val children: List<UiNode> = emptyList(),
    val text: String = "", val binding: String? = null,
    val action: String? = null, val target: String? = null, val value: Int? = null,
    val color: String? = null, val background: String? = null, val gradient: String? = null,
    val width: Int? = null, val height: Int? = null, val weight: Int = 0,
    val padding: Int = 0, val gap: Int = 0, val radius: Int = 0, val align: String = "center",
    val size: Int = 16, val bold: Boolean = false, val lines: Int = 2,
    val columns: Int = 2, val asset: String? = null, val points: List<Int> = emptyList(),
    val pattern: Int = 0, val intensity: Int = 30, val scale: Int = 100,
    val animation: String? = null
)

@Serializable
internal data class UiTheme(
    val palette: Map<String,String>, val font: String = "sans",
    val wheel: String = "silver", val sensitivity: Int = 100, val feedback: Boolean = true
)
@Serializable internal data class UiNavigation(val start: String, val transition: String? = null)
@Serializable internal data class UiAnimation(val effect: String, val ms: Int)

internal data class UiPack(
    val manifest: UiManifest, val pages: Map<String,UiNode>, val theme: UiTheme,
    val navigation: UiNavigation, val animations: Map<String,UiAnimation>,
    val images: Map<String,ByteArray>
) {
    val key get() = "pack:" + manifest.id
    fun hex(token: String) = theme.palette[token] ?: token
}

// No expressions, reflection, filesystem paths, URLs or code loading. All navigation
// destinations and actions cross a closed vocabulary before reaching the host.
internal object UiFormat {
    private val identifier = Regex("[a-z][a-z0-9_-]{0,47}")
    private val png = Regex("assets/[a-z][a-z0-9_-]{0,47}\\.png")
    private val hex = Regex("#[0-9a-fA-F]{6}")
    private val documents = setOf("manifest.json","layout.json","navigation.json","theme.json","animations.json")
    private val features = setOf("wheel","lyrics","visualizer","library","connect","coverFlow","retroDeck")
    private val routes = setOf("NOW","MUSIC","SEARCH","FILES","QUEUE","VERSES","LAB","CONNECT","SETTINGS",
        "SONGS","ARTISTS","ALBUMS","MIXES","LIKES","HISTORY","GALLERY","COLLECTION","FLOW")
    private val actions = setOf("playPause","nextTrack","previousTrack","seek","setVolume","toggleFavorite",
        "toggleShuffle","toggleRepeat","navigate","goBack","search","openAlbum","openArtist","openQueue",
        "openLyrics","openAudioLab","openConnect")
    private val fields = setOf("title","artist","album","duration","position","progress","state","volume",
        "favorite","favorites","queue","source","connect","audio","shuffle","repeat")
    private val containers = setOf("column","row","stack","container","list","grid","menu")
    private val leaves = setOf("text","button","image","cover","rectangle","ellipse","path","texture",
        "wheel","progress","lyrics","visualizer","queue","favorites","coverFlow","retroDeck")
    private const val MIB = 1048576
    private fun human(value: String, limit: Int) {
        require(value.isNotBlank() && value.length <= limit && value.none {
            it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069'
        })
    }
    fun validId(id: String) = identifier.matches(id)
    private fun check(pack: UiPack) = with(pack) {
        val m=manifest
        require(m.formatVersion==1 && m.minEngine==1 && features.containsAll(m.requires)) {
            "Versão ou recurso incompatível"
        }
        require(validId(m.id))
        human(m.name,64); human(m.author,80); human(m.description,400)
        human(m.version,32); human(m.category,40)
        val used=mutableSetOf<String>()
        m.preview?.let { used.add(it) }
        require(theme.palette.size<=32 && theme.palette.keys.containsAll(listOf("surface","ink","accent","dial")))
        theme.palette.forEach { (k,v) -> require(validId(k) && hex.matches(v)) }
        require(theme.font in setOf("mono","serif","sans") && theme.sensitivity in 50..180)
        require(theme.wheel in setOf("silver","carbon","lcd","prism","clear","hifi","terminal","pixel","mod",
            "minimal","nano","eink","atomic","gold","berry","cloud"))
        require(animations.size<=12 && pages.size in 1..12 && navigation.start in pages)
        animations.forEach { (k,v) ->
            require(validId(k) && v.ms in 50..900 && v.effect in setOf("fade","slide","rise","pulse"))
        }
        navigation.transition?.let { require(it in animations) }
        var count=0
        var inkBudget=0
        pages.forEach { (name,root) ->
            require(validId(name))
            val singletons=mutableSetOf<String>()
            fun visit(n: UiNode, depth: Int, parent: String) {
                require(depth<=9 && ++count<=160 && n.children.size<=40)
                require(n.type in leaves || n.type in containers)
                require((n.type in containers)==n.children.isNotEmpty())
                if(n.type in setOf("wheel","visualizer","lyrics","volume") || n.binding=="volume")
                    require(singletons.add(if(n.binding=="volume") "volume" else n.type))
                if(n.type in setOf("menu","queue","favorites","coverFlow")) require(singletons.add("selection"))
                if(n.type=="texture") require(singletons.add("texture"))
                require(n.width==null || n.width in 1..100)
                require(n.height==null || n.height in 1..100)
                require(n.weight==0 || (n.weight in 1..12 && parent in setOf("row","column")))
                require(n.size in 10..48 && n.gap in 0..32 && n.padding in 0..48 && n.radius in 0..80)
                require(n.columns in 1..4 && n.lines in 1..6 && n.align in setOf("start","center","end"))
                require(n.pattern in 0..5 && n.scale in 60..180 && n.intensity in 0..100)
                if(n.text.isNotEmpty()) human(n.text,256)
                if(n.binding!=null) require(n.type in setOf("button","text") && n.binding in fields)
                if(n.type=="button") require(n.action!=null && (n.text.isNotBlank() || n.binding!=null))
                if(n.type=="menu") require(n.children.all { it.type=="button" && it.text.isNotBlank() && it.binding==null })
                require(n.action==null || n.action in actions && n.type in setOf("button","cover","image","text"))
                if(n.action=="navigate") require(n.target!=null && (n.target in pages || n.target in routes))
                else require(n.target==null)
                if(n.type=="retroDeck") {
                    require("retroDeck" in manifest.requires && singletons.add("retroDeck"))
                    require(n.value!=null && n.value in 0..7)
                } else if(n.action=="seek" || n.action=="setVolume") require(n.value!=null && n.value in 0..100)
                else require(n.value==null)
                listOfNotNull(n.color,n.background,n.gradient).forEach { require(it in theme.palette || hex.matches(it)) }
                require(n.gradient==null || n.background!=null)
                require(n.animation==null || n.animation in animations)
                if(n.type=="image") used.add(requireNotNull(n.asset)) else require(n.asset==null)
                if(n.type=="path") require(n.points.size in 6..128 && n.points.size%2==0 && n.points.all { it in 0..100 })
                else require(n.points.isEmpty())
                if(n.type=="texture" || n.animation!=null) require(++inkBudget<=24)
                n.children.forEach { visit(it,depth+1,n.type) }
            }
            visit(root,1,"")
        }
        require(used==images.keys)
    }

    private fun limited(input: InputStream, limit: Int): ByteArray {
        val out=ByteArrayOutputStream()
        val block=ByteArray(8192)
        while(true) {
            val n=input.read(block)
            if(n<0) break
            require(n>0 && out.size()+n<=limit) { "Pacote excede o limite" }
            out.write(block,0,n)
        }
        return out.toByteArray()
    }

    // Bound nesting before invoking any recursive JSON decoder, including unknown fields.
    private fun json(bytes: ByteArray): String {
        val text=bytes.decodeToString(throwOnInvalidSequence=true)
        var depth=0
        var quoted=false
        var escaped=false
        for(c in text) when {
            escaped -> escaped=false
            quoted && c=='\\' -> escaped=true
            c=='"' -> quoted=!quoted
            !quoted && (c=='{' || c=='[') -> require(++depth<=24)
            !quoted && (c=='}' || c==']') -> require(--depth>=0)
        }
        require(!quoted && depth==0)
        return text
    }

    fun read(input: InputStream): UiPack {
        val raw=limited(input,4*MIB)
        // Single-disk ZIP, no trailing payload, ZIP64 or archive comment.
        val end=raw.size-22
        fun u16(i: Int)=(raw[i].toInt() and 255) or ((raw[i+1].toInt() and 255) shl 8)
        require(end>0 && u16(end)==0x4b50 && u16(end+2)==0x0605 && u16(end+20)==0)
        require(u16(end+4)==0 && u16(end+6)==0 && u16(end+8)==u16(end+10))
        val docs=mutableMapOf<String,String>()
        val images=mutableMapOf<String,ByteArray>()
        var remaining=256*1024
        var imageLimit=5*MIB
        var entries=0
        ZipInputStream(raw.inputStream()).use { zip ->
            while(true) {
                val entry=zip.nextEntry ?: break
                val name=entry.name
                require(++entries<=22)
                when {
                    name=="assets/" -> require(zip.read()==-1)
                    name in documents -> {
                        require(name !in docs)
                        val bytes=limited(zip,remaining)
                        remaining-=bytes.size
                        docs[name]=json(bytes)
                    }
                    png.matches(name) -> {
                        require(name !in images && images.size<16)
                        val bytes=limited(zip,minOf(MIB,imageLimit))
                        imageLimit-=bytes.size
                        images[name]=bytes
                    }
                    else -> error("Entrada inválida")
                }
            }
        }
        require(entries==u16(end+10) && docs.keys==documents)
        val pack=UiPack(Json.decodeFromString(docs.getValue("manifest.json")),
            Json.decodeFromString(docs.getValue("layout.json")),Json.decodeFromString(docs.getValue("theme.json")),
            Json.decodeFromString(docs.getValue("navigation.json")),Json.decodeFromString(docs.getValue("animations.json")),images)
        check(pack)
        return pack
    }

    // Rebuild from known declarations and validated images only. Never export runtime state.
    fun encode(pack: UiPack): ByteArray {
        check(pack)
        val out=ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun add(name: String,bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            add("manifest.json",Json.encodeToString(pack.manifest).toByteArray())
            add("layout.json",Json.encodeToString(pack.pages).toByteArray())
            add("theme.json",Json.encodeToString(pack.theme).toByteArray())
            add("navigation.json",Json.encodeToString(pack.navigation).toByteArray())
            add("animations.json",Json.encodeToString(pack.animations).toByteArray())
            pack.images.forEach { (name,bytes) -> add(name,bytes) }
        }
        return out.toByteArray()
    }
}
