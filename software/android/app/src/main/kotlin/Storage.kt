package pl.licznik.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import pl.licznik.core.*

class Jazda(val plik: String, val start: Long, val dystans: Double, val czas: Double, val podjazd: Int, val slad: List<DoubleArray>, var strava: String? = null, var blad: String? = null)
class TrasaPoz(val id: String, val nazwa: String, val dystans: Double, val podjazd: Double, val linia: List<DoubleArray>, val gpx: String? = null) {
    val plik get() = java.text.Normalizer.normalize(nazwa.replace('ł', 'l').replace('Ł', 'L'), java.text.Normalizer.Form.NFD).filter { it.code < 128 }.map { if (it.isLetterOrDigit()) it.lowercaseChar() else '-' }.joinToString("").replace(Regex("-+"), "-").trim('-').take(24).ifEmpty { "trasa" } + "-" + Integer.toHexString(id.hashCode()) + ".bmr"
}

/** Ustawienia i pliki aplikacji. Klucze Stravy są szyfrowane kluczem z Android Keystore. */
class Magazyn(val ctx: Context) {
    private val p = ctx.getSharedPreferences("licznik", Context.MODE_PRIVATE); private val g = Gson()
    val jazdyDir = File(ctx.filesDir, "jazdy").apply { mkdirs() }; val gpxDir = File(ctx.filesDir, "gpx").apply { mkdirs() }; val mapy = File(ctx.filesDir, "mapy").apply { mkdirs() }
    var adres: String? get() = p.getString("adres", null); set(v) = p.edit().putString("adres", v).apply()
    var tcp: String? get() = if (BuildConfig.DEBUG) p.getString("tcp", null) else null; set(v) = p.edit().putString("tcp", v).apply()
    var jezyk: String? get() = p.getString("jezyk", null); set(v) = p.edit().putString("jezyk", v).apply()
    var czeka: String? get() = p.getString("czeka", null); set(v) = p.edit().putString("czeka", v).apply()
    val obrazy = File(ctx.cacheDir, "mapy").apply { mkdirs(); listFiles()?.filter { it.name.endsWith(".png") && !it.name.endsWith("$WYGLAD.png") }?.forEach { it.delete() } }
    var uklad: String? get() = p.getString("uklad", null); set(v) = p.edit().putString("uklad", v).apply()
    var cel: Int get() = p.getInt("cel", 0); set(v) = p.edit().putInt("cel", v).apply()
    fun serwis(): List<Czesc> { val m = czytaj<List<Czesc>>("serwis.json", object : TypeToken<List<Czesc>>() {}.type)?.associateBy { it.id } ?: emptyMap(); return CZESCI.map { m[it.id] ?: it } }
    fun serwis(v: List<Czesc>) = pisz("serwis.json", v)
    var auto: Boolean get() = p.getBoolean("auto", true); set(v) = p.edit().putBoolean("auto", v).apply()
    var stan: String? get() = p.getString("oauth", null); set(v) = p.edit().putString("oauth", v).apply()
    var klientId: String get() = p.getString("sid", "") ?: ""; set(v) = p.edit().putString("sid", v).apply()
    var klientSekret: String get() = tajne("ssec") ?: ""; set(v) = tajne("ssec", v)
    var tokeny: StravaTokens? get() = tajne("stok")?.let { runCatching { g.fromJson(it, StravaTokens::class.java) }.getOrNull() }; set(v) = tajne("stok", v?.let { g.toJson(it) })
    var zmiany: Map<String, String> get() = g.fromJson(p.getString("zmiany", "{}"), object : TypeToken<Map<String, String>>() {}.type); set(v) = p.edit().putString("zmiany", g.toJson(v)).apply()
    private fun klucz(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }; (ks.getKey("licznik", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run { init(KeyGenParameterSpec.Builder("licznik", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()); generateKey() }
    }
    private fun tajne(k: String): String? = p.getString(k, null)?.let { runCatching { val b = Base64.decode(it, 0); Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, klucz(), GCMParameterSpec(128, b, 0, 12)); String(doFinal(b, 12, b.size - 12)) } }.getOrNull() }
    private fun tajne(k: String, v: String?) { if (v.isNullOrEmpty()) { p.edit().remove(k).apply(); return }; Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, klucz()); p.edit().putString(k, Base64.encodeToString(iv + doFinal(v.toByteArray()), Base64.NO_WRAP)).apply() } }
    private fun <T> czytaj(f: String, t: java.lang.reflect.Type): T? = runCatching { g.fromJson<T>(File(ctx.filesDir, f).readText(), t) }.getOrNull()
    private fun pisz(f: String, v: Any) { val t = File(ctx.filesDir, "$f.tmp"); t.writeText(g.toJson(v)); t.renameTo(File(ctx.filesDir, f)) }
    fun jazdy(): List<Jazda> = czytaj("jazdy.json", object : TypeToken<List<Jazda>>() {}.type) ?: emptyList()
    fun jazdy(v: List<Jazda>) = pisz("jazdy.json", v)
    fun trasy(): List<TrasaPoz> = czytaj("trasy.json", object : TypeToken<List<TrasaPoz>>() {}.type) ?: emptyList()
    fun trasy(v: List<TrasaPoz>) = pisz("trasy.json", v)
}

/** Skraca ślad do miniatury. */
fun mini(p: List<P>): List<DoubleArray> { val k = maxOf(1, p.size / 150); return p.filterIndexed { i, _ -> i % k == 0 || i == p.lastIndex }.map { doubleArrayOf(it.lat, it.lon) } }
