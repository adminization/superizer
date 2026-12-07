package cx.m42.superizer.updates

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Which release a build offers itself, and when it refuses — on the shapes GitHub and the publishing job produce. */
class GithubReleasesTest {
    private val source = GithubReleases("acme/app")
    private val download = source.downloadPrefix
    private val sha = "a".repeat(64)

    private fun release(tag: String, draft: Boolean = false, prerelease: Boolean = false, manifest: Boolean = true): String {
        val code = tag.substringAfterLast('-')
        val manifestAsset = if (manifest) """,{"name":"update.json","browser_download_url":"$download$tag/update.json"}""" else ""
        return """{"tag_name":"$tag","draft":$draft,"prerelease":$prerelease,"body":"notes $tag","html_url":"https://github.com/acme/app/releases/tag/$tag",
            "assets":[{"name":"app-$code.apk","browser_download_url":"$download$tag/app-$code.apk"}$manifestAsset]}"""
    }

    private fun manifest(code: Int, apk: String = "app-$code.apk", minSdk: Int = 24) =
        """{"versionCode":$code,"versionName":"1.0","apk":"$apk","sha256":"$sha","size":123,"signer":"AB:CD","minSdk":$minSdk}"""

    @Test
    fun picksTheHighestVersionCodeOfItsOwnPrefix() {
        val body = "[" + listOf(
            release("android-1041"),
            release("android-1043", draft = true),
            release("android-1044", prerelease = true),
            release("android-1045", manifest = false),
            release("ios-1077"),
            release("android-v1.0"),
            release("android-1042"),
        ).joinToString(",") + "]"
        val newest = assertNotNull(source.newestRelease(body))
        assertEquals(1042, newest.versionCode)
        assertEquals("notes android-1042", newest.notes)
    }

    @Test
    fun anotherPrefixReadsAnotherChannel() {
        val body = "[" + release("android-1042") + "," + release("beta-2000") + "]"
        assertEquals(2000, GithubReleases("acme/app", tagPrefix = "beta-").newestRelease(body)?.versionCode)
    }

    @Test
    fun ignoresAssetsOutsideTheRepositoryDownloads() {
        val body = """[{"tag_name":"android-1050","assets":[{"name":"update.json","browser_download_url":"https://evil.example/update.json"}]}]"""
        assertNull(source.newestRelease(body))
        assertNull(GithubReleases("other/app").newestRelease("[" + release("android-1042") + "]"))
    }

    @Test
    fun offersOnlyANewerFittingBuild() {
        val release = assertNotNull(source.newestRelease("[" + release("android-1042") + "]"))
        val parsed = GithubReleases.manifest(manifest(1042))
        assertEquals("abcd", parsed.signer)
        assertNotNull(source.offer(release, parsed, installedVersionCode = 1041, sdk = 34))
        assertNull(source.offer(release, parsed, installedVersionCode = 1042, sdk = 34), "same build")
        assertNull(source.offer(release, GithubReleases.manifest(manifest(1042, minSdk = 35)), 1, sdk = 34), "too old a phone")
        assertNull(source.offer(release, GithubReleases.manifest(manifest(1043)), 1, 34), "manifest of another release")
        assertNull(source.offer(release, GithubReleases.manifest(manifest(1042, apk = "other.apk")), 1, 34), "APK not attached")
    }

    @Test
    fun refusesAManifestItCannotAct() {
        assertFailsWith<IllegalArgumentException> { GithubReleases.manifest("""{"versionCode":0,"apk":"a.apk","sha256":"$sha","size":1}""") }
        assertFailsWith<IllegalArgumentException> { GithubReleases.manifest("""{"versionCode":5,"apk":"../a.apk","sha256":"$sha","size":1}""") }
        assertFailsWith<IllegalArgumentException> { GithubReleases.manifest("""{"versionCode":5,"apk":"a.apk","sha256":"xyz","size":1}""") }
        assertFailsWith<IllegalArgumentException> { GithubReleases.manifest("""{"versionCode":5,"apk":"a.apk","sha256":"$sha","size":0}""") }
    }

    @Test
    fun readsTheTagAsTheVersionCode() {
        assertEquals(1042, source.versionCode("android-1042"))
        assertNull(source.versionCode("android-v1.0"))
        assertNull(source.versionCode("android-0"))
        assertNull(source.versionCode("ios-1042"))
        assertFailsWith<IllegalArgumentException> { GithubReleases("no-slash") }
    }

    @Test
    fun everyTableSaysEverythingAndKeepsItsValues() {
        val messages = listOf(
            UpdateMessage.UpToDate, UpdateMessage.CheckFailed("zzreasonzz"), UpdateMessage.Failed("zzreasonzz"),
            UpdateMessage.AllowInstall, UpdateMessage.AllowInstallManual, UpdateMessage.OtherKey, UpdateMessage.Cancelled,
        )
        for (words in UpdateStringTables.values) {
            val said = listOf(
                words.title, words.checking, words.neverChecked, words.check, words.releases, words.hint,
                words.later, words.update, words.installing, words.cancel, words.updatedHint, words.channel,
            ) + messages.map(words::message)
            said.forEach { assertTrue(it.isNotBlank(), "${words.langTag}: blank entry") }
            for (text in listOf(words.available(1077), words.installed(1077), words.install(1077), words.promptTitle(1077),
                words.promptText(1077), words.downloading(1077), words.updated(1077))) {
                assertTrue("1077" in text, "${words.langTag}: number dropped from «$text»")
            }
            assertTrue("zzagezz" in words.lastChecked("zzagezz"), "${words.langTag}: age dropped")
            assertTrue("zzreasonzz" in words.message(UpdateMessage.Failed("zzreasonzz")))
            if (words.langTag != "ru") {
                assertTrue(said.none { line -> line.any { it in 'а'..'я' || it in 'А'..'Я' } }, "${words.langTag}: Russian leaked")
            }
        }
        assertEquals("ru", updateStringsFor("ru-RU").langTag)
        assertEquals("en", updateStringsFor("de").langTag)
    }
}
