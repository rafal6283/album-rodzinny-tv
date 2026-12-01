package com.immichclient.tv

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import kotlin.concurrent.thread

private val ZIELONY = Color(0xFF86EFAC)
private val ZOLTY = Color(0xFFFCD34D)

// ======================= 5. Memory =======================

/** Pary rodzinnych zdjęć; 1–4 graczy na zmianę, trafiona para = punkt i ruch dalej. */
class MemoryStaat(private val scope: CoroutineScope) {
    var par by mutableIntStateOf(0)
        private set
    var ilu by mutableIntStateOf(0)
        private set
    var karty by mutableStateOf<List<String>>(emptyList())
        private set
    val znalezione = mutableStateListOf<Int>()
    val odkryte = mutableStateListOf<Int>()
    val punkty = mutableStateListOf<Int>()
    var ktory by mutableIntStateOf(0)
        private set
    var ruchy by mutableIntStateOf(0)
        private set
    var laduje by mutableStateOf(false)
        private set
    var blad by mutableStateOf<String?>(null)
        private set
    private var czeka = false
    val koniec get() = karty.isNotEmpty() && znalezione.size == karty.size

    fun poziom(n: Int) { par = n }
    fun start(gracze: Int) {
        ilu = gracze; punkty.clear(); repeat(gracze) { punkty += 0 }
        nowaPlansza()
    }
    fun nowaPlansza() {
        znalezione.clear(); odkryte.clear(); ktory = 0; ruchy = 0; karty = emptyList(); czeka = false
        for (i in punkty.indices) punkty[i] = 0
        laduje = true
        scope.launch {
            val l = runCatching { Immich.losoweZOsobami(par * 3) }.onFailure { blad = it.message }.getOrDefault(emptyList())
            val wybrane = Pokazane.wybierz(l.distinctBy { it.id }, par) { it.id }.map { it.id }
            Pokazane.zapamietaj(wybrane)
            if (wybrane.size < par) blad = Taal.s(R.string.quiz_brak) else karty = (wybrane + wybrane).shuffled()
            laduje = false
        }
    }
    fun reset() { par = 0; ilu = 0; karty = emptyList() }

    fun odkryj(i: Int) {
        if (czeka || i in znalezione || i in odkryte || koniec) return
        odkryte += i
        if (odkryte.size < 2) return
        ruchy++
        val (a, b) = odkryte[0] to odkryte[1]
        if (karty[a] == karty[b]) {
            znalezione += a; znalezione += b; odkryte.clear(); punkty[ktory] = punkty[ktory] + 1
        } else {
            czeka = true
            scope.launch { delay(1400); odkryte.clear(); ktory = (ktory + 1) % ilu.coerceAtLeast(1); czeka = false }
        }
    }
}

@Composable
fun MemoryScherm(staat: MemoryStaat) {
    val pierwszy = remember { FocusRequester() }; val kotwica = remember { FocusRequester() }; val karta0 = remember { FocusRequester() }; val koniecFr = remember { FocusRequester() }
    LaunchedEffect(staat.par, staat.ilu) { delay(60); if (staat.ilu == 0) pierwszy.przenies() }
    LaunchedEffect(staat.karty) { if (staat.karty.isNotEmpty()) { delay(80); karta0.przenies() } }
    LaunchedEffect(staat.koniec) { if (staat.koniec) { delay(80); koniecFr.przenies() } }
    Column(Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp, top = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        KotwicaFokusu(kotwica)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.memory_tytul), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.memory_opis), style = MaterialTheme.typography.bodyMedium, color = Kleur.zacht)
            }
            if (staat.ilu > 0) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                staat.punkty.forEachIndexed { i, p ->
                    val ruch = i == staat.ktory && !staat.koniec && staat.ilu > 1
                    Column(Modifier.background(if (ruch) Kleur.primair else Kleur.vlak, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.gra_gracz, i + 1), style = MaterialTheme.typography.labelMedium, color = if (ruch) Kleur.opPrimair else Kleur.zacht)
                        Text("$p", style = MaterialTheme.typography.titleLarge, color = if (ruch) Kleur.opPrimair else Kleur.tekst)
                    }
                }
                Column(Modifier.background(Kleur.vlak, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.memory_ruchy), style = MaterialTheme.typography.labelMedium, color = Kleur.zacht)
                    Text("${staat.ruchy}", style = MaterialTheme.typography.titleLarge)
                }
            }
        }
        when {
            staat.par == 0 -> {
                Text(stringResource(R.string.memory_poziom), style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(8 to R.string.memory_latwy, 12 to R.string.memory_sredni, 18 to R.string.memory_trudny).forEachIndexed { i, (n, t) ->
                        Knop(stringResource(t), stringResource(R.string.memory_par, n), (if (i == 0) Modifier.focusRequester(pierwszy) else Modifier).width(240.dp)) { runCatching { kotwica.requestFocus() }; staat.poziom(n) }
                    }
                }
            }
            staat.ilu == 0 -> {
                Text(stringResource(R.string.gra_ilu_graczy), style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    (1..4).forEach { n -> Knop("$n", null, (if (n == 1) Modifier.focusRequester(pierwszy) else Modifier).width(120.dp)) { runCatching { kotwica.requestFocus() }; staat.start(n) } }
                }
            }
            staat.blad != null -> Text(staat.blad.orEmpty(), color = Kleur.zacht)
            staat.laduje || staat.karty.isEmpty() -> Laadpil(true)
            else -> {
                if (staat.koniec) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val naj = staat.punkty.maxOrNull() ?: 0
                    val zwyc = staat.punkty.withIndex().filter { it.value == naj }.map { it.index + 1 }
                    Text(if (staat.ilu == 1) stringResource(R.string.memory_koniec_sam, staat.ruchy) else stringResource(R.string.gra_wygral, zwyc.joinToString(", "), naj),
                        style = MaterialTheme.typography.titleLarge, color = ZIELONY, modifier = Modifier.weight(1f))
                    Knop(stringResource(R.string.gra_jeszcze), null, Modifier.width(240.dp).focusRequester(koniecFr)) { runCatching { kotwica.requestFocus() }; staat.nowaPlansza() }
                    Knop(stringResource(R.string.memory_zmien), null, Modifier.width(240.dp)) { runCatching { kotwica.requestFocus() }; staat.reset() }
                }
                val kol = when (staat.par) { 8 -> 8; 12 -> 8; else -> 9 }
                val wiersze = staat.karty.chunked(kol)
                Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    wiersze.forEachIndexed { w, wiersz ->
                        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            wiersz.forEachIndexed { k, id ->
                                val i = w * kol + k
                                val widac = i in staat.odkryte || i in staat.znalezione
                                Card(onClick = { staat.odkryj(i) }, modifier = (if (i == 0) Modifier.focusRequester(karta0) else Modifier).weight(1f).fillMaxHeight(),
                                    shape = CardDefaults.shape(RoundedCornerShape(10.dp)), scale = CardDefaults.scale(focusedScale = 1.06f)) {
                                    Box(Modifier.fillMaxSize().background(if (widac) Kleur.vlak else Kleur.primairDonker), contentAlignment = Alignment.Center) {
                                        if (widac) AsyncImage(beeld(Immich.thumb(id)), null, Modifier.fillMaxSize().alpha(if (i in staat.znalezione && i !in staat.odkryte) 0.55f else 1f), contentScale = ContentScale.Crop)
                                        else Text("?", style = MaterialTheme.typography.headlineMedium, color = Color.White.copy(alpha = 0.6f))
                                    }
                                }
                            }
                            repeat(kol - wiersz.size) { Box(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

// ======================= 7. Puzzle =======================

/** Przesuwanka 3×3 / 4×4: strzałkami przesuwasz kafelek w puste miejsce. */
class PuzzleStaat(private val scope: CoroutineScope, private val ctx: Context) {
    var n by mutableIntStateOf(0)
        private set
    var obraz by mutableStateOf<ImageBitmap?>(null)
        private set
    /** pola[poz] = numer kafelka; n*n-1 = puste */
    var pola by mutableStateOf<List<Int>>(emptyList())
        private set
    var ruchy by mutableIntStateOf(0)
        private set
    var blad by mutableStateOf<String?>(null)
        private set
    val ulozone get() = pola.isNotEmpty() && pola.indices.all { pola[it] == it }

    fun start(rozmiar: Int) { n = rozmiar; noweZdjecie() }
    fun reset() { n = 0; obraz = null; pola = emptyList() }

    fun noweZdjecie() {
        obraz = null; pola = emptyList(); ruchy = 0
        scope.launch {
            val l = runCatching { Immich.willekeurig(20) }.onFailure { blad = it.message }.getOrDefault(emptyList()).filter { !it.video }
            val a = Pokazane.wybierz(l, 1) { it.id }.firstOrNull() ?: run { blad = Taal.s(R.string.quiz_brak); return@launch }
            Pokazane.zapamietaj(listOf(a.id))
            val b = bitmapaZdjecia(ctx, a.id, 1000) ?: run { blad = Taal.s(R.string.quiz_brak); return@launch }
            // kwadrat ze środka
            val bok = minOf(b.width, b.height)
            obraz = Bitmap.createBitmap(b, (b.width - bok) / 2, (b.height - bok) / 2, bok, bok).asImageBitmap()
            potasuj()
        }
    }

    private fun potasuj() {
        val p = MutableList(n * n) { it }
        var puste = n * n - 1
        var poprz = -1
        repeat(n * n * 30) {
            val r = puste / n; val c = puste % n
            val sasiedzi = buildList { if (r > 0) add(puste - n); if (r < n - 1) add(puste + n); if (c > 0) add(puste - 1); if (c < n - 1) add(puste + 1) }.filter { it != poprz }
            val s = sasiedzi.random()
            p[puste] = p[s]; p[s] = n * n - 1; poprz = puste; puste = s
        }
        if (p.indices.all { p[it] == it }) { potasuj(); return }
        pola = p; ruchy = 0
    }

    /** kierunek, w którym jedzie kafelek (dx, dy) */
    fun przesun(dx: Int, dy: Int): Boolean {
        if (pola.isEmpty() || ulozone) return false
        val puste = pola.indexOf(n * n - 1)
        val r = puste / n; val c = puste % n
        // kafelek z przeciwnej strony pustego pola wjeżdża w nie
        val zr = r - dy; val zc = c - dx
        if (zr !in 0 until n || zc !in 0 until n) return false
        val z = zr * n + zc
        val p = pola.toMutableList(); p[puste] = p[z]; p[z] = n * n - 1
        pola = p; ruchy++
        return true
    }
}

@Composable
fun PuzzleScherm(staat: PuzzleStaat) {
    val pierwszy = remember { FocusRequester() }; val plansza = remember { FocusRequester() }; val kotwica = remember { FocusRequester() }; val koniecFr = remember { FocusRequester() }
    LaunchedEffect(staat.n) { delay(60); if (staat.n == 0) pierwszy.przenies() }
    LaunchedEffect(staat.pola.isEmpty()) { if (staat.pola.isNotEmpty() && !staat.ulozone) { delay(60); plansza.przenies() } }
    LaunchedEffect(staat.ulozone) { if (staat.ulozone) { delay(60); koniecFr.przenies() } }
    Column(Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp, top = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        KotwicaFokusu(kotwica)
        Text(stringResource(R.string.puzzle_tytul), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.puzzle_opis), style = MaterialTheme.typography.bodyMedium, color = Kleur.zacht)
        when {
            staat.n == 0 -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Knop(stringResource(R.string.puzzle_3), null, Modifier.width(240.dp).focusRequester(pierwszy)) { runCatching { kotwica.requestFocus() }; staat.start(3) }
                Knop(stringResource(R.string.puzzle_4), null, Modifier.width(240.dp)) { runCatching { kotwica.requestFocus() }; staat.start(4) }
                Knop(stringResource(R.string.puzzle_5), null, Modifier.width(240.dp)) { runCatching { kotwica.requestFocus() }; staat.start(5) }
            }
            staat.blad != null -> Text(staat.blad.orEmpty(), color = Kleur.zacht)
            staat.obraz == null || staat.pola.isEmpty() -> Laadpil(true)
            else -> Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                val obraz = staat.obraz!!
                val n = staat.n
                var focus by remember { mutableStateOf(false) }
                Box(
                    Modifier.fillMaxHeight().aspectRatio(1f).focusRequester(plansza).onFocusChanged { focus = it.isFocused }
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key.nativeKeyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> { staat.przesun(-1, 0); true }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> { staat.przesun(1, 0); true }
                                KeyEvent.KEYCODE_DPAD_UP -> { staat.przesun(0, -1); true }
                                KeyEvent.KEYCODE_DPAD_DOWN -> { staat.przesun(0, 1); true }
                                else -> false
                            }
                        }.focusable()
                        .border(3.dp, if (focus) Color.White else Kleur.vlak, RoundedCornerShape(8.dp)).padding(4.dp),
                ) {
                    val pola = staat.pola; val ulozone = staat.ulozone
                    Canvas(Modifier.fillMaxSize()) {
                        val bok = size.width / n; val odst = if (ulozone) 0f else 2.dp.toPx()
                        val zrodlo = obraz.width / n
                        pola.forEachIndexed { poz, kafel ->
                            if (kafel == n * n - 1 && !ulozone) return@forEachIndexed
                            val sr = kafel / n; val sc = kafel % n
                            drawImage(obraz, srcOffset = IntOffset(sc * zrodlo, sr * zrodlo), srcSize = IntSize(zrodlo, zrodlo),
                                dstOffset = IntOffset(((poz % n) * bok + odst / 2).toInt(), ((poz / n) * bok + odst / 2).toInt()),
                                dstSize = IntSize((bok - odst).toInt(), (bok - odst).toInt()), filterQuality = FilterQuality.Medium)
                        }
                    }
                }
                Column(Modifier.widthIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.puzzle_ruchy, staat.ruchy), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.puzzle_podglad), style = MaterialTheme.typography.labelLarge, color = Kleur.zacht)
                    Image(obraz, null, Modifier.size(180.dp).clip(RoundedCornerShape(10.dp)))
                    if (staat.ulozone) {
                        Text(stringResource(R.string.puzzle_brawo, staat.ruchy), style = MaterialTheme.typography.titleLarge, color = ZIELONY)
                        Knop(stringResource(R.string.puzzle_nastepne), null, Modifier.width(300.dp).focusRequester(koniecFr)) { runCatching { kotwica.requestFocus() }; staat.noweZdjecie() }
                    } else {
                        Knop(stringResource(R.string.puzzle_inne), null, Modifier.width(300.dp)) { runCatching { kotwica.requestFocus() }; staat.noweZdjecie() }
                    }
                    Knop(stringResource(R.string.puzzle_rozmiar), null, Modifier.width(300.dp)) { runCatching { kotwica.requestFocus() }; staat.reset() }
                }
            }
        }
    }
}

// ======================= 8. Kalambury ze zdjęć =======================

/** Jedna osoba patrzy na zdjęcie, potem je chowa i pokazuje / opisuje bez słów; reszta zgaduje w 60 s. */
class KalamburyStaat(private val scope: CoroutineScope) {
    /** 0 = oddaj pilota prezenterowi, 1 = tajne zdjęcie, 2 = zgadywanie (zegar), 3 = odsłonięcie */
    var etap by mutableIntStateOf(0)
        private set
    var zdjecie by mutableStateOf<Asset?>(null)
        private set
    var zostalo by mutableIntStateOf(60)
    var odgadniete by mutableStateOf(false)
        private set
    var wynik by mutableIntStateOf(0)
        private set
    var runda by mutableIntStateOf(1)
        private set
    private val pula = ArrayList<Asset>()

    private fun dobierz() {
        scope.launch {
            if (pula.isEmpty()) pula += runCatching { Immich.willekeurig(40) }.getOrDefault(emptyList()).filter { !it.video }.let { l -> Pokazane.wybierz(l, l.size) { it.id } }
            val a = pula.removeFirstOrNull() ?: return@launch
            Pokazane.zapamietaj(listOf(a.id))
            zdjecie = a
        }
    }
    init { dobierz() }

    fun pokaz() { etap = 1 }
    fun ukryj() { etap = 2; zostalo = 60; odgadniete = false }
    fun inne() { zdjecie = null; dobierz() }
    fun koniec(ok: Boolean) { if (etap != 2) return; odgadniete = ok; if (ok) wynik++; etap = 3 }
    fun dalej() { etap = 0; runda++; zdjecie = null; dobierz() }
}

@Composable
fun KalamburyScherm(staat: KalamburyStaat) {
    val fr = remember { FocusRequester() }; val kotwica = remember { FocusRequester() }
    LaunchedEffect(staat.etap, staat.zdjecie == null) { delay(60); fr.przenies() }
    LaunchedEffect(staat.etap) {
        if (staat.etap == 2) while (staat.zostalo > 0 && staat.etap == 2) { delay(1000); if (staat.etap == 2) staat.zostalo-- }
        if (staat.etap == 2 && staat.zostalo == 0) { runCatching { kotwica.requestFocus() }; staat.koniec(false) }
    }
    fun zmien(akcja: () -> Unit) { runCatching { kotwica.requestFocus() }; akcja() }
    Column(Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp, top = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        KotwicaFokusu(kotwica)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.kalambury_tytul), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.kalambury_opis), style = MaterialTheme.typography.bodyMedium, color = Kleur.zacht)
            }
            Text(stringResource(R.string.kalambury_wynik, staat.wynik, staat.runda - if (staat.etap == 3) 0 else 1), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.background(Kleur.vlak, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 8.dp))
        }
        val a = staat.zdjecie
        when (staat.etap) {
            0 -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.kalambury_runda, staat.runda), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.kalambury_oddaj), style = MaterialTheme.typography.titleMedium, color = Kleur.primair)
                Text(stringResource(R.string.kalambury_zasady), style = MaterialTheme.typography.bodyLarge, color = Kleur.zacht)
                if (a == null) Laadpil(true) else Knop(stringResource(R.string.kalambury_pokaz), null, Modifier.width(320.dp).focusRequester(fr)) { zmien { staat.pokaz() } }
            }
            1, 3 -> Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(Kleur.vlak)) {
                    if (a == null) Laadpil(true, Modifier.align(Alignment.Center))
                    else AsyncImage(preview(a.id), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                }
                Column(Modifier.width(340.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (staat.etap == 1) {
                        Text(stringResource(R.string.kalambury_zapamietaj), style = MaterialTheme.typography.titleMedium)
                        Knop(stringResource(R.string.kalambury_ukryj), null, Modifier.width(340.dp).focusRequester(fr)) { zmien { staat.ukryj() } }
                        Knop(stringResource(R.string.kalambury_inne), null, Modifier.width(340.dp)) { staat.inne() }
                    } else {
                        Text(if (staat.odgadniete) stringResource(R.string.kalambury_brawo) else stringResource(R.string.kalambury_czas_minal),
                            style = MaterialTheme.typography.headlineSmall, color = if (staat.odgadniete) ZIELONY else ZOLTY)
                        a?.let { Text(listOfNotNull(it.datum.year.toString(), it.stad).joinToString(" · "), style = MaterialTheme.typography.titleMedium, color = Kleur.zacht) }
                        Knop(stringResource(R.string.kalambury_nastepna), null, Modifier.width(340.dp).focusRequester(fr)) { zmien { staat.dalej() } }
                    }
                }
            }
            else -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("${staat.zostalo}", style = MaterialTheme.typography.displayLarge, color = if (staat.zostalo <= 10) ZOLTY else Kleur.tekst)
                Text(stringResource(R.string.kalambury_zgadujcie), style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Knop(stringResource(R.string.kalambury_odgadniete), null, Modifier.width(280.dp).focusRequester(fr)) { zmien { staat.koniec(true) } }
                    Knop(stringResource(R.string.kalambury_pas), null, Modifier.width(280.dp)) { zmien { staat.koniec(false) } }
                }
            }
        }
    }
}

// ======================= 10. Bingo wspomnień =======================

/** Hasła bingo: zapytanie do wyszukiwania inteligentnego Immich (po angielsku) w kolejności z R.array.bingo_hasla. */
private val BINGO_ZAPYTANIA = listOf(
    "beach", "mountains", "birthday cake", "dog", "cat", "snow", "christmas tree", "bicycle", "car", "sea",
    "forest", "flowers", "swimming pool", "campfire", "boat", "castle", "lake", "picnic", "wedding", "baby",
    "balloons", "ice cream", "tent", "sunset",
)

/** Serwer bingo w sieci domowej: telefony pobierają karty 4×4, telewizor losuje hasła i pokazuje do nich zdjęcia. */
object Bingo {
    private const val TAG = "Bingo"
    var url by mutableStateOf<String?>(null)
        private set
    /** wylosowane hasła (indeksy) w kolejności */
    val wylosowane = mutableStateListOf<Int>()
    @Volatile private var wylosowaneKopia: List<Int> = emptyList()
    var zwyciezca by mutableStateOf<String?>(null)
    var graczy by mutableIntStateOf(0)
        private set
    @Volatile private var gra = 1
    @Volatile private var serwer: ServerSocket? = null
    @Volatile private var kod = ""
    private val glowny = android.os.Handler(android.os.Looper.getMainLooper())
    val hasla: List<String> get() = Taal.ctx.resources.getStringArray(R.array.bingo_hasla).toList()

    fun start() {
        if (serwer != null) return
        val ip = Koppel.eigenIp() ?: return
        val ss = runCatching { ServerSocket(0) }.getOrNull() ?: return
        val tekens = "abcdefghjkmnpqrstuvwxyz23456789"
        val r = SecureRandom()
        kod = String(CharArray(8) { tekens[r.nextInt(tekens.length)] })
        serwer = ss
        url = "http://$ip:${ss.localPort}/$kod"
        thread(name = "Bingo", isDaemon = true) {
            while (true) {
                val s = runCatching { ss.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { obsluz(s) }.onFailure { Log.w(TAG, "żądanie", it) }; runCatching { s.close() } }
            }
        }
    }

    fun zatrzymaj() {
        serwer?.let { runCatching { it.close() } }
        serwer = null; url = null
    }

    fun nowaGra() { gra++; wylosowane.clear(); wylosowaneKopia = emptyList(); zwyciezca = null; graczy = 0 }

    fun losuj(): Int? {
        val wolne = BINGO_ZAPYTANIA.indices.filter { it !in wylosowane }
        val i = wolne.randomOrNull() ?: return null
        wylosowane += i; wylosowaneKopia = wylosowane.toList()
        return i
    }

    /** Karta 4×4 zawiera linię (wiersz / kolumna / przekątna) samych wylosowanych haseł. */
    private fun maLinie(karta: List<Int>, los: List<Int>): Boolean {
        if (karta.size != 16) return false
        val ok = karta.map { it in los }
        val linie = (0 until 4).map { r -> (0 until 4).map { r * 4 + it } } + (0 until 4).map { c -> (0 until 4).map { it * 4 + c } } +
            listOf(listOf(0, 5, 10, 15), listOf(3, 6, 9, 12))
        return linie.any { l -> l.all { ok[it] } }
    }

    private fun obsluz(s: Socket) {
        s.soTimeout = 20_000
        val uit = s.getOutputStream()
        val a = s.inetAddress
        if (!(a.isSiteLocalAddress || a.isLinkLocalAddress || a.isLoopbackAddress)) { odp(uit, 403, "text/plain", "403".toByteArray()); return }
        val wej = s.getInputStream().buffered()
        val pierwsza = linia(wej) ?: return
        while (true) { val l = linia(wej) ?: break; if (l.isEmpty()) break }
        val czesci = pierwsza.split(' ')
        if (czesci.size < 2) return
        val pelna = czesci[1]
        val sciezka = pelna.substringBefore('?').trimEnd('/')
        val q = pelna.substringAfter('?', "").split('&').filter { '=' in it }.associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        if (kod.isEmpty() || !(sciezka == "/$kod" || sciezka.startsWith("/$kod/"))) { odp(uit, 403, "text/plain", "403".toByteArray()); return }
        val reszta = sciezka.removePrefix("/$kod")
        when (reszta) {
            "" -> odp(uit, 200, "text/html; charset=utf-8", strona().toByteArray())
            "/api/start" -> {
                glowny.post { graczy++ }
                val karta = BINGO_ZAPYTANIA.indices.shuffled().take(16)
                val o = JSONObject().put("gra", gra).put("karta", JSONArray(karta)).put("hasla", JSONArray(hasla))
                    .put("t", JSONObject().put("tytul", Taal.s(R.string.bingo_tytul)).put("imie", Taal.s(R.string.bingo_imie)).put("bingo", Taal.s(R.string.bingo_przycisk))
                        .put("zasady", Taal.s(R.string.bingo_zasady_tel)).put("wygral", Taal.s(R.string.bingo_wygral_tel)).put("nie", Taal.s(R.string.bingo_jeszcze_nie)))
                odp(uit, 200, "application/json", o.toString().toByteArray())
            }
            "/api/stan" -> odp(uit, 200, "application/json", JSONObject().put("gra", gra).put("los", JSONArray(wylosowaneKopia))
                .put("zwyciezca", zwyciezca ?: JSONObject.NULL).toString().toByteArray())
            "/api/bingo" -> {
                val karta = q["karta"].orEmpty().split(',').mapNotNull { it.toIntOrNull() }
                val ok = q["gra"]?.toIntOrNull() == gra && maLinie(karta, wylosowaneKopia)
                if (ok) { val imie = q["imie"].orEmpty().take(30).ifBlank { "?" }; glowny.post { if (zwyciezca == null) zwyciezca = imie } }
                odp(uit, 200, "application/json", JSONObject().put("ok", ok).toString().toByteArray())
            }
            else -> odp(uit, 404, "text/plain", "404".toByteArray())
        }
    }

    private fun odp(uit: OutputStream, k: Int, typ: String, b: ByteArray) {
        uit.write("HTTP/1.1 $k X\r\nContent-Type: $typ\r\nContent-Length: ${b.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".toByteArray())
        uit.write(b); uit.flush()
    }

    private fun linia(w: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = w.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
            if (sb.length > 8192) return null
        }
    }

    // Strona w telefonie (bez dolara w JavaScript — to napis Kotlina)
    private fun strona() = """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Bingo</title><style>
:root{color-scheme:dark}body{margin:0 auto;background:#0a0a0a;color:#e5e7eb;font:16px/1.4 -apple-system,Roboto,sans-serif;padding:14px;max-width:520px}
h1{font-size:22px;margin:4px 0 8px}p{color:#a1a1aa;font-size:14px;margin:0 0 10px}input{width:100%;box-sizing:border-box;font:inherit;color:#fff;background:#262629;border:1px solid #3a3a3f;border-radius:10px;padding:12px;margin-bottom:12px}
#k{display:grid;grid-template-columns:repeat(4,1fr);gap:6px}#k div{aspect-ratio:1;display:flex;align-items:center;justify-content:center;text-align:center;font-size:13px;font-weight:600;background:#1b1b1d;border-radius:10px;padding:4px;color:#71717a;user-select:none}
#k div.w{color:#e5e7eb;background:#2a2f45}#k div.z{background:#16a34a;color:#fff}
#b{width:100%;margin-top:14px;background:#f5b83d;color:#1a1200;border:0;border-radius:12px;padding:16px;font:inherit;font-size:20px;font-weight:800}#b:disabled{opacity:.35}
#m{margin-top:12px;font-size:18px;text-align:center}
</style></head><body><h1 id="tyt">Bingo</h1><p id="zas"></p><input id="imie"><div id="k"></div><button id="b" disabled>BINGO!</button><div id="m"></div>
<script>
var B=location.pathname.replace(/\/+${'$'}/,''),T={},H=[],K=[],Z={},L=[],G=0;
function rys(){var k=document.getElementById('k');k.innerHTML='';K.forEach(function(h,i){var d=document.createElement('div');d.textContent=H[h];
var w=L.indexOf(h)>=0;if(w)d.className='w';if(Z[i]&&w)d.className='z';d.onclick=function(){if(L.indexOf(h)<0)return;Z[i]=!Z[i];zapisz();rys()};k.appendChild(d)});
document.getElementById('b').disabled=!linia()}
function linia(){var ok=K.map(function(h,i){return Z[i]&&L.indexOf(h)>=0});var l=[];for(var r=0;r<4;r++){l.push([r*4,r*4+1,r*4+2,r*4+3]);l.push([r,r+4,r+8,r+12])}
l.push([0,5,10,15]);l.push([3,6,9,12]);return l.some(function(x){return x.every(function(i){return ok[i]})})}
function zapisz(){try{localStorage.setItem('bingo',JSON.stringify({g:G,k:K,z:Z,b:B}))}catch(e){}}
function start(){fetch(B+'/api/start').then(function(r){return r.json()}).then(function(j){T=j.t;H=j.hasla;
document.getElementById('tyt').textContent=T.tytul;document.getElementById('zas').textContent=T.zasady;document.getElementById('imie').placeholder=T.imie;
document.getElementById('b').textContent=T.bingo;var s=null;try{s=JSON.parse(localStorage.getItem('bingo'))}catch(e){}
if(s&&s.g===j.gra&&s.b===B){K=s.k;Z=s.z||{}}else{K=j.karta;Z={}}G=j.gra;zapisz();rys();stan()})}
function stan(){fetch(B+'/api/stan').then(function(r){return r.json()}).then(function(j){if(j.gra!==G){localStorage.removeItem('bingo');start();return}
L=j.los;rys();var m=document.getElementById('m');m.textContent=j.zwyciezca?(T.wygral+' '+j.zwyciezca):''}).catch(function(){}).then(function(){setTimeout(stan,2000)})}
document.getElementById('b').onclick=function(){var imie=document.getElementById('imie').value;fetch(B+'/api/bingo?gra='+G+'&imie='+encodeURIComponent(imie)+'&karta='+K.join(','))
.then(function(r){return r.json()}).then(function(j){if(!j.ok)document.getElementById('m').textContent=T.nie})};
try{document.getElementById('imie').value=localStorage.getItem('bingoImie')||''}catch(e){}
document.getElementById('imie').onchange=function(e){try{localStorage.setItem('bingoImie',e.target.value)}catch(x){}};
start();
</script></body></html>"""
}

class BingoStaat(private val scope: CoroutineScope) {
    var gra by mutableStateOf(false)
        private set
    var haslo by mutableStateOf<Int?>(null)
        private set
    var zdjecie by mutableStateOf<String?>(null)
        private set
    var koniecHasel by mutableStateOf(false)
        private set
    private val uzyte = HashSet<String>()

    init { Bingo.start(); Bingo.nowaGra() }

    fun startStop() { gra = !gra }
    fun nowa() { Bingo.nowaGra(); haslo = null; zdjecie = null; koniecHasel = false; gra = false }

    /** kolejne hasło + zdjęcie z rodzinnego albumu do niego */
    suspend fun losuj() {
        val i = Bingo.losuj() ?: run { koniecHasel = true; gra = false; return }
        haslo = i; zdjecie = null
        val l = runCatching { Immich.zoekSlim(BINGO_ZAPYTANIA[i], 1, false).assets.take(12) }.getOrDefault(emptyList()).filter { it.id !in uzyte }
        l.randomOrNull()?.let { uzyte += it.id; zdjecie = it.id }
    }
}

@Composable
fun BingoScherm(staat: BingoStaat) {
    val fr = remember { FocusRequester() }; val kotwica = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); fr.przenies() }
    DisposableEffect(Unit) { onDispose { Bingo.zatrzymaj() } }
    LaunchedEffect(staat.gra) { while (staat.gra && Bingo.zwyciezca == null) { staat.losuj(); delay(9000) } }
    LaunchedEffect(Bingo.zwyciezca) { if (Bingo.zwyciezca != null && staat.gra) staat.startStop() }
    val hasla = remember { Bingo.hasla }
    Column(Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp, top = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        KotwicaFokusu(kotwica)
        Text(stringResource(R.string.bingo_tytul), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.bingo_opis), style = MaterialTheme.typography.bodyMedium, color = Kleur.zacht)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.width(300.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val u = Bingo.url
                if (u != null) {
                    val qr = remember(u) { Koppel.qr(u).asImageBitmap() }
                    Image(qr, null, Modifier.size(200.dp).background(Color.White, RoundedCornerShape(12.dp)).padding(10.dp), filterQuality = FilterQuality.None)
                    Text(u, style = MaterialTheme.typography.labelMedium, color = Kleur.primair)
                    Text(stringResource(R.string.bingo_telefony, Bingo.graczy), style = MaterialTheme.typography.labelLarge, color = Kleur.zacht)
                } else Text(stringResource(R.string.fout_geen_netwerk), color = ZOLTY)
                Knop(stringResource(if (staat.gra) R.string.bingo_pauza else R.string.bingo_start), null, Modifier.width(300.dp).focusRequester(fr)) { staat.startStop() }
                Knop(stringResource(R.string.bingo_nowa), null, Modifier.width(300.dp)) { staat.nowa() }
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(16.dp)).background(Kleur.vlak), contentAlignment = Alignment.Center) {
                    val w = Bingo.zwyciezca
                    when {
                        w != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("🎉 BINGO! 🎉", style = MaterialTheme.typography.displayMedium, color = Color(0xFFF5B83D))
                            Text(stringResource(R.string.bingo_wygral, w), style = MaterialTheme.typography.headlineMedium)
                        }
                        staat.koniecHasel -> Text(stringResource(R.string.bingo_koniec_hasel), style = MaterialTheme.typography.titleLarge)
                        staat.haslo == null -> Text(stringResource(R.string.bingo_czekam), style = MaterialTheme.typography.titleLarge, color = Kleur.zacht)
                        else -> {
                            staat.zdjecie?.let { AsyncImage(preview(it), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                            Text(hasla.getOrElse(staat.haslo!!) { "" }, style = MaterialTheme.typography.displaySmall, color = Color.White,
                                modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp).background(Color(0xCC000000), RoundedCornerShape(14.dp)).padding(horizontal = 20.dp, vertical = 6.dp))
                        }
                    }
                }
                Text(stringResource(R.string.bingo_wylosowane) + " " + Bingo.wylosowane.joinToString(" · ") { hasla.getOrElse(it) { "" } },
                    style = MaterialTheme.typography.labelLarge, color = Kleur.zacht, maxLines = 2)
            }
        }
    }
}
