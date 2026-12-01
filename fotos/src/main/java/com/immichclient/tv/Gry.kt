package com.immichclient.tv

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Gracze na zmianę (1–4), po 5 rund na gracza; punkty za każdą rundę. */
class Gracze {
    var ilu by mutableIntStateOf(0)
        private set
    var runda by mutableIntStateOf(0)
        private set
    val punkty = mutableStateListOf<Int>()
    val rund get() = ilu * 5
    val koniec get() = ilu > 0 && runda >= rund
    val ktory get() = if (ilu == 0) 0 else runda % ilu

    fun start(n: Int) { ilu = n; runda = 0; punkty.clear(); repeat(n) { punkty += 0 } }
    fun dodaj(p: Int) { if (ilu > 0) punkty[ktory] = punkty[ktory] + p }
    fun dalej() { runda++ }
    fun reset() { ilu = 0; runda = 0; punkty.clear() }
}

/** Wybór liczby graczy, tablica wyników i ekran końcowy — wspólne dla gier. */
@Composable
internal fun Gra(tytul: String, opis: String, g: Gracze, kotwica: FocusRequester, nowaGra: () -> Unit, runda: @Composable () -> Unit) {
    val fr = remember { FocusRequester() }
    LaunchedEffect(g.ilu, g.koniec) { if (g.ilu == 0 || g.koniec) { delay(60); fr.przenies() } }
    Column(Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp, top = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // fokus czeka tu, gdy znikają przyciski (Dalej, liczba graczy, koniec gry) — inaczej uciekał do bocznego menu
        KotwicaFokusu(kotwica)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tytul, style = MaterialTheme.typography.headlineMedium)
                Text(opis, style = MaterialTheme.typography.bodyMedium, color = Kleur.zacht)
            }
            // tablica wyników: gracz na ruchu podświetlony
            if (g.ilu > 0) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                g.punkty.forEachIndexed { i, p ->
                    val ruch = i == g.ktory && !g.koniec
                    Column(Modifier.background(if (ruch) Kleur.primair else Kleur.vlak, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.gra_gracz, i + 1), style = MaterialTheme.typography.labelMedium, color = if (ruch) Kleur.opPrimair else Kleur.zacht)
                        Text("$p", style = MaterialTheme.typography.titleLarge, color = if (ruch) Kleur.opPrimair else Kleur.tekst)
                    }
                }
            }
        }
        when {
            g.ilu == 0 -> {
                Text(stringResource(R.string.gra_ilu_graczy), style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    (1..4).forEach { n -> Knop("$n", null, (if (n == 1) Modifier.focusRequester(fr) else Modifier).width(120.dp)) { runCatching { kotwica.requestFocus() }; g.start(n); nowaGra() } }
                }
                Text(stringResource(R.string.gra_zasady), style = MaterialTheme.typography.bodyMedium, color = Kleur.zacht)
            }
            g.koniec -> {
                val naj = g.punkty.maxOrNull() ?: 0
                val zwyc = g.punkty.withIndex().filter { it.value == naj }.map { it.index + 1 }
                Text(if (g.ilu == 1) stringResource(R.string.gra_wynik_sam, naj, g.rund * 100) else stringResource(R.string.gra_wygral, zwyc.joinToString(", "), naj),
                    style = MaterialTheme.typography.headlineSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Knop(stringResource(R.string.gra_jeszcze), null, Modifier.width(240.dp).focusRequester(fr)) { runCatching { kotwica.requestFocus() }; g.start(g.ilu); nowaGra() }
                    Knop(stringResource(R.string.gra_inni), null, Modifier.width(240.dp)) { runCatching { kotwica.requestFocus() }; g.reset() }
                }
            }
            else -> {
                Text(stringResource(R.string.gra_runda, g.runda + 1, g.rund) + (if (g.ilu > 1) "  ·  " + stringResource(R.string.gra_ruch, g.ktory + 1) else ""),
                    style = MaterialTheme.typography.titleMedium, color = Kleur.primair)
                runda()
            }
        }
    }
}

// ======================= Gdzie to było? =======================

class GdzieToStaat(private val scope: CoroutineScope) {
    class Miasto(val nazwa: String, val kraj: String?, val lat: Double, val lon: Double)
    class Pytanie(val zdjecie: String, val dobre: Miasto, val opcje: List<Miasto>)

    val g = Gracze()
    var pytanie by mutableStateOf<Pytanie?>(null)
        private set
    var wybor by mutableStateOf<Miasto?>(null)
    var blad by mutableStateOf<String?>(null)
        private set
    private var mk: Markers? = null
    private var miasta: Map<String, Miasto> = emptyMap()

    init {
        scope.launch {
            runCatching { Immich.markers() }.onSuccess { m ->
                mk = m
                val grupy = HashMap<String, MutableList<Int>>()
                for (i in 0 until m.aantal) m.stad[i]?.let { grupy.getOrPut(it) { ArrayList() }.add(i) }
                miasta = grupy.filterValues { it.size >= 3 }.mapValues { (n, l) -> Miasto(n, m.land[l[0]], l.map { m.lat[it] }.average(), l.map { m.lon[it] }.average()) }
                if (miasta.size < 4) blad = Taal.s(R.string.gdzie_za_malo)
            }.onFailure { blad = it.message }
        }
    }

    fun nowe() {
        val m = mk ?: return
        if (miasta.size < 4) return
        wybor = null
        val kandydaci = (0 until m.aantal).filter { m.stad[it] in miasta }
        val i = kandydaci.randomOrNull() ?: return
        val dobre = miasta[m.stad[i]]!!
        // rozpraszacze: jedno blisko (trudniej), reszta losowo
        val inne = miasta.values.filter { it.nazwa != dobre.nazwa }
        val blisko = inne.sortedBy { km(it, dobre) }.take(5).randomOrNull()
        val opcje = (listOfNotNull(blisko) + inne.shuffled()).distinctBy { it.nazwa }.take(3) + dobre
        pytanie = Pytanie(m.id[i], dobre, opcje.shuffled())
    }

    fun odpowiedz(c: Miasto) {
        val p = pytanie ?: return
        if (wybor != null) return
        wybor = c
        g.dodaj(punkty(c, p.dobre))
    }

    fun dalej() { g.dalej(); if (!g.koniec) nowe() }

    companion object {
        fun km(a: Miasto, b: Miasto): Double {
            val r = 6371.0
            val dLat = Math.toRadians(b.lat - a.lat); val dLon = Math.toRadians(b.lon - a.lon)
            val h = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
            return 2 * r * asin(sqrt(h))
        }
        /** 100 za trafienie; za pomyłkę tym mniej, im dalej (500 km ≈ 53, 2000 km ≈ 8) */
        fun punkty(c: Miasto, dobre: Miasto): Int = if (c.nazwa == dobre.nazwa) 100 else (100 * exp(-km(c, dobre) / 800)).roundToInt()
    }
}

@Composable
fun GdzieToScherm(staat: GdzieToStaat, nav: Nav) {
    val pierwszy = remember { FocusRequester() }
    val dalej = remember { FocusRequester() }
    val kotwica = remember { FocusRequester() }
    LaunchedEffect(staat.pytanie, staat.wybor) {
        delay(60)
        if (staat.wybor == null) pierwszy.przenies() else dalej.przenies()
    }
    Gra(stringResource(R.string.gdzie_tytul), stringResource(R.string.gdzie_opis), staat.g, kotwica, nowaGra = { staat.nowe() }) {
        staat.blad?.let { Text(it, color = Kleur.zacht); return@Gra }
        val p = staat.pytanie ?: run { Laadpil(true); return@Gra }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            AsyncImage(preview(p.zdjecie), null, Modifier.weight(1f).height(360.dp).background(Kleur.vlak, RoundedCornerShape(14.dp)), contentScale = ContentScale.Fit)
            Column(Modifier.width(340.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                p.opcje.forEachIndexed { i, c ->
                    val w = staat.wybor
                    val znak = when { w == null -> ""; c.nazwa == p.dobre.nazwa -> "✔ "; c == w -> "✘ "; else -> "" }
                    Knop(znak + c.nazwa, c.kraj, (if (i == 0) Modifier.focusRequester(pierwszy) else Modifier).width(340.dp)) { staat.odpowiedz(c) }
                }
                staat.wybor?.let { w ->
                    val pkt = GdzieToStaat.punkty(w, p.dobre)
                    Text(if (w.nazwa == p.dobre.nazwa) stringResource(R.string.gdzie_dobrze, pkt)
                        else stringResource(R.string.gdzie_pomylka, GdzieToStaat.km(w, p.dobre).roundToInt(), p.dobre.nazwa, pkt),
                        style = MaterialTheme.typography.titleMedium, color = if (w.nazwa == p.dobre.nazwa) Color(0xFF86EFAC) else Color(0xFFFCD34D))
                    Knop(stringResource(R.string.gra_dalej), null, Modifier.width(340.dp).focusRequester(dalej)) { runCatching { kotwica.requestFocus() }; staat.dalej() }
                }
            }
        }
    }
}

// ======================= Zgadnij rok =======================

class ZgadnijRokStaat(private val scope: CoroutineScope) {
    val g = Gracze()
    private val pula = ArrayList<Asset>()
    var zdjecie by mutableStateOf<Asset?>(null)
        private set
    var typ by mutableIntStateOf(LocalDate.now().year - 10)
    var odkryte by mutableStateOf(false)
        private set
    var rokMin by mutableIntStateOf(1990)
        private set
    val rokMax = LocalDate.now().year
    var blad by mutableStateOf<String?>(null)
        private set

    init {
        scope.launch {
            runCatching { Immich.willekeurig(120) }.onSuccess { l ->
                pula.addAll(Pokazane.nowePierwsze(l.filter { !it.video && it.datum.year in 1900..rokMax }))
                rokMin = ((pula.minOfOrNull { it.datum.year } ?: 1990) - 3).coerceAtMost(rokMax - 10)
                if (pula.isEmpty()) blad = Taal.s(R.string.rok_gra_brak)
            }.onFailure { blad = it.message }
        }
    }

    fun nowe() {
        if (pula.isEmpty()) return
        odkryte = false
        zdjecie = pula.removeAt(0).also { pula.add(it); Pokazane.zapamietaj(listOf(it.id)) }
        typ = (rokMin + rokMax) / 2
    }

    fun potwierdz() {
        val a = zdjecie ?: return
        if (odkryte) return
        odkryte = true
        g.dodaj(punkty(typ, a.datum.year))
    }

    fun dalej() { g.dalej(); if (!g.koniec) nowe() }

    companion object {
        /** 100 za dokładny rok, −15 za każdy rok różnicy */
        fun punkty(typ: Int, rok: Int) = (100 - 15 * abs(typ - rok)).coerceAtLeast(0)
    }
}

@Composable
fun ZgadnijRokScherm(staat: ZgadnijRokStaat, nav: Nav) {
    val suwak = remember { FocusRequester() }
    val dalej = remember { FocusRequester() }
    val kotwica = remember { FocusRequester() }
    LaunchedEffect(staat.zdjecie, staat.odkryte) { delay(60); if (staat.odkryte) dalej.przenies() else suwak.przenies() }
    Gra(stringResource(R.string.rok_gra_tytul), stringResource(R.string.rok_gra_opis), staat.g, kotwica, nowaGra = { staat.nowe() }) {
        staat.blad?.let { Text(it, color = Kleur.zacht); return@Gra }
        val a = staat.zdjecie ?: run { Laadpil(true); return@Gra }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            AsyncImage(preview(a.id), null, Modifier.weight(1f).height(360.dp).background(Kleur.vlak, RoundedCornerShape(14.dp)), contentScale = ContentScale.Fit)
            Column(Modifier.width(360.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                var focus by remember { mutableStateOf(false) }
                // suwak lat: ◀▶ o rok, ▲▼ o 5 lat, OK = to mój typ
                Column(
                    Modifier.fillMaxWidth().focusRequester(suwak).onFocusChanged { focus = it.isFocused }
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown || staat.odkryte) return@onPreviewKeyEvent false
                            when (e.key.nativeKeyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> { staat.typ = (staat.typ - 1).coerceAtLeast(staat.rokMin); true }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> { staat.typ = (staat.typ + 1).coerceAtMost(staat.rokMax); true }
                                KeyEvent.KEYCODE_DPAD_UP -> { staat.typ = (staat.typ + 5).coerceAtMost(staat.rokMax); true }
                                KeyEvent.KEYCODE_DPAD_DOWN -> { staat.typ = (staat.typ - 5).coerceAtLeast(staat.rokMin); true }
                                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { if (e.nativeKeyEvent.repeatCount == 0) staat.potwierdz(); true }
                                else -> false
                            }
                        }.focusable()
                        .background(if (focus) Kleur.vlakHoog else Kleur.vlak, RoundedCornerShape(16.dp))
                        .border(if (focus) 3.dp else 0.dp, if (focus) Color.White else Color.Transparent, RoundedCornerShape(16.dp)).padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("◀  ${staat.typ}  ▶", style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.height(10.dp))
                    val deel = (staat.typ - staat.rokMin).toFloat() / (staat.rokMax - staat.rokMin).coerceAtLeast(1)
                    Box(Modifier.fillMaxWidth().height(8.dp).background(Color(0x40FFFFFF), RoundedCornerShape(4.dp))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(deel.coerceIn(0.01f, 1f)).background(Kleur.primair, RoundedCornerShape(4.dp)))
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Text("${staat.rokMin}", style = MaterialTheme.typography.labelSmall, color = Kleur.zacht)
                        Spacer(Modifier.weight(1f))
                        Text("${staat.rokMax}", style = MaterialTheme.typography.labelSmall, color = Kleur.zacht)
                    }
                }
                Text(stringResource(R.string.rok_gra_klawisze), style = MaterialTheme.typography.labelMedium, color = Kleur.zacht)
                if (staat.odkryte) {
                    val rok = a.datum.year
                    val pkt = ZgadnijRokStaat.punkty(staat.typ, rok)
                    Text(stringResource(R.string.rok_gra_wynik, a.datum.toLocalDate().format(Formaat.dagJaar), abs(staat.typ - rok), pkt), style = MaterialTheme.typography.titleMedium,
                        color = if (pkt >= 70) Color(0xFF86EFAC) else Color(0xFFFCD34D))
                    Knop(stringResource(R.string.gra_dalej), null, Modifier.width(360.dp).focusRequester(dalej)) { runCatching { kotwica.requestFocus() }; staat.dalej() }
                }
            }
        }
    }
}
