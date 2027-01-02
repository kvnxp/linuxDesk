package com.droiddeck.launcher.runtime

import android.content.Context
import com.droiddeck.launcher.core.Hashes
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/** Downloads an official Docker Hub image's layers for [ARCH] through the registry HTTP API. */
object DockerRegistry {
    const val ARCH = "arm64"
    private const val TOKEN_URL = "https://auth.docker.io/token"
    private const val REGISTRY = "https://registry-1.docker.io/v2/"
    private val ACCEPTS = arrayOf(
        "application/vnd.oci.image.index.v1+json",
        "application/vnd.docker.distribution.manifest.list.v2+json",
        "application/vnd.oci.image.manifest.v1+json",
        "application/vnd.docker.distribution.manifest.v2+json",
    ).joinToString(", ")

    data class Layer(val digest: String, val size: Long)

    /** `library/debian:trixie` -> repository `library/debian`, reference `trixie`. */
    fun splitReference(image: String): Pair<String, String> {
        val repo = image.substringBefore(":")
        val ref = image.substringAfter(":", "latest")
        return (if (repo.contains("/")) repo else "library/$repo") to ref
    }

    fun pickArchDigest(indexJson: String, arch: String = ARCH): String? {
        val manifests = JSONObject(indexJson).optJSONArray("manifests") ?: return null
        for (i in 0 until manifests.length()) {
            val platform = manifests.optJSONObject(i)?.optJSONObject("platform") ?: continue
            if (platform.optString("architecture") == arch) {
                return manifests.optJSONObject(i)?.optString("digest")?.takeIf { it.isNotEmpty() }
            }
        }
        return null
    }

    fun parseLayers(manifestJson: String): List<Layer> {
        val layers = JSONObject(manifestJson).optJSONArray("layers") ?: return emptyList()
        return (0 until layers.length()).mapNotNull { i ->
            val layer = layers.optJSONObject(i) ?: return@mapNotNull null
            val digest = layer.optString("digest")
            if (digest.isEmpty()) null else Layer(digest, layer.optLong("size"))
        }
    }

    fun totalSize(layers: List<Layer>): Long = layers.sumOf { it.size }

    private fun token(repo: String): String {
        val url = "$TOKEN_URL?service=registry.docker.io&scope=repository:$repo:pull"
        val body = request(url, null)
        return JSONObject(body).optString("token").takeIf { it.isNotEmpty() }
            ?: throw IOException("registry token missing")
    }

    private fun request(url: String, bearer: String?): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.setRequestProperty("Accept", ACCEPTS)
        if (bearer != null) conn.setRequestProperty("Authorization", "Bearer $bearer")
        conn.connectTimeout = 30_000
        conn.readTimeout = 120_000
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }
        conn.disconnect()
        if (code !in 200..299) throw IOException("registry HTTP $code for $url")
        return body ?: throw IOException("empty registry response for $url")
    }

    /** Resolves the arm64 layer list for [image] (`library/debian:trixie`). */
    fun resolve(image: String): List<Layer> {
        val (repo, ref) = splitReference(image)
        val token = token(repo)
        val index = request("$REGISTRY$repo/manifests/$ref", token)
        val manifestJson = if (index.contains("\"manifests\"")) {
            val digest = pickArchDigest(index) ?: throw IOException("no $ARCH manifest for $image")
            request("$REGISTRY$repo/manifests/$digest", token)
        } else index
        val layers = parseLayers(manifestJson)
        if (layers.isEmpty()) throw IOException("no layers for $image")
        return layers
    }

    fun layerFile(dir: File, digest: String): File = File(dir, digest.removePrefix("sha256:") + ".tar.gz")

    /**
     * Downloads every layer blob into [dir] (reusing verified files), reporting the overall
     * fraction. Blob digests are the SHA-256 of the blob, so a cached file is checked by name+hash.
     */
    fun downloadLayers(context: Context, image: String, dir: File, onFraction: java.util.function.Consumer<Float>): List<File> {
        dir.mkdirs()
        val (repo, _) = splitReference(image)
        val token = token(repo)
        val layers = resolve(image)
        val total = totalSize(layers).coerceAtLeast(1L)
        var done = 0L
        val files = mutableListOf<File>()
        for (layer in layers) {
            val target = layerFile(dir, layer.digest)
            val want = layer.digest.removePrefix("sha256:")
            if (!target.isFile || target.length() != layer.size || !Hashes.sha256(target).equals(want, true)) {
                downloadBlob(repo, layer, target, token) { part ->
                    onFraction.accept(((done + part).toFloat() / total).coerceIn(0f, 1f))
                }
                if (!Hashes.sha256(target).equals(want, true)) {
                    target.delete()
                    throw IOException("layer ${layer.digest} checksum mismatch")
                }
            }
            done += layer.size
            files += target
        }
        onFraction.accept(1f)
        return files
    }

    private fun downloadBlob(repo: String, layer: Layer, target: File, token: String, onPart: (Long) -> Unit) {
        val url = "$REGISTRY$repo/blobs/${layer.digest}"
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.setRequestProperty("Authorization", "Bearer $token")
        conn.connectTimeout = 30_000
        conn.readTimeout = 300_000
        val code = conn.responseCode
        if (code !in 200..299) {
            conn.disconnect()
            throw IOException("layer download HTTP $code")
        }
        val part = File(target.parentFile, target.name + ".part")
        var copied = 0L
        conn.inputStream.use { input ->
            part.outputStream().use { out ->
                val buffer = ByteArray(1 shl 16)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    copied += read
                    onPart(copied)
                }
            }
        }
        conn.disconnect()
        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
    }
}
