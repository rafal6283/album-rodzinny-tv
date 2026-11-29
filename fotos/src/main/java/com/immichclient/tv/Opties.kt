package com.immichclient.tv

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.SingletonImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToLong

/*
 * Instellingen (sectie onderaan in de lade): één lijst met groepen. Elke regel is een tv-Surface: ▲▼ kiest een regel,
 * ◀ ▶ past de waarde aan (stap terug/verder), OK neemt de volgende waarde (met omloop) of voert een actie uit.
 * Alles leest/schrijft rechtstreeks het Instellingen-object; de rest van de app volgt via Compose-state.
 */

@Composable
fun InstellingenScherm(opnieuwKoppelen: () -> Unit, ontkoppeld: () -> Unit, toetsen: () -> Unit) {
    val ctx = LocalContext.current
    val ik by produceState(Immich.ik, Immich.stand) { value = Immich.laadIk() }
    val immichVersie by produceState<String?>(null, Immich.stand) { value = Immich.serverVersie() }
    val versie = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?" }
    var bevestig by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var groetInvoer by remember { mutableStateOf(false) }
    var kodUstawien by remember { mutableStateOf(false) }
    var wczytajUstawienia by remember { mutableStateOf(false) }
    var muzykaInvoer by remember { mutableStateOf(false) }
    /** edycja adresu zdalnego: "immich" / "synology" / null */
    var zdalnyInvoer by remember { mutableStateOf<String?>(null) }
    var instrukcjaTailscale by remember { mutableStateOf(false) }
    var tailscaleStart by remember { mutableStateOf(Zdalnie.tailscaleStart(ctx)) }
    var profilInvoer by remember { mutableStateOf(false) }
    /** profil, na który przełączamy (wymaga PIN-u) / dla którego ustawiamy PIN */
    var pinCel by remember { mutableStateOf<String?>(null) }
    var pinUstaw by remember { mutableStateOf<String?>(null) }
    var pinRonde by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var pinRodzica by remember { mutableStateOf(false) }
    var synologyOkno by remember { mutableStateOf(false) }
    var ukryteOkno by remember { mutableStateOf<String?>(null) }
    var controleren by remember { mutableStateOf(false) }
    // cachegrootte: schijf + geheugen, opnieuw gemeten na legen
    var cacheRonde by remember { mutableIntStateOf(0) }
    val cacheMaat = stringResource(R.string.cache_maat)
    val cache by produceState<String?>(null, cacheRonde) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val l = SingletonImageLoader.get(ctx)
                val schijf = l.diskCache?.size ?: 0L; val geheugen = l.memoryCache?.size ?: 0L
                cacheMaat.format(Taal.locale, Taal.getal((schijf / 1048576.0).roundToLong()), Taal.getal((geheugen / 1048576.0).roundToLong()))
            }.getOrDefault("?")
        }
    }
    // screensaver: lagen (uitleg, album-/persoonkeuze) en de toestand (opnieuw gelezen na elke wijziging)
    var hulp by remember { mutableStateOf(false) }
    var albumKiezer by remember { mutableStateOf(false) }
    var persoonKiezer by remember { mutableStateOf(false) }
    var diagnose by remember { mutableStateOf(false) }
    var dreamRonde by remember { mutableIntStateOf(0) }
    val dreamActief = remember(dreamRonde, hulp) { Screensaver.actief(ctx) }
    val dreamMag = remember(dreamRonde, hulp) { Screensaver.magSchrijven(ctx) }
    val lijst = androidx.compose.foundation.lazy.rememberLazyListState()
    val dreamRegel = remember { FocusRequester() }
    val eerste = remember { FocusRequester() }
    val taalRegel = remember { FocusRequester() }
    val menuRegel = remember { FocusRequester() }
    var menuKolejnosc by remember { mutableStateOf(false) }
    val datumRegel = remember { FocusRequester() }
    val klokRegel = remember { FocusRequester() }
    // keuzelijst (albums/personen) dicht: focus terug op die regel (anders pakt Android de lade)
    val albumRegel = remember { FocusRequester() }
    val persoonRegel = remember { FocusRequester() }
    var laatsteKiezer by remember { mutableStateOf<FocusRequester?>(null) }
    val kiezerOpen = albumKiezer || persoonKiezer
    var kiezerWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(kiezerOpen) {
        if (kiezerOpen) laatsteKiezer = if (albumKiezer) albumRegel else persoonRegel
        if (kiezerWasOpen && !kiezerOpen) { delay(16); runCatching { laatsteKiezer?.requestFocus() } }
        kiezerWasOpen = kiezerOpen
    }
    LaunchedEffect(Unit) {
        delay(30)
        // na een taalwissel (recreate) staat de lijst nog op dezelfde plek: focus terug op de regel Taal, anders de eerste regel
        Taal.focusRegel?.let { r ->
            Taal.focusRegel = null
            val doel = when (r) { "datum" -> datumRegel; "klok" -> klokRegel; else -> taalRegel }
            repeat(5) { if (runCatching { doel.requestFocus() }.isSuccess) return@LaunchedEffect; delay(16) }
        }
        // via het tandwieltje bij de screensaver (systeeminstellingen): meteen naar die groep
        if (Toetsen.naarScreensaver) { Toetsen.naarScreensaver = false; if (SCREENSAVER_AAN) { lijst.scrollToItem(dreamItem(Instellingen.alleInstellingen)); delay(50); if (runCatching { dreamRegel.requestFocus() }.isSuccess) return@LaunchedEffect } }
        runCatching { eerste.requestFocus() }
    }
    LaunchedEffect(bevestig) { if (bevestig) { delay(6000); bevestig = false } }
    val uitAan = listOf(stringResource(R.string.uit), stringResource(R.string.aan))
    // basis = de instellingen die de meeste mensen zoeken; "alle" toont ook de rest (per apparaat onthouden)
    val alles = Instellingen.alleInstellingen

    LazyColumn(
        Modifier.fillMaxSize(),
        state = lijst,
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 80.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item { SchermKop(stringResource(R.string.instellingen), stringResource(R.string.instellingen_sub), etykieta = stringResource(R.string.etyk_aplikacja)) }
        item {
            Keuzes(stringResource(R.string.instellingen_tonen), stringResource(if (alles) R.string.instellingen_alle_uitleg else R.string.instellingen_basis_uitleg),
                listOf(stringResource(R.string.instellingen_basis), stringResource(R.string.instellingen_alle)), if (alles) 1 else 0, Modifier.focusRequester(eerste)) { Instellingen.alleInstellingen = it == 1 }
        }

        // aantallen regels per modus staan ook in dreamItem()
        groep(R.string.groep_diashow)
        item {
            Keuzes(stringResource(R.string.tijd_per_foto), stringResource(R.string.tijd_per_foto_uitleg), Instellingen.DIA_TIJDEN.map { stringResource(R.string.seconden, it) },
                Instellingen.DIA_TIJDEN.indexOf(Instellingen.diaSeconden).coerceAtLeast(0)) { Instellingen.diaSeconden = Instellingen.DIA_TIJDEN[it] }
        }
        if (alles) schakel(R.string.ken_burns, R.string.ken_burns_uitleg, uitAan, Instellingen.kenBurns) { Instellingen.kenBurns = it }
        item { Keuzes(stringResource(R.string.volgorde), stringResource(R.string.dia_volgorde_uitleg), listOf(stringResource(R.string.op_datum), stringResource(R.string.willekeurig)), if (Instellingen.diaWillekeurig) 1 else 0) { Instellingen.diaWillekeurig = it == 1 } }
        item { Keuzes(stringResource(R.string.videos), stringResource(R.string.dia_videos_uitleg), listOf(stringResource(R.string.afspelen), stringResource(R.string.overslaan)), if (Instellingen.diaVideos) 0 else 1) { Instellingen.diaVideos = it == 0 } }
        if (alles) item { Keuzes(stringResource(R.string.overgang), stringResource(R.string.overgang_uitleg), listOf(stringResource(R.string.vervagen), stringResource(R.string.schuiven)), if (Instellingen.diaSchuiven) 1 else 0) { Instellingen.diaSchuiven = it == 1 } }
        if (alles) item { Keuzes(stringResource(R.string.dia_beeld), stringResource(R.string.dia_beeld_uitleg), DiaBeeld.entries.map { stringResource(it.label) }, Instellingen.diaBeeld.ordinal) { Instellingen.diaBeeld = DiaBeeld.entries[it] } }
        // muzyka w tle pokazu (liczba wierszy wliczona w dreamItem)
        schakel(R.string.dia_opisy, R.string.dia_opisy_uitleg, uitAan, Instellingen.diaOpisy) { Instellingen.diaOpisy = it }
        schakel(R.string.dia_osoby, R.string.dia_osoby_uitleg, uitAan, Instellingen.diaOsoby) { Instellingen.diaOsoby = it }
        schakel(R.string.ken_burns_twarze, R.string.ken_burns_twarze_uitleg, uitAan, Instellingen.kenBurnsTwarze) { Instellingen.kenBurnsTwarze = it }
        schakel(R.string.muzyka, R.string.muzyka_uitleg, uitAan, Instellingen.muzyka) { Instellingen.muzyka = it }
        if (Instellingen.muzyka) item {
            Actie(stringResource(R.string.muzyka_adres), Instellingen.muzykaUrl.ifBlank { stringResource(R.string.muzyka_adres_uitleg) }) { muzykaInvoer = true }
        }

        // ---- Screensaver (item-index dreamItem() = de groepskop; de volgorde hierboven niet veranderen zonder die aan te passen) ----
        if (SCREENSAVER_AAN) {
        groep(R.string.groep_screensaver)
        item {
            // met schrijfrecht: aan/uit zet het meteen; zonder: OK opent de uitleg (adb, systeeminstellingen)
            if (dreamMag) Keuzes(stringResource(R.string.screensaver), stringResource(if (dreamActief) R.string.dream_status_aan else R.string.dream_aan_uitleg), uitAan, if (dreamActief) 1 else 0, Modifier.focusRequester(dreamRegel)) {
                Screensaver.zet(ctx, it == 1); dreamRonde++
            } else Regel(stringResource(R.string.screensaver), stringResource(if (dreamActief) R.string.dream_status_aan else R.string.dream_status_uit_ok), Modifier.focusRequester(dreamRegel), onKlik = { hulp = true }) { focus ->
                Text(stringResource(if (dreamActief) R.string.aan else R.string.uit), style = MaterialTheme.typography.titleMedium, color = if (focus) Kleur.opPrimair else Kleur.tekst, modifier = Modifier.padding(end = 10.dp))
            }
        }
        item { Actie(stringResource(R.string.dream_instellen), stringResource(R.string.dream_instellen_uitleg)) { hulp = true } }
        item { Actie(stringResource(R.string.dream_voorbeeld), stringResource(R.string.dream_voorbeeld_uitleg)) { runCatching { ctx.startActivity(android.content.Intent(ctx, VoorbeeldActivity::class.java)) } } }
        item { Keuzes(stringResource(R.string.dream_bron), stringResource(R.string.dream_bron_uitleg), DreamBron.entries.map { stringResource(it.label) }, Instellingen.dreamBron.ordinal) { Instellingen.dreamBron = DreamBron.entries[it] } }
        val bron = Instellingen.dreamBron
        if (bron == DreamBron.ALBUM || bron == DreamBron.COMBI) item { Actie(stringResource(R.string.dream_albums), Instellingen.dreamAlbumNamen.joinToString(", ").ifBlank { stringResource(R.string.dream_kies) }, Modifier.focusRequester(albumRegel)) { albumKiezer = true } }
        if (bron == DreamBron.PERSOON || bron == DreamBron.COMBI) item { Actie(stringResource(R.string.dream_personen), Instellingen.dreamPersoonNamen.joinToString(", ").ifBlank { stringResource(R.string.dream_kies) }, Modifier.focusRequester(persoonRegel)) { persoonKiezer = true } }
        if (bron != DreamBron.ALLES && bron != DreamBron.HERINNERINGEN)
            schakel(R.string.dream_ander_album, R.string.dream_ander_album_uitleg, uitAan, Instellingen.dreamAnderAlbum) { Instellingen.dreamAnderAlbum = it }
        item {
            val jaren = Instellingen.DREAM_JAREN
            Keuzes(stringResource(R.string.dream_vanaf), stringResource(R.string.dream_vanaf_uitleg), jaren.map { if (it == 0) stringResource(R.string.alle_jaren) else it.toString() },
                jaren.indexOf(Instellingen.dreamVanaf).coerceAtLeast(0)) { Instellingen.dreamVanaf = jaren[it] }
        }
        if (bron != DreamBron.HERINNERINGEN) item {
            Keuzes(stringResource(R.string.volgorde), stringResource(R.string.dream_volgorde_uitleg), DreamVolgorde.entries.map { stringResource(it.label) }, Instellingen.dreamVolgorde.ordinal) { Instellingen.dreamVolgorde = DreamVolgorde.entries[it] }
        }
        item {
            val labels = Instellingen.DREAM_TIJDEN.map { if (it >= 60) stringResource(R.string.minuten, it / 60) else stringResource(R.string.seconden, it) }
            Keuzes(stringResource(R.string.tijd_per_foto), stringResource(R.string.dream_tijd_uitleg), labels, Instellingen.DREAM_TIJDEN.indexOf(Instellingen.dreamSeconden).coerceAtLeast(0)) { Instellingen.dreamSeconden = Instellingen.DREAM_TIJDEN[it] }
        }
        schakel(R.string.dream_klok, R.string.dream_klok_uitleg, uitAan, Instellingen.dreamKlok) { Instellingen.dreamKlok = it }
        item { Keuzes(stringResource(R.string.landkaart), stringResource(R.string.dream_kaart_uitleg), KaartMaat.entries.map { stringResource(it.label) }, Instellingen.dreamKaart.ordinal) { Instellingen.dreamKaart = KaartMaat.entries[it] } }
        if (alles) schakel(R.string.ken_burns, R.string.dream_ken_burns_uitleg, uitAan, Instellingen.dreamKenBurns) { Instellingen.dreamKenBurns = it }
        if (alles) schakel(R.string.dream_info, R.string.dream_info_uitleg, uitAan, Instellingen.dreamInfo) { Instellingen.dreamInfo = it }
        if (alles) schakel(R.string.dream_ring, R.string.dream_ring_uitleg, uitAan, Instellingen.dreamRing) { Instellingen.dreamRing = it }
        schakel(R.string.dream_pogoda, R.string.dream_pogoda_uitleg, uitAan, Instellingen.dreamPogoda) { Instellingen.dreamPogoda = it }
        // ramka cyfrowa: godziny pracy i przyciemnienie wieczorem
        item {
            val godz = (0..23).toList()
            Keuzes(stringResource(R.string.ramka_od), stringResource(R.string.ramka_od_uitleg), godz.map { "%d:00".format(it) }, Instellingen.ramkaOd.coerceIn(0, 23)) { Instellingen.ramkaOd = godz[it] }
        }
        item {
            val godz = (1..24).toList()
            Keuzes(stringResource(R.string.ramka_do), stringResource(R.string.ramka_do_uitleg), godz.map { "%d:00".format(it) }, (Instellingen.ramkaDo - 1).coerceIn(0, 23)) { Instellingen.ramkaDo = godz[it] }
        }
        item {
            val poziomy = listOf(0, 30, 50, 70)
            Keuzes(stringResource(R.string.ramka_ciemno), stringResource(R.string.ramka_ciemno_uitleg), poziomy.map { if (it == 0) stringResource(R.string.uit) else "$it %" },
                poziomy.indexOf(Instellingen.ramkaCiemno).coerceAtLeast(0)) { Instellingen.ramkaCiemno = poziomy[it] }
        }
        }

        groep(R.string.groep_bekijken)
        item { Keuzes(stringResource(R.string.landkaart), stringResource(R.string.landkaart_uitleg), KaartMaat.entries.map { stringResource(it.label) }, Instellingen.viewerKaart.ordinal) { Instellingen.viewerKaart = KaartMaat.entries[it] } }
        item {
            val altijd = stringResource(R.string.altijd_tonen)
            val labels = Instellingen.BALK_TIJDEN.map { if (it == 0) altijd else stringResource(R.string.seconden_s, (it / 1000.0).let { s -> if (s % 1 == 0.0) "%.0f".format(Taal.locale, s) else "%.1f".format(Taal.locale, s) }) }
            Keuzes(stringResource(R.string.datum_plaats), stringResource(R.string.datum_plaats_uitleg), labels, Instellingen.BALK_TIJDEN.indexOf(Instellingen.balkMs).coerceAtLeast(0)) { Instellingen.balkMs = Instellingen.BALK_TIJDEN[it] }
        }
        item { Keuzes(stringResource(R.string.wideo_jakosc), stringResource(R.string.wideo_jakosc_uitleg), WideoJakosc.entries.map { stringResource(it.label) }, Instellingen.wideoJakosc.ordinal) { Instellingen.wideoJakosc = WideoJakosc.entries[it] } }
        schakel(R.string.pionowe_hdr, R.string.pionowe_hdr_uitleg, uitAan, Instellingen.pionoweHdr) { Instellingen.pionoweHdr = it }
        schakel(R.string.mapa_szczegoly, R.string.mapa_szczegoly_uitleg, uitAan, Instellingen.mapaSzczegoly) { Instellingen.mapaSzczegoly = it }
        if (alles) item { Keuzes(stringResource(R.string.teller), stringResource(R.string.teller_uitleg, Taal.getal(12345)), uitAan, if (Instellingen.teller) 1 else 0) { Instellingen.teller = it == 1 } }
        if (alles) schakel(R.string.album_naam, R.string.album_naam_uitleg, uitAan, Instellingen.albumNaam) { Instellingen.albumNaam = it }
        if (alles) schakel(R.string.wazig, R.string.wazig_uitleg, uitAan, Instellingen.wazig) { Instellingen.wazig = it }

        groep(R.string.groep_tijdlijn)
        item { Keuzes(stringResource(R.string.uklad), stringResource(R.string.uklad_uitleg), listOf(stringResource(R.string.uklad_kwadraty), stringResource(R.string.uklad_immich)), if (Instellingen.kwadraty) 0 else 1) { Instellingen.kwadraty = it == 0 } }
        item { Keuzes(stringResource(R.string.grootte), stringResource(R.string.grootte_uitleg), RijMaat.entries.map { stringResource(it.label) }, Instellingen.rijMaat.ordinal) { Instellingen.rijMaat = RijMaat.entries[it] } }
        if (alles) item { Keuzes(stringResource(R.string.volgorde), stringResource(R.string.tijdlijn_volgorde_uitleg), listOf(stringResource(R.string.nieuwste_eerst), stringResource(R.string.oudste_eerst)), if (Instellingen.nieuwsteEerst) 0 else 1) { Instellingen.nieuwsteEerst = it == 0 } }
        item {
            // udostępnianie partnerskie w Immich: kto udostępnia mi zdjęcia (oś czasu pokazuje też ich zdjęcia)
            val kto = partnerzyOpis()
            Keuzes(stringResource(R.string.partner), listOfNotNull(stringResource(R.string.partner_uitleg), kto).joinToString("  ·  "), uitAan, if (Instellingen.partners) 1 else 0) { Instellingen.partners = it == 1 }
        }
        if (alles) schakel(R.string.herinneringen_boven, R.string.herinneringen_boven_uitleg, uitAan, Instellingen.herinneringen) { Instellingen.herinneringen = it }
        schakel(R.string.tego_dnia_start, R.string.tego_dnia_start_uitleg, uitAan, Instellingen.tegoDniaStart) { Instellingen.tegoDniaStart = it }
        schakel(R.string.urodziny_start, R.string.urodziny_start_uitleg, uitAan, Instellingen.urodzinyStart) { Instellingen.urodzinyStart = it }
        item {
            val keuzes = listOf(Sectie.FOTOS, Sectie.FILMY, Sectie.HERINNERINGEN, Sectie.ROCZNICE, Sectie.KAART, Sectie.ALBUMS, Sectie.LUDZIE, Sectie.MAPPEN, Sectie.FAVORIETEN)
            Keuzes(stringResource(R.string.startscherm), stringResource(R.string.startscherm_uitleg), keuzes.map { stringResource(if (it == Sectie.FOTOS) Instellingen.uiterlijk.label else it.label) },
                keuzes.indexOf(Instellingen.start).coerceAtLeast(0)) { Instellingen.start = keuzes[it] }
        }
        if (alles) item {
            val voorbeeld = stringResource(R.string.groet_met_naam, stringResource(R.string.groet_middag), ik?.naam?.substringBefore(' ') ?: "…")
            Keuzes(stringResource(R.string.begroeting), stringResource(R.string.begroeting_uitleg, voorbeeld), Groet.entries.map { stringResource(it.label) }, Instellingen.groet.ordinal) { Instellingen.groet = Groet.entries[it] }
        }
        if (alles && Instellingen.groet == Groet.EIGEN) item {
            Actie(stringResource(R.string.eigen_tekst), Instellingen.groetTekst.ifBlank { stringResource(R.string.nog_niets) }) { groetInvoer = true }
        }

        // kanały na ekranie głównym Android TV (Kanaly.kt)
        groep(R.string.groep_ekran_glowny)
        schakel(R.string.kanaly, R.string.kanaly_uitleg, uitAan, Instellingen.kanaly) { Instellingen.kanaly = it }
        if (Instellingen.kanaly) item {
            Keuzes(stringResource(R.string.kanaly_kolejnosc), stringResource(R.string.kanaly_kolejnosc_uitleg), KanalyKolejnosc.entries.map { stringResource(it.label) }, Instellingen.kanalyKolejnosc.ordinal) {
                Instellingen.kanalyKolejnosc = KanalyKolejnosc.entries[it]
                Kanaly.odswiezWTle(ctx)
            }
        }
        if (Instellingen.kanaly) item {
            Actie(stringResource(R.string.kanaly_pokaz), stringResource(R.string.kanaly_pokaz_uitleg)) {
                val akt = ctx as? android.app.Activity
                for (i in Kanaly.prosbyOWidocznosc(ctx)) runCatching { akt?.startActivityForResult(i, 0) }
            }
        }

        groep(R.string.groep_kaart)
        if (alles) item { Keuzes(stringResource(R.string.startweergave), stringResource(R.string.startweergave_uitleg), KaartStart.entries.map { stringResource(it.label) }, Instellingen.kaartStart.ordinal) { Instellingen.kaartStart = KaartStart.entries[it] } }
        if (alles) item { Keuzes(stringResource(R.string.clusterniveau), stringResource(R.string.cluster_uitleg), ClusterNiveau.entries.map { stringResource(it.label) }, Instellingen.cluster.ordinal) { Instellingen.cluster = ClusterNiveau.entries[it] } }
        item { Keuzes(stringResource(R.string.kaartstijl), stringResource(R.string.kaartstijl_uitleg), KaartStijl.entries.map { stringResource(it.label) }, Instellingen.kaartStijl.ordinal) { Instellingen.kaartStijl = KaartStijl.entries[it] } }
        schakel(R.string.kaart_heat, R.string.kaart_heat_uitleg, uitAan, Instellingen.kaartHeat) { Instellingen.kaartHeat = it }
        schakel(R.string.kaart_kraje, R.string.kaart_kraje_uitleg, uitAan, Instellingen.kaartKraje) { Instellingen.kaartKraje = it }
        // dokładniejsze nazwy miejsc (usługa lokalizacji Androida): małe wsie zamiast najbliższej większej miejscowości
        if (DokladneMiejsca.dostepne) schakel(R.string.dokladne_miejsca, R.string.dokladne_miejsca_uitleg, uitAan, Instellingen.dokladneMiejsca) { Instellingen.dokladneMiejsca = it }

        groep(R.string.groep_uiterlijk)
        schakel(R.string.tryb_senior, R.string.tryb_senior_uitleg, uitAan, Instellingen.trybSenior) { Instellingen.trybSenior = it }
        item {
            val nazwy = Sectie.menu().filter { it != Sectie.INSTELLINGEN }.map { nazwaSekcji(it) }
            Actie(stringResource(R.string.menu_kolejnosc), nazwy.joinToString(" · "), Modifier.focusRequester(menuRegel)) { menuKolejnosc = true }
        }
        item {
            // taal: meteen toepassen = activity opnieuw opbouwen (alle teksten, datums en landnamen volgen)
            Keuzes(stringResource(R.string.taal), stringResource(R.string.taal_uitleg), Taal.TALEN.map { Taal.naam(it) }, Taal.TALEN.indexOf(Taal.code).coerceAtLeast(0), Modifier.focusRequester(taalRegel)) {
                val nieuw = Taal.TALEN[it]
                if (nieuw != Taal.code) { Taal.kies(ctx, nieuw); Taal.herstartSectie = Sectie.INSTELLINGEN; Taal.focusRegel = "taal"; (ctx as? android.app.Activity)?.recreate() }
            }
        }
        item {
            // datum/klok: net als de taal meteen overal toepassen (tijdlijn, viewer, screensaver) via recreate
            val opties = Formaat.Datum.entries.map { Formaat.voorbeeld(d = it) }
            Keuzes(stringResource(R.string.datumnotatie), stringResource(R.string.datumnotatie_uitleg), opties, Formaat.datum.ordinal, Modifier.focusRequester(datumRegel)) {
                val nieuw = Formaat.Datum.entries[it]
                if (nieuw != Formaat.datum) { Formaat.kies(ctx, d = nieuw); Taal.herstartSectie = Sectie.INSTELLINGEN; Taal.focusRegel = "datum"; (ctx as? android.app.Activity)?.recreate() }
            }
        }
        item {
            val opties = Formaat.Klok.entries.map { k -> if (k == Formaat.Klok.STANDAARD) stringResource(R.string.automatisch) + " (" + Formaat.voorbeeld(k = k) + ")" else Formaat.voorbeeld(k = k) }
            Keuzes(stringResource(R.string.kloknotatie), stringResource(R.string.kloknotatie_uitleg), opties, Formaat.klok.ordinal, Modifier.focusRequester(klokRegel)) {
                val nieuw = Formaat.Klok.entries[it]
                if (nieuw != Formaat.klok) { Formaat.kies(ctx, k = nieuw); Taal.herstartSectie = Sectie.INSTELLINGEN; Taal.focusRegel = "klok"; (ctx as? android.app.Activity)?.recreate() }
            }
        }
        item {
            Keuzes(stringResource(R.string.accentkleur), stringResource(R.string.accent_uitleg), Accent.entries.map { stringResource(it.label) }, Instellingen.accent.ordinal, kleur = Instellingen.accent.primair) { Instellingen.accent = Accent.entries[it] }
        }
        if (alles) item {
            val u = Instellingen.uiterlijk
            Keuzes(stringResource(R.string.naam_icoon), stringResource(R.string.naam_icoon_uitleg, stringResource(u.uitleg)), Uiterlijk.entries.map { stringResource(it.label) }, u.ordinal) {
                val nieuw = Uiterlijk.entries[it]; Instellingen.uiterlijk = nieuw; nieuw.pasToe(ctx)
            }
        }

        if (alles) {
        groep(R.string.groep_opslag)
        item { Actie(stringResource(R.string.cache_legen), cache ?: "…") {
            val l = SingletonImageLoader.get(ctx)
            l.memoryCache?.clear(); ThumbHash.leeg()
            Thread { runCatching { l.diskCache?.clear() }; cacheRonde++ }.start()
        } }
        }

        // profile domowników: każdy ze swoim kontem Immich i ustawieniami
        // Synology Photos: albumy z Synology jako osobna sekcja
        groep(R.string.sectie_synology)
        item {
            @Suppress("UNUSED_VARIABLE") val zmiana = Synology.stan
            if (Synology.skonfigurowane) Actie(stringResource(R.string.synology_rozlacz), stringResource(R.string.synology_polaczone, Synology.nazwaKonta, Synology.adres)) {
                Synology.wyloguj(ctx)
            } else Actie(stringResource(R.string.synology_polacz), stringResource(R.string.synology_uitleg)) { synologyOkno = true }
        }

        groep(R.string.groep_profile)
        // tryb dziecięcy tego profilu: ukryte albumy / osoby, bez edycji, Ustawienia za PIN-em rodzica
        item {
            Keuzes(stringResource(R.string.tryb_dzieciecy), stringResource(R.string.tryb_dzieciecy_uitleg), uitAan, if (Instellingen.trybDzieciecy) 1 else 0) {
                if (it == 1 && !Pin.ma(ctx, PIN_RODZICA)) pinRodzica = true
                else Instellingen.trybDzieciecy = it == 1
            }
        }
        if (Instellingen.trybDzieciecy) {
            item {
                val n = Instellingen.ukryteAlbumy.split(',').count { it.isNotBlank() }
                Actie(stringResource(R.string.ukryte_albumy), stringResource(R.string.ukryte_ile, n)) { ukryteOkno = "albumy" }
            }
            item {
                val n = Instellingen.ukryteOsoby.split(',').count { it.isNotBlank() }
                Actie(stringResource(R.string.ukryte_osoby), stringResource(R.string.ukryte_ile, n)) { ukryteOkno = "osoby" }
            }
            item { Actie(stringResource(R.string.pin_rodzica), stringResource(R.string.pin_rodzica_zmien)) { pinRodzica = true } }
        }
        item {
            val nazwy = listOf<String?>(null) + Profile.lista(ctx)
            Keuzes(stringResource(R.string.profil), stringResource(R.string.profil_uitleg), nazwy.map { it ?: stringResource(R.string.profil_glowny) },
                nazwy.indexOf(Immich.kijker).coerceAtLeast(0)) {
                if (nazwy[it] != Immich.kijker) {
                    // profil z PIN-em: najpierw PIN
                    if (Pin.ma(ctx, nazwy[it])) pinCel = nazwy[it]
                    else {
                        Profile.przelacz(ctx, nazwy[it])
                        Taal.herstartSectie = Sectie.INSTELLINGEN
                        (ctx as? android.app.Activity)?.recreate()
                    }
                }
            }
        }
        item { Actie(stringResource(R.string.profil_dodaj), stringResource(R.string.profil_dodaj_uitleg)) { profilInvoer = true } }
        Immich.kijker?.let { aktywny ->
            item {
                val ma = pinRonde >= 0 && Pin.ma(ctx, aktywny)
                Actie(stringResource(R.string.pin_profilu), stringResource(if (ma) R.string.pin_jest else R.string.pin_brak)) { pinUstaw = aktywny }
            }
            if (pinRonde >= 0 && Pin.ma(ctx, aktywny)) item {
                Actie(stringResource(R.string.pin_usun), stringResource(R.string.pin_usun_uitleg)) { Pin.ustaw(ctx, aktywny, null); pinRonde++ }
            }
            item {
                Actie(stringResource(R.string.profil_usun, aktywny), stringResource(R.string.profil_usun_uitleg)) {
                    Profile.usun(ctx, aktywny)
                    Taal.herstartSectie = Sectie.INSTELLINGEN
                    (ctx as? android.app.Activity)?.recreate()
                }
            }
        }

        groep(R.string.groep_account)
        item { Info(stringResource(R.string.immich_server), Immich.server.ifBlank { "–" }) }
        item { Info(stringResource(R.string.ingelogd_als), ik?.let { "${it.naam}  ·  ${it.email}" } ?: "…") }
        if (alles) item {
            val mist = Rechten.ontbreekt
            val stand = when {
                mist == null -> stringResource(R.string.rechten_bezig)
                mist.isEmpty() -> stringResource(R.string.rechten_ok)
                else -> stringResource(R.string.rechten_mist_kort, mist.joinToString(", "))
            }
            Actie(stringResource(R.string.rechten_titel), stand) { Rechten.open = true; scope.launch { Rechten.controleer() } }
        }
        item { Actie(stringResource(R.string.opnieuw_koppelen), stringResource(R.string.opnieuw_koppelen_uitleg)) { opnieuwKoppelen() } }
        item { Actie(stringResource(R.string.co_nowego_ustawienia), Update.versie(ctx)) { CoNowego.pokaz = true } }

        // dostęp zdalny: drugi adres (Tailscale), automatyczne łączenie Tailscale w tle
        groep(R.string.groep_zdalnie)
        item {
            Info(stringResource(R.string.zdalnie_teraz), if (Zdalnie.zdalnie) stringResource(R.string.zdalnie_przez_zdalny, Immich.server) else stringResource(R.string.zdalnie_przez_dom, Immich.server))
        }
        item {
            Actie(stringResource(R.string.zdalnie_adres_immich), Immich.serverZdalny.ifBlank { stringResource(R.string.zdalnie_brak_adresu) }) { zdalnyInvoer = "immich" }
        }
        if (Synology.skonfigurowane) item {
            Actie(stringResource(R.string.zdalnie_adres_synology), Synology.adresZdalny.ifBlank { stringResource(R.string.zdalnie_brak_adresu) }) { zdalnyInvoer = "synology" }
        }
        if (Zdalnie.tailscaleZainstalowany(ctx)) schakel(R.string.tailscale_start, R.string.tailscale_start_uitleg, uitAan, tailscaleStart) {
            tailscaleStart = it; Zdalnie.ustawTailscaleStart(ctx, it); if (it) Zdalnie.polacz(ctx)
        }
        if (Zdalnie.tailscaleZainstalowany(ctx)) item {
            Actie(stringResource(R.string.tailscale_otworz), stringResource(R.string.tailscale_otworz_uitleg)) { Zdalnie.otworz(ctx) }
        }
        item {
            Actie(stringResource(R.string.tailscale_zawsze), stringResource(R.string.tailscale_zawsze_uitleg)) { instrukcjaTailscale = !instrukcjaTailscale }
        }
        schakel(R.string.oszczedny, R.string.oszczedny_uitleg, uitAan, Instellingen.oszczednyZdalnie) { Instellingen.oszczednyZdalnie = it }
        schakel(R.string.nocne, R.string.nocne_uitleg, uitAan, Instellingen.nocneWczytywanie) { Instellingen.nocneWczytywanie = it }
        if (Instellingen.nocneWczytywanie) item {
            val kiedy = NocneWczytywanie.ostatnio(ctx).takeIf { it > 0 }?.let {
                java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime().format(Formaat.dagJaar) +
                    " " + java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalTime().withNano(0).withSecond(0)
            } ?: stringResource(R.string.nog_niets)
            Actie(stringResource(R.string.nocne_teraz), stringResource(R.string.nocne_ostatnio, kiedy)) {
                Edycja.komunikat = ctx.getString(R.string.nocne_trwa)
                Edycja.zakres.launch(kotlinx.coroutines.Dispatchers.IO) {
                    val n = runCatching { NocneWczytywanie.wykonaj(ctx.applicationContext) }.getOrDefault(0)
                    Edycja.komunikat = ctx.getString(R.string.nocne_gotowe, n)
                }
            }
        }
        item { Actie(stringResource(R.string.przenies_pokaz), stringResource(R.string.przenies_pokaz_uitleg)) { kodUstawien = true } }
        item { Actie(stringResource(R.string.przenies_wczytaj), stringResource(R.string.przenies_wczytaj_uitleg)) { wczytajUstawienia = true } }
        if (instrukcjaTailscale) item {
            Text(stringResource(R.string.tailscale_instrukcja), style = MaterialTheme.typography.bodyMedium, color = Kleur.zacht,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp))
        }
        item {
            Actie(stringResource(if (bevestig) R.string.zeker_weten else R.string.ontkoppelen), stringResource(if (bevestig) R.string.zeker_weten_uitleg else R.string.ontkoppelen_uitleg)) {
                if (!bevestig) bevestig = true else { Immich.ontkoppel(ctx, Immich.kijker); ontkoppeld() }
            }
        }

        groep(R.string.groep_over)
        item {
            val n = Update.nieuw
            val uitleg = when {
                n != null -> stringResource(R.string.update_beschikbaar, n.versie)
                controleren -> stringResource(R.string.update_bezig)
                Update.gecontroleerd -> stringResource(R.string.update_actueel)
                else -> stringResource(R.string.update_controleer)
            }
            Actie(stringResource(R.string.updates), uitleg) {
                if (n != null) Update.open = true
                else if (!controleren) scope.launch { controleren = true; Update.controleer(ctx, melden = false); controleren = false; if (Update.nieuw != null) Update.open = true }
            }
        }
        if (alles) schakel(R.string.update_auto, R.string.update_auto_uitleg, uitAan, Instellingen.updateCheck) { Instellingen.updateCheck = it }
        item { Actie(stringResource(R.string.nieuw_regel), stringResource(R.string.nieuw_regel_uitleg)) { Update.nieuwsOpen = true } }
        item { Actie(stringResource(R.string.toetsen), stringResource(R.string.toetsen_uitleg)) { toetsen() } }
        item { Info(stringResource(R.string.app_regel, stringResource(Instellingen.uiterlijk.label)), stringResource(R.string.versie, versie)) }
        item { Info(stringResource(R.string.immich_server), immichVersie?.let { stringResource(R.string.versie, it) } ?: "…") }
        if (alles) item { Info(stringResource(R.string.kaart), stringResource(R.string.kaart_bron, SAT_BRON)) }
        item { Text(stringResource(R.string.onofficieel_lang), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) }
        if (alles) item { Actie(stringResource(R.string.diagnose), stringResource(R.string.diagnose_uitleg)) { diagnose = true } }
    }
    if (menuKolejnosc) KolejnoscSekcji { menuKolejnosc = false; scope.launch { delay(60); runCatching { menuRegel.requestFocus() } } }
    if (hulp) ScreensaverHulp { hulp = false; dreamRonde++ }
    if (diagnose) DiagnoseLaag { diagnose = false }
    if (albumKiezer) KiesLijst(stringResource(R.string.dream_albums), albumKeuzes(), Instellingen.dreamAlbum, sluit = { albumKiezer = false }, meer = true) { id, naam ->
        Instellingen.wisselDreamAlbum(id, naam)
    }
    if (persoonKiezer) KiesLijst(stringResource(R.string.dream_personen), persoonKeuzes(), Instellingen.dreamPersoon, sluit = { persoonKiezer = false }, meer = true) { id, naam ->
        Instellingen.wisselDreamPersoon(id, naam)
    }
    when (zdalnyInvoer) {
        "immich" -> TekstInvoer(stringResource(R.string.zdalnie_adres_immich), Immich.serverZdalny.ifBlank { "http://100." }, actie = stringResource(R.string.actie_klaar), sluit = { zdalnyInvoer = null }) {
            Immich.zetZdalny(ctx, it.takeIf { a -> a.trim().length > 12 }.orEmpty()); zdalnyInvoer = null
        }
        "synology" -> TekstInvoer(stringResource(R.string.zdalnie_adres_synology), Synology.adresZdalny.ifBlank { "https://100." }, actie = stringResource(R.string.actie_klaar), sluit = { zdalnyInvoer = null }) {
            Synology.zetZdalny(ctx, it.takeIf { a -> a.trim().length > 13 }.orEmpty()); zdalnyInvoer = null
        }
    }
    if (muzykaInvoer) TekstInvoer(stringResource(R.string.muzyka_adres), Instellingen.muzykaUrl.ifBlank { "http://" }, actie = stringResource(R.string.actie_klaar), sluit = { muzykaInvoer = false }) {
        Instellingen.muzykaUrl = it.trim(); muzykaInvoer = false
    }
    if (synologyOkno) SynologyLogowanie { synologyOkno = false }
    if (pinRodzica) PinEkran(stringResource(R.string.pin_rodzica), stringResource(R.string.pin_rodzica_nowy), nowy = true, anuluj = { pinRodzica = false }) { pin ->
        Pin.ustaw(ctx, PIN_RODZICA, pin); pinRodzica = false; Instellingen.trybDzieciecy = true; Edycja.komunikat = ctx.getString(R.string.zapisano); true
    }
    when (ukryteOkno) {
        "albumy" -> KiesLijst(stringResource(R.string.ukryte_albumy), albumKeuzes(), Instellingen.ukryteAlbumy, sluit = { ukryteOkno = null }, meer = true) { id, _ ->
            Instellingen.ukryteAlbumy = Instellingen.przelaczUkryty(Instellingen.ukryteAlbumy, id)
        }
        "osoby" -> KiesLijst(stringResource(R.string.ukryte_osoby), persoonKeuzes(), Instellingen.ukryteOsoby, sluit = { ukryteOkno = null }, meer = true) { id, _ ->
            Instellingen.ukryteOsoby = Instellingen.przelaczUkryty(Instellingen.ukryteOsoby, id)
        }
    }
    pinCel?.let { cel ->
        PinEkran(stringResource(R.string.pin_tytul, cel), stringResource(R.string.pin_wpisz), anuluj = { pinCel = null }) { pin ->
            Pin.sprawdz(ctx, cel, pin).also { ok ->
                if (ok) {
                    pinCel = null
                    Profile.przelacz(ctx, cel)
                    Taal.herstartSectie = Sectie.INSTELLINGEN
                    (ctx as? android.app.Activity)?.recreate()
                }
            }
        }
    }
    pinUstaw?.let { profil ->
        PinEkran(stringResource(R.string.pin_profilu), stringResource(R.string.pin_nowy, profil), nowy = true, anuluj = { pinUstaw = null }) { pin ->
            Pin.ustaw(ctx, profil, pin); pinUstaw = null; pinRonde++; Edycja.komunikat = ctx.getString(R.string.zapisano); true
        }
    }
    if (profilInvoer) TekstInvoer(stringResource(R.string.profil_nazwa), "", actie = stringResource(R.string.profil_dalej), sluit = { profilInvoer = false }) { nazwa ->
        val n = nazwa.trim().replace(Regex("[^\\p{L}\\p{N} _-]"), "").take(24)
        profilInvoer = false
        if (n.isNotEmpty()) { Profile.docelowy = n; opnieuwKoppelen() }
    }
    if (groetInvoer) TekstInvoer(stringResource(R.string.begroeting), Instellingen.groetTekst, actie = stringResource(R.string.actie_klaar), sluit = { groetInvoer = false }) {
        Instellingen.groetTekst = it; groetInvoer = false
    }
    if (kodUstawien) KodUstawienOkno { kodUstawien = false }
    if (wczytajUstawienia) TekstInvoer(stringResource(R.string.przenies_wczytaj), "", actie = stringResource(R.string.przenies_wczytaj_ok), sluit = { wczytajUstawienia = false }) { kod ->
        if (PrzeniesienieUstawien.wczytaj(ctx, kod)) { wczytajUstawienia = false; PrzeniesienieUstawien.uruchomOdNowa(ctx) }
        else Edycja.komunikat = ctx.getString(R.string.przenies_zly_kod)
    }
}

/** Item-index van de groepskop "Screensaver" in de lijst: kop + regel Basis/Alle + groep Diashow (1 + 3 of 6 regels). */
private fun dreamItem(alles: Boolean) = 3 + (if (alles) 6 else 3) + 4 + (if (Instellingen.muzyka) 1 else 0)
/** Screensaver-groep in de instellingen tonen (sinds 2.2; false verbergt de groep weer, de DreamService blijft bestaan). */
const val SCREENSAVER_AAN = true

private fun LazyListScope.groep(@StringRes naam: Int) = item {
    Text(stringResource(naam), style = MaterialTheme.typography.titleLarge, color = Kleur.primair, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp, start = 4.dp))
}

private fun LazyListScope.schakel(@StringRes titel: Int, @StringRes uitleg: Int, uitAan: List<String>, waarde: Boolean, zet: (Boolean) -> Unit) = item {
    Keuzes(stringResource(titel), stringResource(uitleg), uitAan, if (waarde) 1 else 0) { zet(it == 1) }
}


/** Regel met een keuze: ◀ ▶ = vorige/volgende waarde (zonder omloop), OK = volgende (met omloop). */
@Composable
private fun Keuzes(titel: String, uitleg: String, opties: List<String>, index: Int, modifier: Modifier = Modifier, kleur: Color? = null, kies: (Int) -> Unit) {
    Regel(
        titel, uitleg, modifier.onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (e.key.nativeKeyCode) {
                // altijd verwerkt (ook aan de randen), anders schiet de focus bij de laagste waarde ineens naar de lade
                KeyEvent.KEYCODE_DPAD_LEFT -> { if (index > 0) kies(index - 1); true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { if (index < opties.lastIndex) kies(index + 1); true }
                else -> false
            }
        },
        onKlik = { kies((index + 1) % opties.size) },
    ) { focus ->
        val dim = if (focus) Kleur.opPrimair.copy(alpha = 0.45f) else Kleur.zacht.copy(alpha = 0.5f)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("‹", style = MaterialTheme.typography.titleLarge, color = if (index > 0) (if (focus) Kleur.opPrimair else Kleur.tekst) else dim)
            if (kleur != null) Box(Modifier.padding(start = 14.dp).size(16.dp).background(kleur, CircleShape))
            // 240 dp: de langste waarde ("Country with the most photos", "Land mit den meisten Fotos") is ~220 dp
            Text(opties[index], style = MaterialTheme.typography.titleMedium, color = if (focus) Kleur.opPrimair else Kleur.tekst, modifier = Modifier.padding(horizontal = 14.dp).width(240.dp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Text("›", style = MaterialTheme.typography.titleLarge, color = if (index < opties.lastIndex) (if (focus) Kleur.opPrimair else Kleur.tekst) else dim)
        }
    }
}

@Composable
private fun Actie(titel: String, uitleg: String, modifier: Modifier = Modifier, onKlik: () -> Unit) = Regel(titel, uitleg, modifier, onKlik = onKlik) { focus ->
    Text("OK", style = MaterialTheme.typography.labelLarge, color = if (focus) Kleur.opPrimair else Kleur.zacht, modifier = Modifier.padding(end = 10.dp))
}

@Composable
private fun Info(titel: String, waarde: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(titel, style = MaterialTheme.typography.bodyMedium, color = Kleur.zacht, modifier = Modifier.width(220.dp))
        Text(waarde, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Regel(titel: String, uitleg: String, modifier: Modifier = Modifier, onKlik: () -> Unit, rechts: @Composable (focus: Boolean) -> Unit) {
    var focus by remember { mutableStateOf(false) }
    Surface(
        onClick = onKlik, modifier = modifier.fillMaxWidth().onFocusChanged { focus = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(containerColor = Kleur.vlak, contentColor = Kleur.tekst, focusedContainerColor = Kleur.primair, focusedContentColor = Kleur.opPrimair),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 16.dp)) {
                // tekststijlen hebben een eigen kleur (Thema.kt), die wint van de content-kleur van de Surface: dus expliciet
                Text(titel, style = MaterialTheme.typography.titleMedium, color = if (focus) Kleur.opPrimair else Kleur.tekst, maxLines = 1)
                Text(uitleg, style = MaterialTheme.typography.bodySmall, color = if (focus) Kleur.opPrimair.copy(alpha = 0.8f) else Kleur.zacht, maxLines = 2)
            }
            rechts(focus)
        }
    }
}

/** Overzicht van alle sneltoetsen per scherm (INFO-toets, of via Instellingen → Toetsen). Elke toets sluit het. */
@Composable
fun ToetsenOverzicht(sluit: () -> Unit) {
    Lagen.Open()
    val fr = remember { FocusRequester() }
    BackHandler { sluit() }
    LaunchedEffect(Unit) { delay(30); runCatching { fr.requestFocus() } }
    Box(
        Modifier.fillMaxSize().background(Color(0xF20A0A0A)).focusVangen().focusRequester(fr).focusable()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key.nativeKeyCode) { KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MENU -> false; else -> { sluit(); true } }
            }
            .padding(horizontal = 56.dp, vertical = 36.dp),
    ) {
        Column {
            Text(stringResource(R.string.toetsen), style = MaterialTheme.typography.displaySmall)
            Text(stringResource(R.string.toetsen_sluit), style = MaterialTheme.typography.bodyMedium, color = Kleur.zacht)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ToetsGroep(R.string.tg_overal, listOf(
                        R.string.t_terug_lang to R.string.t_terug_lang_wat,
                        R.string.t_info to R.string.t_info_wat,
                        R.string.t_links_rand to R.string.t_links_rand_wat,
                        R.string.t_terug to R.string.t_terug_wat,
                    ))
                    ToetsGroep(R.string.tg_tijdlijn, listOf(
                        R.string.t_pijlen to R.string.t_pijlen_wat,
                        R.string.t_ok to R.string.t_ok_open,
                        R.string.t_play to R.string.t_play_wat,
                        R.string.t_spoel to R.string.t_spoel_maand,
                        R.string.t_balk to R.string.t_balk_wat,
                        R.string.t_terug to R.string.t_terug_boven,
                    ))
                    ToetsGroep(R.string.tg_instellingen, listOf(
                        R.string.t_links_rechts to R.string.t_waarde,
                        R.string.t_ok to R.string.t_ok_waarde,
                    ))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ToetsGroep(R.string.tg_viewer, listOf(
                        R.string.t_links_rechts to R.string.t_vorige_volgende,
                        R.string.t_links_rechts to R.string.t_wideo_przewijanie,
                        R.string.t_ok_play to R.string.t_diashow_wat,
                        R.string.t_info_toets to R.string.t_info_paneel,
                        R.string.t_ok_info to R.string.t_ok_info_wat,
                        R.string.t_spoel to R.string.t_spoel_viewer,
                        R.string.t_terug to R.string.t_sluiten,
                    ))
                    ToetsGroep(R.string.tg_kaart, listOf(
                        R.string.t_pijlen to R.string.t_kaart_pijlen,
                        R.string.t_ok to R.string.t_kaart_ok,
                        R.string.t_ok_lang to R.string.t_kaart_ok_lang,
                        R.string.t_play to R.string.t_kaart_play,
                        R.string.t_spoel to R.string.t_kaart_zoom,
                        R.string.t_terug to R.string.t_kaart_terug,
                        R.string.t_kaart_links to R.string.t_links_rand_wat,
                    ))
                }
            }
        }
    }
}

@Composable
private fun ToetsGroep(@StringRes naam: Int, regels: List<Pair<Int, Int>>) {
    Column {
        Text(stringResource(naam), style = MaterialTheme.typography.titleMedium, color = Kleur.primair, modifier = Modifier.padding(bottom = 4.dp))
        for ((toets, wat) in regels) Row(Modifier.padding(vertical = 1.dp)) {
            Text(stringResource(toets), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(150.dp).padding(end = 8.dp), maxLines = 2)
            Text(stringResource(wat), style = MaterialTheme.typography.bodyMedium, color = Kleur.zacht, maxLines = 2, modifier = Modifier.weight(1f))
        }
    }
}
