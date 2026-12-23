package com.immichclient.tv

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceUtil
import androidx.media3.datasource.DataSpec

/** Pobiera cały (krótki) klip Live Photo, poprawia oznaczenie kolorów i podaje go odtwarzaczowi z pamięci. */
@androidx.annotation.OptIn(UnstableApi::class)
class LiveZrodlo(private val zrodlo: DataSource) : BaseDataSource(true) {
    private var dane: ByteArray? = null
    private var uri: Uri? = null
    private var poz = 0
    private var otwarte = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        if (dane == null || uri != dataSpec.uri) {
            try {
                zrodlo.open(dataSpec.buildUpon().setPosition(0).setLength(C.LENGTH_UNSET.toLong()).build())
                dane = DataSourceUtil.readToEnd(zrodlo).also { LiveKolory.popraw(it) }
            } finally {
                zrodlo.close()
            }
            uri = dataSpec.uri
        }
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
