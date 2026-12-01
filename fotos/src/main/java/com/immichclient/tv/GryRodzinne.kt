package com.immichclient.tv

import android.content.Context
import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/** Obraz zdjęcia jako bitmapa (do pikselizacji, wycinania, puzzli). */
suspend fun bitmapaZdjecia(c: Context, id: String, rozmiar: Int = 900): Bitmap? = runCatching {
    val r = coil3.SingletonImageLoader.get(c).execute(
        coil3.request.ImageRequest.Builder(c).data(Immich.preview(id)).allowHardware(false).size(rozmiar, rozmiar).build(),
    )
    (r as? coil3.request.SuccessResult)?.image?.toBitmap()
}.getOrNull()

/** Wspólny wiersz odpowiedzi do wyboru (A/B/C/D) z zaznaczeniem po odpowiedzi. */
@Composable
private fun Odpowiedzi(opcje: List<String>, dobra: Int, wybrana: Int?, pierwszy: FocusRequester, dalej: FocusRequester, punkty: Int?, onWybor: (Int) -> Unit, onDalej: () -> Unit) {
    Column(Modifier.width(340.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        opcje.forEachIndexed { i, o ->
            val znak = when { wybrana == null -> ""; i == dobra -> "✔ "; i == wybrana -> "✘ "; else -> "" }
            Knop(znak + o, null, (if (i == 0) Modifier.focusRequester(pierwszy) else Modifier).width(340.dp)) { if (wybrana == null) onWybor(i) }
        }
        if (wybrana != null) {
            Text(if (wybrana == dobra) stringResource(R.string.gry_dobrze, punkty ?: 0) else stringResource(R.string.gry_zle, opcje[dobra]),
                style = MaterialTheme.typography.titleMedium, color = if (wybrana == dobra) Color(0xFF86EFAC) else Color(0xFFFCD34D))
            Knop(stringResource(R.string.gra_dalej), null, Modifier.width(340.dp).focusRequester(dalej)) { onDalej() }
        }
    }
}

// ======================= 1. Kto to? =======================

/** Twarz z rozpikselowanego zdjęcia, z każdą chwilą wyraźniejsza; im szybciej odgadniesz, tym więcej punktów. */
class KtoToStaat(private val scope: CoroutineScope, private val ctx: Context) {
    val g = Gracze()
    private val pula = ArrayList<Pair<Asset, Persoon>>()
    private var imiona: List<String> = emptyList()
    var obraz by mutableStateOf<Bitmap?>(null)
        private set
    var opcje by mutableStateOf<List<String>>(emptyList())
        private set
    var dobra by mutableIntStateOf(0)
        private set
    var etap by mutableIntStateOf(0)
    var wybrana by mutableStateOf<Int?>(null)
        private set
    var blad by mutableStateOf<String?>(null)
        private set
    var laduje by mutableStateOf(true)
        private set

    init {
        scope.launch {
            val l = runCatching { Immich.losoweZOsobami(150) }.onFailure { blad = it.message }.getOrDefault(emptyList())
            l.forEach { a -> a.osoby.firstOrNull { it.naam.isNotBlank() && !Instellingen.osobaUkryta(it.id) }?.let { pula += a to it } }
            imiona = pula.map { it.second.naam }.distinct()
            if (imiona.size < 4) blad = Taal.s(R.string.gry_za_malo_osob)
            laduje = false
        }
    }

    fun nowe() {
        if (imiona.size < 4 || pula.isEmpty()) return
        wybrana = null; etap = 0; obraz = null
        val (a, p) = pula.random()
        val inne = imiona.filter { it != p.naam }.shuffled().take(3)
        opcje = (inne + p.naam).shuffled(); dobra = opcje.indexOf(p.naam)
        scope.launch {
            val b = bitmapaZdjecia(ctx, a.id) ?: return@launch
            val t = Immich.twarzOsoby(a.id, p.id)
            obraz = if (t != null) {
                // twarz z marginesem (kwadrat)
                val cx = (t[0] + t[2]) / 2 * b.width; val cy = (t[1] + t[3]) / 2 * b.height
                val bok = (maxOf((t[2] - t[0]) * b.width, (t[3] - t[1]) * b.height) * 1.8f).coerceIn(40f, minOf(b.width, b.height).toFloat())
                val x = (cx - bok / 2).coerceIn(0f, b.width - bok); val y = (cy - bok / 2).coerceIn(0f, b.height - bok)
                Bitmap.createBitmap(b, x.toInt(), y.toInt(), bok.toInt(), bok.toInt())
            } else b
        }
    }

    fun odpowiedz(i: Int) {
        if (wybrana != null) return
        wybrana = i
        if (i == dobra) g.dodaj(punkty())
        etap = KROKI.size
    }
    fun punkty() = listOf(100, 80, 60, 40, 20).getOrElse(etap) { 10 }
    fun dalej() { g.dalej(); if (!g.koniec) nowe() }

    companion object { val KROKI = listOf(6, 10, 16, 28) }
}

@Composable
fun KtoToScherm(staat: KtoToStaat) {
    val pierwszy = remember { FocusRequester() }; val dalej = remember { FocusRequester() }; val kotwica = remember { FocusRequester() }
    LaunchedEffect(staat.opcje, staat.wybrana) { delay(60); if (staat.wybrana == null) pierwszy.przenies() else dalej.przenies() }
    // co 2,5 s wyraźniej
    LaunchedEffect(staat.obraz, staat.wybrana) { while (staat.wybrana == null && staat.obraz != null && staat.etap < KtoToStaat.KROKI.size) { delay(2500); if (staat.wybrana == null) staat.etap++ } }
    Gra(stringResource(R.string.ktoto_tytul), stringResource(R.string.ktoto_opis), staat.g, kotwica, nowaGra = { staat.nowe() }) {
        staat.blad?.let { Text(it, color = Kleur.zacht); return@Gra }
        val b = staat.obraz
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Box(Modifier.size(380.dp).clip(RoundedCornerShape(16.dp)).background(Kleur.vlak), contentAlignment = Alignment.Center) {
                if (b == null) Laadpil(true) else {
                    val n = KtoToStaat.KROKI.getOrNull(staat.etap)
                    val pokaz: ImageBitmap = remember(b, n) { (if (n == null) b else Bitmap.createScaledBitmap(b, n, (n * b.height / b.width).coerceAtLeast(1), true)).asImageBitmap() }
                    Image(pokaz, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = if (n == null) FilterQuality.Medium else FilterQuality.None)
                }
            }
            Odpowiedzi(staat.opcje, staat.dobra, staat.wybrana, pierwszy, dalej, staat.punkty(), { staat.odpowiedz(it) }) { runCatching { kotwica.requestFocus() }; staat.dalej() }
        }
        Text(stringResource(R.string.ktoto_punkty, staat.punkty()), style = MaterialTheme.typography.labelLarge, color = Kleur.zacht)
    }
}

// ======================= 2. Co jest na zdjęciu? =======================

/** Powiększony fragment zdjęcia, który się oddala; zgadujecie miejsce (miasto). Im szybciej, tym więcej punktów. */
class CoJestStaat(private val scope: CoroutineScope) {
    val g = Gracze()
    private var mk: Markers? = null
    private var miasta: List<String> = emptyList()
    var zdjecie by mutableStateOf<String?>(null)
        private set
    var opcje by mutableStateOf<List<String>>(emptyList())
        private set
    var dobra by mutableIntStateOf(0)
        private set
    var wybrana by mutableStateOf<Int?>(null)
        private set
    var pkt by mutableIntStateOf(0)
        private set
    var srodek by mutableStateOf(0.5f to 0.5f)
        private set
    var blad by mutableStateOf<String?>(null)
        private set

    init {
        scope.launch {
            runCatching { Immich.markers() }.onSuccess { m ->
                mk = m
                miasta = m.stad.filterNotNull().groupingBy { it }.eachCount().filter { it.value >= 3 }.keys.toList()
                if (miasta.size < 4) blad = Taal.s(R.string.gdzie_za_malo)
            }.onFailure { blad = it.message }
        }
    }

    fun nowe() {
        val m = mk ?: return
        if (miasta.size < 4) return
        wybrana = null
        val kand = (0 until m.aantal).filter { m.stad[it] in miasta }
        val i = kand.randomOrNull() ?: return
        val dobre = m.stad[i]!!
        opcje = (miasta.filter { it != dobre }.shuffled().take(3) + dobre).shuffled(); dobra = opcje.indexOf(dobre)
        srodek = (0.25f + Math.random().toFloat() * 0.5f) to (0.25f + Math.random().toFloat() * 0.5f)
        zdjecie = m.id[i]
    }

    /** [skala] = powiększenie w chwili odpowiedzi (6 → 1) */
    fun odpowiedz(i: Int, skala: Float) {
        if (wybrana != null) return
        wybrana = i
        pkt = if (i == dobra) (20 + 80 * ((skala - 1f) / 5f)).roundToInt().coerceIn(20, 100) else 0
        g.dodaj(pkt)
    }
    fun dalej() { g.dalej(); if (!g.koniec) nowe() }
}

@Composable
fun CoJestScherm(staat: CoJestStaat) {
    val pierwszy = remember { FocusRequester() }; val dalej = remember { FocusRequester() }; val kotwica = remember { FocusRequester() }
    val skala = remember { Animatable(6f) }
    LaunchedEffect(staat.zdjecie) { skala.snapTo(6f); if (staat.zdjecie != null) skala.animateTo(1f, tween(14_000, easing = LinearEasing)) }
    LaunchedEffect(staat.wybrana) { if (staat.wybrana != null) skala.snapTo(1f) }
    LaunchedEffect(staat.opcje, staat.wybrana) { delay(60); if (staat.wybrana == null) pierwszy.przenies() else dalej.przenies() }
    Gra(stringResource(R.string.cojest_tytul), stringResource(R.string.cojest_opis), staat.g, kotwica, nowaGra = { staat.nowe() }) {
        staat.blad?.let { Text(it, color = Kleur.zacht); return@Gra }
        val id = staat.zdjecie ?: run { Laadpil(true); return@Gra }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Box(Modifier.weight(1f).height(380.dp).clip(RoundedCornerShape(16.dp)).background(Kleur.vlak)) {
                AsyncImage(preview(id), null, Modifier.fillMaxSize().graphicsLayer {
                    scaleX = skala.value; scaleY = skala.value
                    transformOrigin = TransformOrigin(staat.srodek.first, staat.srodek.second)
                }, contentScale = ContentScale.Crop)
            }
            Odpowiedzi(staat.opcje, staat.dobra, staat.wybrana, pierwszy, dalej, staat.pkt, { staat.odpowiedz(it, skala.value) }) { runCatching { kotwica.requestFocus() }; staat.dalej() }
        }
    }
}

// ======================= 3. Ile miał(a) lat? =======================

class IleLatStaat(private val scope: CoroutineScope) {
    val g = Gracze()
    private var osoby: List<Persoon> = emptyList()
    var zdjecie by mutableStateOf<Asset?>(null)
        private set
    var osoba by mutableStateOf<Persoon?>(null)
        private set
    var wiek by mutableIntStateOf(0)
        private set
    var typ by mutableIntStateOf(20)
    var odkryte by mutableStateOf(false)
        private set
    var blad by mutableStateOf<String?>(null)
        private set

    init {
        scope.launch {
            osoby = runCatching { Immich.osobyZUrodzinami().filter { !Instellingen.osobaUkryta(it.id) } }.onFailure { blad = it.message }.getOrDefault(emptyList())
            if (osoby.isEmpty()) blad = Taal.s(R.string.ilelat_brak)
        }
    }

    fun nowe() {
        if (osoby.isEmpty()) return
        odkryte = false; zdjecie = null
        scope.launch {
            repeat(6) {
                val p = osoby.random(); val ur = p.urodziny ?: return@repeat
                val l = runCatching { Immich.osobaLosowo(p.id, ur, LocalDate.now(), 10) }.getOrDefault(emptyList()).filter { !it.przedUrodzeniem(ur) }
                val a = Pokazane.wybierz(l, 1) { it.id }.firstOrNull() ?: return@repeat
                Pokazane.zapamietaj(listOf(a.id))
                osoba = p; wiek = ChronoUnit.YEARS.between(ur, a.datum.toLocalDate()).toInt(); typ = 20; zdjecie = a
                return@launch
            }
        }
    }

    fun potwierdz() { if (odkryte || zdjecie == null) return; odkryte = true; g.dodaj(punkty()) }
    fun punkty() = (100 - 15 * abs(typ - wiek)).coerceAtLeast(0)
    fun dalej() { g.dalej(); if (!g.koniec) nowe() }
}

@Composable
fun IleLatScherm(staat: IleLatStaat) {
    val suwak = remember { FocusRequester() }; val dalej = remember { FocusRequester() }; val kotwica = remember { FocusRequester() }
    LaunchedEffect(staat.zdjecie, staat.odkryte) { delay(60); if (staat.odkryte) dalej.przenies() else suwak.przenies() }
    Gra(stringResource(R.string.ilelat_tytul), stringResource(R.string.ilelat_opis), staat.g, kotwica, nowaGra = { staat.nowe() }) {
        staat.blad?.let { Text(it, color = Kleur.zacht); return@Gra }
        val a = staat.zdjecie ?: run { Laadpil(true); return@Gra }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            AsyncImage(preview(a.id), null, Modifier.weight(1f).height(380.dp).background(Kleur.vlak, RoundedCornerShape(14.dp)), contentScale = ContentScale.Fit)
            Column(Modifier.width(360.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.ilelat_pytanie, staat.osoba?.naam.orEmpty()), style = MaterialTheme.typography.titleLarge)
                SuwakLiczby(staat.typ, 0, 99, suwak, !staat.odkryte, { staat.typ = it }) { staat.potwierdz() }
                Text(stringResource(R.string.ilelat_klawisze), style = MaterialTheme.typography.labelMedium, color = Kleur.zacht)
                if (staat.odkryte) {
                    Text(stringResource(R.string.ilelat_wynik, staat.wiek, staat.punkty()), style = MaterialTheme.typography.titleMedium,
                        color = if (staat.punkty() >= 70) Color(0xFF86EFAC) else Color(0xFFFCD34D))
                    Knop(stringResource(R.string.gra_dalej), null, Modifier.width(360.dp).focusRequester(dalej)) { runCatching { kotwica.requestFocus() }; staat.dalej() }
                }
            }
        }
    }
}

/** Duża liczba do zmiany pilotem: ◀▶ o 1, ▲▼ o 5, OK = potwierdź. */
@Composable
fun SuwakLiczby(wartosc: Int, min: Int, max: Int, fr: FocusRequester, aktywny: Boolean, zmien: (Int) -> Unit, ok: () -> Unit) {
    var focus by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth().height(110.dp).focusRequester(fr).onFocusChanged { focus = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || !aktywny) return@onPreviewKeyEvent false
                when (e.key.nativeKeyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> { zmien((wartosc - 1).coerceAtLeast(min)); true }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { zmien((wartosc + 1).coerceAtMost(max)); true }
                    KeyEvent.KEYCODE_DPAD_UP -> { zmien((wartosc + 5).coerceAtMost(max)); true }
                    KeyEvent.KEYCODE_DPAD_DOWN -> { zmien((wartosc - 5).coerceAtLeast(min)); true }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { if (e.nativeKeyEvent.repeatCount == 0) ok(); true }
                    else -> cyfraKlawisza(e.key.nativeKeyCode)?.let { c -> zmien(((wartosc % 10) * 10 + c).coerceIn(min, max)); true } ?: false
                }
            }.focusable()
            .background(if (focus) Kleur.vlakHoog else Kleur.vlak, RoundedCornerShape(16.dp))
            .border(if (focus) 3.dp else 0.dp, if (focus) Color.White else Color.Transparent, RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center,
    ) { Text("◀  $wartosc  ▶", style = MaterialTheme.typography.displayMedium) }
}

// ======================= 4. Kolejność =======================

/** 4 zdjęcia z różnych lat: OK na zdjęciach od najstarszego do najnowszego; 25 pkt za każde na dobrym miejscu. */
class KolejnoscStaat(private val scope: CoroutineScope) {
    val g = Gracze()
    var zdjecia by mutableStateOf<List<Asset>>(emptyList())
        private set
    val wybor = mutableStateListOf<Int>()
    var odkryte by mutableStateOf(false)
        private set
    var blad by mutableStateOf<String?>(null)
        private set

    fun nowe() {
        wybor.clear(); odkryte = false; zdjecia = emptyList()
        scope.launch {
            val l = runCatching { Immich.willekeurig(80) }.onFailure { blad = it.message }.getOrDefault(emptyList()).filter { !it.video }
            val wgLat = l.groupBy { it.datum.year }
            if (wgLat.size < 4) { blad = Taal.s(R.string.kolejnosc_za_malo); return@launch }
            zdjecia = wgLat.keys.shuffled().take(4).map { wgLat.getValue(it).random() }.shuffled()
        }
    }

    fun wybierz(i: Int) {
        if (odkryte || i in wybor) return
        wybor += i
        if (wybor.size == zdjecia.size) { odkryte = true; g.dodaj(punkty()) }
    }
    fun cofnij() { if (!odkryte && wybor.isNotEmpty()) wybor.removeAt(wybor.lastIndex) }
    /** poprawna kolejność (indeksy od najstarszego) */
    fun dobra(): List<Int> = zdjecia.indices.sortedBy { zdjecia[it].datum }
    fun punkty(): Int { val d = dobra(); return wybor.indices.count { wybor[it] == d.getOrNull(it) } * 25 }
    fun dalej() { g.dalej(); if (!g.koniec) nowe() }
}

@Composable
fun KolejnoscScherm(staat: KolejnoscStaat) {
    val pierwszy = remember { FocusRequester() }; val dalej = remember { FocusRequester() }; val kotwica = remember { FocusRequester() }
    LaunchedEffect(staat.zdjecia, staat.odkryte) { delay(60); if (staat.odkryte) dalej.przenies() else pierwszy.przenies() }
    Gra(stringResource(R.string.kolejnosc_tytul), stringResource(R.string.kolejnosc_opis), staat.g, kotwica, nowaGra = { staat.nowe() }) {
        staat.blad?.let { Text(it, color = Kleur.zacht); return@Gra }
        if (staat.zdjecia.isEmpty()) { Laadpil(true); return@Gra }
        val dobra = staat.dobra()
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            staat.zdjecia.forEachIndexed { i, a ->
                val nr = staat.wybor.indexOf(i)
                Card(onClick = { staat.wybierz(i) }, modifier = (if (i == 0) Modifier.focusRequester(pierwszy) else Modifier).weight(1f).height(300.dp),
                    shape = CardDefaults.shape(RoundedCornerShape(14.dp)), scale = CardDefaults.scale(focusedScale = 1.04f)) {
                    Box(Modifier.fillMaxSize().background(Kleur.vlak)) {
                        AsyncImage(beeld(Immich.thumb(a.id)), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        if (nr >= 0) Text("${nr + 1}", style = MaterialTheme.typography.displaySmall, color = Color.White,
                            modifier = Modifier.align(Alignment.TopStart).padding(8.dp).background(Color(0xCC101018), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp))
                        if (staat.odkryte) {
                            val ok = staat.wybor.getOrNull(dobra.indexOf(i)) == i
                            Text("${a.datum.year}" + (if (ok) " ✔" else " ✘"), style = MaterialTheme.typography.titleLarge, color = if (ok) Color(0xFF86EFAC) else Color(0xFFFCA5A5),
                                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xCC000000)).padding(8.dp))
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!staat.odkryte) {
                Text(stringResource(R.string.kolejnosc_podpowiedz, staat.wybor.size + 1), style = MaterialTheme.typography.titleMedium, color = Kleur.primair)
                if (staat.wybor.isNotEmpty()) Knop(stringResource(R.string.kolejnosc_cofnij), null, Modifier.width(220.dp)) { staat.cofnij() }
            } else {
                Text(stringResource(R.string.gry_pkt, staat.punkty()), style = MaterialTheme.typography.titleMedium)
                Knop(stringResource(R.string.gra_dalej), null, Modifier.width(260.dp).focusRequester(dalej)) { runCatching { kotwica.requestFocus() }; staat.dalej() }
            }
        }
    }
}

// ======================= 6. Które starsze? =======================

/** Dwa zdjęcia z tego samego miejsca z różnych lat: które starsze? Na czas (6 s), szybciej = więcej punktów. */
class StarszeStaat(scope: CoroutineScope) {
    val g = Gracze()
    val kadr = KadrStaat(scope)
    var lewe by mutableStateOf<Asset?>(null)
        private set
    var prawe by mutableStateOf<Asset?>(null)
        private set
    var wybrana by mutableStateOf<Boolean?>(null)
        private set
    var pkt by mutableIntStateOf(0)
        private set
    var start = 0L
    private var ostatnia: ParaKadru? = null

    /** nowa para z „Tego samego kadru”, losowo po stronach */
    fun przyjmij(p: ParaKadru?) {
        if (p == null || p === ostatnia) return
        ostatnia = p; wybrana = null
        if (Math.random() < 0.5) { lewe = p.stare; prawe = p.nowe } else { lewe = p.nowe; prawe = p.stare }
        start = System.currentTimeMillis()
    }
    fun nowe() { if (kadr.para != null && ostatnia == null) przyjmij(kadr.para) else kadr.dalej() }

    fun odpowiedz(lewo: Boolean) {
        if (wybrana != null) return
        val l = lewe ?: return; val r = prawe ?: return
        wybrana = lewo
        val dobrze = if (lewo) l.datum <= r.datum else r.datum <= l.datum
        val czas = ((System.currentTimeMillis() - start) / 1000f).coerceAtMost(6f)
        pkt = if (dobrze) (30 + 70 * (6f - czas) / 6f).roundToInt() else 0
        g.dodaj(pkt)
    }
    fun dalej() { g.dalej(); if (!g.koniec) kadr.dalej() }
}

@Composable
fun StarszeScherm(staat: StarszeStaat) {
    val lewy = remember { FocusRequester() }; val dalej = remember { FocusRequester() }; val kotwica = remember { FocusRequester() }
    LaunchedEffect(staat.kadr.para) { staat.przyjmij(staat.kadr.para) }
    LaunchedEffect(staat.lewe, staat.wybrana) { delay(60); if (staat.wybrana == null) lewy.przenies() else dalej.przenies() }
    Gra(stringResource(R.string.starsze_tytul), stringResource(R.string.starsze_opis), staat.g, kotwica, nowaGra = { staat.nowe() }) {
        if (staat.kadr.brak) { Text(stringResource(R.string.kadr_brak), color = Kleur.zacht); return@Gra }
        val l = staat.lewe; val r = staat.prawe
        if (l == null || r == null || staat.kadr.laduje && staat.wybrana != null) { Laadpil(true); return@Gra }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            listOf(l to true, r to false).forEach { (a, lewo) ->
                Card(onClick = { staat.odpowiedz(lewo) }, modifier = (if (lewo) Modifier.focusRequester(lewy) else Modifier).weight(1f).height(340.dp),
                    shape = CardDefaults.shape(RoundedCornerShape(16.dp)), scale = CardDefaults.scale(focusedScale = 1.03f)) {
                    Box(Modifier.fillMaxSize().background(Kleur.vlak)) {
                        AsyncImage(preview(a.id), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        if (staat.wybrana != null) Text("${a.datum.year}", style = MaterialTheme.typography.displaySmall, color = Color(0xFFF5B83D),
                            modifier = Modifier.align(Alignment.BottomCenter).background(Color(0xCC000000), RoundedCornerShape(10.dp)).padding(horizontal = 14.dp))
                    }
                }
            }
        }
        if (staat.wybrana != null) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (staat.pkt > 0) stringResource(R.string.gry_dobrze, staat.pkt) else stringResource(R.string.starsze_zle), style = MaterialTheme.typography.titleMedium,
                color = if (staat.pkt > 0) Color(0xFF86EFAC) else Color(0xFFFCD34D))
            Knop(stringResource(R.string.gra_dalej), null, Modifier.width(260.dp).focusRequester(dalej)) { runCatching { kotwica.requestFocus() }; staat.dalej() }
        } else Text(stringResource(R.string.starsze_ktore), style = MaterialTheme.typography.titleMedium, color = Kleur.primair)
    }
}

// ======================= 9. Prawda czy fałsz =======================

class PrawdaStaat(private val scope: CoroutineScope) {
    val g = Gracze()
    private val pula = ArrayList<Asset>()
    private var urodziny: Map<String, LocalDate> = emptyMap()
    private var miasta: List<String> = emptyList()
    var zdjecie by mutableStateOf<Asset?>(null)
        private set
    var zdanie by mutableStateOf("")
        private set
    var prawda by mutableStateOf(true)
        private set
    var wyjasnienie by mutableStateOf("")
        private set
    var wybrana by mutableStateOf<Boolean?>(null)
        private set
    var blad by mutableStateOf<String?>(null)
        private set

    init {
        scope.launch {
            pula += runCatching { Immich.losoweZOsobami(150) }.onFailure { blad = it.message }.getOrDefault(emptyList()).filter { !it.video }
            urodziny = DatyUrodzin.wszystkie()
            miasta = pula.mapNotNull { it.stad }.distinct()
            if (pula.isEmpty()) blad = Taal.s(R.string.quiz_brak)
        }
    }

    fun nowe() {
        if (pula.isEmpty()) return
        wybrana = null
        val a = pula.random()
        val rodzaje = buildList {
            add(1)
            if (a.stad != null && miasta.size >= 2) add(0)
            if (a.osoby.any { o -> o.naam.isNotBlank() && urodziny[o.id]?.let { !a.przedUrodzeniem(it) } == true }) add(2)
        }
        val p = Math.random() < 0.5
        when (rodzaje.random()) {
            0 -> {
                val pokaz = if (p) a.stad!! else miasta.filter { it != a.stad }.random()
                zdanie = Taal.s(R.string.prawda_miasto, pokaz); wyjasnienie = Taal.s(R.string.prawda_naprawde_miasto, a.stad!!)
            }
            2 -> {
                val o = a.osoby.first { o -> o.naam.isNotBlank() && urodziny[o.id]?.let { !a.przedUrodzeniem(it) } == true }
                val wiek = ChronoUnit.YEARS.between(urodziny[o.id], a.datum.toLocalDate()).toInt()
                val pokaz = if (p) wiek else (wiek + listOf(-3, -2, -1, 1, 2, 3).random()).coerceAtLeast(0).let { if (it == wiek) wiek + 1 else it }
                zdanie = Taal.s(R.string.prawda_wiek, o.naam, pokaz); wyjasnienie = Taal.s(R.string.prawda_naprawde_wiek, o.naam, wiek)
            }
            else -> {
                val rok = a.datum.year
                val pokaz = if (p) rok else rok + listOf(-4, -3, -2, -1, 1, 2, 3).random()
                zdanie = Taal.s(R.string.prawda_rok, pokaz); wyjasnienie = Taal.s(R.string.prawda_naprawde_rok, rok)
            }
        }
        prawda = p; zdjecie = a
    }

    fun odpowiedz(tak: Boolean) { if (wybrana != null) return; wybrana = tak; if (tak == prawda) g.dodaj(100) }
    fun dalej() { g.dalej(); if (!g.koniec) nowe() }
}

@Composable
fun PrawdaScherm(staat: PrawdaStaat) {
    val pierwszy = remember { FocusRequester() }; val dalej = remember { FocusRequester() }; val kotwica = remember { FocusRequester() }
    LaunchedEffect(staat.zdjecie, staat.wybrana) { delay(60); if (staat.wybrana == null) pierwszy.przenies() else dalej.przenies() }
    Gra(stringResource(R.string.prawda_tytul), stringResource(R.string.prawda_opis), staat.g, kotwica, nowaGra = { staat.nowe() }) {
        staat.blad?.let { Text(it, color = Kleur.zacht); return@Gra }
        val a = staat.zdjecie ?: run { Laadpil(true); return@Gra }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            AsyncImage(preview(a.id), null, Modifier.weight(1f).height(380.dp).background(Kleur.vlak, RoundedCornerShape(14.dp)), contentScale = ContentScale.Fit)
            Column(Modifier.width(360.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("„${staat.zdanie}”", style = MaterialTheme.typography.headlineSmall)
                val w = staat.wybrana
                Knop((if (w == true) (if (staat.prawda) "✔ " else "✘ ") else "") + stringResource(R.string.prawda_tak), null, Modifier.width(360.dp).focusRequester(pierwszy)) { staat.odpowiedz(true) }
                Knop((if (w == false) (if (!staat.prawda) "✔ " else "✘ ") else "") + stringResource(R.string.prawda_nie), null, Modifier.width(360.dp)) { staat.odpowiedz(false) }
                if (w != null) {
                    Text((if (w == staat.prawda) stringResource(R.string.gry_dobrze, 100) + "  " else "") + staat.wyjasnienie, style = MaterialTheme.typography.titleMedium,
                        color = if (w == staat.prawda) Color(0xFF86EFAC) else Color(0xFFFCD34D))
                    Knop(stringResource(R.string.gra_dalej), null, Modifier.width(360.dp).focusRequester(dalej)) { runCatching { kotwica.requestFocus() }; staat.dalej() }
                }
            }
        }
    }
}
