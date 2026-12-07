package io.github.pdesous4.cubetrace.core.smartcube

/**
 * Turns one brand's raw notifications into [SmartCubeEvent]s.
 *
 * Decoders must be pure (bytes in, events out) so they can be tested against
 * recorded packet logs. Sources may be public protocol docs or GPL-compatible
 * code such as csTimer (credit the source in the file header).
 */
interface SmartCubeProtocol {
    /** Human-readable name, e.g. "GAN Gen 3". */
    val name: String

    /** GATT service and characteristics to subscribe to. */
    val serviceUuid: String
    val notifyCharacteristics: List<String>

    /** True if this protocol handles a device with this advertised name. */
    fun matches(device: SmartCubeDevice): Boolean

    /**
     * Creates a fresh decoder for one connection. Decoders may hold state
     * (encryption keys derived from the address, last move counter, ...).
     */
    fun newDecoder(device: SmartCubeDevice): SmartCubeDecoder

    /** Commands (characteristic to bytes) sent right after connecting, e.g. ask for facelets and battery. */
    fun initialCommands(): List<Pair<String, ByteArray>> = emptyList()
}

fun interface SmartCubeDecoder {
    fun decode(notification: RawNotification): List<SmartCubeEvent>
}

/** Picks the protocol for a scanned device. The default list is empty until the first cube is supported. */
class SmartCubeProtocols(private val protocols: List<SmartCubeProtocol> = emptyList()) {
    val all: List<SmartCubeProtocol> get() = protocols

    fun forDevice(device: SmartCubeDevice): SmartCubeProtocol? = protocols.firstOrNull { it.matches(device) }
}
