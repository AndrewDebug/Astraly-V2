package com.andrewdebug.astraly.ui

import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.ui.Identity.*

internal data class FinishSet(val title: String, val first: String, val second: String, val third: String) {
    val options = listOf(first, second, third)
}

internal data class ArtDirection(
    val surface: FinishSet, val detail: FinishSet, val layout: FinishSet, val colors: List<Int>,
    val presets: List<StudioPreset>
)

internal val Identity.direction: ArtDirection get() = directions.getValue(this)

// Stable order only inside each named axis. A recipe is a value, never a
// reference to a mutable theme, playlist, player or another user's palette.
private val directions by lazy {
    mapOf(
        NEBULA to ArtDirection(
            FinishSet("Atmosfera do player", "Órbita", "Penumbra", "Difusa"),
            FinishSet("Lapidação do vidro", "Suave", "Reta", "Cápsula"),
            FinishSet("Estante de capas", "Clássica", "Panorâmica", "Compacta"),
            listOf(0xC5A3FF, 0xE0CFFF, 0x9BDAFF, 0xFAA7D1),
            listOf(
                StudioPreset("Cristal lunar", StudioDesign(detail = 2, accent = 0xE0CFFF, arrangement = 1,
                    glass = Glass(GlassMode.SOFT, 6, 43), optics = Optics(27, 64, 25, 2, 58))),
                StudioPreset("Eclipse total", StudioDesign(finish = 1, detail = 1, density = 1, scale = 1,
                    glass = Glass(GlassMode.BALANCED, 11, 30), optics = Optics(19, 43, 55, 0, 34))),
                StudioPreset("Poeira de estrela", StudioDesign(finish = 2, accent = 0xFAA7D1, verse = 2, arrangement = 2,
                    glass = Glass(GlassMode.INTENSE, 17, 35), optics = Optics(74, 89, 81, 32, 83))))),
        LUMEN to ArtDirection(
            FinishSet("Papel", "Aveia", "Sálvia", "Peônia"),
            FinishSet("Janela da capa", "Pétala", "Arco", "Medalhão"),
            FinishSet("Jardim", "Ramos", "Duplas", "Herbário"),
            listOf(0xA44839, 0x396859, 0x924B74, 0x654F9B),
            listOf(
                StudioPreset("Sol de domingo", StudioDesign(transport = 2, verse = 2, density = 2)),
                StudioPreset("Folha de chá", StudioDesign(finish = 1, detail = 1, arrangement = 2, accent = 0x396859, firstLibrary = 1)),
                StudioPreset("Pétalas de maio", StudioDesign(finish = 2, detail = 2, arrangement = 1, accent = 0x924B74, chapters = listOf("artists", "albums"))))),
        DISC to ArtDirection(
            FinishSet("Estojo", "Cristal", "Fumê", "Jade"),
            FinishSet("Reflexo do disco", "Prata", "Ouro", "Dicroico"),
            FinishSet("Expositor", "Prateleiras", "Vitrine", "Arquivo"),
            listOf(0xEDEAE3, 0xBBB7CD, 0xBAC9BC, 0xDDBBC6),
            listOf(
                StudioPreset("Luz de leitura", StudioDesign(typography=2,disc=DiscArt(stage=0,glare=1,transport=0,light=1))),
                StudioPreset("Câmara escura", StudioDesign(finish=1,typography=1,accent=0xC8C4DC,detail=2,
                    disc=DiscArt(stage=1,framing=1,transport=1,glare=2,box=3,room=2,rack=1))),
                StudioPreset("Papel de arroz", StudioDesign(finish=2,typography=1,accent=0xDFE3CE,arrangement=1,
                    disc=DiscArt(stage=2,transport=2,box=2,glare=0,room=3,tempo=2))),
                StudioPreset("Locadora • 1997", StudioDesign(finish = 2, accent = 0xE7EEF3, transport = 2,
                    disc = DiscArt(box = 1, director = 3, room = 4, transport = 2, glare = 2, exhibit = 2, stage = 2, framing = 1))),
                StudioPreset("Depois da aula", StudioDesign(finish = 1, detail = 1, accent = 0xFFCA81, typography = 1,
                    disc = DiscArt(box = 3, stage = 1, wear = 2, rack = 1, light = 2, room = 1, transport = 1, director = 1, tempo = 2))),
                StudioPreset("Arquivo orbital", StudioDesign(detail = 2, accent = 0xC7ABFF, arrangement = 2,
                    disc = DiscArt(box = 2, stage = 2, framing = 2, room = 5, rack = 2, group = 1, exhibit = 1, director = 2, tempo = 1))),
                StudioPreset("Primeira tiragem", StudioDesign(firstLibrary = 4, chapters = listOf("albums", "recent"))),
                StudioPreset("Série ouro", StudioDesign(disc = DiscArt(stage = 1, box = 4, transport = 1), finish = 1, detail = 1, arrangement = 1, accent = 0xFFCA81, typography = 1)),
                StudioPreset("Clube do disco", StudioDesign(disc = DiscArt(room = 2, light = 2, rack = 1, transport = 2), finish = 2, detail = 2, arrangement = 2, accent = 0xC7ABFF, navigation = 2, scale = 3)))),
        AURORA to ArtDirection(
            FinishSet("Luz da fotografia", "Natural", "Âmbar", "Hora azul"),
            FinishSet("Enquadramento", "Cinema", "Quadrado", "Scope"),
            FinishSet("Edição da capa", "Revista", "Portfólio", "Reportagem"),
            listOf(0xEED9B7, 0xFFBB87, 0xADD4FF, 0xDAA9A1),
            listOf(
                StudioPreset("35 milímetros", StudioDesign(finish = 1, detail = 2, typography = 1, accent = 0xFFBB87, mini = 2)),
                StudioPreset("Prova de contato", StudioDesign(detail = 1, arrangement = 1, typography = 2, chapters = listOf("albums","artists"), density = 1)),
                StudioPreset("Depois da chuva", StudioDesign(finish = 2, arrangement = 2, accent = 0xADD4FF, verse = 2, density = 2)))),
        MONOLITH to ArtDirection(
            FinishSet("Preto de impressão", "AMOLED", "Grafite", "Carvão"),
            FinishSet("Margem do índice", "Duração", "Miniaturas", "Numeração"),
            FinishSet("Abertura do player", "Ficha", "Capa", "Só texto"),
            listOf(0xFFFFFF, 0xD6D4CF, 0xABB6C3, 0xDFD1AD),
            listOf(
                StudioPreset("Índice 01", StudioDesign(detail = 2, arrangement = 2, density = 1, typography = 3, mini = 1, scale = 1)),
                StudioPreset("Papel carbono", StudioDesign(finish = 2, detail = 1, arrangement = 1, typography = 1, accent = 0xDFD1AD, verse = 1)),
                StudioPreset("Galeria norte", StudioDesign(finish = 1, arrangement = 1, density = 2, movement = 1, accent = 0xABB6C3)))),
        MOSAIC to ArtDirection(
            FinishSet("Corte dos painéis", "Encaixe", "Blocos", "Seixos"),
            FinishSet("Proporção", "Assimétrica", "Equilíbrio", "Destaque"),
            FinishSet("Ritmo do mural", "Alternado", "Coluna guia", "Duplas"),
            listOf(0xC5F47A, 0xFF9C89, 0x95DBFF, 0xFFE27A),
            listOf(
                StudioPreset("Bauhaus", StudioDesign(finish = 1, detail = 1, arrangement = 1, accent = 0xFFE27A, density = 1)),
                StudioPreset("Pomar", StudioDesign(finish = 2, arrangement = 2, accent = 0xFF9C89, transport = 2, firstLibrary = 4)),
                StudioPreset("Contraponto", StudioDesign(detail = 2, accent = 0x95DBFF, chapters = listOf("albums","mixes"), mini = 2)))),
        CASSETTE to ArtDirection(
            FinishSet("Carcaça", "Grafite", "Petróleo", "Bordô"),
            FinishSet("Papel do encarte", "Kraft", "Marfim", "Azul pauta"),
            FinishSet("Carretéis", "Seis dentes", "Três raios", "Oito raios"),
            listOf(0xFFA570, 0x81D6B7, 0xF2C991, 0xFFA6A8),
            listOf(
                StudioPreset("Lado B", StudioDesign(finish = 1, detail = 1, arrangement = 1, accent = 0x81D6B7, firstLibrary = 2)),
                StudioPreset("Fita de viagem", StudioDesign(finish = 2, arrangement = 2, accent = 0xF2C991, typography = 1, chapters = listOf("mixes","recent"))),
                StudioPreset("Demo de garagem", StudioDesign(detail = 2, arrangement = 1, density = 1, transport = 1, mini = 1)))),
        PIXEL to ArtDirection(
            FinishSet("Cristal líquido", "Oliva", "Gelo", "Mel"),
            FinishSet("Matriz", "Quadrada", "Pontos", "Varredura"),
            FinishSet("Linhas por página", "6", "4", "8"),
            listOf(0xB5F58D, 0x9FDEFF, 0xFFCF6E, 0xD2B6FA),
            listOf(
                StudioPreset("Pocket 88", StudioDesign(detail = 1, arrangement = 1, scale = 3, navigation = 2)),
                StudioPreset("Terminal azul", StudioDesign(finish = 1, detail = 2, arrangement = 2, density = 1, accent = 0x9FDEFF)),
                StudioPreset("Monitor âmbar", StudioDesign(finish = 2, detail = 1, accent = 0xFFCF6E, movement = 1, mini = 2)))),
        HIFI to ArtDirection(
            FinishSet("Chassi", "Titânio", "Aço frio", "Bronze"),
            FinishSet("Laterais", "Nogueira", "Ébano", "Faia"),
            FinishSet("Iluminação do VU", "Tungstênio", "Gelo", "Jade"),
            listOf(0xFFD589, 0xA8DCFF, 0x95E3C3, 0xF1E7DF),
            listOf(
                StudioPreset("Reference 70", StudioDesign(finish = 2, detail = 2, typography = 1, firstLibrary = 4)),
                StudioPreset("Sala de controle", StudioDesign(finish = 1, detail = 1, arrangement = 1, accent = 0xA8DCFF, density = 1, mini = 2)),
                StudioPreset("Luz de válvula", StudioDesign(arrangement = 2, accent = 0x95E3C3, chapters = listOf("artists","albums"), scale = 1)))),
        VAPOR to ArtDirection(
            FinishSet("Céu", "Irisado", "Coral", "Ultramar"),
            FinishSet("Luz refletida", "Menta", "Laser", "Âmbar"),
            FinishSet("Profundidade da cena", "Galeria", "Horizonte", "Primeiro plano"),
            listOf(0xFFAECA, 0xAAF8EA, 0xE1ADFF, 0xFFD594),
            listOf(
                StudioPreset("Miragem", StudioDesign(finish = 1, detail = 2, arrangement = 1, accent = 0xFFD594, verse = 2)),
                StudioPreset("Acquario", StudioDesign(finish = 2, arrangement = 2, accent = 0xAAF8EA, chapters = listOf("albums","artists"))),
                StudioPreset("Arcada 93", StudioDesign(detail = 1, accent = 0xE1ADFF, typography = 3, mini = 2, scale = 3))))
    )
}
