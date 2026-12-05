package cx.m42.superizer.host.storage

import cx.m42.superizer.app.AppId
import cx.m42.superizer.event.SuperizerEvent
import cx.m42.superizer.registry.SessionSnapshot
import cx.m42.superizer.registry.SnapshotStore
import cx.m42.superizer.runtime.StorageService
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * One app's slice of the host's key/value store.
 *
 * The prefix is the whole of the isolation in Tier 0 (11): an app sees plain keys, two apps cannot
 * collide, and "erase this app" is a prefix scan (D35). Real boundaries need a process boundary,
 * which is what a bridge would bring (10); this is what is honest without one.
 */
public class PrefsStorageService(private val appId: AppId) : StorageService {

    private val prefix = prefixOf(appId)

    override suspend fun get(key: String): String? = SafePrefs.get(prefix + key)

    override suspend fun set(key: String, value: String) {
        SafePrefs.put(prefix + key, value)
    }

    override suspend fun remove(key: String) {
        SafePrefs.remove(prefix + key)
    }

    override suspend fun keys(): Set<String> =
        SafePrefs.keys().filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }.toSet()

    public companion object {
        public fun prefixOf(appId: AppId): String = "app.${appId.value}."

        /** D35: everything this app ever stored, gone. Used by reset, never by disable. */
        public fun erase(appId: AppId) {
            val prefix = prefixOf(appId)
            SafePrefs.keys().filter { it.startsWith(prefix) }.forEach { SafePrefs.remove(it) }
        }
    }
}

/** The host's own keys, in a namespace no app's prefix can reach. */
public object HostKeys {
    public const val LANGUAGE: String = "host.language"
    public const val HAPTICS: String = "host.haptics"
    public const val THEME: String = "host.theme"
    public const val ACCENT: String = "host.accent"
    public const val UNLOCKED: String = "host.unlocked"
    public const val HOME: String = "host.home"

    /** The public apps opened last, newest first (the "Recent" row on Home). Not backed up. */
    public const val RECENT: String = "host.recent"
    public const val SESSION: String = "host.session"

    /** The ways back: for each app another opened, the opener's config and state then. Not backed up. */
    public const val OPENERS: String = "host.openers"
    public const val TOPICS: String = "host.push.topics"

    /** Push apps the person has started using (push-opt-in, D418). Rebuilt on restore, never carried. */
    public const val PUSH_USED: String = "host.push.used"

    /** This device's row on the push server: `d_…`, the sealed `ds_…`, what was last sent (D422). */
    public const val PUSH_DEVICE: String = "host.push.device"
    public const val LOCK: String = "host.lock"

    /** A constant the host sealed with its vault on first run; opening it is the heartbeat (06 §2). */
    public const val HEARTBEAT: String = "host.heartbeat"

    /** The last self-test's result, as JSON (06 §3). */
    public const val SELF_TEST: String = "host.selftest"

    /** When the last backup was made, epoch milliseconds (05 §3.1). */
    public const val BACKUP_AT: String = "host.backup.at"

    /** What a backup carries of the host itself: the person's choices, not the machinery (05 §3.3). */
    public val BACKED_UP: List<String> = listOf(LANGUAGE, HAPTICS, UNLOCKED, HOME, LOCK)
}

/**
 * Which hidden apps this device has unlocked (D8).
 *
 * Stored rather than derived, because an activation is a one-time event and the app has to stay
 * visible afterwards. Observable, because All Apps and the drawer both filter on it.
 */
public class UnlockStore(
    private val events: MutableSharedFlow<SuperizerEvent>? = null,
    private val json: Json = Json,
) {
    private val _unlocked = MutableStateFlow(load())
    public val unlocked: StateFlow<Set<AppId>> get() = _unlocked.asStateFlow()

    public fun unlock(id: AppId) {
        if (id in _unlocked.value) return
        _unlocked.value = _unlocked.value + id
        persist()
        events?.tryEmit(SuperizerEvent.Unlocked(id))
    }

    public fun lock(id: AppId) {
        if (id !in _unlocked.value) return
        _unlocked.value = _unlocked.value - id
        persist()
        events?.tryEmit(SuperizerEvent.Locked(id))
    }

    private fun load(): Set<AppId> {
        val raw = SafePrefs.get(HostKeys.UNLOCKED) ?: return emptySet()
        return runCatching {
            json.decodeFromString(ListSerializer(String.serializer()), raw)
                .mapNotNull { AppId.parseOrNull(it) }
                .toSet()
        }.getOrDefault(emptySet())
    }

    private fun persist() {
        SafePrefs.put(
            HostKeys.UNLOCKED,
            json.encodeToString(ListSerializer(String.serializer()), _unlocked.value.map { it.value }),
        )
    }
}

/**
 * Which apps the user keeps on Home, in the order they were added (D48).
 *
 * Absent means a first run and the host's [defaults] apply; present-but-empty means the user took
 * everything off, which is a choice to keep. Ids are stored as written and filtered by the shell
 * against what is registered and unlocked *now*, so an app a build dropped and a later build
 * brought back lands where the user had put it.
 */
public class HomeStore(
    private val defaults: List<AppId>,
    private val events: MutableSharedFlow<SuperizerEvent>? = null,
    private val json: Json = Json,
) {
    private val _home = MutableStateFlow(load())
    public val home: StateFlow<List<AppId>> get() = _home.asStateFlow()

    public fun add(id: AppId) {
        if (id in _home.value) return
        _home.value = _home.value + id
        persist()
        events?.tryEmit(SuperizerEvent.AddedToHome(id))
    }

    public fun remove(id: AppId) {
        if (id !in _home.value) return
        _home.value = _home.value - id
        persist()
        events?.tryEmit(SuperizerEvent.RemovedFromHome(id))
    }

    private fun load(): List<AppId> {
        val raw = SafePrefs.get(HostKeys.HOME) ?: return defaults.distinct()
        return runCatching {
            json.decodeFromString(ListSerializer(String.serializer()), raw)
                .mapNotNull { AppId.parseOrNull(it) }
                .distinct()
        }.getOrDefault(defaults.distinct())
    }

    private fun persist() {
        SafePrefs.put(
            HostKeys.HOME,
            json.encodeToString(ListSerializer(String.serializer()), _home.value.map { it.value }),
        )
    }
}

/**
 * The public apps opened last, newest first: the "Recent" row on Home.
 *
 * Only what may be seen over a shoulder goes in — the host filters out hidden, secret and
 * protected apps before [touch] — and an app opened again moves to the front rather than
 * appearing twice. Kept to [limit] ids; the shell draws fewer.
 */
public class RecentStore(
    private val limit: Int = LIMIT,
    private val json: Json = Json,
) {
    private val _recent = MutableStateFlow(load())
    public val recent: StateFlow<List<AppId>> get() = _recent.asStateFlow()

    public fun touch(id: AppId) {
        if (_recent.value.firstOrNull() == id) return
        _recent.value = (listOf(id) + (_recent.value - id)).take(limit)
        persist()
    }

    public fun forget(id: AppId) {
        if (id !in _recent.value) return
        _recent.value = _recent.value - id
        persist()
    }

    private fun load(): List<AppId> {
        val raw = SafePrefs.get(HostKeys.RECENT) ?: return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(String.serializer()), raw)
                .mapNotNull { AppId.parseOrNull(it) }
                .distinct()
                .take(limit)
        }.getOrDefault(emptyList())
    }

    private fun persist() {
        SafePrefs.put(
            HostKeys.RECENT,
            json.encodeToString(ListSerializer(String.serializer()), _recent.value.map { it.value }),
        )
    }

    public companion object {
        public const val LIMIT: Int = 8
    }
}

/**
 * Where the open app's snapshot lives between processes (D16). One key, because there is one
 * session (D4) — a stack would make this a list and nothing else about it would change.
 */
public class PrefsSnapshotStore(private val json: Json = Json) : SnapshotStore {

    override suspend fun save(snapshot: SessionSnapshot) {
        runCatching { SafePrefs.put(HostKeys.SESSION, json.encodeToString(SessionSnapshot.serializer(), snapshot)) }
    }

    override suspend fun load(): SessionSnapshot? {
        val raw = SafePrefs.get(HostKeys.SESSION) ?: return null
        // A snapshot written by an older build may no longer parse. That is not an error worth
        // showing anyone: it means the same thing as having no snapshot.
        return runCatching { json.decodeFromString(SessionSnapshot.serializer(), raw) }.getOrNull()
    }

    override suspend fun clear() {
        SafePrefs.remove(HostKeys.SESSION)
    }
}

/**
 * The ways back (`Superizer.returnFrom`): for each app opened by another through
 * `navigation.openApp`, what reopening the opener needs. Kept in prefs, so a restored app still
 * finds its way back after a process death. Entries are taken once.
 */
public class OpenerStore(private val json: Json = Json) {
    private val serializer = kotlinx.serialization.builtins.MapSerializer(String.serializer(), SessionSnapshot.serializer())
    private var entries: Map<String, SessionSnapshot> = load()

    public fun put(opened: AppId, opener: SessionSnapshot) {
        entries = entries + (opened.value to opener)
        persist()
    }

    public fun peek(opened: AppId): SessionSnapshot? = entries[opened.value]

    public fun take(opened: AppId): SessionSnapshot? {
        val entry = entries[opened.value] ?: return null
        entries = entries - opened.value
        persist()
        return entry
    }

    public fun clear() {
        if (entries.isEmpty()) return
        entries = emptyMap()
        persist()
    }

    private fun load(): Map<String, SessionSnapshot> {
        val raw = SafePrefs.get(HostKeys.OPENERS) ?: return emptyMap()
        return runCatching { json.decodeFromString(serializer, raw) }.getOrDefault(emptyMap())
    }

    private fun persist() {
        if (entries.isEmpty()) SafePrefs.remove(HostKeys.OPENERS)
        else runCatching { SafePrefs.put(HostKeys.OPENERS, json.encodeToString(serializer, entries)) }
    }
}
