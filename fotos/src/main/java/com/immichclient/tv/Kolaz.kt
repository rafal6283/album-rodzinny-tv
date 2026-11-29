package com.immichclient.tv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Pocztówka / kolaż: 2–9 zaznaczonych zdjęć ułożonych na jednej kartce z podpisem (np. „Wakacje 2019”). Gotowy
 * obrazek można pobrać na telefon (kod QR, ta sama sieć) albo zapisać w Immich (pojawi się na osi czasu i w telefonie).
 */
object Kolaz {
    var zdjecia by mutableStateOf<List<Asset>?>(null)
    /** gotowy plik (do pobrania przez [Udostepnianie]) */
    @Volatile var plik: File? = null

    private const val W = 1920
    private const val H = 1280

    /** Propozycja podpisu: miasto (jeśli wspólne) i rok / lata zdjęć. */
    fun podpis(l: List<Asset>): String {
        val lata = l.map { it.datum.year }.distinct().sorted()
        val rok = if (lata.size == 1) "${lata[0]}" else "${lata.first()}–${lata.last()}"
        val miasto = l.mapNotNull { it.stad }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.takeIf { it.value * 2 > l.size }?.key
        return listOfNotNull(miasto, rok).joinToString(" · ")
    }

    /** Ułóż kolaż; zwraca bitmapę (zapisaną też do pliku). */
    suspend fun zrob(c: Context, l: List<Asset>, tytul: String): Bitmap = withContext(Dispatchers.IO) {
        val loader = SingletonImageLoader.get(c)
        val obrazy = l.take(9).mapNotNull { a ->
            runCatching {
                (loader.execute(ImageRequest.Builder(c).data(Immich.preview(a.id)).allowHardware(false).size(1400, 1400).build()) as? SuccessResult)?.image?.toBitmap()
            }.onFailure { Log.w("Kolaz", "zdjęcie", it) }.getOrNull()
        }
        val wynik = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val cv = Canvas(wynik)
        cv.drawColor(0xFFF7F2E8.toInt()) // kremowa kartka
        val pasek = if (tytul.isNotBlank()) 150 else 0
        val m = 36f; val odst = 20f
        val komorki = uklad(obrazy.size, RectF(m, m, W - m, H - m - pasek), odst)
        val farba = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val cien = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x22000000 }
        obrazy.zip(komorki).forEach { (b, k) ->
            cv.drawRoundRect(RectF(k.left + 4, k.top + 6, k.right + 4, k.bottom + 6), 14f, 14f, cien)
            // wypełnij komórkę (przycięcie do środka)
            val skala = maxOf(k.width() / b.width, k.height() / b.height)
            val sw = (k.width() / skala).toInt(); val sh = (k.height() / skala).toInt()
            val sx = (b.width - sw) / 2; val sy = (b.height - sh) / 2
            cv.save()
            val p = android.graphics.Path().apply { addRoundRect(k, 14f, 14f, android.graphics.Path.Direction.CW) }
            cv.clipPath(p)
            cv.drawBitmap(b, Rect(sx, sy, sx + sw, sy + sh), k, farba)
            cv.restore()
        }
        if (pasek > 0) {
            val tekst = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF2B2B33.toInt(); textSize = 78f; typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC); textAlign = Paint.Align.CENTER
            }
            var t = tytul.trim()
            while (tekst.measureText(t) > W - 2 * m && t.length > 4) t = t.dropLast(2) + "…"
            cv.drawText(t, W / 2f, H - m - pasek / 2f + 28f, tekst)
        }
        val f = File(c.cacheDir, "kolaz.jpg")
        f.outputStream().use { wynik.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        plik = f
        wynik
    }

    /** Komórki: 1–2 w rzędzie, 3 = duże + dwa, 4 = 2×2, 5–6 = 3×2, 7–9 = 3×3. */
    private fun uklad(n: Int, r: RectF, o: Float): List<RectF> {
        fun siatka(kol: Int, rz: Int): List<RectF> {
            val w = (r.width() - o * (kol - 1)) / kol; val h = (r.height() - o * (rz - 1)) / rz
            return (0 until rz).flatMap { y -> (0 until kol).map { x -> RectF(r.left + x * (w + o), r.top + y * (h + o), r.left + x * (w + o) + w, r.top + y * (h + o) + h) } }
        }
        return when {
            n <= 0 -> emptyList()
            n <= 2 -> siatka(n, 1)
            n == 3 -> {
                val lw = (r.width() - o) * 0.6f
                val h2 = (r.height() - o) / 2
                listOf(RectF(r.left, r.top, r.left + lw, r.bottom),
                    RectF(r.left + lw + o, r.top, r.right, r.top + h2), RectF(r.left + lw + o, r.top + h2 + o, r.right, r.bottom))
            }
            n == 4 -> siatka(2, 2)
            n <= 6 -> siatka(3, 2).take(n)
            else -> siatka(3, 3).take(n)
        }
    }
}

@Composable
fun KolazWarstwa() {
    val l = Kolaz.zdjecia ?: return
    val ctx = LocalContext.current
    var tytul by remember(l) { mutableStateOf<String?>(null) }
    var obraz by remember(l) { mutableStateOf<Bitmap?>(null) }
    var qr by remember(l) { mutableStateOf(false) }
    val zamknij = { Kolaz.zdjecia = null }
    val t = tytul
    if (t == null) {
        TekstInvoer(stringResource(R.string.kolaz_podpis), Kolaz.podpis(l), actie = stringResource(R.string.kolaz_utworz), wielkie = true, sluit = zamknij) { tytul = it }
        return
    }
    LaunchedEffect(t) { obraz = runCatching { Kolaz.zrob(ctx, l, t) }.onFailure { Edycja.komunikat = Edycja.blad(it) }.getOrNull() }
    val fr = remember { FocusRequester() }
    BackHandler { if (qr) qr = false else zamknij() }
    LaunchedEffect(obraz) { if (obraz != null) { delay(60); runCatching { fr.requestFocus() } } }
    Box(Modifier.fillMaxSize().background(Color(0xF20A0A0A)).focusVangen().padding(horizontal = 48.dp, vertical = 32.dp)) {
        val b = obraz
        if (b == null) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Laadpil(true)
            Text(stringResource(R.string.kolaz_skladam), color = Kleur.zacht, modifier = Modifier.padding(top = 12.dp))
        } else Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
            val obr = remember(b) { b.asImageBitmap() }
            Image(obr, null, Modifier.weight(1f).aspectRatio(1.5f).background(Color.White, RoundedCornerShape(8.dp)))
            Column(Modifier.width(300.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.kolaz_tytul), style = MaterialTheme.typography.headlineSmall)
                if (qr) {
                    val adres = Udostepnianie.url?.let { "$it/kolaz.jpg" }
                    if (adres != null) {
                        val kod = remember(adres) { Koppel.qr(adres).asImageBitmap() }
                        Image(kod, null, Modifier.size(220.dp).background(Color.White, RoundedCornerShape(10.dp)).padding(8.dp), filterQuality = FilterQuality.None)
                        Text(stringResource(R.string.kolaz_qr_hint), style = MaterialTheme.typography.bodySmall, color = Kleur.zacht)
                    } else Text(stringResource(R.string.fout_geen_netwerk), color = Kleur.zacht)
                }
                Knop(stringResource(R.string.kolaz_na_telefon), null, Modifier.width(300.dp).focusRequester(fr)) { Udostepnianie.zapewnijSerwer(ctx); qr = true }
                if (!Instellingen.trybDzieciecy) Knop(stringResource(R.string.kolaz_do_immich), null, Modifier.width(300.dp)) {
                    val f = Kolaz.plik ?: return@Knop
                    Edycja.zakres.launch {
                        runCatching { Immich.wgraj(f, "album-rodzinny-kolaz-${System.currentTimeMillis()}.jpg") }
                            .onSuccess { Edycja.komunikat = Taal.s(R.string.kolaz_zapisany) }
                            .onFailure { Edycja.komunikat = Edycja.blad(it) }
                    }
                }
                Knop(stringResource(R.string.kolaz_inny_podpis), null, Modifier.width(300.dp)) { obraz = null; qr = false; tytul = null }
                Knop(stringResource(R.string.actie_klaar), null, Modifier.width(300.dp)) { zamknij() }
            }
        }
    }
}
