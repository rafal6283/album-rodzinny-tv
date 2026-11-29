package com.immichclient.tv

import androidx.compose.material.icons.filled.People
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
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

enum class AlbumVolgorde(@StringRes val label: Int) { RECENT(R.string.volg_recent), NIEUW(R.string.volg_nieuwste_fotos), NAAM(R.string.volg_naam), AANTAL(R.string.volg_aantal) }

class AlbumsStaat(scope: CoroutineScope) {
    var albums by mutableStateOf<List<Album>>(emptyList())
    var fout by mutableStateOf<String?>(null)
    var volgorde by mutableStateOf(AlbumVolgorde.RECENT)
    var alleenGedeeld by mutableStateOf(false)
    var zoek by mutableStateOf("")
    /** nagłówki w siatce: bez / według roku / według wspólnego początku nazwy */
    var grupy by mutableStateOf(AlbumGrupy.BRAK)
    val grid = LazyGridState()
    var laatsteFocus: String? = null

    private val zakres = scope
    init { herlaad() }

    /** Lista albumów od nowa (po utworzeniu albumu, dodaniu zdjęć albo zmianie nazwy z telewizora). */
    fun herlaad() {
        zakres.launch {
            runCatching { Immich.albums() }.onSuccess { albums = it; fout = null }.onFailure { fout = it.message; Log.w("Fotos", "albums", it) }
        }
    }

    fun zichtbaar(): List<Album> {
        val l = albums.filter { !Instellingen.albumUkryty(it.id) && (!alleenGedeeld || it.gedeeld) && (zoek.isBlank() || zonderAccent(it.naam).contains(zonderAccent(zoek.trim()), ignoreCase = true)) && it.aantal > 0 }
        return when (volgorde) {
            AlbumVolgorde.RECENT -> l.sortedByDescending { it.bijgewerkt }
            AlbumVolgorde.NIEUW -> l.sortedByDescending { it.tot }
            AlbumVolgorde.NAAM -> l.sortedWith(compareBy(java.text.Collator.getInstance(Taal.locale)) { it.naam })
            AlbumVolgorde.AANTAL -> l.sortedByDescending { it.aantal }
        }
    }
}

enum class AlbumGrupy(@androidx.annotation.StringRes val label: Int) { BRAK(R.string.grupy_brak), ROK(R.string.grupy_rok), NAZWA(R.string.grupy_nazwa) }

/** Albumy w grupach z nagłówkami (rok albo pierwsze słowo nazwy; pojedyncze nazwy razem w „Inne”). */
fun grupujAlbumy(l: List<Album>, g: AlbumGrupy): List<Pair<String?, List<Album>>> = when (g) {
    AlbumGrupy.BRAK -> listOf(null to l)
    AlbumGrupy.ROK -> l.groupBy { (it.van ?: it.tot)?.year }.entries.sortedByDescending { it.key ?: 0 }
        .map { (r, a) -> (r?.toString() ?: Taal.s(R.string.geen_datum)) to a }
    AlbumGrupy.NAZWA -> {
        fun slowo(a: Album) = a.naam.trim().split(Regex("[\\s_\\-–:,.]+")).firstOrNull { w -> w.any { it.isLetter() } }?.lowercase(Taal.locale).orEmpty()
        val wg = l.groupBy { slowo(it) }
        val duze = wg.filter { it.value.size >= 2 && it.key.isNotBlank() }
        val reszta = l.filter { slowo(it) !in duze.keys }
        duze.entries.sortedWith(compareBy(java.text.Collator.getInstance(Taal.locale)) { it.key })
            .map { (k, a) -> k.replaceFirstChar { it.titlecase(Taal.locale) } to a } + (if (reszta.isNotEmpty()) listOf(Taal.s(R.string.grupy_inne) to reszta) else emptyList())
    }
}

/** "Malaisie" vinden met "malaisie" (accenten negeren) */
private fun zonderAccent(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")

@Composable
fun AlbumsScherm(staat: AlbumsStaat, nav: Nav) {
    val wersja = Edycja.wersjaAlbumow
    val start = remember { wersja }
    LaunchedEffect(wersja) { if (wersja != start) staat.herlaad() }
    val lijstPlat = remember(staat.albums, staat.volgorde, staat.alleenGedeeld, staat.zoek) { staat.zichtbaar() }
    // grupy z nagłówkami; lijst = albumy w kolejności siatki, poz = ich pozycje w siatce (nagłówki wliczone)
    val grupy = remember(lijstPlat, staat.grupy) { grupujAlbumy(lijstPlat, staat.grupy) }
    val lijst = remember(grupy) { grupy.flatMap { it.second } }
    val poz = remember(grupy) {
        val uit = ArrayList<Int>(); var p = 1
        grupy.forEach { (kop, a) -> if (kop != null) p++; a.forEach { _ -> uit += p; p++ } }
        uit.toIntArray()
    }
    val eerste = remember { FocusRequester() }
    val terug = remember { FocusRequester() }
    var skok by remember { mutableStateOf<String?>(null) }
    val skokFr = remember { FocusRequester() }
    val skokScope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(skok) { if (skok != null) { delay(60); runCatching { skokFr.requestFocus() }; skok = null } }
    var zoekOpen by remember { mutableStateOf(false) }
    val zoekKnop = remember { FocusRequester() }
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(zoekOpen) { if (wasOpen && !zoekOpen) { delay(16); runCatching { zoekKnop.requestFocus() } }; wasOpen = zoekOpen }

    Box(Modifier.fillMaxSize()) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        state = staat.grid,
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 80.dp),
        horizontalArrangement = Arrangement.spacedBy(26.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "kop") {
            Column {
                SchermKop(etykieta = stringResource(R.string.etyk_kolekcje), titel = stringResource(R.string.albums), sub = pluralStringResource(R.plurals.albums_aantal, lijst.size, lijst.size) + if (staat.zoek.isNotBlank()) " " + stringResource(R.string.albums_met, staat.zoek) else "")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (v in AlbumVolgorde.entries) {
                        Keuze(
                            selected = staat.volgorde == v, onClick = { staat.volgorde = v },
                            modifier = if (v == AlbumVolgorde.RECENT) Modifier.focusRequester(eerste) else Modifier,
                        tekst = stringResource(v.label))
                    }
                    Keuze(selected = staat.alleenGedeeld, onClick = { staat.alleenGedeeld = !staat.alleenGedeeld }, tekst = stringResource(R.string.gedeeld))
                    Keuze(selected = staat.grupy != AlbumGrupy.BRAK, onClick = { staat.grupy = AlbumGrupy.entries[(staat.grupy.ordinal + 1) % AlbumGrupy.entries.size] },
                        tekst = stringResource(R.string.grupy_label, stringResource(staat.grupy.label)))
                    if (OfflineAlbumy.ids().isNotEmpty()) Keuze(selected = false, onClick = { OfflineAlbumy.otwarte = true },
                        tekst = stringResource(R.string.offline_przycisk, OfflineAlbumy.ids().size))
                    Keuze(
                        selected = staat.zoek.isNotBlank(), onClick = { zoekOpen = true }, modifier = Modifier.focusRequester(zoekKnop),
                        leadingIcon = { Icon(Icons.Filled.Search, null, Modifier.width(18.dp)) },
                    tekst = staat.zoek.ifBlank { stringResource(R.string.zoek_album) })
                }
            }
        }
        if (staat.fout != null && staat.albums.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Melding(stringResource(R.string.albums_niet_geladen), staat.fout) }
        grupy.forEach { (kop, albumy) ->
          if (kop != null) item(span = { GridItemSpan(maxLineSpan) }, key = "g:$kop") {
            Text(kop, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 6.dp))
          }
          items(albumy, key = { it.id }) { a ->
            AlbumKaart(
                a, (if (a.id == staat.laatsteFocus) Modifier.focusRequester(terug) else Modifier).then(if (a.id == skok) Modifier.focusRequester(skokFr) else Modifier),
                onFocus = { staat.laatsteFocus = a.id },
            ) {
                nav.open(Scherm.Tijdlijn(a.naam, albumSub(a), Filter(albumId = a.id), !a.oudsteEerst, false, nav.scope))
            }
          }
        }
    }
    ScrolBalk(
        fractie = { fractieVan(staat.grid, 1) },
        beweging = { staat.grid.firstVisibleItemIndex * 7919 + staat.grid.firstVisibleItemScrollOffset / 200 },
        scrolbaar = { staat.grid.canScrollForward || staat.grid.canScrollBackward },
        label = { null },
        sub = { "${Taal.getal((staat.grid.firstVisibleItemIndex - 1).coerceAtLeast(0) + 1)} / ${Taal.getal(lijst.size)}" },
        modifier = Modifier.align(Alignment.CenterEnd),
        stappen = remember(lijst) {
            val n = lijst.size
            val ankers = (0 until 20).map { it * n / 20 }.distinct()
            BalkStappen(
                aantal = ankers.size,
                fractie = { i -> ankers[i].toFloat() / (n - 1).coerceAtLeast(1) },
                label = { i -> lijst.getOrNull(ankers[i])?.naam },
                sub = { i -> "${Taal.getal(ankers[i] + 1)} / ${Taal.getal(n)}" },
                groot = grootPer(4, ankers.size),
                huidige = { ankers.indexOfLast { poz.getOrElse(it) { 0 } <= staat.grid.firstVisibleItemIndex }.coerceAtLeast(0) },
                ga = { i -> skokScope.launch { staat.grid.scrollToItem(poz.getOrElse(ankers[i]) { ankers[i] + 1 }); skok = lijst.getOrNull(ankers[i])?.id } },
                terug = { runCatching { terug.requestFocus() } },
            )
        },
    )
    }
    LaunchedEffect(Unit) {
        delay(30)
        if (staat.laatsteFocus == null || runCatching { terug.requestFocus() }.isFailure) runCatching { eerste.requestFocus() }
    }
    if (zoekOpen) TekstInvoer(stringResource(R.string.zoek_album), staat.zoek, live = { staat.zoek = it }, actie = stringResource(R.string.actie_klaar), sluit = { zoekOpen = false }) {
        staat.zoek = it; zoekOpen = false
    }
}

fun albumSub(a: Album): String {
    val periode = when {
        a.van == null -> null
        a.tot == null || a.van.withDayOfMonth(1) == a.tot.withDayOfMonth(1) -> a.van.format(Formaat.maandKort)
        else -> a.van.format(Formaat.maandKort) + " – " + a.tot.format(Formaat.maandKort)
    }
    return listOfNotNull(Taal.meervoud(R.plurals.items, a.aantal, a.aantal), periode, if (a.gedeeld) Taal.s(R.string.gedeeld_klein) else null).joinToString("  ·  ")
}

@Composable
private fun AlbumKaart(a: Album, modifier: Modifier, onFocus: () -> Unit, onKlik: () -> Unit) {
    Column {
        Card(
            onClick = onKlik,
            // poziome okładki 3:2 z dużym zaokrągleniem i białą ramką fokusu, jak w Immichin
            modifier = modifier.fillMaxWidth().aspectRatio(1.45f).onFocusChanged { if (it.isFocused) onFocus() }
                .langeOk { Podreczne.album(a.id, Edycja.nazwyAlbumow[a.id] ?: a.naam) },
            shape = CardDefaults.shape(RoundedCornerShape(18.dp)),
            scale = CardDefaults.scale(focusedScale = 1.06f),
            border = CardDefaults.border(focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(3.dp, Color.White), shape = RoundedCornerShape(18.dp))),
        ) {
            Box(Modifier.fillMaxSize().background(Kleur.vlakHoog)) {
                if (a.omslag != null) AsyncImage(kaartBeeld(a.omslag), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(Icons.Filled.PhotoLibrary, null, Modifier.align(Alignment.Center), tint = Kleur.zacht)
                if (a.gedeeld) Row(
                    Modifier.align(Alignment.TopEnd).padding(10.dp).background(Color(0xB3101018), RoundedCornerShape(14.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(androidx.compose.material.icons.Icons.Filled.People, null, Modifier.width(15.dp), tint = Color.White)
                    Text("  " + stringResource(R.string.gedeeld), style = MaterialTheme.typography.labelMedium, color = Color.White)
                }
            }
        }
        Text(a.naam, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp, start = 4.dp))
        Text(albumSub(a), style = MaterialTheme.typography.bodyMedium, maxLines = 1, color = Kleur.zacht, modifier = Modifier.padding(start = 4.dp))
    }
}
