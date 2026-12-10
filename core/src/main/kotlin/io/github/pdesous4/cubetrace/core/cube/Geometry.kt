package io.github.pdesous4.cubetrace.core.cube

/**
 * Integer 3D vectors for the 3x3 sticker model: x points to R, y to U and z to F, and
 * coordinates are -1, 0 or 1. Shared by [Cube3] and [CrossSolver].
 */
internal data class Vec3(val x: Int, val y: Int, val z: Int) {
    operator fun times(o: Vec3) = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun times(k: Int) = Vec3(x * k, y * k, z * k)
    val nonZero get() = (if (x != 0) 1 else 0) + (if (y != 0) 1 else 0) + (if (z != 0) 1 else 0)

    /**
     * Rotated clockwise (looking at the face [axis] points to) by [quarterTurns] (1, 2 or -1).
     * A clockwise quarter turn is -90° about the outward axis: v' = a(a·v) - a×v.
     */
    fun turned(axis: Vec3, quarterTurns: Int): Vec3 {
        var r = this
        repeat(Math.floorMod(quarterTurns, 4)) { r = axis * (axis * r) + axis.cross(r) * -1 }
        return r
    }

    companion object {
        val AXIS: Map<Face, Vec3> = mapOf(
            Face.R to Vec3(1, 0, 0), Face.L to Vec3(-1, 0, 0),
            Face.U to Vec3(0, 1, 0), Face.D to Vec3(0, -1, 0),
            Face.F to Vec3(0, 0, 1), Face.B to Vec3(0, 0, -1),
        )
        val FACE_OF: Map<Vec3, Face> = AXIS.entries.associate { (f, v) -> v to f }
    }
}
