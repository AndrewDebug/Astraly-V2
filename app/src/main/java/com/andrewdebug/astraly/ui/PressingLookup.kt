package com.andrewdebug.astraly.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.andrewdebug.astraly.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException

// Full-window dialogs own their own edges. Padding values read the full insets even
// if the launcher (or a Compose parent) has consumed its copy of the navigation bar.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Modifier.discSafeBounds(): Modifier {
    val edges = WindowInsets.safeDrawing.union(WindowInsets.navigationBarsIgnoringVisibility)
        .union(WindowInsets.mandatorySystemGestures).union(WindowInsets.ime).asPaddingValues()
    return padding(edges).consumeWindowInsets(edges).padding(bottom=8.dp)
}

@Composable
internal fun locatePressing(desk: DiscDesk?, record: DiscRecord, vault: DiscVault,
    enabled: Boolean = true, run: Int = 0): String? {
    val context = LocalContext.current.applicationContext
    val reference = record.reference() ?: return null
    if (desk == null || !enabled || record.key in vault.personal || record.key in vault.selections ||
        record.key in vault.manualOnly || !vault.photographs[record.photoKey(null)].isNullOrEmpty() ||
        !LocalTabVisible.current) return null
    var message by remember(record.key, run) { mutableStateOf("Localizando a edição física…") }
    LaunchedEffect(record.key, reference.id, reference.album, run) {
        delay(480)
        try {
            val choice = PhysicalEditions.discover(context,record)
            if (choice == null) message = "Sem tiragem confirmada. Confira o álbum e o artista."
            else desk.model.collectDisc {
                // Recheck at commit time: the listener may have made a choice while HTTP was in flight.
                if (record.key in selections || record.key in personal || record.key in manualOnly ||
                    !photographs[record.photoKey(null)].isNullOrEmpty()) this
                else {
                    val next = automatic.toList().takeLast(31).toSet() + record.key
                    copy(automatic = next, selections = (selections - (automatic - next)) + (record.key to choice))
                }
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: IOException) { message = "Catálogo ocupado ou sem conexão. Tente novamente." }
        catch (_: Exception) { message = "Não foi possível conferir esta edição." }
    }
    return message
}
