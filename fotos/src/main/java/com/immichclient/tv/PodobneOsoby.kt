package com.immichclient.tv

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
import java.time.LocalDate

/**
 * Porządki → Podobne osoby: nienazwane twarze, które prawdopodobnie są kimś już nazwanym. Immich nie udostępnia
 * podobieństwa twarzy przez API, więc podpowiedź liczona z dat: zdjęcia tej twarzy są głównie z tych samych dni co
 * zdjęcia osoby, a obie nigdy nie są razem na jednym zdjęciu (ta sama osoba nie stoi obok siebie). Zatwierdzenie
 * łączy twarz z osobą na serwerze Immich; odrzucone pary są zapamiętane na telewizorze.
 */
class PodobneOsobyStaat(private val scope: CoroutineScope) {
    class Propozycja(val twarz: Persoon, val osoba: Persoon, val wspolne: Int, val dni: Int, val zdjecia: List<String>)

    val lista = mutableStateListOf<Propozycja>()
    var nr by mutableIntStateOf(0)
    var postep by mutableStateOf(0f)
        private set
    var gotowe by mutableStateOf(false)
        private set
    var blad by mutableStateOf<String?>(null)
        private set
    private val prefs get() = Taal.ctx.getSharedPreferences("podobne_osoby", Context.MODE_PRIVATE)
    private val odrzucone: MutableSet<String> = runCatching { prefs.getStringSet("nie", emptySet()).orEmpty().toMutableSet() }.getOrDefault(HashSet())

    init { laduj() }

    private class Dane(val zdjecia: Set<String>, val dni: Set<LocalDate>, val pierwsze: List<String>)

    private fun laduj() {
        scope.launch {
            val osoby = runCatching { Immich.wszystkieOsoby() }.onFailure { blad = it.message }.getOrNull()
            if (osoby == null) { gotowe = true; return@launch }
            val nazwane = osoby.filter { Edycja.imie(it).isNotBlank() && Edycja.widoczna(it) }.take(60)
            val bezImion = osoby.filter { Edycja.imie(it).isBlank() && Edycja.widoczna(it) }.take(80)
            val wszystkie = nazwane + bezImion
            var zrobione = 0
            val sem = Semaphore(4)
            val dane = wszystkie.map { p ->
                async {
                    sem.withPermit {
                        val n = if (p in nazwane) 1000 else 200
                        val l = runCatching { Immich.osobaStrona(p.id, 1, n).first }.getOrDefault(emptyList())
                        zrobione++; postep = zrobione.toFloat() / wszystkie.size
                        p.id to Dane(l.map { it.id }.toSet(), l.map { it.datum.toLocalDate() }.toSet(), l.takeLast(4).map { it.id })
                    }
                }
            }.awaitAll().toMap()
            val wynik = ArrayList<Propozycja>()
            for (u in bezImion) {
                val du = dane[u.id] ?: continue
                if (du.dni.size < 2) continue
                var najlepsza: Propozycja? = null
                for (n in nazwane) {
                    if ("${u.id}|${n.id}" in odrzucone) continue
                    val dn = dane[n.id] ?: continue
                    // razem na jednym zdjęciu = na pewno ktoś inny
                    if (du.zdjecia.any { it in dn.zdjecia }) continue
                    val wspolne = du.dni.count { it in dn.dni }
                    if (wspolne < 2 || wspolne * 2 < du.dni.size) continue
                    if (najlepsza == null || wspolne * najlepsza.dni > najlepsza.wspolne * du.dni.size) najlepsza = Propozycja(u, n, wspolne, du.dni.size, du.pierwsze)
                }
                najlepsza?.let { wynik += it }
            }
            lista.addAll(wynik.sortedByDescending { it.wspolne.toFloat() / it.dni + it.wspolne / 100f })
            gotowe = true
        }
    }

    fun nie(p: Propozycja) {
        odrzucone += "${p.twarz.id}|${p.osoba.id}"
        prefs.edit().putStringSet("nie", HashSet(odrzucone)).apply()
        nr++
    }

    fun polacz(p: Propozycja) {
        val imie = Edycja.imie(p.osoba)
        nr++
        Edycja.zakres.launch {
            runCatching { Immich.polaczOsoby(p.osoba.id, listOf(p.twarz.id)) }
                .onSuccess { Edycja.polaczone[p.twarz.id] = true; Edycja.wersjaOsob++; Edycja.komunikat = Taal.s(R.string.podobne_polaczono, imie) }
                .onFailure { Edycja.komunikat = Edycja.blad(it) }
        }
    }
}

@Composable
fun PodobneOsobyScherm(staat: PodobneOsobyStaat, nav: Nav) {
    val tak = remember { FocusRequester() }
    val p = staat.lista.getOrNull(staat.nr)
    LaunchedEffect(p) { if (p != null) { delay(60); repeat(5) { if (runCatching { tak.requestFocus() }.isSuccess) return@LaunchedEffect; delay(40) } } }
    Box(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 28.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SchermKop(stringResource(R.string.podobne_tytul), stringResource(R.string.podobne_sub), etykieta = stringResource(R.string.sectie_porzadki))
            when {
                staat.blad != null -> Text(stringResource(R.string.laden_mislukt, staat.blad.orEmpty()), color = Kleur.zacht)
                !staat.gotowe -> Text(stringResource(R.string.podobne_licze, (staat.postep * 100).toInt()), color = Kleur.zacht)
                p == null -> Text(stringResource(if (staat.lista.isEmpty()) R.string.podobne_brak else R.string.podobne_koniec), color = Kleur.zacht)
                else -> {
                    val imie = Edycja.imie(p.osoba)
                    Text(stringResource(R.string.podobne_pytanie, imie) + "   (${staat.nr + 1} / ${staat.lista.size})", style = MaterialTheme.typography.headlineSmall)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        AsyncImage(beeld(Immich.gezicht(p.twarz.id)), null, Modifier.size(150.dp).clip(CircleShape).background(Kleur.vlak), contentScale = ContentScale.Crop)
                        Text("=?", style = MaterialTheme.typography.displaySmall, color = Kleur.zacht)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            AsyncImage(beeld(Immich.gezicht(p.osoba.id)), null, Modifier.size(150.dp).clip(CircleShape).background(Kleur.vlak), contentScale = ContentScale.Crop)
                            Text(imie, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
                        }
                        Spacer(Modifier.width(24.dp))
                        // kilka zdjęć tej twarzy: łatwiej rozpoznać
                        p.zdjecia.forEach { id ->
                            AsyncImage(beeld(Immich.thumb(id)), null, Modifier.size(120.dp).clip(RoundedCornerShape(12.dp)).background(Kleur.vlak), contentScale = ContentScale.Crop)
                        }
                    }
                    Text(stringResource(R.string.podobne_dlaczego, p.wspolne, p.dni, imie), style = MaterialTheme.typography.bodyMedium, color = Kleur.zacht)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Knop(stringResource(R.string.podobne_tak, imie), null, Modifier.width(320.dp).focusRequester(tak)) { staat.polacz(p) }
                        Knop(stringResource(R.string.podobne_nie), null, Modifier.width(200.dp)) { staat.nie(p) }
                        Knop(stringResource(R.string.podobne_pomin), null, Modifier.width(180.dp)) { staat.nr++ }
                        Knop(stringResource(R.string.podobne_zdjecia), null, Modifier.width(240.dp)) {
                            nav.open(Scherm.Tijdlijn(Taal.s(R.string.persoon_bez_imienia), Taal.s(R.string.persoon), Filter(persoonId = p.twarz.id), true, false, nav.scope))
                        }
                    }
                }
            }
        }
    }
}
