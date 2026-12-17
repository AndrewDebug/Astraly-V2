package com.andrewdebug.astraly.ui

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun YouTubeAccountSetting() {
    var show by remember { mutableStateOf(false) }
    Setting(Icons.Rounded.AccountCircle, "Conta do YouTube", "Consultar canal e playlists",
        Modifier.clickable { show = true }) { Icon(Icons.Rounded.ChevronRight, null) }
    if (show) GlassSheet({ show = false }) { YouTubeAccount() }
}

@Composable
private fun YouTubeAccount() {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val client = remember(context) { Identity.getAuthorizationClient(context) }
    val scope = rememberCoroutineScope()
    // Do not persist the token or channel data in saved state.
    var token by remember { mutableStateOf<String?>(null) }
    var channel by remember { mutableStateOf<Channel?>(null) }
    var page by remember { mutableStateOf<PlaylistPage?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun open(url: String) {
        try { uriHandler.openUri(url) }
        catch (_: IllegalArgumentException) { message = "Não foi possível abrir o link." }
    }

    fun perform(error: String, action: suspend () -> Unit) {
        busy = true
        message = null
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = error }
            finally { busy = false }
        }
    }

    fun load(access: String, next: String? = null) {
        perform("Falha ao consultar o YouTube. Confira a conexão e tente autorizar novamente.") {
            if (channel == null) {
                channel = YouTubeReadOnly.channel(access)
                ImportedPlaylists.connect(channel?.id)
            }
            if (channel == null) message = "Nenhum canal encontrado para esta conta."
            else {
                val result = YouTubeReadOnly.playlists(access, next)
                page = if (next == null) result else result.copy(entries = page?.entries.orEmpty() + result.entries)
            }
        }
    }

    fun complete(access: String?) {
        if (access.isNullOrBlank()) {
            busy = false
            message = "A autorização não foi concluída."
        } else {
            token = access
            load(access)
        }
    }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        val data = it.data
        complete(if (it.resultCode == Activity.RESULT_OK && data != null) {
            runCatching { client.getAuthorizationResultFromIntent(data).accessToken }.getOrNull()
        } else null)
    }

    fun authorize() {
        busy = true
        message = null
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/youtube.readonly")))
            .build()
        client.authorize(request).addOnCompleteListener { task ->
            scope.launch {
                if (!task.isSuccessful) complete(null)
                else {
                    val result = task.result
                    val pending = result.pendingIntent
                    if (pending == null) complete(result.accessToken)
                    else runCatching {
                        consent.launch(IntentSenderRequest.Builder(pending).build())
                    }.onFailure { complete(null) }
                }
            }
        }
    }

    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Conta do YouTube", style = MaterialTheme.typography.titleLarge) }
        item {
            Text("O Astraly usa a API do YouTube para mostrar o nome e a foto do canal e suas playlists em modo de leitura. Ao fechar, os dados saem da tela e a autorização continua no Google.",
                style = MaterialTheme.typography.bodyMedium)
        }
        val access = token
        if (access == null) {
            item { Button({ authorize() }, enabled = !busy) { Text("Autorizar leitura no Google") } }
        } else {
            channel?.let { profile ->
                item {
                    ListItem(headlineContent = { Text(profile.name) }, leadingContent = {
                        AsyncImage(ImageRequest.Builder(context).data(profile.avatar)
                            .diskCachePolicy(CachePolicy.DISABLED).memoryCachePolicy(CachePolicy.DISABLED)
                            .build(), null, Modifier.size(42.dp).clip(CircleShape))
                    })
                }
            }
            item {
                OutlinedButton({
                    ImportedPlaylists.clear()
                    perform("Falha ao revogar. Tente novamente ou remova o acesso na Conta Google.") {
                        YouTubeReadOnly.revoke(access)
                        channel = null
                        page = null
                        token = null
                        message = "Acesso revogado."
                    }
                }, enabled = !busy) { Text("Revogar acesso do Astraly") }
            }
        }
        item {
            TextButton({ ImportedPlaylists.clear(); open("https://myaccount.google.com/connections") }) {
                Text("Gerenciar acesso na Conta Google")
            }
        }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        message?.let { item { Text(it) } }
        if (access != null && page == null && !busy) {
            item { TextButton({ load(access) }) { Text("Tentar novamente") } }
        }
        page?.let { current ->
            if (current.entries.isNotEmpty()) item {
                Text("Importar guarda títulos e links na Biblioteca desta sessão, por até 6 horas. Os vídeos abrem no YouTube. A lista do canal permanece intacta.",
                    style = MaterialTheme.typography.bodyMedium)
            }
            item { Text(if (current.entries.isEmpty()) "Nenhuma playlist criada." else "Suas playlists no YouTube") }
            items(current.entries) { entry ->
                ListItem(headlineContent = { Text(entry.title) },
                    supportingContent = { Text("Itens no YouTube • ${entry.count}") },
                    trailingContent = {
                        TextButton({
                            perform("Não foi possível importar a playlist completa. Tente novamente.") {
                                val videos = YouTubeReadOnly.items(requireNotNull(access), entry.id)
                                ImportedPlaylists.put(requireNotNull(channel).id, entry, videos)
                                message = "Playlist importada em Biblioteca › Playlists."
                            }
                        }, enabled = !busy) { Text("Importar") }
                    },
                    modifier = Modifier.clickable {
                        open("https://www.youtube.com/playlist?list=" + Uri.encode(entry.id))
                    })
            }
            current.next?.let { next ->
                item { TextButton({ load(requireNotNull(access), next) }, enabled = !busy) { Text("Ver mais") } }
            }
        }
        item { TextButton({ open("https://www.youtube.com/t/terms") }) { Text("Termos de uso do YouTube") } }
        item { TextButton({ open("https://policies.google.com/privacy") }) { Text("Privacidade do Google") } }
    }
}
