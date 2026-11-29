package com.immichclient.tv

import android.util.Log
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/**
 * Zmiany zrobione z telewizora (osoby i albumy), widoczne od razu na ekranach, które mają już wczytane dane: imiona,
 * ukryte i połączone osoby, nazwy albumów. [wersjaOsob] / [wersjaAlbumow] rosną przy każdej zmianie (klucze remember).
 */
object Edycja {
    val imiona = mutableStateMapOf<String, String>()
    val ukryte = mutableStateMapOf<String, Boolean>()
    /** osoby połączone z inną (już nie istnieją) */
    val polaczone = mutableStateMapOf<String, Boolean>()
    val nazwyAlbumow = mutableStateMapOf<String, String>()
    var wersjaOsob by mutableIntStateOf(0)
    var wersjaAlbumow by mutableIntStateOf(0)
    /** rośnie po zmianie zdjęcia głównego osoby (nowe adresy miniatur twarzy) */
    var wersjaGlownych by mutableIntStateOf(0)

    /** Ustaw zdjęcie główne osoby (jej twarz z tego zdjęcia) i odśwież miniatury. */
    fun ustawGlowne(osobaId: String, assetId: String, poSukcesie: () -> Unit = {}) {
        zakres.launch {
            runCatching { Immich.ustawZdjecieOsoby(osobaId, assetId) }
                .onSuccess { wersjaGlownych++; wersjaOsob++; komunikat = Taal.s(R.string.glowne_ustawione); poSukcesie() }
                .onFailure { komunikat = blad(it) }
        }
    }
    /** albumy, z których usunięto zdjęcie w przeglądarce: oś czasu albumu wczytuje się od nowa po jej zamknięciu */
    val doOdswiezenia = HashSet<String>()
    /** zdjęcia odpięte od osoby / przepisane do innej: na siatce przyciemnione (oś czasu nie skacze na początek) */
    val odpiete = mutableStateMapOf<String, Boolean>()
    /**
     * Zakres dla zapisów na serwerze (album, osoba): niezależny od okna, które je zleciło — okno zamyka się od razu,
     * a zapis trwa dalej (wcześniej zamknięcie okna przerywało zapis: „The coroutine scope left the composition”).
     */
    val zakres = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)

    /** krótki komunikat na dole ekranu (pokazuje MainActivity, także nad przeglądarką) */
    var komunikat by mutableStateOf<String?>(null)

    fun imie(p: Persoon) = imiona[p.id] ?: p.naam
    fun widoczna(p: Persoon) = ukryte[p.id] != true && polaczone[p.id] != true && !Instellingen.osobaUkryta(p.id)

    /** Komunikat błędu: brak uprawnienia (stary klucz) albo ogólny. */
    fun blad(e: Throwable): String {
        Log.w("Fotos", "edycja: ${e.message}")
        return if (e.message.orEmpty().startsWith("Immich 403")) Taal.s(R.string.edycja_brak_prawa) else Taal.s(R.string.edycja_blad, e.message.orEmpty().take(80))
    }
}

/**
 * Menu w kółko: ▼ na ostatniej pozycji → pierwsza ([pierwszy]), ▲ na pierwszej → ostatnia (tyle kroków w dół, ile się
 * da). Zwykły ruch zostaje zwykłym ruchem; zwraca true, gdy klawisz obsłużony.
 */
fun menuWKolko(e: androidx.compose.ui.input.key.KeyEvent, fm: androidx.compose.ui.focus.FocusManager, pierwszy: FocusRequester): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    return when (e.key.nativeKeyCode) {
        KeyEvent.KEYCODE_DPAD_DOWN -> { if (!fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)) runCatching { pierwszy.requestFocus() }; true }
        KeyEvent.KEYCODE_DPAD_UP -> {
            if (!fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Up)) {
                var n = 0
                while (n < 80 && fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)) n++
            }
            true
        }
        else -> false
    }
}

/** Pełnoekranowa warstwa z tytułem i przyciskami jeden pod drugim (menu osoby, potwierdzenia). */
@Composable
fun MenuWarstwa(tytul: String, podtytul: String?, sluit: () -> Unit, tresc: @Composable (pierwszy: Modifier) -> Unit) {
    Lagen.Open()
    val fr = remember { FocusRequester() }
    BackHandler { sluit() }
    // kilka prób: pod spodem bywa ekran, który właśnie oddaje fokus (np. lista twarzy w przeglądarce)
    LaunchedEffect(Unit) { delay(40); repeat(8) { if (runCatching { fr.requestFocus() }.isSuccess) return@LaunchedEffect; delay(40) } }
    Box(Modifier.fillMaxSize().background(Color(0xF20A0A0A)).focusVangen().padding(horizontal = 64.dp, vertical = 40.dp)) {
        // przewijane: długie menu (np. podręczne z edycją) nie ucieka poza ekran; w kółko: ▼ z ostatniej pozycji na
        // pierwszą, ▲ z pierwszej na ostatnią
        val fm = androidx.compose.ui.platform.LocalFocusManager.current
        Column(Modifier.widthIn(max = 620.dp).onPreviewKeyEvent { e -> menuWKolko(e, fm, fr) }
            .verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tytul, style = MaterialTheme.typography.displaySmall)
            podtytul?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = Kleur.zacht) }
            Box(Modifier.height(8.dp))
            tresc(Modifier.focusRequester(fr))
        }
    }
}

/**
 * Edycja osoby z jej osi czasu: imię, data urodzenia, ukrycie i połączenie z inną osobą. [tytul] dostaje nowe imię,
 * [poPolaczeniu] zamyka oś czasu (osoba przestała istnieć).
 */
@Composable
fun OsobaMenu(id: String, imie: String, ustawTytul: (String) -> Unit, poPolaczeniu: () -> Unit, komunikat: (String) -> Unit, sluit: () -> Unit) {
    val scope = rememberCoroutineScope()
    val dane by produceState<Pair<Persoon, Boolean>?>(null, id) { value = runCatching { Immich.osoba(id) }.getOrNull() }
    var urodziny by remember { mutableStateOf<LocalDate?>(null) }
    var ukryta by remember { mutableStateOf(false) }
    LaunchedEffect(dane) { dane?.let { urodziny = it.first.urodziny; ukryta = Edycja.ukryte[id] ?: it.second } }
    var okno by remember { mutableStateOf<String?>(null) }
    val bez = stringResource(R.string.persoon_bez_imienia)
    val nazwa = Edycja.imiona[id] ?: imie

    if (okno == null) MenuWarstwa(nazwa.ifBlank { bez }, stringResource(R.string.osoba_edycja_sub), sluit) { pierwszy ->
        Knop(stringResource(R.string.osoba_imie), nazwa.ifBlank { stringResource(R.string.osoba_imie_brak) }, pierwszy.width(560.dp)) { okno = "imie" }
        Knop(stringResource(R.string.osoba_urodziny), urodziny?.format(Formaat.dagJaar) ?: stringResource(R.string.osoba_urodziny_brak), Modifier.width(560.dp)) { okno = "data" }
        Knop(stringResource(if (ukryta) R.string.osoba_pokaz else R.string.osoba_ukryj), stringResource(if (ukryta) R.string.osoba_pokaz_sub else R.string.osoba_ukryj_sub), Modifier.width(560.dp)) {
            val nowe = !ukryta
            Edycja.zakres.launch {
                runCatching { Immich.ukryjOsobe(id, nowe) }
                    .onSuccess { ukryta = nowe; Edycja.ukryte[id] = nowe; Edycja.wersjaOsob++; komunikat(Taal.s(if (nowe) R.string.osoba_ukryta else R.string.osoba_widoczna)) }
                    .onFailure { komunikat(Edycja.blad(it)) }
            }
        }
        Knop(stringResource(R.string.osoba_polacz), stringResource(R.string.osoba_polacz_sub), Modifier.width(560.dp)) { okno = "polacz" }
    }
    when (okno) {
        "imie" -> TekstInvoer(stringResource(R.string.osoba_imie), nazwa, actie = stringResource(R.string.zapisz), wielkie = true, sluit = { okno = null }) { nowe ->
            okno = null
            if (nowe.isNotBlank() && nowe.trim() != nazwa) Edycja.zakres.launch {
                runCatching { Immich.zmienImie(id, nowe) }
                    .onSuccess { Edycja.imiona[id] = nowe.trim(); Edycja.wersjaOsob++; ustawTytul(nowe.trim()); Urodziny.uniewaznij(); Kalendarz.uniewaznij(); Kalendarz.laduj(); komunikat(Taal.s(R.string.zapisano)) }
                    .onFailure { komunikat(Edycja.blad(it)) }
            }
        }
        "data" -> DataUrodzin(nazwa.ifBlank { bez }, urodziny, sluit = { okno = null }) { nowa ->
            okno = null
            Edycja.zakres.launch {
                runCatching { Immich.zmienUrodziny(id, nowa) }
                    .onSuccess { urodziny = nowa; Urodziny.uniewaznij(); Kalendarz.uniewaznij(); Kalendarz.laduj(); komunikat(Taal.s(R.string.zapisano)) }
                    .onFailure { komunikat(Edycja.blad(it)) }
            }
        }
        "polacz" -> {
            val osoby by produceState<List<KiesItem>?>(null) {
                value = runCatching {
                    Immich.wszystkieOsoby().filter { it.id != id && Edycja.widoczna(it) }
                        .map { KiesItem(it.id, Edycja.imie(it).ifBlank { bez }, null, Immich.gezicht(it.id), rond = true) }
                }.getOrDefault(emptyList())
            }
            var cel by remember { mutableStateOf<Pair<String, String>?>(null) }
            val c = cel
            if (c == null) KiesLijst(stringResource(R.string.osoba_polacz_z, nazwa.ifBlank { bez }), osoby, "", sluit = { okno = null }) { cid, cnaam -> cel = cid to cnaam }
            else MenuWarstwa(stringResource(R.string.osoba_polacz_pytanie, nazwa.ifBlank { bez }, c.second), stringResource(R.string.osoba_polacz_uwaga), sluit = { cel = null }) { pierwszy ->
                Knop(stringResource(R.string.anuluj), null, pierwszy.width(420.dp)) { cel = null }
                Knop(stringResource(R.string.osoba_polacz_tak), null, Modifier.width(420.dp)) {
                    Edycja.zakres.launch {
                        runCatching { Immich.polaczOsoby(c.first, listOf(id)) }
                            .onSuccess {
                                Edycja.polaczone[id] = true; Edycja.wersjaOsob++
                                komunikat(Taal.s(R.string.osoba_polaczona, c.second))
                                okno = null; sluit(); poPolaczeniu()
                            }
                            .onFailure { cel = null; komunikat(Edycja.blad(it)) }
                    }
                }
            }
        }
    }
}

/** Cyfra z pilota (0–9, także klawiatura numeryczna); null = inny klawisz. */
fun cyfraKlawisza(kod: Int): Int? = when (kod) {
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> kod - KeyEvent.KEYCODE_0
    in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> kod - KeyEvent.KEYCODE_NUMPAD_0
    else -> null
}

/**
 * Wybór daty urodzenia pilotem: ◀ ▶ pole (dzień / miesiąc / rok) i przyciski obok (▲ ▼ w polu zmienia wartość, więc
 * przyciski są po prawej, nie pod spodem); cyfry z pilota wpisują wartość wprost (np. rok 1987); OK w polu zapisuje.
 */
@Composable
fun DataUrodzin(kto: String, poczatek: LocalDate?, sluit: () -> Unit, tytul: String? = null, zapisz: (LocalDate?) -> Unit) {
    Lagen.Open()
    val start = poczatek ?: LocalDate.of(1990, 1, 1)
    var d by remember { mutableIntStateOf(start.dayOfMonth) }
    var m by remember { mutableIntStateOf(start.monthValue) }
    var r by remember { mutableIntStateOf(start.year) }
    val dzis = LocalDate.now()
    fun dni() = YearMonth.of(r, m).lengthOfMonth()
    val pola = remember { List(3) { FocusRequester() } }
    val zapiszFr = remember { FocusRequester() }
    // wpisywanie cyframi: bufor bieżącego pola
    var bufor by remember { mutableStateOf("") }
    var aktywne by remember { mutableIntStateOf(0) }
    fun wpisz(i: Int, c: Int) {
        if (aktywne != i) { aktywne = i; bufor = "" }
        bufor += c
        val v = bufor.toInt()
        when (i) {
            0 -> {
                if (v in 1..31) d = v.coerceAtMost(dni())
                if (bufor.length >= 2 || v > 3) { bufor = ""; runCatching { pola[1].requestFocus() } }
            }
            1 -> {
                if (v in 1..12) { m = v; d = d.coerceAtMost(dni()) }
                if (bufor.length >= 2 || v > 1) { bufor = ""; runCatching { pola[2].requestFocus() } }
            }
            else -> if (bufor.length >= 4) {
                if (v in 1900..dzis.year) { r = v; d = d.coerceAtMost(dni()) }
                bufor = ""; runCatching { zapiszFr.requestFocus() }
            }
        }
    }
    fun gotowa() = LocalDate.of(r, m, d.coerceAtMost(dni()))
    BackHandler { sluit() }
    LaunchedEffect(Unit) { delay(40); runCatching { pola[0].requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0xF20A0A0A)).focusVangen().padding(horizontal = 64.dp, vertical = 40.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tytul ?: stringResource(R.string.osoba_urodziny), style = MaterialTheme.typography.displaySmall)
            Text(kto + "  ·  " + stringResource(R.string.data_hint), style = MaterialTheme.typography.bodyLarge, color = Kleur.zacht)
            Row(Modifier.padding(vertical = 18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                val miesiace = remember { java.time.format.DateTimeFormatter.ofPattern("LLLL", Taal.locale) }
                fun pokaz(i: Int, tekst: String, dl: Int) = if (aktywne == i && bufor.isNotEmpty()) bufor.padEnd(dl, '_') else tekst
                PoleDaty(pokaz(0, d.toString(), 2), 110, pola[0], { bufor = ""; d = if (d >= dni()) 1 else d + 1 }, { bufor = ""; d = if (d <= 1) dni() else d - 1 },
                    onFocus = { if (aktywne != 0) bufor = ""; aktywne = 0 }, cyfra = { wpisz(0, it) }) { zapisz(gotowa()) }
                PoleDaty(pokaz(1, LocalDate.of(2000, m, 1).format(miesiace).replaceFirstChar { it.titlecase(Taal.locale) }, 2), 240, pola[1],
                    { bufor = ""; m = if (m >= 12) 1 else m + 1; d = d.coerceAtMost(dni()) }, { bufor = ""; m = if (m <= 1) 12 else m - 1; d = d.coerceAtMost(dni()) },
                    onFocus = { if (aktywne != 1) bufor = ""; aktywne = 1 }, cyfra = { wpisz(1, it) }) { zapisz(gotowa()) }
                PoleDaty(pokaz(2, r.toString(), 4), 140, pola[2], { bufor = ""; if (r < dzis.year) r++; d = d.coerceAtMost(dni()) }, { bufor = ""; if (r > 1900) r--; d = d.coerceAtMost(dni()) },
                    onFocus = { if (aktywne != 2) bufor = ""; aktywne = 2 }, cyfra = { wpisz(2, it) }) { zapisz(gotowa()) }
                Spacer(Modifier.width(24.dp))
                // przyciski obok pól: ▶ z roku przechodzi do nich, ▲ ▼ chodzi między nimi
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Knop(stringResource(R.string.zapisz), null, Modifier.width(240.dp).focusRequester(zapiszFr)) { zapisz(gotowa()) }
                    if (poczatek != null) Knop(stringResource(R.string.osoba_urodziny_usun), null, Modifier.width(240.dp)) { zapisz(null) }
                    Knop(stringResource(R.string.anuluj), null, Modifier.width(240.dp)) { sluit() }
                }
            }
            Text(stringResource(R.string.data_cyfry), style = MaterialTheme.typography.labelLarge, color = Kleur.zacht)
        }
    }
}

@Composable
private fun PoleDaty(tekst: String, szer: Int, fr: FocusRequester, wGore: () -> Unit, wDol: () -> Unit, onFocus: () -> Unit = {}, cyfra: (Int) -> Unit = {}, ok: () -> Unit) {
    var focus by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("▲", style = MaterialTheme.typography.titleMedium, color = if (focus) Color.White else Color.Transparent)
        Box(
            Modifier.width(szer.dp).height(72.dp).focusRequester(fr).onFocusChanged { focus = it.isFocused; if (it.isFocused) onFocus() }
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    cyfraKlawisza(e.key.nativeKeyCode)?.let { cyfra(it); return@onPreviewKeyEvent true }
                    when (e.key.nativeKeyCode) {
                        KeyEvent.KEYCODE_DPAD_UP -> { wGore(); true }
                        KeyEvent.KEYCODE_DPAD_DOWN -> { wDol(); true }
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { if (e.nativeKeyEvent.repeatCount == 0) ok(); true }
                        else -> false
                    }
                }
                .focusable()
                .background(if (focus) Kleur.primair else Kleur.vlak, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(tekst, style = MaterialTheme.typography.headlineMedium, color = if (focus) Kleur.opPrimair else Kleur.tekst, textAlign = TextAlign.Center, maxLines = 1)
        }
        Text("▼", style = MaterialTheme.typography.titleMedium, color = if (focus) Color.White else Color.Transparent)
    }
}

/**
 * Dodawanie do albumu z przeglądarki: lista albumów (ostatnio zmieniane na górze) z „Nowy album…” na początku.
 * [ids] = to zdjęcie albo zaznaczone (koszyk z ▼ → Zaznacz). Wynik jako krótki komunikat.
 */
@Composable
fun AlbumWybor(ids: List<String>, komunikat: (String) -> Unit, sluit: () -> Unit) {
    val scope = rememberCoroutineScope()
    val nowy = stringResource(R.string.album_nowy)
    val albumy by produceState<List<KiesItem>?>(null, Edycja.wersjaAlbumow) {
        value = runCatching {
            listOf(KiesItem(NOWY, "＋  $nowy", null, null)) +
                Immich.albums().sortedByDescending { it.bijgewerkt }.map { a ->
                    KiesItem(a.id, Edycja.nazwyAlbumow[a.id] ?: a.naam, Taal.s(R.string.album_ile, Taal.getal(a.aantal)), a.omslag?.let { Immich.thumb(it) })
                }
        }.getOrElse { listOf(KiesItem(NOWY, "＋  $nowy", null, null)) }
    }
    var nazwaOkno by remember { mutableStateOf(false) }
    val tytul = if (ids.size == 1) stringResource(R.string.album_dodaj_jedno) else stringResource(R.string.album_dodaj_wiele, Taal.getal(ids.size))
    if (!nazwaOkno) KiesLijst(tytul, albumy, "", sluit = sluit) { id, naam ->
        if (id == NOWY) nazwaOkno = true
        else {
            sluit()
            Edycja.zakres.launch {
                runCatching { Immich.dodajDoAlbumu(id, ids) }
                    .onSuccess { n -> Edycja.wersjaAlbumow++; komunikat(if (n == 0) Taal.s(R.string.album_juz_jest, naam) else Taal.s(R.string.album_dodano, Taal.getal(n), naam)) }
                    .onFailure { komunikat(Edycja.blad(it)) }
            }
        }
    }
    else TekstInvoer(stringResource(R.string.album_nazwa), "", actie = stringResource(R.string.album_utworz), wielkie = true, sluit = { nazwaOkno = false }) { nazwa ->
        if (nazwa.isBlank()) return@TekstInvoer
        sluit()
        Edycja.zakres.launch {
            runCatching { Immich.nowyAlbum(nazwa, ids) }
                .onSuccess { Edycja.wersjaAlbumow++; komunikat(Taal.s(R.string.album_utworzono, nazwa.trim())) }
                .onFailure { komunikat(Edycja.blad(it)) }
        }
    }
}

private const val NOWY = "__nowy_album__"

/** Krótki komunikat edycji (np. „Zapisano”, „Dodano 3 do albumu …”), znika po kilku sekundach. */
@Composable
fun EdycjaKomunikat(modifier: Modifier) {
    val k = Edycja.komunikat
    LaunchedEffect(k) { if (k != null) { delay(4000); Edycja.komunikat = null } }
    androidx.compose.animation.AnimatedVisibility(k != null, modifier.padding(bottom = 60.dp), enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
        Text(k.orEmpty(), style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 3,
            modifier = Modifier.widthIn(max = 900.dp).background(Color(0xF0181822), RoundedCornerShape(20.dp)).padding(horizontal = 24.dp, vertical = 12.dp))
    }
}

/**
 * „Kto to jest?”: twarze bez imienia jedna po drugiej (najczęstsze najpierw). Dla każdej: przypisz do osoby z listy
 * (połączenie), wpisz nowe imię, ukryj albo pomiń. Szybkie porządkowanie z kanapy.
 */
@Composable
fun KtoToJest(sluit: () -> Unit) {
    Lagen.Open()
    val scope = rememberCoroutineScope()
    BackHandler { sluit() }
    val bez by produceState<List<Persoon>?>(null) { value = runCatching { Immich.osobyBezImienia() }.getOrDefault(emptyList()) }
    val znane by produceState<List<Persoon>>(emptyList()) { value = runCatching { Immich.wszystkieOsoby().filter { it.naam.isNotBlank() } }.getOrDefault(emptyList()) }
    var i by remember { mutableIntStateOf(0) }
    var okno by remember { mutableStateOf<String?>(null) }
    val pierwszy = remember { FocusRequester() }
    val lista = bez?.filter { Edycja.widoczna(it) && Edycja.imiona[it.id].isNullOrBlank() }
    val p = lista?.getOrNull(i)
    LaunchedEffect(p?.id, okno) { if (okno == null) { delay(60); runCatching { pierwszy.requestFocus() } } }
    // przypisana / nazwana / ukryta twarz znika z listy, więc ten sam indeks pokazuje następną; „Pomiń” = indeks + 1
    fun zrobione(msg: String) { Edycja.wersjaOsob++; Edycja.komunikat = msg }

    // ◀ ▶ (gdy fokus na przyciskach), kanał ▲▼, ⏮ ⏭: poprzednia / następna twarz bez imienia
    fun idz(d: Int) { val n = lista?.size ?: 0; if (n > 0) i = (i + d).mod(n) }
    Box(Modifier.fillMaxSize().background(Color(0xF7090910)).focusVangen().onPreviewKeyEvent { e ->
        if (okno != null || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (e.key.nativeKeyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_CHANNEL_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS, android.view.KeyEvent.KEYCODE_PAGE_UP -> { idz(-1); true }
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT, android.view.KeyEvent.KEYCODE_CHANNEL_UP, android.view.KeyEvent.KEYCODE_MEDIA_NEXT, android.view.KeyEvent.KEYCODE_PAGE_DOWN -> { idz(1); true }
            else -> false
        }
    }.padding(horizontal = 56.dp, vertical = 32.dp)) {
        Column {
            Text(stringResource(R.string.kto_etyk).uppercase(Taal.locale), style = EtykietaStyl)
            Text(stringResource(R.string.kto_tytul), style = TytulStyl, color = Color.White)
            Text(
                when {
                    lista == null -> stringResource(R.string.laden)
                    p == null -> stringResource(R.string.kto_koniec)
                    else -> stringResource(R.string.kto_sub, Taal.getal(i + 1), Taal.getal(lista.size))
                },
                style = MaterialTheme.typography.bodyLarge, color = Kleur.zacht, modifier = Modifier.padding(bottom = 16.dp),
            )
            if (p == null) {
                if (lista != null) Knop(stringResource(R.string.rechten_sluiten), null, Modifier.width(220.dp).focusRequester(pierwszy)) { sluit() }
                return@Column
            }
            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    coil3.compose.AsyncImage(
                        beeld(Immich.gezicht(p.id)), null,
                        Modifier.size(200.dp).background(Kleur.vlak, androidx.compose.foundation.shape.CircleShape)
                            .clip(androidx.compose.foundation.shape.CircleShape),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    )
                    // kilka zdjęć z tą osobą, żeby łatwiej rozpoznać
                    val zdjecia by produceState<List<Asset>>(emptyList(), p.id) { value = runCatching { Immich.osobaWOkresie(p.id, null, null, 4) }.getOrDefault(emptyList()) }
                    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        zdjecia.forEach { a ->
                            coil3.compose.AsyncImage(beeld(Immich.thumb(a.id)), null, Modifier.size(96.dp).clip(RoundedCornerShape(12.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Knop(stringResource(R.string.kto_to_jest), stringResource(R.string.kto_to_jest_sub), Modifier.width(420.dp).focusRequester(pierwszy)) { okno = "wybierz" }
                    Knop(stringResource(R.string.kto_nowe), stringResource(R.string.kto_nowe_sub), Modifier.width(420.dp)) { okno = "imie" }
                    Knop(stringResource(R.string.osoba_ukryj), stringResource(R.string.osoba_ukryj_sub), Modifier.width(420.dp)) {
                        Edycja.zakres.launch {
                            runCatching { Immich.ukryjOsobe(p.id, true) }
                                .onSuccess { Edycja.ukryte[p.id] = true; zrobione(Taal.s(R.string.osoba_ukryta)) }
                                .onFailure { Edycja.komunikat = Edycja.blad(it) }
                        }
                    }
                    // nawigacja między twarzami bez imienia (także ◀ ▶ na pilocie)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Knop("◀  " + stringResource(R.string.kto_poprzednia), null, Modifier.width(205.dp)) { idz(-1) }
                        Knop(stringResource(R.string.kto_nastepna) + "  ▶", null, Modifier.width(205.dp)) { idz(1) }
                    }
                    Knop(stringResource(R.string.kto_zdjecia), stringResource(R.string.kto_zdjecia_sub), Modifier.width(420.dp)) {
                        val osoba = p
                        Edycja.zakres.launch {
                            runCatching { Immich.osobaWOkresie(osoba.id, null, null, 500) }
                                .onSuccess { l -> if (l.isNotEmpty()) Podreczne.nav?.bekijk(LijstBron(l), 0, Taal.s(R.string.persoon_bez_imienia), false, null) }
                                .onFailure { Edycja.komunikat = Edycja.blad(it) }
                        }
                    }
                }
            }
        }
    }
    val obecna = p ?: return
    when (okno) {
        "imie" -> TekstInvoer(stringResource(R.string.osoba_imie), "", actie = stringResource(R.string.zapisz), wielkie = true, sluit = { okno = null }) { nowe ->
            okno = null
            if (nowe.isNotBlank()) Edycja.zakres.launch {
                runCatching { Immich.zmienImie(obecna.id, nowe) }
                    .onSuccess { Edycja.imiona[obecna.id] = nowe.trim(); zrobione(Taal.s(R.string.zapisano)) }
                    .onFailure { Edycja.komunikat = Edycja.blad(it) }
            }
        }
        "wybierz" -> KiesLijst(
            stringResource(R.string.kto_to_jest),
            znane.filter { Edycja.widoczna(it) }.map { KiesItem(it.id, Edycja.imie(it), null, Immich.gezicht(it.id), rond = true) },
            "", sluit = { okno = null },
        ) { cel, celNaam ->
            okno = null
            Edycja.zakres.launch {
                runCatching { Immich.polaczOsoby(cel, listOf(obecna.id)) }
                    .onSuccess { Edycja.polaczone[obecna.id] = true; zrobione(Taal.s(R.string.osoba_polaczona, celNaam)) }
                    .onFailure { Edycja.komunikat = Edycja.blad(it) }
            }
        }
    }
}
