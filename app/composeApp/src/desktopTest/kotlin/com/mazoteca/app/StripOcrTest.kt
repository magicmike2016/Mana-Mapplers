package com.mazoteca.app

import com.mazoteca.app.data.*
import com.mazoteca.app.scan.*
import com.mazoteca.app.scan.Zone
import java.awt.*
import java.awt.image.BufferedImage
import java.io.File
import kotlin.test.*

/** Dibuja una carta como la vería la cámara y la lee con Tesseract, si está instalado. */
class StripOcrTest {
    @Test fun readsTinyEditionLine() {
        if (!File("/usr/local/bin/tesseract").exists()) return
        val all = NameIndex(listOf("Witherbloom, the Balancer", "Sol Ring", "Opt", "Lightning Bolt"))
        val prints = listOf(SfCard("Witherbloom, the Balancer", "sos", collector_number = "245", released_at = "2026-04-24", artist = "Chase Stone"), SfCard("Witherbloom, the Balancer", "psos", collector_number = "245p", released_at = "2026-04-24", artist = "Chase Stone"), SfCard("Witherbloom, the Balancer", "sos", collector_number = "312", released_at = "2026-04-24", artist = "Mike Bierek"))
        for (mm in listOf(11.5, 15.0)) {
            // vista de pie de 9:20 con la carta al 88 % del ancho
            val w = (63 * mm / .88).toInt(); val h = w * 20 / 9; val im = BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY); val g = im.createGraphics(); g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.color = Color(150, 150, 150); g.fillRect(0, 0, w, h); val cw = 63 * mm; val ch = 88 * mm; val x = (w - cw) / 2; val y = h * .11
            g.color = Color(22, 22, 22); g.fillRect(x.toInt(), y.toInt(), cw.toInt(), ch.toInt()); g.color = Color(190, 190, 180); g.fillRect((x + 3 * mm).toInt(), (y + 3.5 * mm).toInt(), (57 * mm).toInt(), (6 * mm).toInt())
            fun t(s: String, px: Double, X: Double, Y: Double, c: Color, f: String) { g.color = c; g.font = Font(f, Font.BOLD, 1).deriveFont((px * mm).toFloat()); g.drawString(s, (x + X * mm).toFloat(), (y + Y * mm).toFloat()) }
            t("Witherbloom, the Balancer", 3.6, 4.5, 7.8, Color(20, 20, 20), "Serif"); t("M 0245", 1.9, 4.0, 83.2, Color(225, 225, 225), "SansSerif"); t("SOS • EN  CHASE STONE", 1.9, 4.0, 85.4, Color(225, 225, 225), "SansSerif")
            // ligeramente movida, y acostada como la entrega el sensor
            val soft = java.awt.image.ConvolveOp(java.awt.image.Kernel(3, 3, FloatArray(9) { 1 / 9f })).filter(im, null); val raw = ByteArray(w * h); val src = soft.raster.getDataElements(0, 0, w, h, null) as ByteArray
            for (v in 0 until h) for (u in 0 until w) raw[(w - 1 - u) * h + v] = src[v * w + u]
            val guide = Guide((x / w).toFloat(), (y / h).toFloat(), ((x + cw) / w).toFloat(), ((y + ch) / h).toFloat())
            val lines = listOf(NAME_ZONE to "6", EDITION_ZONE to "11").flatMap { (z, psm) ->
                val s = makeStrips(raw, h, 0, 0, h, w, 90, listOf(z), Quad(Pt(guide.l, guide.t), Pt(guide.r, guide.t), Pt(guide.r, guide.b), Pt(guide.l, guide.b))); val f = File("build/shots/franja-$mm-$psm.pgm"); f.parentFile.mkdirs(); f.writeBytes("P5\n${s.w} ${s.h}\n255\n".toByteArray() + s.nv21.copyOf(s.w * s.h))
                ProcessBuilder("/usr/local/bin/tesseract", f.path, "-", "--psm", psm, "tsv").redirectError(ProcessBuilder.Redirect.DISCARD).start().inputStream.bufferedReader().readLines().drop(1).map { it.split('\t') }.filter { it.size > 11 && it[11].isNotBlank() }
                    .groupBy { it[2] + "/" + it[3] + "/" + it[4] }.values.mapNotNull { ws -> s.line(ws.joinToString(" ") { it[11] }, ws.minOf { it[6].toInt() }, ws.minOf { it[7].toInt() }, ws.maxOf { it[6].toInt() + it[8].toInt() }, ws.maxOf { it[7].toInt() + it[9].toInt() }) } }
            val r = readCard(lines, Guide(0f, 0f, 1f, 1f), setOf("SOS", "PSOS", "C21"), all); println("FRANJAS $mm px/mm: ${lines.map { it.text }}")
            assertEquals("Witherbloom, the Balancer", r.card); val p = pickPrint(prints, listOf(r.bottom)); println("ELIGE $mm ${p.sure} ${p.ranked[0].set} ${p.ranked[0].collector_number}"); assertTrue(p.sure && p.ranked[0].collector_number == "245")
        }
    }
}
