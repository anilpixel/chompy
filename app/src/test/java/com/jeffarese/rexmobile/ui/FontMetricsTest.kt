package com.jeffarese.rexmobile.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class FontMetricsTest {
    private data class Metrics(val upem: Int, val asc: Int, val desc: Int, val xAdv: Int?, val cjkAdv: Int?)

    private fun readMetrics(file: File): Metrics {
        val data = file.readBytes()
        val buf = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        val numTables = buf.getShort(4).toInt() and 0xFFFF
        val tables = HashMap<String, Pair<Int, Int>>()
        for (i in 0 until numTables) {
            val off = 12 + i * 16
            val tag = String(data, off, 4, Charsets.ISO_8859_1)
            val toff = buf.getInt(off + 8)
            val tlen = buf.getInt(off + 12)
            tables[tag] = toff to tlen
        }
        val headOff = tables["head"]!!.first
        val upem = buf.getShort(headOff + 18).toInt() and 0xFFFF
        val hheaOff = tables["hhea"]!!.first
        val asc = buf.getShort(hheaOff + 4).toInt()
        val desc = buf.getShort(hheaOff + 6).toInt()
        val numHMetrics = buf.getShort(hheaOff + 34).toInt() and 0xFFFF

        val cmapOff = tables["cmap"]!!.first
        val nsub = buf.getShort(cmapOff + 2).toInt() and 0xFFFF
        val gids = HashMap<Int, Int>()
        val targets = intArrayOf('X'.code, '中'.code)
        for (i in 0 until nsub) {
            val subOff = buf.getInt(cmapOff + 4 + i * 8 + 4)
            val soff = cmapOff + subOff
            val fmt = buf.getShort(soff).toInt() and 0xFFFF
            if (fmt == 12) {
                val ngroups = buf.getInt(soff + 12)
                for (g in 0 until ngroups) {
                    val base = soff + 16 + g * 12
                    val sc = buf.getInt(base)
                    val ec = buf.getInt(base + 4)
                    val sg = buf.getInt(base + 8)
                    for (cp in targets) {
                        if (cp in sc..ec) gids[cp] = sg + (cp - sc)
                    }
                }
                break
            }
        }
        val hmtxOff = tables["hmtx"]!!.first
        fun adv(cp: Int): Int? {
            val gid = gids[cp] ?: return null
            val idx = minOf(gid, numHMetrics - 1)
            return buf.getShort(hmtxOff + idx * 4).toInt() and 0xFFFF
        }
        return Metrics(upem, asc, desc, adv('X'.code), adv('中'.code))
    }

    @Test
    fun mapleMonoCnMatchesJetBrainsMonoMetricsExactly() {
        val fontDir = File("src/main/res/font").takeIf { it.exists() } ?: File("app/src/main/res/font")
        val jbReg = readMetrics(File(fontDir, "jetbrains_mono.ttf"))
        val jbBold = readMetrics(File(fontDir, "jetbrains_mono_bold.ttf"))
        val cnReg = readMetrics(File(fontDir, "maple_mono_cn.ttf"))
        val cnBold = readMetrics(File(fontDir, "maple_mono_cn_bold.ttf"))

        // Vertical metrics match exactly so mixed Latin/CJK lines never clip or shift baseline.
        assertEquals(jbReg.upem, cnReg.upem)
        assertEquals(jbReg.asc, cnReg.asc)
        assertEquals(jbReg.desc, cnReg.desc)
        assertEquals(jbBold.asc, cnBold.asc)
        assertEquals(jbBold.desc, cnBold.desc)

        // CJK advance width is strictly 2x JetBrains Mono Latin advance width (no horizontal stretching).
        assertNotNull(jbReg.xAdv)
        assertNotNull(cnReg.cjkAdv)
        assertNotNull(cnBold.cjkAdv)
        assertEquals(jbReg.xAdv!! * 2, cnReg.cjkAdv!!)
        assertEquals(jbBold.xAdv!! * 2, cnBold.cjkAdv!!)
    }
}
