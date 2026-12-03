package io.github.pdesous4.cubestats.core.smartcube

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.transform

/**
 * Joins a transport and a protocol: connects, sends the protocol's start-up
 * commands, and exposes decoded [events].
 */
class SmartCubeConnection(
    private val transport: SmartCubeTransport,
    val device: SmartCubeDevice,
    val protocol: SmartCubeProtocol,
) {
    private val decoder = protocol.newDecoder(device)

    val events: Flow<SmartCubeEvent> = transport.notifications
        .filter { it.characteristic in protocol.notifyCharacteristics }
        .transform { notification -> decoder.decode(notification).forEach { emit(it) } }

    suspend fun open() {
        transport.connect(device, protocol)
        for ((characteristic, data) in protocol.initialCommands()) transport.write(characteristic, data)
    }

    suspend fun close() = transport.disconnect()
}
