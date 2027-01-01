package io.github.tessellators.tiler

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** One page. [desktop] asks its site for the version for computers. */
data class Tile(val id: String, val name: String, val url: String, val desktop: Boolean = false)

enum class AppTheme { System, Light, Dark }

/** Five steps around Medium, which fits 20 tiles on one screen. */
enum class TileSize(val columns: Int, val icon: Int, val showName: Boolean, val showHost: Boolean) {
    Smallest(6, 40, false, false),
    Small(5, 40, true, false),
    Medium(4, 44, true, true),
    Large(3, 64, true, true),
    Largest(2, 88, true, true),
}

/** How long Tiler may stay in the background before it locks. */
val lockChoices = listOf(0, 1, 5, 15, 60)

/** Everything the app remembers. It all stays in the app's private storage on the phone. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("tiler", Context.MODE_PRIVATE)
    private val iconDir = File(context.filesDir, "icons").apply { mkdirs() }
    private val pinWait = PinWait(prefs, SystemClock::elapsedRealtime) { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0) }

    init { removeAll("login|") { isOldAuthKey(it) } }

    var tiles: List<Tile>
        get() = JSONArray(prefs.getString("tiles", "[]")).let { a ->
            (0 until a.length()).map { i ->
                a.getJSONObject(i).run { Tile(getString("id"), getString("name"), getString("url"), optBoolean("desktop")) }
            }
        }
        set(value) {
            val a = JSONArray()
            value.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("url", it.url).put("desktop", it.desktop)) }
            prefs.edit().putString("tiles", a.toString()).apply()
        }

    var fullScreen: Boolean
        get() = prefs.getBoolean("fullScreen", true)
        set(v) = prefs.edit().putBoolean("fullScreen", v).apply()

    /** Vertical position of the edge handle, as a fraction of the screen height. */
    var handleY: Float
        get() = prefs.getFloat("handleY", 0.62f)
        set(v) = prefs.edit().putFloat("handleY", v).apply()

    var theme: AppTheme
        get() = pick("theme", AppTheme.System)
        set(v) = prefs.edit().putString("theme", v.name).apply()

    var tileSize: TileSize
        get() = pick("tileSize", TileSize.Medium)
        set(v) = prefs.edit().putString("tileSize", v.name).apply()

    var asList: Boolean
        get() = prefs.getBoolean("asList", false)
        set(v) = prefs.edit().putBoolean("asList", v).apply()

    var fromTop: Boolean
        get() = prefs.getBoolean("fromTop", false)
        set(v) = prefs.edit().putBoolean("fromTop", v).apply()

    /** Off until the user turns it on. */
    var updateChecks: Boolean
        get() = prefs.getBoolean("updateChecks", false)
        set(v) = prefs.edit().putBoolean("updateChecks", v).apply()

    var updateCheckedAt: Long
        get() = prefs.getLong("updateCheckedAt", 0)
        set(v) = prefs.edit().putLong("updateCheckedAt", v).apply()

    /** The newest release that a check has seen. */
    var newestSeen: Version?
        get() = prefs.getString("newestSeen", null)?.let(Version::parse)
        set(v) = prefs.edit().putString("newestSeen", v?.toString()).apply()

    private inline fun <reified T : Enum<T>> pick(key: String, default: T): T =
        prefs.getString(key, null)?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default

    fun iconFile(tileId: String) = File(iconDir, "$tileId.png")

    // PIN. Only an HMAC made with a hardware-held key is stored, so the PIN can't be guessed off the device.

    val pinLength get() = prefs.getInt("pinLength", 0)

    /** On as long as there is a PIN. The first version had a lock that nobody chose, so its PIN doesn't count. */
    val lockOn get() = prefs.contains("pin") && prefs.contains("lockAfter")

    /** Minutes, one of [lockChoices]. */
    var lockAfter: Int
        get() = prefs.getInt("lockAfter", 0)
        set(v) = prefs.edit().putInt("lockAfter", v).apply()

    fun removePin() = prefs.edit()
        .remove("pin").remove("pinSalt").remove("pinLength").remove("pinFails").remove("lockAfter").also(pinWait::clear).apply()

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit()
            .putString("pinSalt", b64(salt)).putString("pin", b64(pinMac(salt, pin)))
            .putInt("pinLength", pin.length).putInt("pinFails", 0).also(pinWait::clear)
            .putInt("lockAfter", lockAfter).commit()
    }

    fun checkPin(pin: String): Boolean {
        if (pinWaitMs > 0) return false
        val ok = MessageDigest.isEqual(pinMac(unb64(prefs.getString("pinSalt", "")!!), pin), unb64(prefs.getString("pin", "")!!))
        val fails = if (ok) 0 else prefs.getInt("pinFails", 0) + 1
        prefs.edit().putInt("pinFails", fails).also { if (fails >= 5) pinWait.start(it, fails) else pinWait.clear(it) }.commit()
        return ok
    }

    val pinWaitMs get() = pinWait.left()

    private fun pinMac(salt: ByteArray, pin: String) = Mac.getInstance("HmacSHA256").run {
        init(key("tiler-pin", KeyProperties.KEY_ALGORITHM_HMAC_SHA256, KeyProperties.PURPOSE_SIGN))
        update(salt)
        doFinal(pin.toByteArray())
    }

    // Certificates the user accepted, by "host:port".

    fun trustedCert(hostPort: String): String? = prefs.getString("cert|$hostPort", null)
    fun trustCert(hostPort: String, fingerprint: String) = prefs.edit().putString("cert|$hostPort", fingerprint).apply()
    fun forgetCerts() { removeAll("cert|"); removeAll("valid|") }

    /** Whether this address has shown a certificate that is valid everywhere. From then on, only such a one will do. */
    fun wasValid(hostPort: String) = prefs.contains("valid|$hostPort")
    fun sawValid(hostPort: String) {
        if (!wasValid(hostPort)) prefs.edit().putBoolean("valid|$hostPort", true).remove("cert|$hostPort").apply()
    }

    /** Addresses of deleted pages whose data still has to go. */
    var deleted: Set<String>
        get() = prefs.getStringSet("deleted", null)?.toSet().orEmpty()
        set(v) = prefs.edit().putStringSet("deleted", v).apply()

    /** Deletes the sign-ins and certificates of [host], on all its ports. */
    fun forgetHost(host: String) {
        removeAll("login|") { isKeyOf(it, host) }
        for (kind in listOf("cert|", "valid|")) removeAll(kind) { it.substringBeforeLast(':') == host }
    }

    // Sign-ins, encrypted. The key is a page origin or an HTTP auth realm.

    fun login(key: String): Pair<String, String>? = prefs.getString("login|$key", null)?.let {
        runCatching { JSONArray(decrypt(it)).run { getString(0) to getString(1) } }.getOrNull()
    }
    fun saveLogin(key: String, user: String, password: String) =
        prefs.edit().putString("login|$key", encrypt(JSONArray().put(user).put(password).toString())).apply()
    /** Every page address with a saved sign-in. */
    val loginOrigins get() = prefs.all.keys.filter { it.startsWith("login|http") }.mapNotNull { originOf(it.removePrefix("login|")) }
    fun forgetLogins() = removeAll("login|")

    private fun removeAll(prefix: String, which: (String) -> Boolean = { true }) = prefs.edit().run {
        prefs.all.keys.filter { it.startsWith(prefix) && which(it.removePrefix(prefix)) }.forEach(::remove)
        apply()
    }

    private fun aes() = key("tiler-logins", KeyProperties.KEY_ALGORITHM_AES, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)

    private fun encrypt(text: String): String = Cipher.getInstance("AES/GCM/NoPadding").run {
        init(Cipher.ENCRYPT_MODE, aes())
        b64(iv + doFinal(text.toByteArray()))
    }

    private fun decrypt(text: String): String = Cipher.getInstance("AES/GCM/NoPadding").run {
        val raw = unb64(text)
        init(Cipher.DECRYPT_MODE, aes(), GCMParameterSpec(128, raw, 0, 12))
        String(doFinal(raw, 12, raw.size - 12))
    }

    private fun key(alias: String, algorithm: String, purposes: Int): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(alias, purposes).apply {
            if (algorithm == KeyProperties.KEY_ALGORITHM_AES) {
                setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            }
        }.build()
        return KeyGenerator.getInstance(algorithm, "AndroidKeyStore").run { init(spec); generateKey() }
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)
}

/** Whether coming back after [awayMs] asks for the PIN. */
fun locksAfter(awayMs: Long, minutes: Int): Boolean = awayMs < 0 || awayMs >= minutes * 60_000L

/**
 * The wait after wrong PINs, in time since the phone started, because its date can be changed. That time begins
 * again with every start, so then the full wait does too.
 */
class PinWait(private val prefs: SharedPreferences, private val now: () -> Long, private val boots: () -> Int) {
    fun start(edit: SharedPreferences.Editor, fails: Int) {
        clear(edit)
        edit.putLong("pinWaitEnd", now() + pinDelay(fails)).putInt("pinWaitBoot", boots())
    }

    fun clear(edit: SharedPreferences.Editor) { edit.remove("pinWaitEnd").remove("pinWaitBoot").remove("pinWait") }

    fun left(): Long {
        // "pinWait" is from versions before 0.3.0, which went by the date.
        val old = prefs.getLong("pinWait", 0) > 0
        if (!old && !prefs.contains("pinWaitEnd")) return 0
        val full = pinDelay(prefs.getInt("pinFails", 0))
        if (old || prefs.getInt("pinWaitBoot", -1) != boots()) {
            prefs.edit().also { start(it, prefs.getInt("pinFails", 0)) }.commit()
            return full
        }
        val left = (prefs.getLong("pinWaitEnd", 0) - now()).coerceIn(0, full)
        if (left == 0L) prefs.edit().also(::clear).commit()
        return left
    }
}

/** Five free tries, then 30 s, doubling up to 15 minutes. */
fun pinDelay(fails: Int): Long = (30_000L shl (fails - 5).coerceIn(0, 5)).coerceAtMost(900_000L)
