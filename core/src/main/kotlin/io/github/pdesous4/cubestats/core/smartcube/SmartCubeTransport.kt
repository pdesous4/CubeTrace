package io.github.pdesous4.cubestats.core.smartcube

import kotlinx.coroutines.flow.Flow

/** A cube seen during a Bluetooth scan. */
data class SmartCubeDevice(
    /** Platform address or id, used to connect. Some protocols derive keys from it. */
    val address: String,
    /** Advertised name, e.g. "GAN12ui-1A2B". Protocols are picked by this name. */
    val name: String,
    val rssi: Int? = null,
)

/** One raw GATT notification from the cube. */
class RawNotification(
    /** Characteristic UUID the bytes came from. */
    val characteristic: String,
    val data: ByteArray,
    val hostNanos: Long,
)

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data object Connecting : ConnectionState
    data class Connected(val device: SmartCubeDevice) : ConnectionState
    data class Failed(val reason: String) : ConnectionState
}

/**
 * Moves bytes between the app and a cube. It knows Bluetooth, not cubes:
 * everything brand-specific lives in [SmartCubeProtocol].
 *
 * The planned Windows implementation (desktop module) spawns a small C#
 * helper that talks to the Windows Bluetooth API and streams JSON lines over
 * stdio. Not written yet: it waits until there is a real cube to test with.
 */
interface SmartCubeTransport {
    val state: Flow<ConnectionState>

    /** Cubes found while the flow is collected. Cancel collection to stop scanning. */
    fun scan(): Flow<SmartCubeDevice>

    /**
     * Connects and subscribes to the characteristics the protocol needs.
     * Notifications are then emitted on [notifications] until [disconnect].
     */
    suspend fun connect(device: SmartCubeDevice, protocol: SmartCubeProtocol)

    val notifications: Flow<RawNotification>

    /** Writes a command (e.g. "request battery") to a characteristic. */
    suspend fun write(characteristic: String, data: ByteArray)

    suspend fun disconnect()
}
