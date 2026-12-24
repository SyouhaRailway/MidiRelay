package com.example.midirelay

import java.io.ByteArrayInputStream
import java.io.DataInputStream

/** data が空のイベントはテンポ変更のみ */
class Event(val us: Long, val data: ByteArray, val bpm: Int)
class Song(val events: List<Event>, val durationUs: Long)

object Smf {
    private class Raw(val tick: Long, val data: ByteArray, val tempo: Int = 0)

    fun parse(bytes: ByteArray): Song {
        val input = DataInputStream(ByteArrayInputStream(bytes))
        require(input.readInt() == 0x4D546864) { "MIDIファイル(.mid)ではありません" }
        val headerLength = input.readInt()
        input.readUnsignedShort() // format
        val tracks = input.readUnsignedShort()
        val division = input.readUnsignedShort()
        input.skipBytes(headerLength - 6)

        val raw = ArrayList<Raw>()
        var read = 0
        var endTick = 0L
        while (read < tracks && input.available() >= 8) {
            val id = input.readInt()
            val length = input.readInt()
            require(length >= 0 && length <= input.available()) { "ファイルが壊れています" }
            val chunk = ByteArray(length).also { input.readFully(it) }
            if (id != 0x4D54726B) continue
            endTick = maxOf(endTick, parseTrack(chunk, raw))
            read++
        }
        raw.sortBy { it.tick } // 安定ソートなので同tick内の順序は保たれる

        val smpte = division and 0x8000 != 0
        val fps = -((division shr 8).toByte().toInt())
        val smpteUs = if (smpte) 1e6 / ((if (fps == 29) 29.97 else fps.toDouble()) * (division and 0xFF)) else 0.0
        require(division != 0) { "時間分解能が不正です" }

        var tempo = 500_000 // 120 BPM
        var tick = 0L
        var us = 0.0
        fun advance(to: Long) {
            us += (to - tick) * if (smpte) smpteUs else tempo.toDouble() / division
            tick = to
        }
        val events = raw.map {
            advance(it.tick)
            if (it.tempo > 0) tempo = it.tempo
            Event(us.toLong(), it.data, 60_000_000 / tempo)
        }
        advance(maxOf(endTick, tick))
        return Song(events, us.toLong())
    }

    private fun parseTrack(t: ByteArray, out: MutableList<Raw>): Long {
        var p = 0
        var tick = 0L
        var running = 0
        fun byte() = t[p++].toInt() and 0xFF
        fun varLen(): Int {
            var v = 0
            for (i in 0 until 4) {
                val b = byte()
                v = (v shl 7) or (b and 0x7F)
                if (b < 0x80) break
            }
            return v
        }
        fun take(n: Int) = t.copyOfRange(p, p + n).also { p += n }

        while (p < t.size) {
            tick += varLen()
            var status = t[p].toInt() and 0xFF
            if (status >= 0x80) p++ else status = running
            when {
                status == 0xFF -> {
                    val type = byte()
                    val d = take(varLen())
                    if (type == 0x2F) break
                    if (type == 0x51 && d.size == 3) {
                        val tempo = d.fold(0) { a, b -> (a shl 8) or (b.toInt() and 0xFF) }
                        out.add(Raw(tick, ByteArray(0), tempo))
                    }
                }
                status == 0xF0 -> out.add(Raw(tick, byteArrayOf(0xF0.toByte()) + take(varLen())))
                status == 0xF7 -> take(varLen())
                status in 0x80..0xEF -> {
                    running = status
                    val size = if (status shr 4 == 0xC || status shr 4 == 0xD) 1 else 2
                    out.add(Raw(tick, byteArrayOf(status.toByte()) + take(size)))
                }
                else -> error("不明なMIDIデータがあります")
            }
        }
        return tick
    }
}
