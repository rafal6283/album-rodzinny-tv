package com.immichclient.tv

/**
 * Zmienia w pliku MP4/MOV (H.264, HEVC) oznaczenie kolorów Display P3 / DCI-P3 na BT.709, w miejscu (rozmiar bez zmian).
 * Obraz nie jest przekodowywany. Niektóre boxy (np. Kinhank G1) restartują się na klipach Live Photo z P3.
 */
object LiveKolory {
    private const val C = 'c'.code.toByte()
    private const val A = 'a'.code.toByte()
    private const val H = 'h'.code.toByte()

    fun popraw(d: ByteArray) {
        for (i in 4 until d.size - 12) if (d[i] == C || d[i] == A || d[i] == H) when {
            tag(d, i, "colr") && (tag(d, i + 4, "nclx") || tag(d, i + 4, "nclc")) ->
                if (d[i + 8].toInt() == 0 && (d[i + 9].toInt() == 11 || d[i + 9].toInt() == 12)) d[i + 9] = 1
            tag(d, i, "avcC") -> runCatching {
                var p = i + 10
                repeat(d[i + 9].toInt() and 0x1f) { val n = u16(d, p); sps(d, p + 2, n, false); p += 2 + n }
            }
            tag(d, i, "hvcC") -> runCatching {
                var p = i + 27
                repeat(d[i + 26].toInt() and 0xff) {
                    val typ = d[p].toInt() and 0x3f
                    val ile = u16(d, p + 1); p += 3
                    repeat(ile) { val n = u16(d, p); if (typ == 33) sps(d, p + 2, n, true); p += 2 + n }
                }
            }
        }
    }

    private fun tag(d: ByteArray, i: Int, t: String) = (0..3).all { d[i + it] == t[it].code.toByte() }
    private fun u16(d: ByteArray, i: Int) = ((d[i].toInt() and 0xff) shl 8) or (d[i + 1].toInt() and 0xff)

    /** Czytnik bitów NAL-a, pomijający bajty zapobiegające emulacji (00 00 03). */
    private class Bity(val d: ByteArray, od: Int, ile: Int) {
        private val miejsca = ArrayList<Int>(ile).also { m ->
            var zera = 0
            for (i in od until od + ile) {
                if (zera >= 2 && d[i].toInt() == 3) { zera = 0; continue }
                zera = if (d[i].toInt() == 0) zera + 1 else 0
                m.add(i)
            }
        }
        var poz = 0
        fun bit(): Int = ((d[miejsca[poz shr 3]].toInt() shr (7 - (poz and 7))) and 1).also { poz++ }
        fun u(n: Int): Int { var w = 0; repeat(n) { w = (w shl 1) or bit() }; return w }
        fun flaga() = bit() == 1
        fun pomin(n: Int) { poz += n }
        fun ue(): Int { var z = 0; while (bit() == 0) { z++; require(z < 31) }; return (1 shl z) - 1 + u(z) }
        fun se(): Int { val k = ue(); return if (k and 1 == 1) (k + 1) / 2 else -(k / 2) }
        fun zapisz(n: Int, w: Int) {
            for (k in n - 1 downTo 0) {
                val i = miejsca[poz shr 3]; val maska = 1 shl (7 - (poz and 7))
                d[i] = (if ((w shr k) and 1 == 1) d[i].toInt() or maska else d[i].toInt() and maska.inv()).toByte()
                poz++
            }
        }
    }

    private fun sps(d: ByteArray, od: Int, ile: Int, hevc: Boolean) {
        val b = Bity(d, od, ile)
        if (hevc) doVuiHevc(b) else doVuiAvc(b)
        if (!b.flaga()) return // vui_parameters_present
        if (b.flaga() && b.u(8) == 255) b.pomin(32) // proporcje piksela
        if (b.flaga()) b.pomin(1) // overscan
        if (!b.flaga()) return // video_signal_type
        b.pomin(4)
        if (!b.flaga()) return // colour_description
        val start = b.poz
        val barwy = b.u(8)
        if (barwy == 11 || barwy == 12) { b.poz = start; b.zapisz(8, 1) }
    }

    private fun doVuiAvc(b: Bity) {
        b.pomin(8) // nagłówek NAL
        val profil = b.u(8); b.pomin(16); b.ue()
        if (profil in intArrayOf(100, 110, 122, 244, 44, 83, 86, 118, 128, 138, 139, 134, 135)) {
            val chroma = b.ue()
            if (chroma == 3) b.pomin(1)
            b.ue(); b.ue(); b.pomin(1)
            if (b.flaga()) for (i in 0 until if (chroma != 3) 8 else 12) if (b.flaga()) {
                var ost = 8; var nast = 8
                repeat(if (i < 6) 16 else 64) { if (nast != 0) nast = (ost + b.se() + 256) % 256; if (nast != 0) ost = nast }
            }
        }
        b.ue()
        when (b.ue()) {
            0 -> b.ue()
            1 -> { b.pomin(1); b.se(); b.se(); repeat(b.ue()) { b.se() } }
        }
        b.ue(); b.pomin(1); b.ue(); b.ue()
        if (!b.flaga()) b.pomin(1)
        b.pomin(1)
        if (b.flaga()) repeat(4) { b.ue() }
    }

    private fun doVuiHevc(b: Bity) {
        b.pomin(16 + 4) // nagłówek NAL, vps_id
        val warstwy = b.u(3); b.pomin(1 + 96)
        val obecne = List(warstwy) { b.flaga() to b.flaga() }
        if (warstwy > 0) b.pomin(2 * (8 - warstwy))
        for ((profil, poziom) in obecne) { if (profil) b.pomin(88); if (poziom) b.pomin(8) }
        b.ue()
        if (b.ue() == 3) b.pomin(1)
        b.ue(); b.ue()
        if (b.flaga()) repeat(4) { b.ue() }
        b.ue(); b.ue()
        val bityPoc = b.ue() + 4
        val wszystkie = b.flaga()
        for (i in (if (wszystkie) 0 else warstwy)..warstwy) repeat(3) { b.ue() }
        repeat(6) { b.ue() }
        if (b.flaga() && b.flaga()) for (rozmiar in 0..3) for (m in 0 until 6 step if (rozmiar == 3) 3 else 1) {
            if (!b.flaga()) b.ue() else {
                if (rozmiar > 1) b.se()
                repeat(minOf(64, 1 shl (4 + (rozmiar shl 1)))) { b.se() }
            }
        }
        b.pomin(2)
        if (b.flaga()) { b.pomin(8); b.ue(); b.ue(); b.pomin(1) }
        var poprzednie = 0
        for (i in 0 until b.ue()) {
            if (i > 0 && b.flaga()) {
                b.pomin(1); b.ue()
                var n = 0
                for (j in 0..poprzednie) if (b.flaga() || b.flaga()) n++
                poprzednie = n
            } else {
                val ujemne = b.ue(); val dodatnie = b.ue()
                repeat(ujemne + dodatnie) { b.ue(); b.pomin(1) }
                poprzednie = ujemne + dodatnie
            }
        }
        if (b.flaga()) repeat(b.ue()) { b.pomin(bityPoc + 1) }
        b.pomin(2)
    }
}
