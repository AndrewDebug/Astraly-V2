package com.andrewdebug.astraly.data

import java.io.InputStream
import java.util.UUID
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal fun validBands(hz: List<Int>) = hz.size in 1..64 && hz.all { it in 1..96000 } &&
    hz.zipWithNext().all { (a, b) -> a < b }

// Interpolate in octaves, holding the end levels beyond the available centers.
internal fun interpolate(hz: List<Int>, values: List<Int>, target: Int): Float {
    if (target <= hz.first()) return values.first().toFloat()
    if (target >= hz.last()) return values.last().toFloat()
    val i = hz.indexOfFirst { it >= target }
    val t = ln(target.toFloat() / hz[i - 1]) / ln(hz[i].toFloat() / hz[i - 1])
    return values[i - 1] + t * (values[i] - values[i - 1])
}

@Serializable
internal data class EqCurve(
    val schemaVersion: Int, val frequencies: List<Int>, val gains: List<Int>,
    val preamp: Int, val bass: Int = 0
) {
    fun values(hz: List<Int>) = hz.map { interpolate(frequencies, gains, it).roundToInt() }
    fun level(hz: Int): Float {
        val boost = interpolate(listOf(31, 63, 125, 250), listOf(80, 70, 32, 0), hz) / 100f
        return (interpolate(frequencies, gains, hz) + bass * boost).coerceIn(-12f, 12f)
    }

    // No database identifiers, route names, user labels or library metadata.
    fun export() = Json.encodeToString(this)

    companion object {
        fun read(stream: InputStream): EqCurve {
            val buffer = ByteArray(16385)
            var size = 0
            while (size < buffer.size) {
                val n = stream.read(buffer, size, buffer.size - size)
                if (n < 0) break
                require(n > 0)
                size += n
            }
            require(size in 1..16384)
            val raw = buffer.decodeToString(0, size, throwOnInvalidSequence = true)
            val value = Json.decodeFromString<EqCurve>(raw)
            require(value.schemaVersion == 1 && validBands(value.frequencies))
            require(value.gains.size == value.frequencies.size && value.gains.all { it in -12..12 })
            require(value.preamp in -12..6 && value.bass in 0..9)
            return value
        }
    }
}

@Serializable
internal data class SoundPreset(
    val id: String, val name: String, val curve: EqCurve,
    val description: String = "Preset pessoal", val genre: Boolean = false
)

private fun preset(name: String, description: String, vararg gains: Int, genre: Boolean = true): SoundPreset {
    val levels = gains.toList()
    val headroom = -(levels.maxOrNull() ?: 0).coerceAtLeast(0)
    return SoundPreset(name, name, EqCurve(1, bandHz, levels, headroom), description, genre)
}

private fun tone(name: String, description: String, vararg gains: Int) =
    preset(name, description, *gains, genre = false)

// 31, 63, 125, 250, 500 Hz, then 1, 2, 4, 8 and 16 kHz.
internal val stockPresets by lazy {
    listOf(
        preset("Flat", "Curva neutra, sem reforços.", 0,0,0,0,0,0,0,0,0,0),
        preset("Rock", "Bumbo firme e guitarras abertas.", 2,3,2,0,-1,1,2,3,2,1),
        preset("Metal", "Ataque da bateria, graves definidos, guitarras e voz à frente.", 1,3,2,-2,-1,1,3,3,2,0),
        preset("Heavy Metal", "Peso nos riffs e recorte dos pratos.", 2,4,2,-2,-1,2,3,2,1,0),
        preset("Alternative Rock", "Textura dos médios e vocais próximos.", 1,2,1,-1,1,2,2,1,1,0),
        preset("Classic Rock", "Corpo nas guitarras e brilho contido.", 1,2,2,1,0,2,2,1,0,-1),
        preset("Pop", "Voz nítida com ritmo e brilho.", 2,2,1,0,-1,1,3,2,2,1),
        preset("Hip-Hop", "Subgrave encorpado e caixa presente.", 4,3,2,0,-1,0,1,2,1,0),
        preset("Rap", "Grave focado e dicção em primeiro plano.", 2,3,1,-1,0,2,3,1,0,0),
        preset("Electronic", "Extremos amplos para sintetizadores.", 3,2,1,-1,0,1,1,2,3,2),
        preset("EDM", "Pulso do bumbo e agudos vivos.", 3,4,2,-1,-2,0,1,2,3,1),
        preset("Jazz", "Contrabaixo natural e detalhes dos pratos.", 0,1,2,1,0,1,1,0,2,1),
        preset("Blues", "Calor nas cordas e expressão vocal.", 0,1,2,1,1,2,1,0,0,-1),
        preset("Classical", "Extensão suave nas cordas e ambiência.", 1,1,0,0,0,0,1,1,1,2),
        preset("Acoustic", "Madeira, voz e ataque das cordas.", -1,0,1,0,1,2,2,1,2,1),
        preset("R&B", "Baixo macio e voz aveludada.", 3,3,1,0,0,1,2,1,0,1),
        preset("Reggae", "Fundação grave e contratempo claro.", 2,4,3,0,-1,0,2,1,0,-1),
        preset("Country", "Clareza nas vozes e cordas de aço.", 0,1,1,0,1,2,2,2,1,0),
        preset("Funk", "Baixo ágil e ataque percussivo.", 2,3,3,-1,0,1,2,2,1,1),
        tone("Bass Boost", "Mais impacto em toda a região grave.", 3,4,3,1,0,0,0,0,0,0),
        tone("Deep Bass", "Extensão concentrada nos subgraves.", 5,3,1,0,0,0,0,0,0,0),
        tone("Treble Boost", "Detalhes e ar nas frequências altas.", 0,0,0,0,0,0,1,2,3,3),
        tone("Vocal Boost", "Presença e corpo para a voz.", -2,-1,0,1,2,3,3,1,0,-1),
        tone("Vocal Clarity", "Articulação sem excesso de graves.", -2,-1,-1,-2,0,1,3,2,0,0),
        tone("Warm Sound", "Médios graves ricos, agudos discretos.", 1,2,2,2,1,0,0,-1,-2,-2),
        tone("Bright Sound", "Contornos definidos e som aberto.", -1,-1,0,0,0,1,2,2,2,1),
        tone("Balanced", "Leve compensação dos extremos.", 1,1,0,0,0,0,0,1,1,1),
        tone("Soft Listening", "Suaviza o ataque para sessões longas.", 0,1,1,1,0,0,-1,-2,-2,-1),
        tone("Night Listening", "Menos subgrave e agudos, voz próxima.", -4,-3,-2,0,1,2,1,0,-2,-3),
        tone("V-Shape", "Graves e brilho em torno de médios recuados.", 3,3,2,0,-2,-2,0,2,3,3)
    )
}

internal enum class SoundRoute(val label: String) {
    SPEAKER("Alto-falante"), WIRED("Fones com fio"), BLUETOOTH("Bluetooth"), USB("Áudio USB")
}

@Serializable
internal data class SoundProfile(val name: String, val audio: EchoSettings, val id: String = UUID.randomUUID().toString())

@Serializable
internal data class SoundLibrary(
    val custom: List<SoundPreset> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val recent: List<String> = emptyList(),
    val profiles: List<SoundProfile> = emptyList(),
    val automatic: Boolean = false,
    val assignments: Map<String, String> = emptyMap()
) {
    fun find(id: String?) = custom.find { it.id == id } ?: stockPresets.find { it.id == id }
    fun active(route: SoundRoute?): SoundProfile? = if (automatic && route != null)
        profiles.find { it.id == assignments[route.name] } else null

    fun remember(id: String) = copy(recent = (listOf(id) + (recent - id)).take(8))
    fun remove(id: String) = copy(custom = custom.filterNot { it.id == id },
        favorites = favorites - id, recent = recent - id)
}
