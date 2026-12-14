package com.andrewdebug.astraly.data

import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException

class PipeDownloader(private val client: OkHttpClient) : Downloader() {
    override fun execute(request: Request): Response {
        val url = request.url().toHttpUrl()
        val media = url.host == "googlevideo.com" || url.host.endsWith(".googlevideo.com")
        val builder = okhttp3.Request.Builder().url(url)
            .method(request.httpMethod(), request.dataToSend()?.toRequestBody())
        request.headers().forEach { (name, values) ->
            if (media && (name.equals("Origin", true) || name.equals("Referer", true))) return@forEach
            values.forEach { builder.addHeader(name, it) }
        }
        builder.header("User-Agent", USER_AGENT)
        return client.newCall(builder.build()).execute().use { response ->
            if (response.code == 429) throw ReCaptchaException("Limite de consultas", request.url())
            Response(
                response.code, response.message, response.headers.toMultimap(),
                response.body?.string().orEmpty(), response.request.url.toString()
            )
        }
    }

    companion object {
        const val USER_AGENT = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}
