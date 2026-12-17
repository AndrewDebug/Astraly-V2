package com.andrewdebug.astraly.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.SystemClock
import android.util.Base64
import com.andrewdebug.astraly.Astraly
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONObject

@Serializable
internal enum class TidalQuality(val label: String, val format: String) {
    AAC("Econômica · AAC", "AACLC"), LOSSLESS("Lossless · FLAC", "FLAC"), HIRES("Hi-Res · FLAC", "FLAC_HIRES")
}

@Serializable
internal data class TidalSettings(
    val wifi: TidalQuality = TidalQuality.HIRES,
    val mobile: TidalQuality = TidalQuality.AAC,
    val hifi: Boolean = false,
    val prefer: Boolean = false
)

internal enum class Connection { UNCONFIGURED, DISCONNECTED, CONNECTING, CONNECTED, EXPIRED, FAILED }

internal class TidalFailure(val reason: String, val unauthorized: Boolean = false) : IOException(reason)
internal class ManifestAccess(val uri: HttpUrl, val requested: TidalQuality, val supplied: String)

internal class TidalClient(private val app: Astraly) : CatalogProvider<List<TidalItem>> {
    @Suppress("DEPRECATION")
    private val config = app.packageManager.getApplicationInfo(app.packageName, PackageManager.GET_META_DATA).metaData
    private val clientId = config?.getString("astraly.tidal.client")?.removePrefix("id-").orEmpty()
    private val mode = config?.getString("astraly.tidal.mode")
    val native = mode == "native"
    private val configured = (native || mode == "catalog") && clientId.isNotBlank() && clientId != "off"
    val connection = MutableStateFlow(if (configured) Connection.DISCONNECTED else Connection.UNCONFIGURED)
    private val http = app.http.newBuilder().followRedirects(false).followSslRedirects(false)
        .callTimeout(20, TimeUnit.SECONDS).build()
    private class Login(val verifier: String, val state: String, val time: Long)
    private class Access(val token: String, val deadline: Long)
    private var login: Login? = null
    @Volatile private var access: Access? = null
    private var exchange: Job? = null
    private val redirect = "com.andrewdebug.astraly://tidal/callback"
    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.NO_PADDING or Base64.URL_SAFE)

    fun connect(context: Context) {
        if (!configured) return
        disconnect()
        val random = SecureRandom()
        val auth = Login(encode(ByteArray(48).also(random::nextBytes)), encode(ByteArray(32).also(random::nextBytes)),
            SystemClock.elapsedRealtime())
        val challenge = encode(MessageDigest.getInstance("SHA-256").digest(auth.verifier.toByteArray()))
        val url = Uri.parse("https://login.tidal.com/authorize").buildUpon()
            .appendQueryParameter("client_id", clientId).appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", redirect).appendQueryParameter("state", auth.state)
            .appendQueryParameter("scope", if (native) "r_usr search.read playback" else "r_usr search.read")
            .appendQueryParameter("code_challenge_method", "S256").appendQueryParameter("code_challenge", challenge).build()
        login = auth
        connection.value = Connection.CONNECTING
        try { context.startActivity(Intent(Intent.ACTION_VIEW, url)) }
        catch (_: RuntimeException) { login = null; connection.value = Connection.FAILED }
    }

    fun callback(uri: Uri) {
        val request = login ?: return
        if (!uri.isHierarchical || uri.buildUpon().clearQuery().fragment(null).build().toString() != redirect ||
            uri.getQueryParameter("state") != request.state) return
        login = null
        val code = uri.getQueryParameter("code")
        if (code.isNullOrBlank() || code.length > 4096 || SystemClock.elapsedRealtime() - request.time > 600_000L) {
            connection.value = Connection.FAILED
            return
        }
        exchange = app.scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val form = FormBody.Builder().add("client_id", clientId).add("code", code)
                        .add("redirect_uri", redirect).add("code_verifier", request.verifier)
                        .add("grant_type", "authorization_code").build()
                    val json = fetch(Request.Builder().url("https://auth.tidal.com/v1/oauth2/token").post(form).build())
                    val seconds = json.getLong("expires_in").coerceAtMost(86400)
                    val token = json.getString("access_token")
                    check(seconds > 30 && token.isNotBlank() && json.getString("token_type").equals("Bearer", true))
                    Access(token, SystemClock.elapsedRealtime() + (seconds - 30) * 1000L)
                }
                access = result
                connection.value = Connection.CONNECTED
                delay(result.deadline - SystemClock.elapsedRealtime())
                if (access === result) disconnect(Connection.EXPIRED)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { connection.value = Connection.FAILED }
        }
    }

    fun disconnect(state: Connection = Connection.DISCONNECTED) {
        login = null
        access = null
        exchange?.cancel()
        exchange = null
        connection.value = if (configured) state else Connection.UNCONFIGURED
    }

    private fun fetch(request: Request): JSONObject = http.newCall(request).execute().use {
        if (!it.isSuccessful) throw TidalFailure(when (it.code) {
            401 -> "Autorização expirada. Reconecte sua conta."
            403 -> "O TIDAL não autorizou esta operação."
            429 -> "Limite de consultas atingido. Tente novamente mais tarde."
            else -> "TIDAL · HTTP ${it.code}"
        }, it.code == 401)
        JSONObject(it.body?.string() ?: throw IOException())
    }

    fun endpoint() = "https://openapi.tidal.com/v2/".toHttpUrl().newBuilder()

    // Never pass an API header to a cover, pagination link or media CDN.
    fun get(url: HttpUrl): JSONObject {
        check(url.isHttps && url.host == "openapi.tidal.com" && url.port == 443)
        val key = access ?: throw TidalFailure("Conecte sua conta TIDAL.")
        if (key.deadline <= SystemClock.elapsedRealtime()) throw TidalFailure("Reconecte sua conta TIDAL.")
        val doc = try {
            fetch(Request.Builder().url(url).header("Authorization", "Bearer ${key.token}")
                .header("Accept", "application/vnd.api+json").build())
        } catch (failure: TidalFailure) {
            if (failure.unauthorized) app.scope.launch {
                if (access === key) disconnect(Connection.EXPIRED)
            }
            throw failure
        }
        if (access !== key) throw TidalFailure("Conta desconectada.")
        return doc
    }

    override fun pages(query: String, category: Category) = TidalPages(this, query, category)

    // Invoked exclusively on Media3's loading thread in a native-licensed build.
    fun manifest(id: String): ManifestAccess {
        if (!native || !tidalId.matches(id)) throw TidalFailure("Reprodução nativa não autorizada.")
        val prefs = runBlocking { app.store.tidalAudio.first() }
        val network = app.getSystemService(ConnectivityManager::class.java)
        val wifi = network?.getNetworkCapabilities(network.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val wanted = if (wifi) prefs.wifi else prefs.mobile
        val allowed = TidalQuality.entries.take(wanted.ordinal + 1).asReversed().map { it.format } + "HEAACV1"
        val url = endpoint().addPathSegment("trackManifests").addPathSegment(id.removePrefix("tidal:"))
            .addQueryParameter("usage", "PLAYBACK").addQueryParameter("adaptive", "false")
            .addQueryParameter("manifestType", "MPEG_DASH").addQueryParameter("uriScheme", "HTTPS")
            .apply { allowed.forEach { addQueryParameter("formats", it) } }.build()
        return parseManifest(get(url), id, wanted, allowed)
    }
}

internal fun parseManifest(document: JSONObject, id: String, wanted: TidalQuality, allowed: List<String>): ManifestAccess {
    val item = document.getJSONObject("data")
    val a = item.getJSONObject("attributes")
    if (item.getString("id") != id.removePrefix("tidal:") || a.optString("trackPresentation") != "FULL" ||
        !a.isNull("previewReason") || !a.isNull("drmData")) throw TidalFailure("Faixa integral sem DRM indisponível.")
    val formats = a.getJSONArray("formats")
    val actual = (0 until formats.length()).map { formats.getString(it) }.singleOrNull()
    if (actual == null || actual !in allowed) throw TidalFailure("Formato não confirmado.")
    val uri = a.getString("uri").toHttpUrlOrNull()
    if (uri == null || !uri.isHttps || uri.username.isNotEmpty() || uri.password.isNotEmpty())
        throw TidalFailure("Manifesto inválido.")
    return ManifestAccess(uri, wanted, actual)
}
