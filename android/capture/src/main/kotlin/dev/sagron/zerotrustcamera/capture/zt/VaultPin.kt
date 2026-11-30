package dev.sagron.zerotrustcamera.capture.zt

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import java.io.File

/**
 * The vault PIN and the decoy vault.
 *
 * Off by default. Once on, the fingerprint, face or screen lock no longer opens the vault by
 * itself: a PIN is asked for next. The main PIN opens the real vault; the decoy PIN opens a
 * second, separate vault (its own key pair and folder) holding whatever was put there, for when
 * someone makes you open the vault. Both look the same. Account backup is not offered in the
 * decoy vault, so its items never mix with the real ones there.
 *
 * Kept here: a salted PBKDF2 hash of each PIN, the decoy public key, and the decoy private key
 * sealed under a key made from the main private key (VaultPinMath). Five wrong PINs drop the
 * waiting key, so the fingerprint, face or screen lock is asked for again.
 */
object VaultPin {
    private const val PREFS = "zt_vault_pin"
    private const val MAIN_SALT = "main_salt"
    private const val MAIN_HASH = "main_hash"
    private const val DECOY_SALT = "decoy_salt"
    private const val DECOY_HASH = "decoy_hash"
    private const val DECOY_PUB = "decoy_pub"
    private const val DECOY_SEALED = "decoy_sealed"
    const val MAX_WRONG = 5

    enum class Answer { MAIN, DECOY, WRONG, EXPIRED, LOCKED }

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isOn(ctx: Context): Boolean = prefs(ctx).contains(MAIN_HASH) && prefs(ctx).contains(DECOY_SEALED)

    fun decoyDir(ctx: Context): File = File(ctx.noBackupFilesDir, "vault-d")

    fun decoyPublicKey(ctx: Context): ByteArray? = prefs(ctx).getString(DECOY_PUB, null)?.let(::unb64)

    /**
     * Opens the vault [pin] belongs to, with the key the fingerprint, face or screen lock just
     * opened. Slow (PBKDF2): never on the main thread.
     */
    fun enter(ctx: Context, pin: String): Answer {
        // A copy: the app may be left (and the waiting key wiped) while PBKDF2 runs, and then
        // the result must not reopen anything.
        val (waiting, main) = VaultSession.pendingKey() ?: return Answer.LOCKED
        try {
            val p = prefs(ctx)
            if (matches(pin, p, MAIN_SALT, MAIN_HASH)) {
                return if (VaultSession.openIfWaiting(waiting, main.copyOf(), decoy = false)) Answer.MAIN
                else Answer.LOCKED
            }
            if (matches(pin, p, DECOY_SALT, DECOY_HASH)) {
                val sealed = p.getString(DECOY_SEALED, null)?.let(::unb64) ?: return Answer.WRONG
                val decoy = VaultPinMath.openDecoyKey(main, sealed)
                return if (VaultSession.openIfWaiting(waiting, decoy, decoy = true)) Answer.DECOY
                else Answer.LOCKED
            }
            val wrong = VaultSession.wrongPin(waiting, MAX_WRONG)
            return when {
                wrong < 0 -> Answer.LOCKED
                wrong >= MAX_WRONG -> Answer.EXPIRED
                else -> Answer.WRONG
            }
        } finally {
            main.fill(0)
        }
    }

    /** Whether [pin] is the main PIN. Slow: never on the main thread. */
    fun isMain(ctx: Context, pin: String): Boolean = matches(pin, prefs(ctx), MAIN_SALT, MAIN_HASH)

    /**
     * Turns the PIN on, or changes both PINs, from the open main vault. A decoy vault already
     * there keeps its items and its key; a new one starts empty.
     */
    fun setPins(ctx: Context, mainPin: String, decoyPin: String) {
        check(VaultSession.isUnlocked && !VaultSession.isDecoy) { "main vault not open" }
        require(VaultPinMath.isValid(mainPin) && VaultPinMath.isValid(decoyPin) && mainPin != decoyPin)
        // A copy taken under the session lock: locking the vault meanwhile wipes the live key,
        // and sealing the decoy key with a half-wiped one would lose the decoy vault for good.
        val main = VaultSession.mainKeyCopy() ?: throw IllegalStateException("main vault not open")
        try {
            val p = prefs(ctx)
            val edit = p.edit()
            if (!p.contains(DECOY_SEALED) || !p.contains(DECOY_PUB)) {
                val pair = MediaVault.newKeyPair()
                try {
                    edit.putString(DECOY_PUB, b64(pair[1]))
                        .putString(DECOY_SEALED, b64(VaultPinMath.sealDecoyKey(main, pair[0])))
                } finally {
                    pair[0].fill(0)
                }
                decoyDir(ctx).mkdirs()
            }
            val mainSalt = VaultPinMath.newSalt()
            val decoySalt = VaultPinMath.newSalt()
            edit.putString(MAIN_SALT, b64(mainSalt))
                .putString(MAIN_HASH, b64(VaultPinMath.hash(mainPin, mainSalt, VaultPinMath.ITERATIONS)))
                .putString(DECOY_SALT, b64(decoySalt))
                .putString(DECOY_HASH, b64(VaultPinMath.hash(decoyPin, decoySalt, VaultPinMath.ITERATIONS)))
                .commit()
        } finally {
            main.fill(0)
        }
    }

    /** Turns the PIN off from the open main vault: the decoy vault and everything in it go. */
    fun turnOff(ctx: Context) {
        check(VaultSession.isUnlocked && !VaultSession.isDecoy) { "main vault not open" }
        decoyDir(ctx).walkBottomUp().forEach { f -> if (f.isFile) VaultStore.wipe(f) else f.delete() }
        prefs(ctx).edit().clear().commit()
    }

    private fun matches(pin: String, p: SharedPreferences, saltKey: String, hashKey: String): Boolean {
        val salt = p.getString(saltKey, null)?.let(::unb64) ?: return false
        val hash = p.getString(hashKey, null)?.let(::unb64) ?: return false
        return VaultPinMath.matches(pin, salt, hash, VaultPinMath.ITERATIONS)
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)
}
