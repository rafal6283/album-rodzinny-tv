package com.immichclient.tv

import android.content.Context
import android.location.Geocoder
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Dokładniejsze nazwy miejsc (opcja, domyślnie wyłączona). Immich nazywa miejsca według własnej listy miejscowości
 * (GeoNames, tylko powyżej ~500 mieszkańców), więc małe wsie dostają nazwę najbliższej większej miejscowości
 * (np. Dyzin, Jatne → „Celestynów”). Z tą opcją nazwę ustala usługa lokalizacji Androida (Google) — zna też małe
 * wsie. Wynik zapamiętany na telewizorze (siatka ~100 m), więc każde miejsce sprawdzane jest tylko raz. Tylko do
 * wyświetlania: w Immich nic się nie zmienia.
 */
object DokladneMiejsca {
    private const val TAG = "Miejsca"
    private val prefs by lazy { Taal.ctx.getSharedPreferences("dokladne_miejsca", Context.MODE_PRIVATE) }

    val dostepne: Boolean get() = runCatching { Geocoder.isPresent() }.getOrDefault(false)
    val wlaczone: Boolean get() = Instellingen.dokladneMiejsca && dostepne

    private fun klucz(lat: Double, lon: Double) = "%.3f,%.3f".format(Locale.US, lat, lon)

    fun zPamieci(lat: Double, lon: Double): String? = prefs.getString(klucz(lat, lon), null)?.ifBlank { null }

    /** Nazwa miejscowości dla współrzędnych (z pamięci albo z usługi lokalizacji); null = nie udało się. */
    suspend fun ustal(lat: Double, lon: Double): String? {
        zPamieci(lat, lon)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                @Suppress("DEPRECATION")
                val a = Geocoder(Taal.ctx, Taal.locale).getFromLocation(lat, lon, 1)?.firstOrNull() ?: return@runCatching null
                (a.locality ?: a.subLocality ?: a.subAdminArea ?: a.adminArea)?.trim()?.ifBlank { null }
            }.onFailure { Log.w(TAG, "geocoder", it) }.getOrNull()?.also { prefs.edit().putString(klucz(lat, lon), it).apply() }
        }
    }

    /** Nazwa miejsca zdjęcia: dokładna (gdy opcja włączona i są współrzędne), inaczej ta z Immich. */
    suspend fun dla(a: Asset): String? {
        if (!wlaczone) return a.stad
        val la = a.lat ?: return a.stad; val lo = a.lon ?: return a.stad
        return ustal(la, lo) ?: a.stad
    }

    fun wyczysc() { prefs.edit().clear().apply() }
}

/** Nazwa miejsca zdjęcia do wyświetlenia (od razu z pamięci, potem ewentualnie dokładniejsza). */
@Composable
fun miejsceZdjecia(a: Asset): String? {
    val start = if (DokladneMiejsca.wlaczone && a.lat != null && a.lon != null) DokladneMiejsca.zPamieci(a.lat, a.lon) ?: a.stad else a.stad
    val n by produceState(start, a.id, Instellingen.dokladneMiejsca) { value = DokladneMiejsca.dla(a) }
    return n
}
