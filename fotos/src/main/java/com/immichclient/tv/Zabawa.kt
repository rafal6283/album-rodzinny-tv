package com.immichclient.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.TheaterComedy
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Replay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Sekcja Zabawa: quiz, tryb imprezy, film z podróży, jak rosła…, powroty, szukaj po kolorze. */
@Composable
fun ZabawaScherm(nav: Nav) {
    val pierwszy = remember { FocusRequester() }
    var wybor by remember { mutableStateOf(ZabawaPamiec.wybor.also { ZabawaPamiec.wybor = null }) }
    class Pozycja(val klucz: String, val ikona: ImageVector, val tytul: Int, val opis: Int, val kolor: Color)
    val pozycje = listOf(
        Pozycja("quiz", Icons.Filled.Quiz, R.string.quiz_tytul, R.string.quiz_opis, Color(0xFF5B2A4A)),
        Pozycja("impreza", Icons.Filled.Celebration, R.string.impreza_tytul, R.string.impreza_opis, Color(0xFF5C3418)),
        Pozycja("podroz", Icons.Filled.FlightTakeoff, R.string.podroz_tytul, R.string.podroz_opis, Color(0xFF1E2050)),
        Pozycja("rosla", Icons.Filled.ChildCare, R.string.rosla_tytul, R.string.rosla_opis, Color(0xFF22404A)),
        Pozycja("podobni", Icons.Filled.FamilyRestroom, R.string.podobni_tytul, R.string.podobni_opis, Color(0xFF3E3358)),
        Pozycja("kadr", Icons.Filled.CameraAlt, R.string.kadr_tytul, R.string.kadr_opis, Color(0xFF2E4A3A)),
        Pozycja("powroty", Icons.Filled.Replay, R.string.powroty_tytul, R.string.powroty_opis, Color(0xFF2C3E58)),
        Pozycja("kolory", Icons.Filled.Palette, R.string.kolory_tytul, R.string.kolory_opis, Color(0xFF4A2A55)),
        Pozycja("gdzie", Icons.Filled.Public, R.string.gdzie_tytul, R.string.gdzie_opis, Color(0xFF1F4A50)),
        Pozycja("rok", Icons.Filled.HourglassBottom, R.string.rok_gra_tytul, R.string.rok_gra_opis, Color(0xFF50401F)),
        Pozycja("ktoto", Icons.Filled.Face, R.string.ktoto_tytul, R.string.ktoto_opis, Color(0xFF4A2A4A)),
        Pozycja("cojest", Icons.Filled.ZoomIn, R.string.cojest_tytul, R.string.cojest_opis, Color(0xFF1F3F55)),
        Pozycja("ilelat", Icons.Filled.Cake, R.string.ilelat_tytul, R.string.ilelat_opis, Color(0xFF55301F)),
        Pozycja("kolejnosc", Icons.Filled.FormatListNumbered, R.string.kolejnosc_tytul, R.string.kolejnosc_opis, Color(0xFF2F4A2A)),
        Pozycja("starsze", Icons.Filled.Compare, R.string.starsze_tytul, R.string.starsze_opis, Color(0xFF3A3A1F)),
        Pozycja("prawda", Icons.Filled.Rule, R.string.prawda_tytul, R.string.prawda_opis, Color(0xFF2A2A55)),
        Pozycja("memory", Icons.Filled.GridView, R.string.memory_tytul, R.string.memory_opis, Color(0xFF552A3A)),
        Pozycja("puzzle", Icons.Filled.Extension, R.string.puzzle_tytul, R.string.puzzle_opis, Color(0xFF1F4A3F)),
        Pozycja("kalambury", Icons.Filled.TheaterComedy, R.string.kalambury_tytul, R.string.kalambury_opis, Color(0xFF4A3A1F)),
        Pozycja("bingo", Icons.Filled.Casino, R.string.bingo_tytul, R.string.bingo_opis, Color(0xFF3F1F4A)),
        Pozycja("razem", Icons.Filled.Tv, R.string.razem_tytul, R.string.razem_opis, Color(0xFF4A2A3A)),
        Pozycja("turniej", Icons.Filled.EmojiEvents, R.string.turniej_tytul, R.string.turniej_opis, Color(0xFF5A4A1A)),
        Pozycja("pilot", Icons.Filled.PhoneAndroid, R.string.pilot_tytul, R.string.pilot_opis, Color(0xFF2A3550)),
    )
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(start = 24.dp, end = 40.dp, top = 20.dp, bottom = 80.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { SchermKop(stringResource(R.string.sectie_zabawa), stringResource(R.string.zabawa_sub), etykieta = stringResource(R.string.etyk_wspomnienia)) }
        items(pozycje, key = { it.klucz }) { p ->
            Card(
                onClick = {
                    when (p.klucz) {
                        "quiz" -> nav.open(Scherm.Quiz(nav.scope))
                        "impreza" -> nav.open(Scherm.Impreza)
                        "powroty" -> nav.open(Scherm.Powroty(nav.scope))
                        "kolory" -> nav.open(Scherm.Kolory(nav.scope))
                        "kadr" -> nav.open(Scherm.Kadr(nav.scope))
                        "gdzie" -> nav.open(Scherm.GdzieTo(nav.scope))
                        "rok" -> nav.open(Scherm.ZgadnijRok(nav.scope))
                        "ktoto" -> nav.open(Scherm.KtoTo(nav.scope))
                        "cojest" -> nav.open(Scherm.CoJest(nav.scope))
                        "ilelat" -> nav.open(Scherm.IleLat(nav.scope))
                        "kolejnosc" -> nav.open(Scherm.Kolejnosc(nav.scope))
                        "starsze" -> nav.open(Scherm.Starsze(nav.scope))
                        "prawda" -> nav.open(Scherm.Prawda(nav.scope))
                        "memory" -> nav.open(Scherm.Memory(nav.scope))
                        "puzzle" -> nav.open(Scherm.Puzzle(nav.scope))
                        "kalambury" -> nav.open(Scherm.Kalambury(nav.scope))
                        "bingo" -> nav.open(Scherm.BingoGra(nav.scope))
                        "pilot" -> Pilot.otworz()
                        "turniej" -> nav.open(Scherm.Turniej(nav.scope))
                        "razem" -> Podreczne.menu = Taal.s(R.string.razem_tytul) to buildList {
                            if (Razem.prowadze) add(Podreczne.Pozycja(Taal.s(R.string.razem_zakoncz)) { Razem.zakoncz(); Edycja.komunikat = Taal.s(R.string.razem_zakonczono) })
                            else add(Podreczne.Pozycja(Taal.s(R.string.razem_prowadz)) { Razem.zacznijProwadzic(); Edycja.komunikat = Taal.s(R.string.razem_prowadzisz) })
                            add(Podreczne.Pozycja(Taal.s(R.string.razem_dolacz)) { nav.open(Scherm.Ogladamy(nav.scope)) })
                        }
                        else -> wybor = p.klucz // podróż: wybór albumu; jak rosła / kto podobny: wybór osoby
                    }
                },
                modifier = Modifier.pamiecFokusu("zabawa", p.klucz, pierwszy = p.klucz == "quiz").fillMaxWidth().height(150.dp),
                shape = CardDefaults.shape(RoundedCornerShape(20.dp)),
                scale = CardDefaults.scale(focusedScale = 1.05f),
            ) {
                Row(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(p.kolor, Color(0xFF181822)))).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(p.ikona, null, Modifier.size(44.dp), tint = Color.White)
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(stringResource(p.tytul), style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1)
                        Text(stringResource(p.opis), style = MaterialTheme.typography.bodySmall, color = Color(0xCCFFFFFF), maxLines = 3)
                    }
                }
            }
        }
    }
    // powrót do listy wyboru: kafelki Zabawy nie zabierają jej fokusu
    if (wybor == null) PamiecEkranu("zabawa")
    when (wybor) {
        "podroz" -> KiesLijst(stringResource(R.string.podroz_wybierz), albumKeuzes(), "", sluit = { wybor = null }) { id, naam ->
            ZabawaPamiec.wybor = wybor; wybor = null; nav.open(Scherm.Podroz(id, naam, nav.scope))
        }
        "rosla" -> KiesLijst(stringResource(R.string.rosla_wybierz), persoonKeuzes(), "", sluit = { wybor = null }) { id, naam ->
            ZabawaPamiec.wybor = wybor; wybor = null; nav.open(Scherm.Rosniecie(id, naam, nav.scope))
        }
        "podobni" -> KiesLijst(stringResource(R.string.podobni_wybierz), persoonKeuzes(), "", sluit = { wybor = null }) { id, naam ->
            ZabawaPamiec.wybor = wybor; wybor = null; nav.open(Scherm.Podobni(id, naam, nav.scope))
        }
    }
}

// ---------------- Quiz ----------------

/** Pytanie quizu: zdjęcie, rodzaj, 4 odpowiedzi i indeks dobrej. */
/** [osoba] = imię w pytaniu „Ile lat miała Ola?” (rodzaj 3) */
class Pytanie(val zdjecie: Asset, val rodzaj: Int, val odpowiedzi: List<String>, val dobra: Int, val osoba: String? = null)

/**
 * Rodzinny quiz: 10 pytań z losowych zdjęć — gdzie to było (miasto z GPS), który to rok, kto jest na zdjęciu. Jedna
 * wspólna punktacja (gra cała kanapa), na końcu wynik i pokaz zdjęć z pytań.
 */
class QuizStaat(private val scope: CoroutineScope) {
    var pytania by mutableStateOf<List<Pytanie>?>(null)
        private set
    var nr by mutableIntStateOf(0)
    var wybrana by mutableStateOf<Int?>(null)
    var punkty by mutableIntStateOf(0)
    var blad by mutableStateOf(false)
        private set

    init { nowa() }

    fun nowa() {
        pytania = null; nr = 0; wybrana = null; punkty = 0; blad = false
        scope.launch {
            val probka = runCatching { Immich.losoweZOsobami(150) }.getOrDefault(emptyList())
                .let { l -> Pokazane.nowePierwsze(l) } // najpierw zdjęcia, których w quizie jeszcze nie było
            // daty urodzenia: pytanie „Ile lat miała Ola na tym zdjęciu?”
            val urodziny = runCatching { Immich.osobyZUrodzinami() }.getOrDefault(emptyList()).mapNotNull { p -> p.urodziny?.let { p.id to it } }.toMap()
            fun wiek(a: Asset, id: String): Int? = urodziny[id]?.takeIf { u -> !a.przedUrodzeniem(u) }?.let { u -> java.time.temporal.ChronoUnit.YEARS.between(u, a.datum.toLocalDate()).toInt() }?.takeIf { it in 0..100 }
            fun lat(n: Int) = Taal.ctx.resources.getQuantityString(R.plurals.lat, n, n)
            val miasta = probka.mapNotNull { it.stad }.distinct()
            val osoby = probka.flatMap { it.osoby }.filter { it.naam.isNotBlank() && !Instellingen.osobaUkryta(it.id) }.distinctBy { it.id }
            val lista = ArrayList<Pytanie>()
            for (a in probka.shuffled()) {
                if (lista.size >= 10) break
                val rodzaje = buildList {
                    if (a.stad != null && miasta.size >= 4) add(0)
                    add(1)
                    if (a.osoby.any { it.naam.isNotBlank() && !Instellingen.osobaUkryta(it.id) } && osoby.size >= 4) add(2)
                    if (a.osoby.any { it.naam.isNotBlank() && !Instellingen.osobaUkryta(it.id) && wiek(a, it.id) != null }) add(3)
                }
                // różnorodność: rodzaj, którego było najmniej
                val r = rodzaje.minByOrNull { k -> lista.count { it.rodzaj == k } } ?: continue
                var imie: String? = null
                val (dobra, zle) = when (r) {
                    0 -> a.stad!! to miasta.filter { it != a.stad }.shuffled().take(3)
                    1 -> a.datum.year.toString() to (listOf(-3, -2, -1, 1, 2, 3).shuffled().take(3).map { (a.datum.year + it).toString() })
                    3 -> {
                        val kto = a.osoby.first { it.naam.isNotBlank() && !Instellingen.osobaUkryta(it.id) && wiek(a, it.id) != null }
                        val w = wiek(a, kto.id)!!
                        imie = kto.naam
                        // złe odpowiedzi blisko prawdziwego wieku (u małych dzieci ±1–2 lata, u dorosłych do ±6)
                        val rozrzut = if (w < 10) listOf(-2, -1, 1, 2, 3) else listOf(-6, -4, -2, 2, 4, 6)
                        lat(w) to rozrzut.map { w + it }.filter { it >= 0 }.shuffled().take(3).map { lat(it) }
                    }
                    else -> {
                        val kto = a.osoby.first { it.naam.isNotBlank() && !Instellingen.osobaUkryta(it.id) }
                        kto.naam to osoby.filter { o -> a.osoby.none { it.id == o.id } }.shuffled().take(3).map { it.naam }
                    }
                }
                if (zle.size < 3) continue
                val odp = (zle + dobra).shuffled()
                lista.add(Pytanie(a, r, odp, odp.indexOf(dobra), imie))
            }
            if (lista.isEmpty()) blad = true
            Pokazane.zapamietaj(lista.map { it.zdjecie.id })
            pytania = lista
        }
    }

    fun odpowiedz(i: Int) {
        if (wybrana != null) return
        wybrana = i
        if (pytania?.getOrNull(nr)?.dobra == i) punkty++
    }

    fun dalej() { wybrana = null; nr++ }
}

@Composable
fun QuizScherm(staat: QuizStaat, nav: Nav) {
    val pierwszy = remember { FocusRequester() }
    val lista = staat.pytania
    val p = lista?.getOrNull(staat.nr)
    val kotwica = remember { FocusRequester() }
    LaunchedEffect(staat.nr, lista, staat.wybrana) { delay(60); pierwszy.przenies() }
    Box(Modifier.fillMaxSize().padding(start = 24.dp, end = 32.dp, top = 20.dp, bottom = 24.dp)) {
        // fokus czeka tu, gdy znika „Dalej” / pytanie (inaczej uciekał do bocznego menu)
        KotwicaFokusu(kotwica)
        when {
            lista == null -> Column {
                SchermKop(stringResource(R.string.quiz_tytul), stringResource(R.string.laden), etykieta = stringResource(R.string.sectie_zabawa))
                Laadpil(true)
            }
            staat.blad || lista.isEmpty() -> Melding(stringResource(R.string.quiz_brak), null)
            p == null -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                // koniec gry
                Text(stringResource(R.string.quiz_wynik, staat.punkty, lista.size), style = TytulStyl, color = Color.White)
                Text(stringResource(when { staat.punkty >= 9 -> R.string.quiz_brawo; staat.punkty >= 6 -> R.string.quiz_dobrze; else -> R.string.quiz_jeszcze }),
                    style = MaterialTheme.typography.headlineSmall, color = Kleur.zacht, modifier = Modifier.padding(vertical = 16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Knop(stringResource(R.string.quiz_jeszcze_raz), null, Modifier.width(240.dp).focusRequester(pierwszy)) { runCatching { kotwica.requestFocus() }; staat.nowa() }
                    Knop(stringResource(R.string.quiz_pokaz), null, Modifier.width(240.dp)) {
                        nav.bekijk(LijstBron(lista.map { it.zdjecie }), 0, stringResource0Quiz(), true, null)
                    }
                }
            }
            else -> Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                AsyncImage(preview(p.zdjecie.id), null, Modifier.weight(1.4f).fillMaxSize().clip(RoundedCornerShape(20.dp)).background(Kleur.vlak), contentScale = ContentScale.Fit)
                Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.quiz_pytanie_nr, staat.nr + 1, lista.size) + "  ·  " + stringResource(R.string.quiz_punkty, staat.punkty),
                        style = EtykietaStyl)
                    Text(if (p.rodzaj == 3) stringResource(R.string.quiz_ile_lat, p.osoba.orEmpty())
                        else stringResource(when (p.rodzaj) { 0 -> R.string.quiz_gdzie; 1 -> R.string.quiz_kiedy; else -> R.string.quiz_kto }),
                        style = MaterialTheme.typography.headlineMedium, color = Color.White, modifier = Modifier.padding(bottom = 8.dp))
                    p.odpowiedzi.forEachIndexed { i, o ->
                        val w = staat.wybrana
                        val znak = when { w == null -> ""; i == p.dobra -> "✓  "; i == w -> "✗  "; else -> "" }
                        Knop(znak + o, null, (if (i == 0 && w == null) Modifier.focusRequester(pierwszy) else Modifier).fillMaxWidth()) {
                            if (w == null) staat.odpowiedz(i) else { runCatching { kotwica.requestFocus() }; staat.dalej() }
                        }
                    }
                    staat.wybrana?.let { w ->
                        Text(stringResource(if (w == p.dobra) R.string.quiz_dobra else R.string.quiz_zla, p.odpowiedzi[p.dobra]),
                            style = MaterialTheme.typography.titleLarge, color = if (w == p.dobra) Color(0xFF86EFAC) else Color(0xFFFCA5A5), modifier = Modifier.padding(top = 6.dp))
                        Knop(stringResource(R.string.quiz_dalej), null, Modifier.fillMaxWidth().focusRequester(pierwszy)) { runCatching { kotwica.requestFocus() }; staat.dalej() }
                    }
                }
            }
        }
    }
}

private fun stringResource0Quiz() = Taal.s(R.string.quiz_tytul)

/** Wybór osoby / albumu otwarty przed wejściem do „Jak rosła” / „Podróży”: po Wstecz wracamy do tej listy, nie do Zabawy. */
object ZabawaPamiec { var wybor: String? = null }
