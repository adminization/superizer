package cx.m42.superizer.updates

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/**
 * Where a host's builds are published, and the pure half of deciding whether one is worth offering:
 * no platform types, so it is tested on desktop.
 *
 * The contract with the publishing side (a CI job, see 05 §Updates):
 * - a GitHub release tagged `<tagPrefix><versionCode>` — `android-1042`; the number is the
 *   `versionCode`, so it is the one thing both sides compare;
 * - two assets on it: the APK and [MANIFEST_ASSET] ([UpdateManifest]), written from the APK itself.
 *
 * The release list is filtered by prefix rather than trusting «latest release»: a repository that
 * also publishes an iOS or a server release would otherwise point the phone at the wrong one.
 * Assets are accepted only from this repository's own download URLs.
 *
 * The repository has to be public: the app reads the releases API without a token.
 */
public class GithubReleases(
    /** `owner/name`. */
    public val repository: String,
    public val tagPrefix: String = "android-",
) {
    init {
        require(repository.count { it == '/' } == 1 && repository.none { it.isWhitespace() }) { "repository must be owner/name" }
        require(tagPrefix.isNotBlank()) { "tagPrefix must not be blank" }
    }

    public val releasesUrl: String get() = "https://api.github.com/repos/$repository/releases?per_page=30"
    public val releasesPage: String get() = "https://github.com/$repository/releases"
    public val downloadPrefix: String get() = "https://github.com/$repository/releases/download/"

    /** `android-1042` → 1042; anything else (another prefix, `android-v1.0`, zero) → null. */
    public fun versionCode(tag: String): Int? {
        if (!tag.startsWith(tagPrefix)) return null
        return tag.removePrefix(tagPrefix).toIntOrNull()?.takeIf { it > 0 }
    }

    /** Newest published (not draft, not prerelease) release of ours that carries a manifest. */
    public fun newestRelease(body: String): Release? =
        ((json.parseToJsonElement(body) as? JsonArray) ?: JsonArray(emptyList()))
            .mapNotNull { it as? JsonObject }
            .filter { it.bool("draft") != true && it.bool("prerelease") != true }
            .mapNotNull(::release)
            .maxByOrNull { it.versionCode }

    private fun release(item: JsonObject): Release? {
        val tag = item.string("tag_name") ?: return null
        val code = versionCode(tag) ?: return null
        val assets = ((item["assets"] as? JsonArray) ?: JsonArray(emptyList()))
            .mapNotNull { it as? JsonObject }
            .mapNotNull { asset ->
                val name = asset.string("name").orEmpty()
                val url = asset.string("browser_download_url").orEmpty()
                if (name.isBlank() || !url.startsWith(downloadPrefix)) null else name to url
            }.toMap()
        val manifest = assets[MANIFEST_ASSET] ?: return null
        return Release(
            tag = tag,
            versionCode = code,
            manifestUrl = manifest,
            assets = assets,
            notes = item.string("body").orEmpty().trim(),
            pageUrl = item.string("html_url").orEmpty(),
        )
    }

    /**
     * The update to offer, or null when the installed build is current or the release does not fit.
     * The manifest must describe the very release it was found in (a manifest copied into another
     * release would otherwise point the app at a different APK), and the APK must be one of its assets.
     */
    public fun offer(release: Release, manifest: UpdateManifest, installedVersionCode: Int, sdk: Int): AvailableUpdate? {
        if (manifest.versionCode <= installedVersionCode) return null
        if (manifest.versionCode != release.versionCode) return null
        if (sdk < manifest.minSdk) return null
        val apkUrl = release.assets[manifest.apk] ?: return null
        return AvailableUpdate(release, manifest, apkUrl)
    }

    public companion object {
        public const val MANIFEST_ASSET: String = "update.json"

        private val json = Json { ignoreUnknownKeys = true }

        /** Throws [IllegalArgumentException] for a manifest the app must not act on. */
        public fun manifest(body: String): UpdateManifest {
            val item = json.parseToJsonElement(body).jsonObject
            val manifest = UpdateManifest(
                versionCode = (item["versionCode"] as? JsonPrimitive)?.intOrNull ?: 0,
                versionName = item.string("versionName").orEmpty(),
                apk = item.string("apk").orEmpty(),
                sha256 = item.string("sha256").orEmpty().lowercase(),
                size = (item["size"] as? JsonPrimitive)?.longOrNull ?: 0,
                signer = item.string("signer").orEmpty().lowercase().replace(":", ""),
                minSdk = (item["minSdk"] as? JsonPrimitive)?.intOrNull ?: 1,
            )
            require(manifest.versionCode > 0) { "update.json has no versionCode" }
            require(manifest.apk.endsWith(".apk") && '/' !in manifest.apk && '\\' !in manifest.apk) { "update.json names no APK" }
            require(isSha256(manifest.sha256)) { "update.json has no valid sha256" }
            require(manifest.size > 0) { "update.json has no size" }
            return manifest
        }

        public fun isSha256(value: String): Boolean = value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' }

        public fun hex(bytes: ByteArray): String = bytes.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

        private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
    }
}

public data class Release(
    val tag: String,
    val versionCode: Int,
    val manifestUrl: String,
    /** Asset name → download URL; only URLs under [GithubReleases.downloadPrefix]. */
    val assets: Map<String, String>,
    val notes: String,
    val pageUrl: String,
)

/** `update.json`, as the publishing job writes it from the APK. */
public data class UpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val apk: String,
    /** Lowercase hex. */
    val sha256: String,
    val size: Long,
    /** SHA-256 of the signing certificate, lowercase hex without colons; blank = not stated. */
    val signer: String,
    val minSdk: Int,
)

public data class AvailableUpdate(val release: Release, val manifest: UpdateManifest, val apkUrl: String) {
    val versionCode: Int get() = manifest.versionCode
}
