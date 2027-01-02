package com.droiddeck.launcher.runtime

import android.content.Context
import org.json.JSONObject

/** One bundled catalog entry (`assets/distros.json`): what the wizard offers and where it downloads. */
data class DistroEntry(
    val id: String,
    val name: String,
    val version: String,
    val kind: String,
    val recommended: Boolean,
    val catalog: String?,
    val dockerImage: String?,
    val pinnedUrl: String?,
    val pinnedSha256: String?,
    val pinnedSize: Long,
    val format: String,
    val defaultDesktop: String,
    val essentials: List<String>,
    val desktops: List<DesktopChoice>,
) {
    fun pinnedRelease(): LinuxRuntimeInstaller.Release =
        LinuxRuntimeInstaller.Release(version, pinnedUrl ?: "", pinnedSha256 ?: "", pinnedSize, id, kind, format, dockerImage)

    fun isBase(): Boolean = kind == LinuxRuntimeInstaller.KIND_BASE || kind == LinuxRuntimeInstaller.KIND_DOCKER
}

data class DesktopChoice(
    val id: String,
    val name: String,
    val kind: String,
    val apt: String?,
    val launch: String?,
)

object DistroCatalog {
    fun load(context: Context): List<DistroEntry> {
        val body = context.assets.open("distros.json").bufferedReader().use { it.readText() }
        return parse(body)
    }

    fun parse(body: String): List<DistroEntry> {
        val distros = JSONObject(body).optJSONArray("distros") ?: return emptyList()
        return (0 until distros.length()).mapNotNull { i ->
            val node = distros.optJSONObject(i) ?: return@mapNotNull null
            val pinned = node.optJSONObject("pinned")
            val desktops = node.optJSONArray("desktops")
            val choices = mutableListOf<DesktopChoice>()
            if (desktops != null) {
                for (j in 0 until desktops.length()) {
                    val desktop = desktops.optJSONObject(j) ?: continue
                    choices += DesktopChoice(
                        id = desktop.optString("id"),
                        name = desktop.optString("name"),
                        kind = desktop.optString("kind", "apt"),
                        apt = desktop.optString("apt").takeIf { it.isNotEmpty() },
                        launch = desktop.optString("launch").takeIf { it.isNotEmpty() },
                    )
                }
            }
            val essentialsNode = node.optJSONArray("essentials")
            val essentials = if (essentialsNode == null) emptyList()
                else (0 until essentialsNode.length()).mapNotNull { essentialsNode.optString(it).takeIf { s -> s.isNotEmpty() } }
            DistroEntry(
                id = node.optString("id"),
                name = node.optString("name"),
                version = node.optString("version"),
                kind = node.optString("kind", LinuxRuntimeInstaller.KIND_IMAGE),
                recommended = node.optBoolean("recommended"),
                catalog = node.optString("catalog").takeIf { it.isNotEmpty() },
                dockerImage = node.optString("image").takeIf { it.isNotEmpty() },
                pinnedUrl = pinned?.optString("url")?.takeIf { it.isNotEmpty() } ?: node.optString("url").takeIf { it.isNotEmpty() },
                pinnedSha256 = pinned?.optString("sha256")?.takeIf { it.isNotEmpty() }
                    ?: node.optString("sha256").takeIf { it.isNotEmpty() },
                pinnedSize = (pinned?.optLong("size") ?: 0L).takeIf { it > 0 } ?: node.optLong("size"),
                format = node.optString("format", "zst"),
                defaultDesktop = node.optString("defaultDesktop", "none"),
                essentials = essentials,
                desktops = choices,
            ).takeIf { it.id.isNotEmpty() && it.name.isNotEmpty() }
        }
    }
}
