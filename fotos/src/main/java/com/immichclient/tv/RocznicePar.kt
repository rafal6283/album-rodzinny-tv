package com.immichclient.tv

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Rocznice par (np. ślubu): data wpisana dla dwóch osób z sekcji Ludzie — Immich takiej daty nie ma, więc zapamiętana
 * na tym telewizorze (przenosi się kodem ustawień). W tygodniu przed rocznicą karta w rzędzie urodzin; OK = pokaz
 * wspólnych zdjęć pary z kolejnych lat.
 */
object RocznicePar {
    class Para(val a: String, val imieA: String, val b: String, val imieB: String, val data: LocalDate)
    class Wpis(val para: Para, val zaIle: Int, val lat: Int)

    /** zmienia się po każdej zmianie (odświeża rząd) */
    var wersja by mutableIntStateOf(0)
        private set
    /** okno dodawania rocznicy dla osoby (id, imię): najpierw partner, potem data */
    var edycja by mutableStateOf<Pair<String, String>?>(null)
    var partner by mutableStateOf<Pair<String, String>?>(null)

    // w ustawieniach (plik „instellingen”), żeby przechodziło kodem ustawień na inne telewizory
    private fun prefs(c: Context) = c.getSharedPreferences("instellingen", Context.MODE_PRIVATE)

    fun lista(c: Context = Taal.ctx): List<Para> = runCatching {
        val a = JSONArray(prefs(c).getString("rocznice_par", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Para(o.getString("a"), o.optString("na"), o.getString("b"), o.optString("nb"), LocalDate.parse(o.getString("d")))
        }
    }.getOrDefault(emptyList())

    private fun zapisz(l: List<Para>, c: Context = Taal.ctx) {
        val a = JSONArray()
        l.forEach { p -> a.put(JSONObject().put("a", p.a).put("na", p.imieA).put("b", p.b).put("nb", p.imieB).put("d", p.data.toString())) }
        prefs(c).edit().putString("rocznice_par", a.toString()).apply()
        wersja++
    }

    fun dla(id: String): Para? = lista().firstOrNull { it.a == id || it.b == id }
    fun dodaj(p: Para) = zapisz(lista().filter { !(it.a == p.a || it.b == p.a || it.a == p.b || it.b == p.b) } + p)
    fun usun(id: String) = zapisz(lista().filter { it.a != id && it.b != id })

    /** rocznice w najbliższym tygodniu (0 = dziś) */
    fun nadchodzace(dzis: LocalDate = LocalDate.now()): List<Wpis> = lista().mapNotNull { p ->
        var r = runCatching { p.data.withYear(dzis.year) }.getOrElse { LocalDate.of(dzis.year, 2, 28) }
        if (r.isBefore(dzis)) r = runCatching { p.data.withYear(dzis.year + 1) }.getOrElse { LocalDate.of(dzis.year + 1, 2, 28) }
        val za = ChronoUnit.DAYS.between(dzis, r).toInt()
        val lat = r.year - p.data.year
        if (za > 7 || lat <= 0) null else Wpis(p, za, lat)
    }.sortedBy { it.zaIle }

    fun pokaz(nav: Nav, p: Para) {
        val tytul = Taal.s(R.string.para_tytul, p.imieA, p.imieB)
        Edycja.zakres.launch {
            runCatching { Immich.wspolneZdjecia(p.a, p.b) }
                .onSuccess { l -> if (l.isEmpty()) Edycja.komunikat = Taal.s(R.string.para_brak_zdjec) else nav.bekijk(LijstBron(l), 0, tytul, true, null) }
                .onFailure { Edycja.komunikat = Edycja.blad(it) }
        }
    }
}

@Composable
fun RocznicaKarta(w: RocznicePar.Wpis, nav: Nav) {
    val lat = pluralStringResource(R.plurals.lat, w.lat, w.lat)
    val kiedy = when (w.zaIle) { 0 -> stringResource(R.string.para_dzis, lat); 1 -> stringResource(R.string.para_jutro, lat); else -> stringResource(R.string.para_za, w.zaIle, lat) }
    Card(
        onClick = { RocznicePar.pokaz(nav, w.para) },
        modifier = Modifier.width(300.dp).height(112.dp),
        shape = CardDefaults.shape(RoundedCornerShape(18.dp)),
        scale = CardDefaults.scale(focusedScale = 1.06f),
        border = CardDefaults.border(focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(3.dp, Color.White), shape = RoundedCornerShape(18.dp))),
    ) {
        Row(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xFF6B4A1E), Color(0xFF2A2340)))).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.border(2.dp, Color(0xFFF5B83D), CircleShape).padding(3.dp)) { Gezicht(Persoon(w.para.a, w.para.imieA, false), 52.dp) }
            Box(Modifier.padding(start = 4.dp).border(2.dp, Color(0xFFF5B83D), CircleShape).padding(3.dp)) { Gezicht(Persoon(w.para.b, w.para.imieB, false), 52.dp) }
            Column(Modifier.padding(start = 12.dp)) {
                Text("💍 " + w.para.imieA + " & " + w.para.imieB, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1)
                Text(kiedy, style = MaterialTheme.typography.labelLarge, color = Color(0xE6FFFFFF), maxLines = 2)
            }
        }
    }
}

/** Dodawanie rocznicy: wybór drugiej osoby, potem data (pilotem albo cyframi). */
@Composable
fun RocznicaWarstwa() {
    val (id, imie) = RocznicePar.edycja ?: return
    val p = RocznicePar.partner
    if (p == null) {
        KiesLijst(stringResource(R.string.para_z_kim, imie), persoonKeuzes()?.filter { it.id != id }, "", sluit = { RocznicePar.edycja = null }) { pid, pnaam ->
            RocznicePar.partner = pid to pnaam
        }
    } else {
        DataUrodzin(imie + " & " + p.second, RocznicePar.dla(id)?.data, sluit = { RocznicePar.partner = null }, tytul = stringResource(R.string.para_data)) { data ->
            if (data == null) RocznicePar.usun(id)
            else {
                RocznicePar.dodaj(RocznicePar.Para(id, imie, p.first, p.second, data))
                Edycja.komunikat = Taal.s(R.string.para_zapisana, imie, p.second)
            }
            RocznicePar.partner = null; RocznicePar.edycja = null
        }
    }
}
