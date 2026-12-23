package to.wim.planner.data.repo

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount
import to.wim.planner.data.auth.TokenFile
import to.wim.planner.data.auth.TokenStore
import to.wim.planner.data.model.OutboxStorage
import to.wim.planner.data.model.PlannerJson
import java.io.File
import java.util.concurrent.Executors

/**
 * Names of the stored files. Only [SETTINGS] goes into Android's backup and phone-to-phone
 * transfer (`res/xml/data_extraction_rules.xml`, `res/xml/backup_rules.xml`, checked by
 * `BackupRulesTest`).
 */
object DataFiles {
    /** The synced settings document and its sync state (DataStore). Backed up. */
    const val SETTINGS = "planner_settings"

    /** Device-only state: view, date, the planning document, remembered choices (DataStore). Never backed up. */
    const val DEVICE = "planner_device"

    /** Sign-ins: tokens (EncryptedSharedPreferences). Never leaves this phone. */
    const val TOKENS = "planner_tokens"

    /** Last loaded calendars, events, tasks and time entries, for offline reading. Never backed up. */
    const val CACHE = "planner_cache.json"

    /** Last loaded routines and their log (Notion), for offline reading. Never backed up. */
    const val ROUTINES = "planner_routines.json"

    /** Writes made offline, waiting to be sent (data/model/Outbox.kt). Never backed up. */
    const val OUTBOX = "planner_outbox.json"

    /** The main Google account's name and photo for the account button ([ProfileStore]). Never backed up. */
    const val PROFILE = "planner_profile.json"
    const val PROFILE_PHOTO = "planner_profile_photo"

    fun dataStorePath(name: String) = "datastore/$name.preferences_pb"
}

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = DataFiles.SETTINGS)
private val Context.deviceStore: DataStore<Preferences> by preferencesDataStore(name = DataFiles.DEVICE)

/** A [SyncStateStore] in a DataStore file under three keys. */
class DataStoreSyncState(private val store: DataStore<Preferences>, prefix: String) : SyncStateStore {
    private val localKey = stringPreferencesKey("${prefix}_local")
    private val baseKey = stringPreferencesKey("${prefix}_base")
    private val atKey = longPreferencesKey("${prefix}_base_updated_at")
    private val ownerKey = stringPreferencesKey("${prefix}_owner")
    private val goneKey = longPreferencesKey("${prefix}_gone")
    private val lostKey = stringPreferencesKey("${prefix}_lost")

    override suspend fun load(): SyncState {
        val p = store.data.first()
        return SyncState(
            local = p[localKey]?.let(::parse) ?: JsonObject(emptyMap()),
            base = p[baseKey]?.let(::parse),
            baseUpdatedAt = p[atKey] ?: 0,
            owner = p[ownerKey],
            gone = p[goneKey],
            lost = p[lostKey]?.let { text -> runCatching { (PlannerJson.parseToJsonElement(text) as JsonArray).map { it as JsonObject } }.getOrNull() }.orEmpty(),
        )
    }

    override suspend fun save(state: SyncState) {
        store.edit { p ->
            p[localKey] = state.local.toString()
            if (state.base != null) p[baseKey] = state.base.toString() else p.remove(baseKey)
            p[atKey] = state.baseUpdatedAt
            if (state.owner != null) p[ownerKey] = state.owner else p.remove(ownerKey)
            if (state.gone != null) p[goneKey] = state.gone else p.remove(goneKey)
            if (state.lost.isNotEmpty()) p[lostKey] = JsonArray(state.lost).toString() else p.remove(lostKey)
        }
    }

    private fun parse(text: String): JsonObject? = runCatching { PlannerJson.parseToJsonElement(text) as? JsonObject }.getOrNull()

    companion object {
        fun settings(context: Context) = DataStoreSyncState(context.settingsStore, "settings")

        fun planning(context: Context) = DataStoreSyncState(context.deviceStore, "planning")
    }
}

/** Small device-only values (current view and date, remembered opdracht per task, ...). */
class DevicePrefs(private val context: Context) {
    suspend fun get(key: String): String? = context.deviceStore.data.first()[stringPreferencesKey(key)]

    /** Every value, each time one changes (the Taken widget follows Taken's filters). */
    val values: Flow<Map<String, String>>
        get() = context.deviceStore.data.map { p -> p.asMap().entries.mapNotNull { (k, v) -> (v as? String)?.let { k.name to it } }.toMap() }

    suspend fun set(key: String, value: String?) {
        context.deviceStore.edit { p -> if (value == null) p.remove(stringPreferencesKey(key)) else p[stringPreferencesKey(key)] = value }
    }

    /** Removes what points into the account that signs out ([DeviceKeys.accountBound]). */
    suspend fun clearAccountKeys() {
        context.deviceStore.edit { p -> p.asMap().keys.map { it.name }.filter(DeviceKeys::accountBound).forEach { p.remove(stringPreferencesKey(it)) } }
    }
}

/** The offline cache: one JSON file in the no-backup folder ([DataFiles.CACHE], or [name]). */
class CacheFile(private val file: File) {
    constructor(context: Context, name: String = DataFiles.CACHE) : this(File(context.noBackupFilesDir, name))

    suspend fun read(): String? = withContext(Dispatchers.IO) { runCatching { file.readText() }.getOrNull() }

    // One write at a time: two at once shared the .tmp file and could leave half a file, which
    // the next start could not read (empty widgets until the next load).
    private val lock = kotlinx.coroutines.sync.Mutex()

    suspend fun write(text: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            runCatching {
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(text)
                tmp.renameTo(file)
            }
        }
        Unit
    }
}

/**
 * The offline queue: one JSON file in the no-backup folder. Read once at start; written in the
 * background in order (the last state wins), so a write never waits for the disk.
 */
class OutboxFile(context: Context) : OutboxStorage {
    private val file = File(context.noBackupFilesDir, DataFiles.OUTBOX)
    private val writer = Executors.newSingleThreadExecutor()

    override fun load(): String? = runCatching { file.readText() }.getOrNull()

    override fun save(text: String?) {
        writer.execute {
            runCatching {
                if (text == null) {
                    file.delete()
                } else {
                    val tmp = File(file.parentFile, file.name + ".tmp")
                    tmp.writeText(text)
                    tmp.renameTo(file)
                }
            }
        }
    }
}

/**
 * Sign-ins in EncryptedSharedPreferences (key in the Android keystore). A file that can never be
 * read again (restored from another phone, or its key is lost) is started over. When the keystore
 * fails for another reason the file stays as it is, and this run keeps tokens in memory only
 * rather than writing them unencrypted: [open] is false then, and nobody may take that for
 * "signed out" ([TokenFile]).
 */
class EncryptedTokenStore(private val context: Context) : TokenStore {
    /** What is kept while the file can't be opened. Before [prefs], which reads it. */
    private val memory = java.util.concurrent.ConcurrentHashMap<String, String>()

    /**
     * Set when a sign-in or sign-out could only be kept in memory: the file then holds who was signed
     * in before, and the next start may not bring that back (a sign-out undone, or another account
     * with this one's data). Says [IN] after a sign-in, which that start then knows was lost ([lost]).
     * Not backed up, like the file it is about.
     */
    private val stale = File(context.noBackupFilesDir, "planner_tokens.stale")

    /** Holds [lost] over restarts: Android may stop the app before the user signs in again or the server answered. */
    private val missing = File(context.noBackupFilesDir, "planner_tokens.lost")

    @Volatile
    override var lost = missing.exists()
        private set(value) {
            field = value
            runCatching { if (value) missing.createNewFile() else missing.delete() }
        }

    override fun settled() {
        if (lost) lost = false
    }

    @Volatile private var prefs: SharedPreferences? = openOrNull()

    override val open: Boolean get() = prefs != null

    @Synchronized
    override fun reopen(): Boolean {
        // Something was already kept in memory instead: the file is out of date ([stale]).
        if (prefs == null && !stale.exists()) runCatching { create() }.getOrNull()?.let(::use)
        return open
    }

    @Synchronized
    override fun startOver() {
        if (prefs != null) return
        runCatching { context.deleteSharedPreferences(DataFiles.TOKENS) }
        val fresh = runCatching { create() }.getOrNull() ?: return
        use(fresh)
        // The new file knows only the new sign-in: the other accounts come from the server.
        lost = true
        runCatching { stale.delete() }
    }

    /** From now on [file], with what was kept in memory until here. */
    private fun use(file: SharedPreferences) {
        file.edit { memory.forEach { (k, v) -> putString(k, v) } }
        prefs = file
        memory.clear()
    }

    private fun openOrNull(): SharedPreferences? {
        var tries = 0
        var deleted = false
        if (stale.exists()) {
            deleted = true
            lost = runCatching { stale.readText() }.getOrNull() == IN
            runCatching { context.deleteSharedPreferences(DataFiles.TOKENS) }
            runCatching { stale.delete() }
        }
        while (true) {
            try {
                return create()
            } catch (e: Throwable) {
                tries++
                when (TokenFile.afterFailure(e, tries, deleted)) {
                    TokenFile.Step.DELETE -> {
                        deleted = true
                        runCatching { context.deleteSharedPreferences(DataFiles.TOKENS) }
                    }
                    TokenFile.Step.RETRY -> Unit
                    TokenFile.Step.MEMORY -> return null
                }
            }
        }
    }

    private fun create(): SharedPreferences {
        val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        return EncryptedSharedPreferences.create(
            context,
            DataFiles.TOKENS,
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private fun read(key: String): String? = prefs?.getString(key, null) ?: memory[key]

    private fun write(key: String, value: String?) {
        val file = prefs
        if (file != null) file.edit { if (value == null) remove(key) else putString(key, value) }
        else if (value == null) memory.remove(key) else memory[key] = value
    }

    /** The default account keeps the key it always had (`google_…`, `notion_…`); the others add their id. */
    private fun prefix(service: Service, acct: String) =
        if (acct == Accounts.defaultAcct(service)) service.id else "${service.id}:$acct"

    override fun load(service: Service, acct: String): StoredAccount? {
        val p = prefix(service, acct)
        val access = read("${p}_access") ?: return null
        return StoredAccount(
            accessToken = access,
            refreshToken = read("${p}_refresh"),
            expiresAt = read("${p}_expires")?.toLongOrNull(),
            label = read("${p}_label"),
            expired = read("${p}_expired") == "1",
            server = read("${p}_server") == "1",
        )
    }

    override fun save(service: Service, acct: String, account: StoredAccount?) {
        val p = prefix(service, acct)
        write("${p}_access", account?.accessToken)
        write("${p}_refresh", account?.refreshToken)
        write("${p}_expires", account?.expiresAt?.toString())
        write("${p}_label", account?.label)
        write("${p}_expired", if (account?.expired == true) "1" else null)
        write("${p}_server", if (account?.server == true) "1" else null)
        if (acct != Accounts.defaultAcct(service)) {
            val others = listed(service)
            val next = if (account == null) others - acct else if (acct in others) others else others + acct
            if (next != others) write("${service.id}_accts", next.joinToString(",").ifEmpty { null })
        }
        if (account == null && service == Service.GOOGLE && acct == Accounts.MAIN) settled()
        if (prefs == null) runCatching { stale.writeText(if (load(Service.GOOGLE, Accounts.MAIN) != null) IN else "") }
    }

    private fun listed(service: Service): List<String> =
        read("${service.id}_accts")?.split(',')?.filter { Accounts.isAcct(it) }.orEmpty()

    override fun accts(service: Service): List<String> {
        val first = Accounts.defaultAcct(service)
        return listOfNotNull(first.takeIf { read("${service.id}_access") != null }) + listed(service).filter { it != first }
    }

    override fun loadVerifier(service: Service): String? = read("${service.id}_verifier")

    override fun saveVerifier(service: Service, verifier: String?) = write("${service.id}_verifier", verifier)

    override fun loadUnlinks(service: Service): Set<String> {
        // Before several accounts: "1" meant account 0.
        val raw = read("${service.id}_unlink") ?: return emptySet()
        return if (raw == "1") setOf(Accounts.FIRST) else raw.split(',').filter { Accounts.isAcct(it) }.toSet()
    }

    override fun saveUnlinks(service: Service, accts: Set<String>) =
        write("${service.id}_unlink", accts.joinToString(",").ifEmpty { null })

    private companion object {
        const val IN = "in"
    }
}

/** [ProfileFiles] in the no-backup folder: the name and address as JSON, the photo as it came. */
class ProfileFileStore(context: Context) : ProfileFiles {
    private val text = File(context.noBackupFilesDir, DataFiles.PROFILE)
    private val image = File(context.noBackupFilesDir, DataFiles.PROFILE_PHOTO)

    override suspend fun read(): Pair<String?, ByteArray?> = withContext(Dispatchers.IO) {
        runCatching { text.readText() }.getOrNull() to runCatching { image.readBytes() }.getOrNull()
    }

    override suspend fun write(me: String?, image: ByteArray?) = withContext(Dispatchers.IO) {
        runCatching { if (me == null) text.delete() else text.writeText(me) }
        runCatching { if (image == null) this@ProfileFileStore.image.delete() else this@ProfileFileStore.image.writeBytes(image) }
        Unit
    }
}
