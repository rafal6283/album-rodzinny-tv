package com.immichclient.tv

import android.content.Context
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

// ======================= Oglądajmy razem =======================

/**
 * Oglądajmy razem: dwa (i więcej) telewizorów pokazuje to samo zdjęcie w tej samej chwili, także na odległość. Bez
 * wpisywania adresów: telewizor prowadzący zapisuje, co pokazuje, w opisie pustego albumu „Album Rodzinny – oglądamy
 * razem” na serwerze Immich; pozostałe co 2 s odczytują go i pokazują to samo zdjęcie. Działa dla telewizorów na tym
 * samym koncie Immich (np. skonfigurowanych kodem ustawień).
 */
object Razem {
    private const val NAZWA = "Album Rodzinny – oglądamy razem"
    var prowadze by mutableStateOf(false)
    private var albumId: String? = null
    private var ostatnie: String? = null

    private suspend fun album(): String = albumId ?: (Immich.albums().firstOrNull { it.naam == NAZWA }?.id ?: Immich.nowyAlbum(NAZWA, emptyList())).also { albumId = it }

    /** Prowadzący: zdjęcie na ekranie → opis albumu (najwyżej co ~1 s). */
    fun publikuj(assetId: String, tytul: String?) {
        if (!prowadze || assetId == ostatnie) return
        ostatnie = assetId
        Edycja.zakres.launch {
            runCatching {
                val o = JSONObject().put("a", assetId).put("t", System.currentTimeMillis()).put("kto", Koppel.apparaatNaam()).put("tytul", tytul ?: "")
                Immich.ustawOpisAlbumu(album(), o.toString())
            }.onFailure { Log.w("Razem", "publikuj", it) }
        }
    }

    /** Oglądający: (zdjęcie, kto prowadzi, ile sekund temu) albo null. */
    suspend fun odczytaj(): Triple<String, String, Long>? {
        val o = JSONObject(Immich.opisAlbumu(album()).ifBlank { return null })
        val wiek = (System.currentTimeMillis() - o.optLong("t")) / 1000
        return Triple(o.optString("a").ifBlank { return null }, o.optString("kto"), wiek)
    }

    fun zacznijProwadzic() { prowadze = true; ostatnie = null }
    fun zakoncz() { prowadze = false }
}

class OgladamyStaat(private val scope: CoroutineScope) {
    var zdjecie by mutableStateOf<String?>(null)
        private set
    var kto by mutableStateOf("")
        private set
    var staro by mutableStateOf(false)
        private set
    var blad by mutableStateOf<String?>(null)
        private set
    private var job: Job? = null

    fun start() {
        job?.cancel()
        job = scope.launch {
            while (isActive) {
                runCatching { Razem.odczytaj() }.onSuccess { r ->
                    blad = null
                    if (r != null) { zdjecie = r.first; kto = r.second; staro = r.third > 600 } else staro = true
                }.onFailure { blad = it.message }
                delay(2000)
            }
        }
    }
    fun stop() { job?.cancel() }
}

@Composable
fun OgladamyScherm(staat: OgladamyStaat) {
    LaunchedEffect(Unit) { staat.start() }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { staat.stop() } }
    // ekran nie gaśnie, gdy oglądamy razem
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Crossfade(staat.zdjecie, label = "razem") { id ->
            if (id != null) AsyncImage(preview(id), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        Text(
            when {
                staat.blad != null -> stringResource(R.string.laden_mislukt, staat.blad.orEmpty())
                staat.zdjecie == null || staat.staro -> stringResource(R.string.razem_czekam)
                else -> stringResource(R.string.razem_prowadzi, staat.kto)
            },
            style = MaterialTheme.typography.labelLarge, color = Color.White,
            modifier = Modifier.align(Alignment.TopEnd).padding(24.dp).background(Color(0x99000000), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

// ======================= Turniej „Zdjęcie roku” =======================

/** Turniej: pary zdjęć z jednego roku, wybór lepszego (◀ / ▶ albo OK), aż zostanie zwycięzca. */
class TurniejStaat(private val scope: CoroutineScope) {
    var lata by mutableStateOf<List<Int>>(emptyList())
        private set
    var rok by mutableStateOf<Int?>(null)
        private set
    private val runda = ArrayList<Asset>()
    private val dalej = ArrayList<Asset>()
    var para by mutableStateOf<Pair<Asset, Asset>?>(null)
        private set
    var zwyciezca by mutableStateOf<Asset?>(null)
        private set
    var etap by mutableStateOf("")
        private set
    var ladowanie by mutableStateOf(false)
        private set

    init { scope.launch { lata = runCatching { Immich.maanden(Filter(), true).mapNotNull { it.sleutel.take(4).toIntOrNull() }.filter { it > 1970 }.distinct() }.getOrDefault(emptyList()) } }

    fun wybierzRok(r: Int) {
        rok = r; ladowanie = true; zwyciezca = null
        scope.launch {
            // ulubione z tego roku najpierw, dopełnione losowymi; 16 (albo 8) zdjęć
            val ulub = runCatching { Immich.ulubioneZRoku(r, 16) }.getOrDefault(emptyList())
            val los = if (ulub.size < 16) runCatching { Immich.losoweZRoku(r, 40) }.getOrDefault(emptyList()) else emptyList()
            val pula = (ulub.shuffled() + los.shuffled()).filter { !it.video }.distinctBy { it.id }
            val n = if (pula.size >= 16) 16 else if (pula.size >= 8) 8 else if (pula.size >= 4) 4 else pula.size
            runda.clear(); dalej.clear(); runda.addAll(pula.take(n).shuffled())
            ladowanie = false
            nastepna()
        }
    }

    private fun nastepna() {
        if (runda.size < 2) {
            if (dalej.size == 1 && runda.isEmpty()) { zwyciezca = dalej[0]; para = null; return }
            runda.addAll(dalej + runda); dalej.clear()
            if (runda.size == 1) { zwyciezca = runda[0]; para = null; return }
            if (runda.isEmpty()) { para = null; return }
        }
        etap = when (runda.size + dalej.size * 2) { 2 -> Taal.s(R.string.turniej_final); 4 -> Taal.s(R.string.turniej_polfinal); 8 -> Taal.s(R.string.turniej_cwierc); else -> Taal.s(R.string.turniej_runda) }
        para = runda[0] to runda[1]
    }

    fun wybierz(lewe: Boolean) {
        val p = para ?: return
        runda.removeAt(0); runda.removeAt(0)
        dalej += if (lewe) p.first else p.second
        nastepna()
    }

    fun nagrodz() {
        val z = zwyciezca ?: return
        val r = rok ?: return
        Edycja.zakres.launch {
            runCatching { Immich.ocen(z.id, 5); Immich.doAlbumuONazwie(Taal.s(R.string.turniej_album), listOf(z.id), null) }
                .onSuccess { Edycja.wersjaAlbumow++; Edycja.komunikat = Taal.s(R.string.turniej_nagrodzono, r) }
                .onFailure { Edycja.komunikat = Edycja.blad(it) }
        }
    }
    fun odNowa() { rok = null; para = null; zwyciezca = null }
}

@Composable
fun TurniejScherm(staat: TurniejStaat, nav: Nav) {
    val fr = remember { FocusRequester() }
    val prawy = remember { FocusRequester() }
    val kotwica = remember { FocusRequester() }
    LaunchedEffect(staat.para, staat.zwyciezca, staat.rok, staat.ladowanie) { delay(60); fr.przenies() }
    Column(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // fokus czeka tu przy zmianie widoku (rok → pary → zwycięzca), zamiast uciekać do bocznego menu
        KotwicaFokusu(kotwica)
        Text(stringResource(R.string.turniej_tytul) + (staat.rok?.let { " $it" } ?: ""), style = MaterialTheme.typography.headlineMedium)
        val p = staat.para; val z = staat.zwyciezca
        when {
            staat.rok == null -> {
                Text(stringResource(R.string.turniej_wybierz_rok), style = MaterialTheme.typography.bodyLarge, color = Kleur.zacht)
                LazyVerticalGrid(GridCells.Fixed(8), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(staat.lata, key = { it }) { r -> Knop("$r", null, if (r == staat.lata.firstOrNull()) Modifier.focusRequester(fr) else Modifier) { runCatching { kotwica.requestFocus() }; staat.wybierzRok(r) } }
                }
            }
            staat.ladowanie -> Laadpil(true)
            z != null -> {
                Text(stringResource(R.string.turniej_zwyciezca), style = MaterialTheme.typography.titleLarge, color = Color(0xFFF5B83D))
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    AsyncImage(preview(z.id), null, Modifier.weight(1f).height(380.dp).background(Kleur.vlak, RoundedCornerShape(14.dp)), contentScale = ContentScale.Fit)
                    Column(Modifier.width(320.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(z.datum.toLocalDate().format(Formaat.dagJaar) + (z.stad?.let { " · $it" } ?: ""), color = Kleur.zacht)
                        if (!Instellingen.bezEdycji) Knop(stringResource(R.string.turniej_nagrodz), null, Modifier.width(320.dp).focusRequester(fr)) { staat.nagrodz() }
                        Knop(stringResource(R.string.turniej_inny_rok), null, if (Instellingen.bezEdycji) Modifier.width(320.dp).focusRequester(fr) else Modifier.width(320.dp)) { runCatching { kotwica.requestFocus() }; staat.odNowa() }
                    }
                }
            }
            p != null -> {
                Text(staat.etap + "  ·  " + stringResource(R.string.turniej_ktore), style = MaterialTheme.typography.titleMedium, color = Kleur.primair)
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    listOf(p.first to true, p.second to false).forEach { (a, lewe) ->
                        Card(onClick = { runCatching { kotwica.requestFocus() }; staat.wybierz(lewe) }, modifier = (if (lewe) Modifier.focusRequester(fr) else Modifier.focusRequester(prawy)).weight(1f).height(400.dp),
                            shape = CardDefaults.shape(RoundedCornerShape(16.dp)), scale = CardDefaults.scale(focusedScale = 1.03f),
                            border = CardDefaults.border(focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(4.dp, Color(0xFFF5B83D)), shape = RoundedCornerShape(16.dp)))) {
                            AsyncImage(preview(a.id), null, Modifier.fillMaxSize().background(Kleur.vlak), contentScale = ContentScale.Fit)
                        }
                    }
                }
            }
            else -> Text(stringResource(R.string.turniej_za_malo), color = Kleur.zacht)
        }
    }
}

// ======================= Życie w pigułce =======================

/**
 * Życie w pigułce: pokaz z życia osoby — pierwsze zdjęcie, potem po jednym z każdego roku (najchętniej z okolic
 * urodzin), na końcu najnowsze; podpisy z wiekiem („3 lata · 2015”).
 */
object ZyciePigulka {
    fun pokaz(nav: Nav, osobaId: String, imie: String) {
        Edycja.komunikat = Taal.s(R.string.zycie_przygotowuje)
        Edycja.zakres.launch {
            runCatching {
                val ur = DatyUrodzin.dla(osobaId)
                val pierwsze = Immich.osobaWOkresie(osobaId, ur, null, 1, rosnaco = true).firstOrNull() ?: return@runCatching emptyList<Asset>()
                val najnowsze = Immich.osobaWOkresie(osobaId, ur, null, 1).firstOrNull()
                val lista = ArrayList<Asset>().apply { add(pierwsze) }
                for (r in (pierwsze.datum.year + 1)..LocalDate.now().year) {
                    val zUrodzin = ur?.let { u -> runCatching { u.withYear(r) }.getOrNull() }?.let { d ->
                        runCatching { Immich.osobaWDniach(osobaId, d.minusDays(10), d.plusDays(10), 20) }.getOrDefault(emptyList()).filter { !it.video }
                    }.orEmpty()
                    val kand = zUrodzin.ifEmpty { runCatching { Immich.osobaLosowo(osobaId, LocalDate.of(r, 1, 1), LocalDate.of(r, 12, 31), 10) }.getOrDefault(emptyList()) }
                    Pokazane.wybierz(kand, 1) { it.id }.firstOrNull()?.let { lista += it }
                }
                if (najnowsze != null && lista.none { it.id == najnowsze.id }) lista += najnowsze
                lista.filter { !it.przedUrodzeniem(ur) }.sortedBy { it.datum }.also { l ->
                    PodpisyPokazu.mapa.clear()
                    l.forEachIndexed { i, a ->
                        val wiek = ur?.let { wiekNaZdjeciu(it, a) }
                        PodpisyPokazu.mapa[a.id] = listOfNotNull(if (i == 0) Taal.s(R.string.zycie_pierwsze) else null, wiek, "${a.datum.year}", a.stad).joinToString("  ·  ")
                    }
                }
            }.onSuccess { l -> if (l.isEmpty()) Edycja.komunikat = Taal.s(R.string.zycie_brak) else nav.bekijk(LijstBron(l), 0, Taal.s(R.string.zycie_tytul, imie), true, null) }
                .onFailure { Edycja.komunikat = Edycja.blad(it) }
        }
    }
}

// ======================= Albumy offline i pendrive =======================

/**
 * Albumy offline: wybrane albumy zapisane na telewizorze (lista zdjęć w pliku, obrazy w pamięci podręcznej), dostępne
 * także gdy serwer śpi. Odświeżane przy nocnym wczytywaniu.
 */
object OfflineAlbumy {
    var otwarte by mutableStateOf(false)
    var wersja by mutableIntStateOf(0)
        private set
    private fun plik(c: Context, id: String) = File(File(c.filesDir, "offline").apply { mkdirs() }, "$id.json")

    fun ids(): List<String> = Instellingen.offlineAlbumy.split(',').filter { it.isNotBlank() }
    fun jest(id: String) = id in ids()

    fun przelacz(c: Context, id: String, nazwa: String) {
        if (jest(id)) {
            Instellingen.offlineAlbumy = ids().filter { it != id }.joinToString(",")
            plik(c, id).delete(); wersja++
            Edycja.komunikat = Taal.s(R.string.offline_usuniety, nazwa)
        } else {
            Instellingen.offlineAlbumy = (ids() + id).joinToString(",")
            Edycja.komunikat = Taal.s(R.string.offline_zapisuje, nazwa)
            Edycja.zakres.launch(Dispatchers.IO) {
                val n = runCatching { zapisz(c, id, nazwa) }.onFailure { Log.w("Offline", "album", it) }.getOrDefault(0)
                Edycja.komunikat = Taal.s(R.string.offline_gotowy, nazwa, n)
            }
        }
    }

    /** Lista zdjęć do pliku + obrazy (miniatury i podglądy) do pamięci podręcznej; zwraca liczbę zdjęć. */
    suspend fun zapisz(c: Context, id: String, nazwa: String): Int {
        val l = Immich.zAlbumu(id, 1500, wgAlbumu = true)
        val a = JSONArray()
        l.forEach { x ->
            a.put(JSONObject().put("id", x.id).put("r", x.ratio.toDouble()).put("v", x.video).put("d", x.datum.toString())
                .put("s", x.stad ?: JSONObject.NULL).put("l", x.land ?: JSONObject.NULL).put("f", x.favoriet).put("du", x.duur ?: JSONObject.NULL))
        }
        plik(c, id).writeText(JSONObject().put("nazwa", nazwa).put("zdjecia", a).toString())
        val loader = coil3.SingletonImageLoader.get(c)
        for (x in l) runCatching {
            loader.execute(coil3.request.ImageRequest.Builder(c).data(Immich.thumb(x.id)).build())
            if (!x.video) loader.execute(previewVerzoek(c, x.id))
        }
        withContext(Dispatchers.Main) { wersja++ }
        return l.size
    }

    /** Zapisane albumy: (id, nazwa, zdjęcia). */
    fun wczytaj(c: Context): List<Triple<String, String, List<Asset>>> = ids().mapNotNull { id ->
        runCatching {
            val o = JSONObject(plik(c, id).readText())
            val a = o.getJSONArray("zdjecia")
            Triple(id, o.optString("nazwa"), (0 until a.length()).map { i ->
                val x = a.getJSONObject(i)
                Asset(id = x.getString("id"), ratio = x.optDouble("r", 1.0).toFloat(), video = x.optBoolean("v"), thumbhash = null,
                    datum = java.time.LocalDateTime.parse(x.getString("d")), duur = x.optString("du").takeIf { it.isNotBlank() && it != "null" },
                    stad = x.optString("s").takeIf { it.isNotBlank() && it != "null" }, land = x.optString("l").takeIf { it.isNotBlank() && it != "null" },
                    favoriet = x.optBoolean("f"))
            })
        }.getOrNull()
    }

    /** Nocne odświeżanie wszystkich albumów offline. */
    suspend fun odswiez(c: Context) { ids().forEach { id -> runCatching { zapisz(c, id, wczytaj(c).firstOrNull { it.first == id }?.second ?: "") } } }
}

@Composable
fun OfflineAlbumyWarstwa() {
    if (!OfflineAlbumy.otwarte) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val albumy = remember(OfflineAlbumy.wersja) { OfflineAlbumy.wczytaj(ctx) }
    val fr = remember { FocusRequester() }
    BackHandler { OfflineAlbumy.otwarte = false }
    LaunchedEffect(Unit) { delay(60); runCatching { fr.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0xF50A0A0A)).focusVangen().padding(horizontal = 48.dp, vertical = 28.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.offline_tytul), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.offline_sub), style = MaterialTheme.typography.bodyMedium, color = Kleur.zacht)
            if (albumy.isEmpty()) {
                Text(stringResource(R.string.offline_brak), color = Kleur.zacht)
                Knop(stringResource(R.string.actie_klaar), null, Modifier.width(220.dp).focusRequester(fr)) { OfflineAlbumy.otwarte = false }
            }
            LazyVerticalGrid(GridCells.Fixed(4), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
                items(albumy, key = { it.first }) { (id, nazwa, l) ->
                    Card(onClick = { OfflineAlbumy.otwarte = false; Podreczne.nav?.bekijk(LijstBron(l), 0, nazwa, false, null) },
                        modifier = (if (id == albumy.first().first) Modifier.focusRequester(fr) else Modifier).fillMaxWidth().aspectRatio(1.35f)
                            .langeOk { OfflineAlbumy.otwarte = false; Podreczne.nav?.bekijk(LijstBron(l), 0, nazwa, true, null) },
                        shape = CardDefaults.shape(RoundedCornerShape(16.dp)), scale = CardDefaults.scale(focusedScale = 1.06f)) {
                        Box(Modifier.fillMaxSize().background(Kleur.vlakHoog)) {
                            l.firstOrNull { !it.video }?.let { AsyncImage(beeld(Immich.thumb(it.id)), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            Text("$nazwa · ${l.size}", style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1,
                                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0xAA000000)).padding(8.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Kopia albumu na pendrive podłączony do telewizora: oryginały zdjęć i filmów (asset.download) do folderu aplikacji na
 * pamięci wymiennej (Android/data/com.immichclient.tv/files/Album Rodzinny/<album>) — Android TV nie pozwala pisać
 * gdzie indziej bez osobnej zgody. Uwaga: odinstalowanie aplikacji usuwa ten folder.
 */
object Pendrive {
    fun katalog(c: Context): File? = c.getExternalFilesDirs(null).drop(1).firstOrNull { it != null && runCatching { android.os.Environment.isExternalStorageRemovable(it) }.getOrDefault(true) }

    fun kopiuj(c: Context, albumId: String, nazwa: String) {
        val baza = katalog(c) ?: run { Edycja.komunikat = Taal.s(R.string.pendrive_brak); return }
        Edycja.komunikat = Taal.s(R.string.pendrive_start, nazwa)
        Edycja.zakres.launch(Dispatchers.IO) {
            runCatching {
                val cel = File(baza, "Album Rodzinny/" + nazwa.replace(Regex("[\\\\/:*?\"<>|]"), "_")).apply { mkdirs() }
                val l = Immich.zAlbumu(albumId, 5000, wgAlbumu = true)
                var ok = 0
                l.forEachIndexed { i, a ->
                    runCatching {
                        Immich.http.newCall(Request.Builder().url(Immich.videoOryginal(a.id)).build()).execute().use { r ->
                            if (!r.isSuccessful) return@runCatching
                            val nazwaPliku = r.header("Content-Disposition")?.substringAfter("filename=\"", "")?.substringBefore('"')?.takeIf { it.isNotBlank() }
                                ?: ("${a.datum.toLocalDate()}_${i + 1}." + if (a.video) "mp4" else "jpg")
                            val f = File(cel, nazwaPliku)
                            if (!f.exists()) f.outputStream().use { out -> r.body?.byteStream()?.copyTo(out, 64 * 1024) }
                            ok++
                        }
                    }
                    if (i % 10 == 9) withContext(Dispatchers.Main) { Edycja.komunikat = Taal.s(R.string.pendrive_postep, i + 1, l.size) }
                }
                ok to cel
            }.onSuccess { (ok, cel) -> withContext(Dispatchers.Main) { Edycja.komunikat = Taal.s(R.string.pendrive_gotowe, ok, cel.absolutePath.substringAfter("/storage/")) } }
                .onFailure { withContext(Dispatchers.Main) { Edycja.komunikat = Edycja.blad(it) } }
        }
    }
}

// ======================= Nowe twarze do nazwania =======================

/** Ile twarzy bez imienia przybyło od ostatniego otwarcia „Kto to jest?” (pierwszy raz zapamiętuje stan po cichu). */
object NoweTwarze {
    var ile by mutableIntStateOf(0)
        private set
    private var sprawdzono: LocalDate? = null
    private fun prefs() = Taal.ctx.getSharedPreferences("nowe_twarze", Context.MODE_PRIVATE)

    suspend fun sprawdz() {
        if (sprawdzono == LocalDate.now()) return
        val n = runCatching { Immich.osobyBezImienia().size }.getOrNull() ?: return
        sprawdzono = LocalDate.now()
        val p = prefs()
        if (!p.contains("widziane")) p.edit().putInt("widziane", n).apply()
        ile = (n - p.getInt("widziane", n)).coerceAtLeast(0)
    }

    fun obejrzane() {
        Edycja.zakres.launch {
            val n = runCatching { Immich.osobyBezImienia().size }.getOrNull() ?: return@launch
            prefs().edit().putInt("widziane", n).apply(); ile = 0
        }
    }
}

// ======================= Zegar i pogoda (wygaszacz / ramka) =======================

/** Pogoda z Open-Meteo (bez klucza) dla „domu” = miasta z największą liczbą zdjęć; co 30 min. */
object Pogoda {
    var tekst by mutableStateOf<String?>(null)
        private set
    private var kiedy = 0L

    private suspend fun dom(): Pair<Double, Double>? {
        val p = Taal.ctx.getSharedPreferences("pogoda", Context.MODE_PRIVATE)
        if (p.contains("lat")) return p.getFloat("lat", 0f).toDouble() to p.getFloat("lon", 0f).toDouble()
        val mk = runCatching { Immich.markers() }.getOrNull() ?: return null
        val miasto = mk.stad.filterNotNull().groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: return null
        val idx = (0 until mk.aantal).filter { mk.stad[it] == miasto }
        val wsp = idx.map { mk.lat[it] }.average() to idx.map { mk.lon[it] }.average()
        p.edit().putFloat("lat", wsp.first.toFloat()).putFloat("lon", wsp.second.toFloat()).apply()
        return wsp
    }

    suspend fun odswiez() {
        if (System.currentTimeMillis() - kiedy < 30 * 60_000L && tekst != null) return
        val (lat, lon) = dom() ?: return
        runCatching {
            withContext(Dispatchers.IO) {
                val url = "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m,weather_code".format(java.util.Locale.US, lat, lon)
                okhttp3.OkHttpClient().newCall(Request.Builder().url(url).build()).execute().use { r -> JSONObject(r.body?.string().orEmpty()) }
            }
        }.onSuccess { o ->
            val c = o.optJSONObject("current") ?: return
            val t = c.optDouble("temperature_2m")
            val kod = c.optInt("weather_code")
            val znak = when (kod) { 0 -> "☀️"; 1, 2 -> "🌤️"; 3 -> "☁️"; 45, 48 -> "🌫️"; in 51..67 -> "🌧️"; in 71..77 -> "❄️"; in 80..82 -> "🌦️"; in 85..86 -> "🌨️"; in 95..99 -> "⛈️"; else -> "🌡️" }
            if (!t.isNaN()) { tekst = "$znak ${t.toInt()}°"; kiedy = System.currentTimeMillis() }
        }.onFailure { Log.w("Pogoda", "open-meteo", it) }
    }
}

@Composable
fun ZegarPogoda(modifier: Modifier = Modifier) {
    if (!Instellingen.dreamPogoda) return
    var teraz by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) { while (true) { teraz = LocalTime.now(); Pogoda.odswiez(); delay(20_000) } }
    Column(modifier.background(Color(0x66000000), RoundedCornerShape(16.dp)).padding(horizontal = 18.dp, vertical = 10.dp), horizontalAlignment = Alignment.End) {
        Text(teraz.format(Formaat.tijd), style = MaterialTheme.typography.displaySmall, color = Color.White)
        Pogoda.tekst?.let { Text(it, style = MaterialTheme.typography.titleLarge, color = Color.White) }
    }
}
