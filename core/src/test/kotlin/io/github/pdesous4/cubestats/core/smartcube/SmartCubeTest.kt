package io.github.pdesous4.cubestats.core.smartcube

import io.github.pdesous4.cubestats.core.cube.Face
import io.github.pdesous4.cubestats.core.cube.Move
import io.github.pdesous4.cubestats.core.cube.inverse
import io.github.pdesous4.cubestats.core.cube.parseAlg
import io.github.pdesous4.cubestats.core.cube.toAlgString
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** Test protocol: each notification is ASCII move notation, e.g. "R'". */
private object TextProtocol : SmartCubeProtocol {
    override val name = "Text"
    override val serviceUuid = "test-service"
    override val notifyCharacteristics = listOf("moves")
    override fun matches(device: SmartCubeDevice) = device.name.startsWith("Text")
    override fun newDecoder(device: SmartCubeDevice) = SmartCubeDecoder { n ->
        val text = n.data.decodeToString()
        listOf(runCatching { SmartCubeEvent.Turn(Move.parse(text), n.hostNanos) }
            .getOrElse { SmartCubeEvent.Unknown(n.data, n.hostNanos) })
    }
    override fun initialCommands() = listOf("cmd" to byteArrayOf(1))
}

/** Replays a fixed list of notifications. */
private class FakeTransport(private val replay: List<RawNotification>) : SmartCubeTransport {
    val writes = mutableListOf<String>()
    override val state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override fun scan(): Flow<SmartCubeDevice> = emptyFlow()
    override suspend fun connect(device: SmartCubeDevice, protocol: SmartCubeProtocol) {
        state.value = ConnectionState.Connected(device)
    }
    override val notifications: Flow<RawNotification> get() = replay.asFlow()
    override suspend fun write(characteristic: String, data: ByteArray) { writes += characteristic }
    override suspend fun disconnect() { state.value = ConnectionState.Disconnected }
}

class SmartCubeTest {
    @Test fun `parse and format moves`() {
        val alg = parseAlg("R U' F2  D2' L B'")
        assertEquals("R U' F2 D2 L B'", alg.toAlgString())
        assertEquals("B L' D2 F2 U R'", alg.inverse().toAlgString())
        assertFailsWith<IllegalArgumentException> { Move.parse("X") }
        assertFailsWith<IllegalArgumentException> { Move.parse("R3") }
    }

    @Test fun `move stream round trips`() {
        val moves = listOf(
            TimedMove(Move(Face.R, 1), 0),
            TimedMove(Move(Face.U, -1), 120),
            TimedMove(Move(Face.F, 2), 120),
            TimedMove(Move(Face.B, -1), 95_000),
        )
        val bytes = MoveStream.encode(moves)
        assertEquals(moves, MoveStream.decode(bytes))
        assertEquals(listOf<TimedMove>(), MoveStream.decode(MoveStream.encode(emptyList())))
    }

    @Test fun `move stream rejects bad input`() {
        assertFailsWith<IllegalArgumentException> { MoveStream.decode(byteArrayOf(9, 0)) }
        assertFailsWith<IllegalArgumentException> { MoveStream.decode(byteArrayOf(1, 2, 0)) }
        assertFailsWith<IllegalArgumentException> {
            MoveStream.encode(listOf(TimedMove(Move(Face.R, 1), 50), TimedMove(Move(Face.R, 1), 10)))
        }
    }

    @Test fun `connection decodes notifications through the protocol`() = runBlocking {
        val device = SmartCubeDevice("00:11", "Text-1")
        assertEquals(TextProtocol, SmartCubeProtocols(listOf(TextProtocol)).forDevice(device))
        assertEquals(null, SmartCubeProtocols().forDevice(device))

        val transport = FakeTransport(listOf(
            RawNotification("moves", "R".encodeToByteArray(), 10),
            RawNotification("other", "U".encodeToByteArray(), 20),
            RawNotification("moves", "??".encodeToByteArray(), 30),
            RawNotification("moves", "U'".encodeToByteArray(), 40),
        ))
        val connection = SmartCubeConnection(transport, device, TextProtocol)
        connection.open()
        assertIs<ConnectionState.Connected>(transport.state.value)
        assertEquals(listOf("cmd"), transport.writes)

        val events = connection.events.toList()
        assertEquals(3, events.size)
        assertEquals(SmartCubeEvent.Turn(Move(Face.R, 1), 10), events[0])
        assertIs<SmartCubeEvent.Unknown>(events[1])
        assertContentEquals("??".encodeToByteArray(), (events[1] as SmartCubeEvent.Unknown).data)
        assertEquals(SmartCubeEvent.Turn(Move(Face.U, -1), 40), events[2])
    }
}
