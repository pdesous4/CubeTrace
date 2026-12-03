package io.github.pdesous4.cubestats.core.smartcube

import io.github.pdesous4.cubestats.core.cube.Move

/**
 * What a protocol decoder makes of a cube's raw Bluetooth notifications.
 *
 * [hostNanos] is the `System.nanoTime()` at which the notification arrived,
 * so events line up with the timer clock. Some cubes also send their own
 * timestamp ([Turn.cubeMs]); it is steadier than the host time, which carries
 * Bluetooth jitter, so prefer it for move timing when present.
 */
sealed interface SmartCubeEvent {
    val hostNanos: Long

    data class Turn(val move: Move, override val hostNanos: Long, val cubeMs: Long? = null) : SmartCubeEvent

    /** Full sticker state, 54 chars in URFDLB facelet order. Sent on connect or on request. */
    data class Facelets(val facelets: String, override val hostNanos: Long) : SmartCubeEvent

    /** Orientation from the gyro as a unit quaternion. */
    data class Gyro(val w: Float, val x: Float, val y: Float, val z: Float, override val hostNanos: Long) : SmartCubeEvent

    data class Battery(val percent: Int, override val hostNanos: Long) : SmartCubeEvent

    /** Bytes the decoder could not make sense of. Logged, never fatal. */
    class Unknown(val data: ByteArray, override val hostNanos: Long) : SmartCubeEvent {
        override fun equals(other: Any?) =
            other is Unknown && hostNanos == other.hostNanos && data.contentEquals(other.data)
        override fun hashCode() = 31 * data.contentHashCode() + hostNanos.hashCode()
    }
}
