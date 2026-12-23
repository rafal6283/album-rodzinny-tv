package com.immichclient.tv

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSourceUtil
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.okhttp.OkHttpDataSource

/** Kilka ostatnich klipów Live Photo w pamięci (już z poprawionymi kolorami, jeśli trzeba). */
@androidx.annotation.OptIn(UnstableApi::class)
object LiveSchowek {
    private val klipy = LinkedHashMap<String, ByteArray>()
    private val zamki = java.util.concurrent.ConcurrentHashMap<String, Any>()

    fun pobierz(uri: Uri, popraw: Boolean): ByteArray {
        val klucz = "$popraw $uri"
        // jeden pobiera, pozostali czekają na ten sam klip
        synchronized(zamki.getOrPut(klucz) { Any() }) {
            synchronized(klipy) { klipy[klucz] }?.let { return it }
            val zrodlo = OkHttpDataSource.Factory(Synology.polaczenia).createDataSource()
            val dane = try {
                zrodlo.open(DataSpec(uri))
                DataSourceUtil.readToEnd(zrodlo)
            } finally {
                zrodlo.close()
            }
            if (popraw) LiveKolory.popraw(dane)
            synchronized(klipy) {
                klipy[klucz] = dane
                while (klipy.size > 3) klipy.remove(klipy.keys.first())
            }
            return dane
        }
    }
}

/** Podaje odtwarzaczowi klip Live Photo z pamięci, więc sieć nie przerywa odtwarzania. */
@androidx.annotation.OptIn(UnstableApi::class)
class LiveZrodlo(private val popraw: Boolean) : BaseDataSource(true) {
    private var dane: ByteArray? = null
    private var uri: Uri? = null
    private var poz = 0
    private var otwarte = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        dane = LiveSchowek.pobierz(dataSpec.uri, popraw)
        uri = dataSpec.uri
        poz = dataSpec.position.toInt()
        otwarte = true
        transferStarted(dataSpec)
        return (dane!!.size - poz).toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val d = dane!!
        if (poz >= d.size) return C.RESULT_END_OF_INPUT
        val n = minOf(length, d.size - poz)
        d.copyInto(buffer, offset, poz, poz + n)
        poz += n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        if (otwarte) { otwarte = false; transferEnded() }
    }
}
