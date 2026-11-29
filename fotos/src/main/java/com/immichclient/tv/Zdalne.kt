package com.immichclient.tv

import android.content.Context
import android.content.Intent
import android.util.Base64
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Tryb oszczędny przy połączeniu zdalnym (np. Tailscale u rodziny): opcja, domyślnie wyłączona. Gdy aplikacja korzysta
 * z adresu zdalnego: filmy w wersji z serwera (mniejsze niż oryginał), bez wczytywania pełnej rozdzielczości przy
 * powiększaniu i z wczytywaniem z wyprzedzeniem tylko jednego następnego zdjęcia.
 */
object Oszczednie {
    val aktywny: Boolean get() = Instellingen.oszczednyZdalnie && Zdalnie.zdalnie
}

/**
 * Nocne wczytywanie: gdy serwer działa (wieczorem / w nocy), telewizor zapisuje u siebie (pamięć obrazków, 400 MB)
 * miniatury i podglądy z „Tego dnia” (dziś i jutro), ulubionych i najnowszych. Rano otwierają się od razu, także gdy
 * serwer śpi. Raz na dobę, uruchamiane przy okresowym odświeżaniu kanałów (co ~3 h) i przy starcie aplikacji.
 */
object NocneWczytywanie {
    private const val TAG = "Nocne"
    private fun prefs(c: Context) = c.getSharedPreferences("nocne", Context.MODE_PRIVATE)
    fun ostatnio(c: Context): Long = prefs(c).getLong("ostatnio", 0L)

    suspend fun mozeTeraz(c: Context) {
        if (!Instellingen.nocneWczytywanie || Immich.sleutel.isBlank()) return
        val godz = LocalTime.now().hour
        // wieczór i noc (serwer zwykle wtedy działa, telewizor nieużywany); raz na ~20 godzin
        if (godz in 7..17) return
        if (System.currentTimeMillis() - ostatnio(c) < 20 * 3600_000L) return
        wykonaj(c)
    }

    suspend fun wykonaj(c: Context): Int {
        val dzis = LocalDate.now()
        val lista = buildList {
            runCatching { Immich.herinneringen(dzis).flatMap { it.assets } }.getOrNull()?.let { addAll(it) }
            runCatching { Immich.herinneringen(dzis.plusDays(1)).flatMap { it.assets } }.getOrNull()?.let { addAll(it) }
            runCatching { Immich.najnowsze(80) }.getOrNull()?.let { addAll(it) }
            runCatching { Immich.ulubioneNajnowsze(80) }.getOrNull()?.let { addAll(it) }
        }.distinctBy { it.id }.filter { !Synology.jestSyno(it.id) }
        if (lista.isEmpty()) return 0
        val loader = SingletonImageLoader.get(c)
        var ok = 0
        for (a in lista) {
            runCatching {
                loader.execute(ImageRequest.Builder(c).data(Immich.thumb(a.id)).build())
                if (!a.video) loader.execute(previewVerzoek(c, a.id))
                ok++
            }
        }
        // albumy offline: lista zdjęć i obrazy od nowa
        runCatching { OfflineAlbumy.odswiez(c) }
        prefs(c).edit().putLong("ostatnio", System.currentTimeMillis()).apply()
        Log.i(TAG, "zapisano u siebie: $ok / ${lista.size}")
        return ok
    }
}

/**
 * Przeniesienie ustawień na inny telewizor: wszystkie ustawienia aplikacji (serwer i klucz, adres zdalny, Synology,
 * menu, kanały, wygląd…) jako jeden kod — pokazywany jako QR. Na drugim telewizorze: Ustawienia → Wczytaj ustawienia
 * z innego telewizora → wklej kod (najwygodniej telefonem: zeskanuj QR aparatem, skopiuj tekst, wklej w polu
 * „Pisz telefonem”). Po wczytaniu aplikacja uruchamia się od nowa.
 */
object PrzeniesienieUstawien {
    private const val PRZEDROSTEK = "AR1:"
    /** pliki ustawień do przeniesienia (bez rzeczy jednego telewizora: kanały, pamięć pokazanych, wznawianie filmów) */
    private val PLIKI = listOf("instellingen", "immich", "synology", "zdalnie")

    fun kod(c: Context): String {
        val wszystko = JSONObject()
        for (plik in PLIKI) {
            val o = JSONObject()
            for ((k, v) in c.getSharedPreferences(plik, Context.MODE_PRIVATE).all) {
                when (v) {
                    is String -> o.put(k, JSONArray().put("s").put(v))
                    is Boolean -> o.put(k, JSONArray().put("b").put(v))
                    is Int -> o.put(k, JSONArray().put("i").put(v))
                    is Long -> o.put(k, JSONArray().put("l").put(v))
                    is Float -> o.put(k, JSONArray().put("f").put(v.toDouble()))
                    is Set<*> -> o.put(k, JSONArray().put("z").put(JSONArray(v.map { it.toString() })))
                }
            }
            wszystko.put(plik, o)
        }
        val bajty = wszystko.toString().toByteArray()
        val d = Deflater(Deflater.BEST_COMPRESSION).apply { setInput(bajty); finish() }
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        return PRZEDROSTEK + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP or Base64.URL_SAFE)
    }

    /** Wczytaj kod; false = to nie jest kod ustawień Albumu Rodzinnego. */
    fun wczytaj(c: Context, kod: String): Boolean = runCatching {
        val k = kod.trim().filter { !it.isWhitespace() }
        require(k.startsWith(PRZEDROSTEK))
        val skompr = Base64.decode(k.removePrefix(PRZEDROSTEK), Base64.URL_SAFE)
        val inf = Inflater().apply { setInput(skompr) }
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!inf.finished()) { val n = inf.inflate(buf); if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break; out.write(buf, 0, n) }
        val wszystko = JSONObject(out.toString())
        for (plik in PLIKI) {
            val o = wszystko.optJSONObject(plik) ?: continue
            val e = c.getSharedPreferences(plik, Context.MODE_PRIVATE).edit()
            for (key in o.keys()) {
                val w = o.getJSONArray(key)
                when (w.getString(0)) {
                    "s" -> e.putString(key, w.getString(1))
                    "b" -> e.putBoolean(key, w.getBoolean(1))
                    "i" -> e.putInt(key, w.getInt(1))
                    "l" -> e.putLong(key, w.getLong(1))
                    "f" -> e.putFloat(key, w.getDouble(1).toFloat())
                    "z" -> { val a = w.getJSONArray(1); e.putStringSet(key, (0 until a.length()).map { a.getString(it) }.toSet()) }
                }
            }
            e.commit()
        }
        true
    }.onFailure { Log.w("Ustawienia", "wczytaj", it) }.getOrDefault(false)

    /** Uruchom aplikację od nowa (ustawienia wczytują się przy starcie). */
    fun uruchomOdNowa(c: Context) {
        val i = c.packageManager.getLaunchIntentForPackage(c.packageName) ?: Intent(c, MainActivity::class.java)
        c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        Runtime.getRuntime().exit(0)
    }
}

/** Kod ustawień jako QR (z ostrzeżeniem: zawiera klucz i hasła). */
@Composable
fun KodUstawienOkno(sluit: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val kod = remember { PrzeniesienieUstawien.kod(ctx) }
    val qr = remember(kod) { runCatching { Koppel.qr(kod).asImageBitmap() }.getOrNull() }
    val fr = remember { FocusRequester() }
    BackHandler { sluit() }
    LaunchedEffect(Unit) { delay(40); runCatching { fr.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0xF20A0A0A)).focusVangen().padding(horizontal = 56.dp, vertical = 32.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
            qr?.let { Image(it, null, Modifier.size(420.dp).background(Color.White, RoundedCornerShape(12.dp)).padding(10.dp), filterQuality = FilterQuality.None) }
            Column(Modifier.widthIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.przenies_tytul), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.przenies_instrukcja), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.przenies_uwaga), style = MaterialTheme.typography.bodyMedium, color = Color(0xFFFCA5A5))
                Text(stringResource(R.string.przenies_dlugosc, kod.length), style = MaterialTheme.typography.labelMedium, color = Kleur.zacht)
                Knop(stringResource(R.string.actie_klaar), null, Modifier.width(220.dp).focusRequester(fr)) { sluit() }
            }
        }
    }
}
