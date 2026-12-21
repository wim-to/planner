package to.wim.planner.data.repo

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import to.wim.planner.data.model.Profile

/** Where this phone keeps the main account's name and photo (never backed up). */
interface ProfileFiles {
    suspend fun read(): Pair<String?, ByteArray?>

    /** Null for both: forget them. */
    suspend fun write(me: String?, image: ByteArray?)
}

/**
 * The main Google account's name and photo for the account button ([Profile]). Kept on this phone
 * so the button shows them at the next start and offline; read again at every start and refresh.
 * Offline or refused, what this phone has stays. Windows: the store's `loadMe`.
 */
class ProfileStore(
    private val files: ProfileFiles,
    private val me: suspend () -> Profile.Me,
    private val photo: suspend (String) -> ByteArray?,
) {
    /** What the account button shows: the name, the photo's address and the photo itself. */
    class Avatar(val name: String? = null, val url: String? = null, val image: ByteArray? = null)

    private val _state = MutableStateFlow(Avatar())
    val state: StateFlow<Avatar> = _state.asStateFlow()
    private val lock = Mutex()

    /** Counts the sign-outs: an answer asked for before one is not kept. */
    @Volatile private var cleared = 0

    /** This phone's copy, once at start. */
    suspend fun start() = lock.withLock {
        val (text, image) = files.read()
        val saved = Profile.decode(text) ?: return@withLock
        _state.value = Avatar(saved.name, saved.photo, image?.takeIf { saved.photo != null })
    }

    /** Reads the name and photo again; the photo is only fetched again when its address changed or none is kept. */
    suspend fun refresh() {
        val at = cleared
        val fresh = runCatching { me() }.getOrNull() ?: return
        val url = Profile.sized(fresh.photo, Profile.PHOTO_PX)
        lock.withLock {
            val old = _state.value
            val image = when {
                url == null -> null
                url == old.url && old.image != null -> old.image
                else -> runCatching { photo(url) }.getOrNull() ?: old.image.takeIf { url == old.url }
            }
            if (at != cleared) return@withLock
            val next = Avatar(fresh.name, url, image)
            _state.value = next
            if (next.name == null && next.url == null) files.write(null, null)
            else files.write(Profile.encode(Profile.Me(next.name, next.url)), image)
        }
    }

    /** After signing out of the main account. */
    suspend fun clear() {
        cleared++
        lock.withLock {
            _state.value = Avatar()
            files.write(null, null)
        }
    }
}
