package com.immichclient.tv

import android.content.Context
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * „Co nowego” po aktualizacji: przy pierwszym uruchomieniu nowej wersji krótki ekran z opisem zmian (ten sam tekst co
 * w wydaniu na GitHubie, wbudowany w aplikację). Po świeżej instalacji nie pokazuje się. Też z Ustawień.
 */
object CoNowego {
    var pokaz by mutableStateOf(false)
    private fun prefs(c: Context) = c.getSharedPreferences("co_nowego", Context.MODE_PRIVATE)
    private fun wersja(c: Context) = runCatching { c.packageManager.getPackageInfo(c.packageName, 0).versionName }.getOrNull().orEmpty()

    fun tekst(c: Context): String? = runCatching { c.assets.open("v${wersja(c)}.md").bufferedReader().use { it.readText() } }.getOrNull()

    /** Przy starcie: nowa wersja względem ostatnio widzianej → pokaż (raz). */
    fun sprawdz(c: Context) {
        val w = wersja(c)
        val p = prefs(c)
        val bylo = p.getString("widziana", null)
        p.edit().putString("widziana", w).apply()
        if (bylo != null && bylo != w && tekst(c) != null) pokaz = true
    }
}

/** Prosty markdown z opisu wersji: nagłówki „## ”, punkty „- ” (wcięte = podpunkty), **pogrubienie**; bez „Instalacja”. */
private fun linie(md: String): List<Pair<Int, AnnotatedString>> {
    val wynik = ArrayList<Pair<Int, AnnotatedString>>()
    var pomin = false
    for (surowa in md.lines()) {
        if (surowa.isBlank()) continue
        val l = surowa.trimEnd()
        val rodzaj = when {
            l.startsWith("## ") -> 0
            l.startsWith("  - ") || l.startsWith("    - ") -> 2
            l.startsWith("- ") -> 1
            else -> 3
        }
        if (rodzaj == 0) pomin = l.contains("Instalacja", true) || l.contains("Installation", true)
        if (pomin) continue
        val tresc = l.trimStart().removePrefix("## ").removePrefix("- ")
        val a = buildAnnotatedString {
            if (rodzaj == 1) append("•  ") else if (rodzaj == 2) append("      ◦  ")
            var bold = false
            for ((i, kawalek) in tresc.split("**").withIndex()) {
                bold = i % 2 == 1
                if (bold) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(kawalek.replace("*", "")) } else append(kawalek.replace("*", ""))
            }
        }
        wynik += rodzaj to a
    }
    return wynik
}

@Composable
fun CoNowegoWarstwa() {
    if (!CoNowego.pokaz) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val tekst = remember { CoNowego.tekst(ctx) }
    if (tekst == null) { CoNowego.pokaz = false; return }
    val wiersze = remember(tekst) { linie(tekst) }
    val przewin = rememberScrollState()
    val scope = rememberCoroutineScope()
    val fr = remember { FocusRequester() }
    BackHandler { CoNowego.pokaz = false }
    // po starcie aplikacji ekrany pod spodem jeszcze przez kilka sekund ustawiają sobie fokus (wczytywanie, pierwsza
    // karta) i zabierały go temu oknu: póki okno jest otwarte, fokus wraca na „Rozumiem”, gdy tylko je opuści
    var maFokus by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(60)
        while (true) { if (!maFokus) runCatching { fr.requestFocus() }; delay(200) }
    }
    Box(
        Modifier.fillMaxSize().background(Color(0xF50A0A0A)).onFocusChanged { maFokus = it.hasFocus }.focusVangen().onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (e.key.nativeKeyCode) {
                // ▲▼ przewijają opis (fokus zostaje na „OK”)
                KeyEvent.KEYCODE_DPAD_DOWN -> { scope.launch { przewin.animateScrollTo(przewin.value + 220) }; true }
                KeyEvent.KEYCODE_DPAD_UP -> { scope.launch { przewin.animateScrollTo((przewin.value - 220).coerceAtLeast(0)) }; true }
                else -> false
            }
        }.padding(horizontal = 72.dp, vertical = 36.dp),
    ) {
        Column(Modifier.widthIn(max = 820.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.co_nowego_tytul, runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty()),
                style = MaterialTheme.typography.displaySmall)
            Column(Modifier.weight(1f, fill = false).verticalScroll(przewin), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                wiersze.forEach { (r, a) ->
                    when (r) {
                        0 -> Text(a, style = MaterialTheme.typography.titleLarge, color = Kleur.primair, modifier = Modifier.padding(top = 10.dp))
                        else -> Text(a, style = if (r == 2) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge, color = if (r == 2) Kleur.zacht else Kleur.tekst)
                    }
                }
            }
            Text(stringResource(R.string.co_nowego_hint), style = MaterialTheme.typography.labelMedium, color = Kleur.zacht)
            Knop(stringResource(R.string.co_nowego_ok), null, Modifier.width(240.dp).focusRequester(fr)) { CoNowego.pokaz = false }
        }
    }
}
