package com.example.echomusic.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class UpdateInfo(
    val versionName: String,
    val title: String,
    val notes: String,
    val apkUrl: String,
    val sizeBytes: Long
)

object UpdateChecker {
    const val RELEASES_LATEST_URL =
        "https://api.github.com/repos/gerritishembro/SlimMusic/releases/latest"

    /** Turns "v1.1.1" or "1.1.1-beta" into [1, 1, 1]. */
    fun parseVersion(name: String): List<Int> {
        val cleaned = name.trim().removePrefix("v").removePrefix("V")
        val numeric = cleaned.takeWhile { it.isDigit() || it == '.' }
        return numeric.split('.').mapNotNull { it.toIntOrNull() }
    }

    /** True when [remote] is a newer version than [current]. */
    fun isNewer(remote: String, current: String): Boolean {
        val r = parseVersion(remote)
        val c = parseVersion(current)
        if (r.isEmpty()) return false
        val len = maxOf(r.size, c.size)
        for (i in 0 until len) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }

    /**
     * Reads a GitHub "latest release" JSON body. Returns null when the release is not newer
     * than [currentVersionName], is a draft or prerelease, or has no APK asset.
     */
    fun parseLatestRelease(json: String, currentVersionName: String): UpdateInfo? {
        val root = runCatching { Json.parseToJsonElement(json).jsonObject }.getOrNull() ?: return null
        if (root["draft"]?.jsonPrimitive?.booleanOrNull == true) return null
        if (root["prerelease"]?.jsonPrimitive?.booleanOrNull == true) return null
        val tag = root["tag_name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        if (!isNewer(tag, currentVersionName)) return null
        val assets = root["assets"]?.jsonArray ?: return null
        val apk = assets.mapNotNull { it as? JsonObject }
            .firstOrNull {
                it["name"]?.jsonPrimitive?.contentOrNull?.endsWith(".apk", ignoreCase = true) == true
            } ?: return null
        val url = apk["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return null
        val size = apk["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
        val title = root["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: tag
        val notes = root["body"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
        return UpdateInfo(
            versionName = tag.trim().removePrefix("v").removePrefix("V"),
            title = title,
            notes = notes,
            apkUrl = url,
            sizeBytes = size
        )
    }
}
