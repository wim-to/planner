package to.wim.planner.data.auth

/**
 * What to do when the encrypted file with the sign-ins can't be opened. Only a file that can never
 * be read again is deleted: the Android keystore also fails now and then for a moment (often on a
 * start in the background), and deleting the file then would sign the phone out and, with that,
 * throw away everything loaded and every change that still waits to be sent.
 */
object TokenFile {
    enum class Step {
        /** Unreadable for good: start an empty file. */
        DELETE,

        /** Try once more. */
        RETRY,

        /** Leave the file alone and keep tokens in memory for this run. */
        MEMORY,
    }

    /** The step after failure number [tries] (from 1) with [error]; [deleted]: the file was already started over. */
    fun afterFailure(error: Throwable, tries: Int, deleted: Boolean): Step = when {
        !deleted && lostForGood(error) -> Step.DELETE
        tries == 1 -> Step.RETRY
        else -> Step.MEMORY
    }

    /**
     * True when [error] says the stored keys can't be decrypted or read, now or ever. As
     * security-crypto 1.1.0 with Tink 1.8.0 report it: the keystore's key is not the one they were
     * written with (a file restored on another phone, a wiped key: `AEADBadTagException`), the key
     * was invalidated, or the stored keys are damaged (Tink then throws an `IOException` itself; a
     * failing keystore never does). Every other keystore error may pass.
     */
    fun lostForGood(error: Throwable): Boolean {
        if (error is java.io.IOException) return true
        var e: Throwable? = error
        var depth = 0
        while (e != null && depth++ < 10) {
            if (e is javax.crypto.AEADBadTagException) return true
            // By name: Android's class is not there on the JVM, where this is tested.
            if (e.javaClass.name == KEY_INVALIDATED) return true
            e = e.cause
        }
        return false
    }

    /** What a start of the app does about a sign-out, see [atStart]. */
    enum class Start { FINISH_SIGN_OUT, FORGET_LOADED, NOTHING }

    /**
     * A start without a main Google account forgets what was loaded (it can't belong to the account
     * that signs in next) and finishes a sign-out that Android ended halfway ([signingOut]). Neither
     * when the stored sign-ins could not be read this run ([storeOpen] false): then nobody knows
     * whether the phone is signed out, and what was loaded and what waits to be sent must stay.
     * They also stay when the last sign-in could only be kept in memory ([lost], [TokenStore.lost]): the
     * same account signs in again.
     */
    fun atStart(storeOpen: Boolean, signingOut: Boolean, mainConnected: Boolean, nothingLoaded: Boolean, lost: Boolean = false): Start = when {
        !storeOpen && !mainConnected -> Start.NOTHING
        signingOut -> Start.FINISH_SIGN_OUT
        !mainConnected && !nothingLoaded && !lost -> Start.FORGET_LOADED
        else -> Start.NOTHING
    }

    internal const val KEY_INVALIDATED = "android.security.keystore.KeyPermanentlyInvalidatedException"
}
