package io.github.pdesous4.cubestats.core.smartcube

import io.github.pdesous4.cubestats.core.cube.Face
import io.github.pdesous4.cubestats.core.cube.Move
import java.io.ByteArrayOutputStream

/** A move made [offsetMs] after the solve started. */
data class TimedMove(val move: Move, val offsetMs: Long)

/**
 * Compact binary form of a solve's moves, stored in the `solve_moves.data`
 * column. A typical 3x3 solve (~60 moves) takes about 130 bytes.
 *
 * Format v1:
 * - byte: version (1)
 * - varint: move count
 * - per move: byte (face index * 3 + turn index), then varint ms since the previous move
 *
 * Gyro data is not stored yet; adding it will be a new version.
 */
object MoveStream {
    const val VERSION = 1
    private val turnCodes = intArrayOf(1, 2, -1)

    fun encode(moves: List<TimedMove>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(VERSION)
        writeVarint(out, moves.size.toLong())
        var previous = 0L
        for ((move, offset) in moves) {
            require(offset >= previous) { "Moves must be in time order and not before the start" }
            out.write(move.face.ordinal * 3 + turnCodes.indexOf(move.quarterTurns))
            writeVarint(out, offset - previous)
            previous = offset
        }
        return out.toByteArray()
    }

    fun decode(data: ByteArray): List<TimedMove> {
        var pos = 0
        fun readByte(): Int {
            require(pos < data.size) { "Move stream is truncated" }
            return data[pos++].toInt() and 0xFF
        }
        fun readVarint(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                val b = readByte()
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
                require(shift < 64) { "Varint too long" }
            }
        }

        val version = readByte()
        require(version == VERSION) { "Unsupported move stream version $version" }
        val count = readVarint().toInt()
        var offset = 0L
        return List(count) {
            val code = readByte()
            require(code < Face.entries.size * 3) { "Bad move code $code" }
            offset += readVarint()
            TimedMove(Move(Face.entries[code / 3], turnCodes[code % 3]), offset)
        }
    }

    private fun writeVarint(out: ByteArrayOutputStream, value: Long) {
        var v = value
        while (v >= 0x80) {
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
        out.write(v.toInt())
    }
}
