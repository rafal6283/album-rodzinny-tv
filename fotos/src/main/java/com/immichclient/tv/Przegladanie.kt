package com.immichclient.tv

import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import androidx.compose.ui.focus.onFocusChanged
import java.time.format.TextStyle as DniStyl
import java.time.temporal.ChronoUnit

// ======================= Kalendarz zdjęć =======================

/**
 * Kalendarz zdjęć: miesiąc jak kalendarz ścienny — na każdy dzień ze zdjęciami miniatura (ulubione najpierw, inaczej
 * środkowe z dnia). OK = cały dzień w przeglądarce; ◀▶ przy krawędzi albo przyciski = poprzedni / następny miesiąc.
 */
class KalendarzStaat(private val scope: CoroutineScope) {
    var miesiace by mutableStateOf<List<Maand>>(emptyList())
        private set
    var nr by mutableIntStateOf(0)
        private set
    var dni by mutableStateOf<Map<LocalDate, List<Asset>>?>(null)
        private set
    var blad by mutableStateOf<String?>(null)
        private set

    init {
        scope.launch {
            runCatching { Immich.maanden(Filter(), true) }.onSuccess { miesiace = it; laduj() }.onFailure { blad = it.message }
        }
    }

    val miesiac: YearMonth? get() = miesiace.getOrNull(nr)?.let { runCatching { YearMonth.parse(it.sleutel.take(7)) }.getOrNull() }

    /** d = -1 starszy, +1 nowszy (lista miesięcy od najnowszych) */
    fun przesun(d: Int) {
        val n = (nr - d).coerceIn(0, (miesiace.size - 1).coerceAtLeast(0))
        if (n != nr) { nr = n; laduj() }
    }

    private fun laduj() {
        val m = miesiace.getOrNull(nr) ?: return
        dni = null
        scope.launch {
            runCatching { Immich.maand(Filter(), true, m.sleutel) }
                .onSuccess { l -> dni = l.groupBy { it.datum.toLocalDate() }.mapValues { (_, v) -> v.sortedBy { it.datum } } }
                .onFailure { blad = it.message }
        }
    }
}

@Composable
fun KalendarzScherm(staat: KalendarzStaat, nav: Nav) {
    val m = staat.miesiac
    val pierwszy = remember { FocusRequester() }
    val dzisiaj = LocalDate.now()
    LaunchedEffect(staat.dni) { if (staat.dni != null) { delay(60); runCatching { pierwszy.requestFocus() } } }
    Column(Modifier.fillMaxSize().padding(start = 24.dp, end = 40.dp, top = 20.dp)
        .onPreviewKeyEvent { e ->
            // kanał / przewijanie na pilocie: miesiąc wstecz / naprzód
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (e.key.nativeKeyCode) {
                KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_PAGE_DOWN -> { staat.przesun(-1); true }
                KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_PAGE_UP -> { staat.przesun(1); true }
                else -> false
            }
        }) {
        SchermKop(m?.atDay(1)?.toString()?.let { maandTitel(it) } ?: stringResource(R.string.kal_tytul),
            stringResource(R.string.kal_sub), etykieta = stringResource(R.string.kal_tytul)) {
            Keuze(selected = false, onClick = { staat.przesun(-1) }, tekst = "◀  " + stringResource(R.string.kal_starszy))
            Keuze(selected = false, onClick = { staat.przesun(1) }, tekst = stringResource(R.string.kal_nowszy) + "  ▶")
        }
        if (staat.blad != null) Text(stringResource(R.string.laden_mislukt, staat.blad.orEmpty()), color = Kleur.zacht)
        if (m == null || staat.dni == null) { Laadpil(true); return@Column }
        val dni = staat.dni.orEmpty()
        // nagłówek: dni tygodnia od poniedziałku
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            DayOfWeek.entries.forEach { d ->
                Text(d.getDisplayName(DniStyl.SHORT_STANDALONE, Taal.locale), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Kleur.zacht)
            }
        }
        val przesuniecie = m.atDay(1).dayOfWeek.value - 1
        val komorki = List(przesuniecie) { null } + (1..m.lengthOfMonth()).map { m.atDay(it) }
        val pierwszyDzien = komorki.firstOrNull { it != null && dni[it] != null }
        LazyVerticalGrid(GridCells.Fixed(7), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 60.dp)) {
            items(komorki.size) { i ->
                val d = komorki[i]
                val l = d?.let { dni[it] }
                if (d == null) Spacer(Modifier.aspectRatio(1.35f))
                else if (l == null) Box(Modifier.aspectRatio(1.35f).background(Kleur.vlak.copy(alpha = 0.4f), RoundedCornerShape(10.dp)).padding(8.dp)) {
                    Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleMedium, color = if (d == dzisiaj) Kleur.primair else Kleur.zacht.copy(alpha = 0.6f))
                } else {
                    val okladka = l.firstOrNull { it.favoriet && !it.video } ?: l.filter { !it.video }.let { f -> f.getOrNull(f.size / 2) } ?: l[l.size / 2]
                    Card(
                        onClick = { nav.bekijk(LijstBron(l), 0, d.format(Formaat.dagJaar), false, null) },
                        modifier = (if (d == pierwszyDzien) Modifier.focusRequester(pierwszy) else Modifier).aspectRatio(1.35f)
                            .langeOk { nav.bekijk(LijstBron(l), 0, d.format(Formaat.dagJaar), true, null) },
                        shape = CardDefaults.shape(RoundedCornerShape(10.dp)),
                        scale = CardDefaults.scale(focusedScale = 1.1f),
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            AsyncImage(beeld(Immich.thumb(okladka.id)), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent, Color(0x88000000)))))
                            Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleMedium, color = if (d == dzisiaj) Color(0xFFF5B83D) else Color.White,
                                modifier = Modifier.padding(6.dp))
                            Text("${l.size}", style = MaterialTheme.typography.labelSmall, color = Color(0xDDFFFFFF), modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp))
                        }
                    }
                }
            }
        }
    }
}

// ======================= Album w liczbach =======================

class StatystykiStaat(private val scope: CoroutineScope) {
    var lata by mutableStateOf<List<Pair<Int, Int>>>(emptyList())
        private set
    var razem by mutableIntStateOf(0)
        private set
    var najMiesiac by mutableStateOf<Maand?>(null)
        private set
    val osoby = mutableStateListOf<Pair<Persoon, Int>>()
    var miasta by mutableStateOf<List<Pair<String, Int>>>(emptyList())
        private set
    var kraje by mutableStateOf<List<Pair<String, Int>>>(emptyList())
        private set
    /** zdjęcia (id) każdego miasta z rankingu: OK pokazuje dokładnie te zdjęcia */
    var miastaIds: Map<String, List<String>> = emptyMap()
        private set
    /** nazwa kraju w aplikacji → nazwa z Immich (wyszukiwanie po kraju) */
    var krajEn: Map<String, String> = emptyMap()
        private set
    var zMiejscem by mutableIntStateOf(0)
        private set
    var gotowe by mutableStateOf(false)
        private set

    init {
        scope.launch {
            runCatching { Immich.maanden(Filter(), true) }.onSuccess { ms ->
                razem = ms.sumOf { it.aantal }
                najMiesiac = ms.maxByOrNull { it.aantal }
                lata = ms.groupBy { it.sleutel.take(4).toIntOrNull() ?: 0 }.filterKeys { it > 1970 }.map { (r, l) -> r to l.sumOf { it.aantal } }.sortedBy { it.first }
            }
            runCatching { Immich.markers() }.onSuccess { mk ->
                zMiejscem = mk.aantal
                // nazwa miejsca każdego zdjęcia: z Immich, a przy „dokładniejszych nazwach” dla 40 najczęstszych okolic (~1 km)
                // nazwa z usługi lokalizacji (Dyzin, Jatne… zamiast „Celestynów”)
                val nazwa = arrayOfNulls<String>(mk.aantal)
                for (i in 0 until mk.aantal) nazwa[i] = mk.stad[i]
                if (DokladneMiejsca.wlaczone) {
                    val komorki = (0 until mk.aantal).groupBy { i -> "%.2f,%.2f".format(java.util.Locale.US, mk.lat[i], mk.lon[i]) }
                    komorki.values.sortedByDescending { it.size }.take(40).forEach { idx ->
                        val n = DokladneMiejsca.ustal(idx.map { mk.lat[it] }.average(), idx.map { mk.lon[it] }.average())
                        if (n != null) idx.forEach { nazwa[it] = n }
                    }
                }
                val wgMiejsca = (0 until mk.aantal).filter { nazwa[it] != null }.groupBy { nazwa[it]!! }
                miasta = wgMiejsca.entries.sortedByDescending { it.value.size }.take(8).map { it.key to it.value.size }
                miastaIds = wgMiejsca.filterKeys { k -> miasta.any { it.first == k } }.mapValues { (_, v) -> v.map { mk.id[it] } }
                kraje = mk.land.filterNotNull().groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(8).map { it.key to it.value }
                krajEn = (0 until mk.aantal).mapNotNull { i -> mk.land[i]?.let { l -> mk.landEngels.getOrNull(i)?.let { l to it } } }.toMap()
            }
            runCatching { Immich.wszystkieOsoby().filter { Edycja.imie(it).isNotBlank() && Edycja.widoczna(it) && !Instellingen.osobaUkryta(it.id) }.take(30) }.onSuccess { l ->
                val sem = Semaphore(4)
                val z = l.map { p -> async { sem.withPermit { p to (runCatching { Immich.ileZdjecOsoby(p.id) }.getOrDefault(0)) } } }.awaitAll()
                // bez uprawnienia person.statistics liczby są zerowe: wtedy kolejność Immich (najczęstsze najpierw), bez liczb
                osoby.addAll(if (z.all { it.second == 0 }) z.take(10).map { it.first to -1 } else z.sortedByDescending { it.second }.take(10))
            }
            gotowe = true
        }
    }
}

@Composable
fun StatystykiScherm(staat: StatystykiStaat, nav: Nav) {
    val pierwszy = remember { FocusRequester() }
    LaunchedEffect(staat.gotowe) { delay(80); runCatching { pierwszy.requestFocus() } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 24.dp, end = 40.dp, top = 20.dp, bottom = 80.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item { SchermKop(stringResource(R.string.stat_tytul), if (staat.gotowe) stringResource(R.string.stat_sub) else stringResource(R.string.laden), etykieta = stringResource(R.string.etyk_biblioteka)) }
        // duże liczby
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                val lat = staat.lata
                Liczba(Taal.getal(staat.razem), stringResource(R.string.stat_razem), Modifier.focusRequester(pierwszy)) { nav.open(Scherm.KalendarzZdjec(nav.scope)) }
                if (lat.isNotEmpty()) Liczba("${lat.first().first}–${lat.last().first}", stringResource(R.string.stat_lata, lat.size)) {
                    nav.open(Scherm.Lijst(lat.first().first.toString(), null, true, nav.scope) { p -> Immich.zoekTekst(null, "", p, null, ZoekFiltr(rok = lat.first().first)) })
                }
                staat.najMiesiac?.let { m -> Liczba(Taal.getal(m.aantal), stringResource(R.string.stat_naj_miesiac, maandTitel(m.sleutel))) {
                    runCatching { YearMonth.parse(m.sleutel.take(7)) }.getOrNull()?.let { ym -> nav.open(Scherm.Lijst(maandTitel(m.sleutel), null, true, nav.scope) { p -> Immich.zMiesiaca(ym, null, p) }) }
                } }
                if (staat.razem > 0) Liczba("${staat.zMiejscem * 100 / staat.razem}%", stringResource(R.string.stat_z_miejscem))
            }
        }
        // słupki: zdjęcia na rok
        if (staat.lata.isNotEmpty()) item {
            Text(stringResource(R.string.stat_na_rok), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            // słupki: OK na roku = zdjęcia z tego roku
            val dlugo = staat.lata.size > 16
            SlupkiKlik(staat.lata.map { (r, n) -> Triple(if (dlugo) "'" + (r % 100).toString().padStart(2, '0') else "$r", n, false) }, 190.dp, pokazLiczby = false) { i ->
                val rok = staat.lata[i].first
                nav.open(Scherm.Lijst("$rok", null, true, nav.scope) { p -> Immich.zoekTekst(null, "", p, null, ZoekFiltr(rok = rok)) })
            }
        }
        if (staat.osoby.isNotEmpty()) item {
            Text(stringResource(R.string.stat_osoby), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                items(staat.osoby.toList(), key = { it.first.id }) { (p, n) ->
                    Card(onClick = { nav.open(Scherm.Tijdlijn(Edycja.imie(p), Taal.s(R.string.persoon), Filter(persoonId = p.id), true, false, nav.scope)) },
                        modifier = Modifier.width(150.dp), shape = CardDefaults.shape(RoundedCornerShape(16.dp)), scale = CardDefaults.scale(focusedScale = 1.06f)) {
                        Column(Modifier.background(Kleur.vlakHoog).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Gezicht(p, 90.dp)
                            Text(Edycja.imie(p), style = MaterialTheme.typography.titleSmall, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
                            if (n >= 0) Text(pluralStringResource(R.plurals.items, n, n), style = MaterialTheme.typography.labelMedium, color = Kleur.zacht)
                        }
                    }
                }
            }
        }
        if (staat.miasta.isNotEmpty()) item {
            Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                Ranking(stringResource(R.string.stat_miasta), staat.miasta, Modifier.weight(1f)) { m ->
                    val ids = staat.miastaIds[m]
                    if (ids != null) nav.open(Scherm.KaartFotos(m, ids, nav.scope))
                    else nav.open(Scherm.Lijst(m, null, true, nav.scope) { p -> Immich.zoekTekst(null, "", p, null, ZoekFiltr(miasto = m)) })
                }
                Ranking(stringResource(R.string.stat_kraje), staat.kraje, Modifier.weight(1f)) { k ->
                    val en = staat.krajEn[k] ?: k
                    nav.open(Scherm.Lijst(k, null, true, nav.scope) { p -> Immich.zoekTekst(null, "", p, null, ZoekFiltr(kraj = en)) })
                }
            }
        }
    }
}

@Composable
private fun Liczba(wartosc: String, opis: String, modifier: Modifier = Modifier, onKlik: () -> Unit = {}) {
    Card(onClick = onKlik, modifier = modifier.width(205.dp).height(110.dp), shape = CardDefaults.shape(RoundedCornerShape(18.dp)), scale = CardDefaults.scale(focusedScale = 1.04f)) {
        Column(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xFF2C3E58), Color(0xFF1B1B26)))).padding(14.dp)) {
            Text(wartosc, style = MaterialTheme.typography.headlineMedium, color = Color.White, maxLines = 1)
            Text(opis, style = MaterialTheme.typography.labelMedium, color = Color(0xCCFFFFFF), maxLines = 2)
        }
    }
}

/**
 * Wykres słupkowy do wybierania pilotem: każdy słupek to przycisk (◀▶ między słupkami, OK = [onKlik]); na wybranym
 * słupku liczba nad nim. (etykieta, wartość, wyróżniony)
 */
@Composable
fun SlupkiKlik(dane: List<Triple<String, Int, Boolean>>, wysokosc: androidx.compose.ui.unit.Dp, pokazLiczby: Boolean, onKlik: (Int) -> Unit) {
    if (dane.isEmpty()) return
    val maks = dane.maxOf { it.second }.coerceAtLeast(1)
    val slupek = wysokosc - 44.dp
    Row(Modifier.fillMaxWidth().height(wysokosc), horizontalArrangement = Arrangement.spacedBy(if (dane.size > 16) 2.dp else 8.dp), verticalAlignment = Alignment.Bottom) {
        dane.forEachIndexed { i, (etykieta, n, wyr) ->
            var focus by remember { mutableStateOf(false) }
            androidx.tv.material3.Surface(
                onClick = { onKlik(i) },
                modifier = Modifier.weight(1f).fillMaxSize().onFocusChanged { focus = it.isFocused },
                shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1f),
                colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color(0x22FFFFFF)),
            ) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    Text(if (focus || (pokazLiczby && n > 0)) Taal.getal(n) else "", style = MaterialTheme.typography.labelSmall,
                        color = if (focus) Color.White else Kleur.zacht, maxLines = 1, softWrap = false)
                    Box(Modifier.fillMaxWidth(0.75f).height((slupek * n / maks).coerceAtLeast(2.dp))
                        .background(if (focus) Color.White else if (wyr) Color(0xFFF5B83D) else Kleur.primair, RoundedCornerShape(4.dp)))
                    Text(etykieta, style = MaterialTheme.typography.labelSmall, color = if (focus) Color.White else Kleur.zacht, maxLines = 1, softWrap = false,
                        modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

/** Ranking (miasta, kraje): każda pozycja to przycisk — OK otwiera zdjęcia z tego miejsca; przewijanie pilotem. */
@Composable
private fun Ranking(tytul: String, l: List<Pair<String, Int>>, modifier: Modifier, onKlik: (String) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(tytul, style = MaterialTheme.typography.titleLarge)
        val maks = l.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
        l.forEachIndexed { i, (n, ile) ->
            androidx.tv.material3.Surface(
                onClick = { onKlik(n) },
                modifier = Modifier.fillMaxWidth(),
                shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(containerColor = Kleur.vlak, focusedContainerColor = Kleur.primair, focusedContentColor = Kleur.opPrimair),
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}. $n", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                    Box(Modifier.height(10.dp).width((140 * ile / maks).coerceAtLeast(4).dp).background(Color(0xFFF5B83D), RoundedCornerShape(5.dp)))
                    // liczba zawsze widoczna (nie zawija się pod spód przy długim pasku)
                    Text("  " + Taal.getal(ile), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

// ======================= Automatyczne wyjazdy =======================

/**
 * Wyjazdy wykryte automatycznie: miasta poza domem (dom = miasto z największą liczbą zdjęć), zdjęcia z nich pogrupowane
 * w serie dni (przerwa > 3 dni = osobny wyjazd), nakładające się serie z różnych miast łączone. Z każdego wyjazdu
 * pokaz albo album jednym przyciskiem.
 */
class WyjazdyStaat(private val scope: CoroutineScope) {
    class Wyjazd(val od: LocalDate, val doDnia: LocalDate, val miasta: List<String>, val kraj: String?, val zdjecia: List<Asset>) {
        val nazwa get() = listOfNotNull(kraj, miasta.take(2).joinToString(", ")).distinct().joinToString(" · ")
    }

    val lista = mutableStateListOf<Wyjazd>()
    var postep by mutableStateOf(0f)
        private set
    var gotowe by mutableStateOf(false)
        private set
    var blad by mutableStateOf<String?>(null)
        private set
    /** nazwy istniejących albumów (wyjazd z albumem o tej nazwie ma ✓) */
    var albumy by mutableStateOf<Set<String>>(emptySet())

    init {
        scope.launch {
            val mk = runCatching { Immich.markers() }.onFailure { blad = it.message }.getOrNull()
            if (mk == null) { gotowe = true; return@launch }
            albumy = runCatching { Immich.albums().map { it.naam }.toSet() }.getOrDefault(emptySet())
            val licz = mk.stad.filterNotNull().groupingBy { it }.eachCount()
            val dom = licz.maxByOrNull { it.value }?.key
            val kandydaci = licz.filterKeys { it != dom }.entries.filter { it.value >= 5 }.sortedByDescending { it.value }.take(30).map { it.key }
            val serie = ArrayList<Wyjazd>()
            kandydaci.forEachIndexed { i, miasto ->
                postep = (i + 1f) / kandydaci.size.coerceAtLeast(1)
                val zdj = runCatching { Immich.zMiasta(miasto) }.getOrDefault(emptyList()).sortedBy { it.datum }
                var start = 0
                for (k in 1..zdj.size) {
                    val koniec = k == zdj.size || ChronoUnit.DAYS.between(zdj[k - 1].datum.toLocalDate(), zdj[k].datum.toLocalDate()) > 3
                    if (koniec) {
                        val kaw = zdj.subList(start, k)
                        if (kaw.size >= 5) serie += Wyjazd(kaw.first().datum.toLocalDate(), kaw.last().datum.toLocalDate(), listOf(miasto), kaw.firstNotNullOfOrNull { it.land }, kaw.toList())
                        start = k
                    }
                }
            }
            // łączenie nakładających się serii (objazd: kilka miast w tych samych dniach)
            val posort = serie.sortedBy { it.od }
            val wynik = ArrayList<Wyjazd>()
            for (s in posort) {
                val ost = wynik.lastOrNull()
                if (ost != null && !s.od.isAfter(ost.doDnia.plusDays(1))) {
                    wynik[wynik.lastIndex] = Wyjazd(ost.od, maxOf(ost.doDnia, s.doDnia), (ost.miasta + s.miasta).distinct(), ost.kraj ?: s.kraj,
                        (ost.zdjecia + s.zdjecia).distinctBy { it.id }.sortedBy { it.datum })
                } else wynik += s
            }
            lista.addAll(wynik.sortedByDescending { it.od })
            gotowe = true
        }
    }

    fun nazwaAlbumu(w: Wyjazd): String {
        val f = java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy", Taal.locale)
        return w.nazwa + " · " + w.od.format(f).replaceFirstChar { it.titlecase(Taal.locale) }
    }

    fun utworzAlbum(w: Wyjazd) {
        val n = nazwaAlbumu(w)
        Edycja.zakres.launch {
            runCatching { Immich.nowyAlbum(n, w.zdjecia.map { it.id }) }
                .onSuccess { albumy = albumy + n; Edycja.wersjaAlbumow++; Edycja.komunikat = Taal.s(R.string.album_utworzono, n) }
                .onFailure { Edycja.komunikat = Edycja.blad(it) }
        }
    }
}

@Composable
fun WyjazdyScherm(staat: WyjazdyStaat, nav: Nav) {
    PamiecEkranu("wyjazdy")
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 24.dp, end = 40.dp, top = 20.dp, bottom = 80.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            SchermKop(stringResource(R.string.wyj_tytul), stringResource(R.string.wyj_sub), etykieta = stringResource(R.string.sectie_porzadki))
            when {
                staat.blad != null -> Text(stringResource(R.string.laden_mislukt, staat.blad.orEmpty()), color = Kleur.zacht)
                !staat.gotowe -> Text(stringResource(R.string.wyj_szukam, (staat.postep * 100).toInt()), color = Kleur.zacht)
                staat.lista.isEmpty() -> Text(stringResource(R.string.wyj_brak), color = Kleur.zacht)
            }
        }
        items(staat.lista.toList(), key = { it.od.toString() + it.miasta.first() }) { w ->
            val okres = if (w.od == w.doDnia) w.od.format(Formaat.dagJaar) else w.od.format(Formaat.dagKort) + " – " + w.doDnia.format(Formaat.dagJaar)
            val nazwa = staat.nazwaAlbumu(w)
            val jest = nazwa in staat.albumy
            Row(Modifier.fillMaxWidth().background(Kleur.vlak, RoundedCornerShape(16.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                w.zdjecia.filter { !it.video }.let { f -> listOfNotNull(f.getOrNull(0), f.getOrNull(f.size / 2), f.lastOrNull()).distinctBy { it.id } }.forEach { a ->
                    AsyncImage(beeld(Immich.thumb(a.id)), null, Modifier.padding(end = 6.dp).size(96.dp, 72.dp).background(Kleur.vlakHoog, RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(w.nazwa, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    Text(okres + "  ·  " + pluralStringResource(R.plurals.items, w.zdjecia.size, w.zdjecia.size) +
                        (if (w.miasta.size > 2) "  ·  " + w.miasta.drop(2).take(4).joinToString(", ") else ""), style = MaterialTheme.typography.bodyMedium, color = Kleur.zacht, maxLines = 1)
                }
                Keuze(selected = false, onClick = { nav.bekijk(LijstBron(w.zdjecia), 0, w.nazwa, true, null) },
                    modifier = Modifier.pamiecFokusu("wyjazdy", w.od.toString() + w.miasta.first(), pierwszy = w === staat.lista.firstOrNull()), tekst = stringResource(R.string.diashow))
                Spacer(Modifier.width(8.dp))
                if (!Instellingen.bezEdycji) Keuze(selected = jest, onClick = { if (!jest) staat.utworzAlbum(w) }, tekst = stringResource(if (jest) R.string.wyj_album_jest else R.string.wyj_album))
            }
        }
    }
}
