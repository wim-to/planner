package to.wim.planner.demo

import kotlinx.serialization.json.JsonObject
import to.wim.planner.data.api.HttpResponse
import to.wim.planner.data.api.HttpTransport
import to.wim.planner.data.api.PutResult
import to.wim.planner.data.api.SyncedDoc
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount
import to.wim.planner.data.auth.TokenStore
import to.wim.planner.data.repo.DocApi
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Demo mode never reaches the network: every call is "no connection", so a write waits in the outbox. */
class OfflineTransport : HttpTransport {
    override suspend fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse =
        throw IOException("demo mode: no network")
}

/** Made-up sign-ins for every service, kept in memory: the real ones on the phone are never read. */
class DemoTokenStore(label: String) : TokenStore {
    private val accounts = ConcurrentHashMap<String, StoredAccount>()
    private val verifiers = ConcurrentHashMap<Service, String>()

    init {
        Service.entries.forEach { s -> accounts[key(s, Accounts.defaultAcct(s))] = StoredAccount("demo-${s.id}", null, null, label) }
    }

    private fun key(service: Service, acct: String) = "${service.id}:$acct"

    override fun load(service: Service, acct: String): StoredAccount? = accounts[key(service, acct)]

    override fun save(service: Service, acct: String, account: StoredAccount?) {
        if (account == null) accounts.remove(key(service, acct)) else accounts[key(service, acct)] = account
    }

    override fun accts(service: Service): List<String> =
        accounts.keys.filter { it.startsWith("${service.id}:") }.map { it.substringAfter(':') }
            .sortedBy { if (it == Accounts.defaultAcct(service)) "" else it }

    override fun loadVerifier(service: Service): String? = verifiers[service]

    override fun saveVerifier(service: Service, verifier: String?) {
        if (verifier == null) verifiers.remove(service) else verifiers[service] = verifier
    }

    override fun loadUnlinks(service: Service): Set<String> = emptySet()

    override fun saveUnlinks(service: Service, accts: Set<String>) = Unit
}

/** A synced document that stays on the phone: the "server" keeps what was last saved. */
class LocalDocApi(private val clock: () -> Long = System::currentTimeMillis) : DocApi {
    @Volatile private var doc: SyncedDoc? = null

    override suspend fun get(): SyncedDoc? = doc

    override suspend fun put(data: JsonObject, baseUpdatedAt: Long): PutResult {
        val at = maxOf(clock(), (doc?.updatedAt ?: 0) + 1)
        doc = SyncedDoc(at, data)
        return PutResult.Saved(at)
    }
}
