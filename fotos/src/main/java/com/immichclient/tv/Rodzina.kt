package com.immichclient.tv

import android.content.Context
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import kotlin.concurrent.thread

// ======================= Komentarze i ❤️ (albumy udostępnione) =======================

/** Komentarz albo polubienie z Immich (aktywność we wspólnym albumie). */
class Aktywnosc(val id: String, val typ: String, val tekst: String?, val zdjecie: String?, val kto: String, val ktoId: String, val kiedy: String)

/** Okno komentarzy albumu: (id albumu, nazwa). */
object Komentarze {
    var album by mutableStateOf<Pair<String, String>?>(null)

    /** ❤️ zdjęcia w albumie: polub albo cofnij własne polubienie; zwraca true = teraz polubione. */
    suspend fun przelaczSerce(albumId: String, assetId: String?): Boolean {
        val ja = Immich.mojeId()
        val moje = Immich.aktywnosci(albumId, assetId).firstOrNull { it.typ == "like" && it.ktoId == ja && it.zdjecie == assetId }
        return if (moje != null) { Immich.usunAktywnosc(moje.id); false } else { Immich.dodajAktywnosc(albumId, assetId, "like", null); true }
    }
}

@Composable
fun KomentarzeWarstwa(nav: Nav?) {
    val (albumId, nazwa) = Komentarze.album ?: return
    var wersja by remember { mutableIntStateOf(0) }
    var pisanie by remember { mutableStateOf(false) }
    val lista by produceState<Result<List<Aktywnosc>>?>(null, albumId, wersja) { value = runCatching { Immich.aktywnosci(albumId, null) } }
    val ja by produceState<String?>(null) { value = runCatching { Immich.mojeId() }.getOrNull() }
    val fr = remember { FocusRequester() }
    BackHandler(enabled = !pisanie) { Komentarze.album = null }
    LaunchedEffect(lista) { delay(60); runCatching { fr.requestFocus() } }
    if (pisanie) {
        TekstInvoer(stringResource(R.string.kom_dodaj), "", actie = stringResource(R.string.kom_wyslij), wielkie = true, sluit = { pisanie = false }) { t ->
            pisanie = false
            if (t.isNotBlank()) Edycja.zakres.launch {
                runCatching { Immich.dodajAktywnosc(albumId, null, "comment", t.trim()) }
                    .onSuccess { wersja++; Edycja.komunikat = Taal.s(R.string.kom_dodano) }
                    .onFailure { Edycja.komunikat = Edycja.blad(it) }
            }
        }
        return
    }
    Box(Modifier.fillMaxSize().background(Color(0xF20A0A0A)).focusVangen().padding(horizontal = 56.dp, vertical = 32.dp)) {
        Column(Modifier.widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.kom_tytul, nazwa), style = MaterialTheme.typography.headlineMedium)
            val l = lista?.getOrNull().orEmpty()
            val serca = l.count { it.typ == "like" && it.zdjecie == null }
            val mojeSerce = l.any { it.typ == "like" && it.zdjecie == null && it.ktoId == ja }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Knop(stringResource(R.string.kom_dodaj), null, Modifier.width(260.dp).focusRequester(fr)) { pisanie = true }
                Knop((if (mojeSerce) "❤️ " else "🤍 ") + stringResource(R.string.kom_lubie_album, serca), null, Modifier.width(300.dp)) {
                    Edycja.zakres.launch { runCatching { Komentarze.przelaczSerce(albumId, null) }.onSuccess { wersja++ }.onFailure { Edycja.komunikat = Edycja.blad(it) } }
                }
                Knop(stringResource(R.string.actie_klaar), null, Modifier.width(180.dp)) { Komentarze.album = null }
            }
            when {
                lista == null -> Laadpil(true)
                lista?.isFailure == true -> Text(stringResource(R.string.kom_niedostepne, lista?.exceptionOrNull()?.let { Edycja.blad(it) }.orEmpty()), color = Kleur.zacht)
                l.none { it.typ == "comment" } -> Text(stringResource(R.string.kom_brak), color = Kleur.zacht)
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(l.filter { it.typ == "comment" }.sortedByDescending { it.kiedy }, key = { it.id }) { k ->
                    Row(Modifier.fillMaxWidth().background(Kleur.vlak, RoundedCornerShape(12.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        k.zdjecie?.let { z -> AsyncImage(beeld(Immich.thumb(z)), null, Modifier.padding(end = 12.dp).size(72.dp).background(Kleur.vlakHoog, RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop) }
                        Column {
                            Text(k.kto + "  ·  " + k.kiedy.take(10), style = MaterialTheme.typography.labelLarge, color = Kleur.primair)
                            Text(k.tekst.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }
    }
}

// ======================= Wyślij na telewizor z telefonu =======================

/**
 * Pilot w telefonie: telewizor pokazuje kod QR, telefon (ta sama sieć) otwiera stronę z albumami, osobami i
 * wyszukiwaniem; wybór od razu leci na ekran (pokaz slajdów albo zdjęcie). Serwer działa w tle, sam wyłącza się po
 * godzinie bez ruchu.
 */
object Pilot {
    private const val TAG = "Pilot"
    var url by mutableStateOf<String?>(null)
        private set
    var otwarte by mutableStateOf(false)
    @Volatile private var serwer: ServerSocket? = null
    @Volatile private var kod = ""
    @Volatile private var ostatnio = 0L
    private val zakres = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun otworz() { if (serwer == null) start(); otwarte = true }

    private fun start() {
        val ip = Koppel.eigenIp() ?: return
        val ss = runCatching { ServerSocket(0) }.getOrNull() ?: return
        val tekens = "abcdefghjkmnpqrstuvwxyz23456789"
        val r = SecureRandom()
        kod = String(CharArray(8) { tekens[r.nextInt(tekens.length)] })
        serwer = ss; ostatnio = System.currentTimeMillis()
        url = "http://$ip:${ss.localPort}/$kod"
        thread(name = "Pilot", isDaemon = true) {
            while (true) {
                val s = runCatching { ss.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { obsluz(s) }.onFailure { Log.w(TAG, "żądanie", it) }; runCatching { s.close() } }
            }
        }
        thread(name = "PilotStraz", isDaemon = true) {
            while (serwer === ss) {
                Thread.sleep(30_000)
                if (serwer === ss && System.currentTimeMillis() - ostatnio > 60 * 60_000L) zatrzymaj()
            }
        }
    }

    fun zatrzymaj() {
        serwer?.let { runCatching { it.close() } }
        serwer = null
        android.os.Handler(android.os.Looper.getMainLooper()).post { url = null; otwarte = false }
    }

    private fun obsluz(s: Socket) {
        s.soTimeout = 20_000
        val uit = s.getOutputStream()
        val a = s.inetAddress
        if (!(a.isSiteLocalAddress || a.isLinkLocalAddress || a.isLoopbackAddress)) { odp(uit, 403, "text/plain", "403".toByteArray()); return }
        val wej = s.getInputStream().buffered()
        val pierwsza = linia(wej) ?: return
        while (true) { val l = linia(wej) ?: break; if (l.isEmpty()) break }
        val czesci = pierwsza.split(' ')
        if (czesci.size < 2) return
        val pelna = czesci[1]
        val sciezka = pelna.substringBefore('?').trimEnd('/')
        val q = pelna.substringAfter('?', "").split('&').filter { '=' in it }.associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        if (kod.isEmpty() || !(sciezka == "/$kod" || sciezka.startsWith("/$kod/"))) { odp(uit, 403, "text/plain", "403".toByteArray()); return }
        ostatnio = System.currentTimeMillis()
        val reszta = sciezka.removePrefix("/$kod")
        when {
            reszta.isEmpty() -> odp(uit, 200, "text/html; charset=utf-8", strona().toByteArray())
            reszta == "/api/start" -> odp(uit, 200, "application/json", runBlocking { start2() }.toByteArray())
            reszta == "/api/szukaj" -> odp(uit, 200, "application/json", runBlocking {
                val l = runCatching { Immich.zoekSlim(q["q"].orEmpty(), 1, null).assets.take(60) }.getOrDefault(emptyList())
                JSONArray(l.map { it.id }).toString()
            }.toByteArray())
            reszta == "/api/pokaz" -> { pokaz(q); odp(uit, 200, "application/json", "{\"ok\":true}".toByteArray()) }
            reszta.startsWith("/t/") -> posrednicz(uit, Immich.thumb(reszta.removePrefix("/t/")))
            reszta.startsWith("/twarz/") -> posrednicz(uit, Immich.gezicht(reszta.removePrefix("/twarz/")))
            else -> odp(uit, 404, "text/plain", "404".toByteArray())
        }
    }

    private suspend fun start2(): String {
        val o = JSONObject()
        o.put("albumy", JSONArray(runCatching { Immich.albums().filter { it.aantal > 0 && !Instellingen.albumUkryty(it.id) }.sortedByDescending { it.bijgewerkt } }.getOrDefault(emptyList()).map {
            JSONObject().put("id", it.id).put("n", it.naam).put("ile", it.aantal).put("o", it.omslag ?: JSONObject.NULL)
        }))
        o.put("osoby", JSONArray(runCatching { Immich.personen().filter { !Instellingen.osobaUkryta(it.id) } }.getOrDefault(emptyList()).map { JSONObject().put("id", it.id).put("n", it.naam) }))
        o.put("t", JSONObject().put("tytul", Taal.s(R.string.pilot_strona_tytul)).put("albumy", Taal.s(R.string.albums)).put("osoby", Taal.s(R.string.personen))
            .put("szukaj", Taal.s(R.string.zoeken)).put("dzien", Taal.s(R.string.op_deze_dag)).put("ulub", Taal.s(R.string.sectie_favorieten))
            .put("losowo", Taal.s(R.string.losowo)).put("wyslano", Taal.s(R.string.pilot_wyslano)))
        return o.toString()
    }

    /** Akcja z telefonu → ekran telewizora. */
    private fun pokaz(q: Map<String, String>) {
        zakres.launch {
            val n = Podreczne.nav ?: return@launch
            runCatching {
                when {
                    q["album"] != null -> {
                        val id = q["album"]!!
                        val l = Immich.zAlbumu(id, 2000, wgAlbumu = true)
                        if (l.isNotEmpty()) n.bekijk(LijstBron(l), 0, q["n"], true, null)
                    }
                    q["osoba"] != null -> {
                        val l = Immich.osobaWOkresie(q["osoba"]!!, null, null, 1000, rosnaco = true)
                        if (l.isNotEmpty()) n.bekijk(LijstBron(l), 0, q["n"], true, null)
                    }
                    q["szukaj"] != null -> {
                        val l = Immich.zoekSlim(q["szukaj"]!!, 1, null).assets.take(60)
                        val i = l.indexOfFirst { it.id == q["zdjecie"] }.coerceAtLeast(0)
                        if (l.isNotEmpty()) n.bekijk(LijstBron(l), i, q["szukaj"], q["zdjecie"] == null, null)
                    }
                    q["co"] == "dzien" -> {
                        val l = Immich.herinneringen(java.time.LocalDate.now()).sortedByDescending { it.jaar }.flatMap { it.assets }
                        if (l.isNotEmpty()) n.bekijk(LijstBron(l), 0, Taal.s(R.string.op_deze_dag), true, null)
                    }
                    q["co"] == "ulub" -> {
                        val l = Immich.ulubioneNajnowsze(500).shuffled()
                        if (l.isNotEmpty()) n.bekijk(LijstBron(l), 0, Taal.s(R.string.sectie_favorieten), true, null)
                    }
                    q["co"] == "losowo" -> {
                        val l = Immich.willekeurig(100)
                        if (l.isNotEmpty()) n.bekijk(LijstBron(l), 0, Taal.s(R.string.losowo), true, null)
                    }
                }
            }.onFailure { Edycja.komunikat = Edycja.blad(it) }
        }
    }

    private fun posrednicz(uit: OutputStream, adres: String) {
        runCatching {
            Immich.http.newCall(Request.Builder().url(adres).build()).execute().use { r ->
                val b = r.body?.bytes()
                if (!r.isSuccessful || b == null) odp(uit, 404, "text/plain", "404".toByteArray())
                else odp(uit, 200, r.header("Content-Type") ?: "image/jpeg", b, "max-age=3600")
            }
        }.onFailure { odp(uit, 502, "text/plain", "502".toByteArray()) }
    }

    private fun odp(uit: OutputStream, k: Int, typ: String, b: ByteArray, cache: String = "no-store") {
        uit.write("HTTP/1.1 $k X\r\nContent-Type: $typ\r\nContent-Length: ${b.size}\r\nCache-Control: $cache\r\nConnection: close\r\n\r\n".toByteArray())
        uit.write(b); uit.flush()
    }

    private fun linia(w: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = w.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
            if (sb.length > 8192) return null
        }
    }

    // Strona w telefonie (bez $ w JavaScript poniżej — to napis Kotlina)
    private fun strona() = """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Album Rodzinny</title><style>
:root{color-scheme:dark}body{margin:0;background:#0a0a0a;color:#e5e7eb;font:16px/1.4 -apple-system,Roboto,sans-serif;padding:16px;max-width:640px;margin:0 auto}
h1{font-size:20px;margin:4px 0 14px}h2{font-size:15px;color:#a1a1aa;margin:20px 0 8px}
.szyb{display:flex;gap:8px;flex-wrap:wrap}.szyb button,form button{background:#adcbfa;color:#0b1a3a;border:0;border-radius:10px;padding:12px 14px;font:inherit;font-weight:600}
form{display:flex;gap:8px}input{flex:1;font:inherit;color:#fff;background:#262629;border:1px solid #3a3a3f;border-radius:10px;padding:12px}
.siatka{display:grid;grid-template-columns:repeat(3,1fr);gap:8px}.k{background:#1b1b1d;border-radius:10px;overflow:hidden;cursor:pointer}
.k img{width:100%;aspect-ratio:1;object-fit:cover;display:block;background:#262629}.k span{display:block;font-size:12px;padding:6px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.os img{border-radius:50%}#toast{position:fixed;left:50%;bottom:24px;transform:translateX(-50%);background:#16a34a;color:#fff;padding:10px 18px;border-radius:20px;display:none}
</style></head><body><h1 id="tyt">Album Rodzinny</h1>
<div class="szyb"><button id="b1" onclick="wyslij('co=dzien')"></button><button id="b2" onclick="wyslij('co=ulub')"></button><button id="b3" onclick="wyslij('co=losowo')"></button></div>
<h2 id="hs"></h2><form id="f"><input id="q"><button>🔍</button></form><div id="wyn" class="siatka" style="margin-top:8px"></div>
<h2 id="ha"></h2><div id="alb" class="siatka"></div><h2 id="ho"></h2><div id="os" class="siatka os"></div><div id="toast"></div>
<script>
var B=location.pathname.replace(/\/+${'$'}/,''),T={};
function el(t,c){var e=document.createElement(t);if(c)e.className=c;return e}
function toast(){var t=document.getElementById('toast');t.textContent=T.wyslano;t.style.display='block';setTimeout(function(){t.style.display='none'},1800)}
function wyslij(p){fetch(B+'/api/pokaz?'+p).then(toast)}
function kafel(img,napis,p){var k=el('div','k'),i=el('img');i.loading='lazy';if(img)i.src=img;k.appendChild(i);if(napis){var s=el('span');s.textContent=napis;k.appendChild(s)}k.onclick=function(){wyslij(p)};return k}
fetch(B+'/api/start').then(function(r){return r.json()}).then(function(j){T=j.t;document.getElementById('tyt').textContent=T.tytul;
document.getElementById('b1').textContent=T.dzien;document.getElementById('b2').textContent=T.ulub;document.getElementById('b3').textContent=T.losowo;
document.getElementById('hs').textContent=T.szukaj;document.getElementById('ha').textContent=T.albumy;document.getElementById('ho').textContent=T.osoby;
var a=document.getElementById('alb');j.albumy.forEach(function(x){a.appendChild(kafel(x.o?B+'/t/'+x.o:null,x.n+' · '+x.ile,'album='+x.id+'&n='+encodeURIComponent(x.n)))});
var o=document.getElementById('os');j.osoby.forEach(function(x){o.appendChild(kafel(B+'/twarz/'+x.id,x.n,'osoba='+x.id+'&n='+encodeURIComponent(x.n)))});});
document.getElementById('f').onsubmit=function(e){e.preventDefault();var q=document.getElementById('q').value;if(!q)return;var w=document.getElementById('wyn');w.innerHTML='';
fetch(B+'/api/szukaj?q='+encodeURIComponent(q)).then(function(r){return r.json()}).then(function(l){l.forEach(function(id){w.appendChild(kafel(B+'/t/'+id,null,'szukaj='+encodeURIComponent(q)+'&zdjecie='+id))})})};
</script></body></html>"""
}

/** Okno z kodem QR pilota. */
@Composable
fun PilotWarstwa() {
    if (!Pilot.otwarte) return
    val fr = remember { FocusRequester() }
    BackHandler { Pilot.otwarte = false }
    LaunchedEffect(Unit) { delay(60); runCatching { fr.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0xF20A0A0A)).focusVangen().padding(horizontal = 64.dp, vertical = 40.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(40.dp), verticalAlignment = Alignment.CenterVertically) {
            val u = Pilot.url
            if (u != null) {
                val qr = remember(u) { Koppel.qr(u).asImageBitmap() }
                Image(qr, null, Modifier.size(320.dp).background(Color.White, RoundedCornerShape(16.dp)).padding(14.dp), filterQuality = FilterQuality.None)
            }
            Column(Modifier.widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.pilot_tytul), style = MaterialTheme.typography.headlineMedium)
                Text(if (u == null) stringResource(R.string.fout_geen_netwerk) else stringResource(R.string.pilot_instrukcja), style = MaterialTheme.typography.bodyLarge)
                u?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = Kleur.primair) }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Knop(stringResource(R.string.pilot_ukryj), null, Modifier.width(240.dp).focusRequester(fr)) { Pilot.otwarte = false }
                    Knop(stringResource(R.string.pilot_wylacz), null, Modifier.width(240.dp)) { Pilot.zatrzymaj() }
                }
            }
        }
    }
}

// ======================= Partnerzy =======================

/** Kto udostępnia mi zdjęcia (udostępnianie partnerskie w Immich): imiona do ustawień. */
@Composable
fun partnerzyOpis(): String? {
    val l by produceState<List<String>?>(null) { value = runCatching { Immich.partnerzy() }.getOrNull() }
    return l?.let { if (it.isEmpty()) Taal.s(R.string.partner_brak) else Taal.s(R.string.partner_lista, it.joinToString(", ")) }
}
