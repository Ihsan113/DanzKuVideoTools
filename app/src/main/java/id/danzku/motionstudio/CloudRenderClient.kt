package id.danzku.motionstudio

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object CloudRenderClient {
    fun dispatch(
        token: String,
        html: String,
        width: Int,
        height: Int,
        fps: Int,
        duration: Int,
        bitrate: Int
    ) {
        require(token.isNotBlank()) { "GitHub token kosong" }
        require(html.toByteArray(Charsets.UTF_8).size <= 55_000) { "HTML melebihi batas 55 KB" }
        require(width >= 320 && height >= 320 && width % 2 == 0 && height % 2 == 0) { "Ukuran video tidak valid" }
        require(fps in 1..60) { "FPS harus 1–60" }
        require(duration in 1..30) { "Durasi harus 1–30 detik" }
        require(bitrate in 500_000..100_000_000) { "Bitrate harus 0,5–100 Mbps" }

        val body = JSONObject()
            .put("ref", "main")
            .put("inputs", JSONObject()
                .put("source_html", html)
                .put("width", width.toString())
                .put("height", height.toString())
                .put("fps", fps.toString())
                .put("duration", duration.toString())
                .put("bitrate", (bitrate / 1_000_000).toString())
            )

        val connection = URL("https://api.github.com/repos/Ihsan113/DanzKuVideoTools/actions/workflows/cloud-render.yml/dispatches")
            .openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20_000
            connection.readTimeout = 20_000
            connection.doOutput = true
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("Authorization", "Bearer " + token)
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            connection.setRequestProperty("User-Agent", "DanzKu-Motion-Studio-Android")
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code != 204) {
                val detail = try {
                    (if (code >= 400) connection.errorStream else connection.inputStream)
                        ?.bufferedReader()?.use { it.readText() } ?: ""
                } catch (_: Throwable) { "" }
                val message = when (code) {
                    401, 403 -> "Token tidak valid atau tidak memiliki izin Actions: Read and write."
                    404 -> "Workflow belum tersedia di branch main atau repository tidak dapat diakses."
                    else -> "GitHub API HTTP " + code + if (detail.isNotBlank()) ": " + detail.take(240) else ""
                }
                throw IllegalStateException(message)
            }
        } finally {
            connection.disconnect()
        }
    }
}
