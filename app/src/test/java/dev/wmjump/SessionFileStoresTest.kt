package dev.wmjump

import dev.wmjump.jump.ActivityLabel
import dev.wmjump.jump.DetectedJump
import dev.wmjump.sensor.SensorSample
import dev.wmjump.sensor.Vector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File

class SessionFileStoresTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun diagnosticStoreContinuesAfterRecreation() {
        val file = temporaryFolder.newFile("diagnostic.csv")
        val first = DiagnosticFileStore(file)

        first.append(sample(1_000), ActivityLabel.Rest, recordedAtMillis = 0)
        first.append(sample(1_005), ActivityLabel.Jump, recordedAtMillis = 5)
        first.close()

        val restored = DiagnosticFileStore(file)
        restored.append(sample(50_000), ActivityLabel.Jump, recordedAtMillis = 10)
        restored.close()

        val rows = file.readLines().filter { it.isNotBlank() }
        assertEquals(4, rows.size)
        assertEquals(0L, rows[1].substringBefore(',').toLong())
        assertEquals(5L, rows[2].substringBefore(',').toLong())
        assertEquals(10L, rows[3].substringBefore(',').toLong())
    }

    @Test
    fun jumpStorePersistsAndLoadsResults() {
        val file = temporaryFolder.newFile("jumps.csv")
        val store = JumpFileStore(file)
        val jump = DetectedJump(
            detectedAtMillis = 0,
            flightTimeMillis = 400,
            heightCm = 20.0,
            takeoffPeakG = 2.4,
            flightCoreMillis = 350,
            minimumAccelerationG = 0.1,
            landingAccelerationG = 3.2,
        )

        store.append(jump)
        store.close()

        val restored = JumpFileStore(file).load().single()
        assertEquals(400, restored.flightTimeMillis)
        assertEquals(2.4, restored.takeoffPeakG, 0.001)
        assertTrue(file.readText().startsWith("jump_time,height_cm,flight_time_ms"))
    }

    @Test
    fun diagnosticStoreStreamsSnapshotToOutput() {
        val file = temporaryFolder.newFile("diagnostic-export.csv")
        val store = DiagnosticFileStore(file)
        store.append(sample(1_000), ActivityLabel.Rest, recordedAtMillis = 0)
        val output = ByteArrayOutputStream()

        store.writeTo(output)

        val csv = output.toString(Charsets.UTF_8.name())
        assertTrue(csv.startsWith("elapsed_ms,recorded_at,activity"))
        assertTrue(csv.contains(",rest,"))
    }

    @Test
    fun trainingHistoryPersistsLoadsExportsAndDeletesSessions() {
        val store = TrainingHistoryStore(File(temporaryFolder.root, "history"))
        val jump = DetectedJump(
            detectedAtMillis = 1_500,
            flightTimeMillis = 400,
            heightCm = 20.0,
            takeoffPeakG = 2.4,
            flightCoreMillis = 350,
            minimumAccelerationG = 0.1,
            landingAccelerationG = 3.2,
        )

        val session = store.save(startedAtMillis = 1_000, endedAtMillis = 2_000, jumps = listOf(jump))
        val restored = store.load().single()
        val output = ByteArrayOutputStream()

        assertEquals("1000-2000", session?.id)
        assertEquals(1_000, restored.durationMillis)
        assertEquals(20.0, restored.bestHeightCm!!, 0.001)
        assertTrue(store.writeTo(restored.id, output))
        assertTrue(output.toString(Charsets.UTF_8.name()).contains(",400,2.400,350,0.100,3.200"))
        assertTrue(store.delete(restored.id))
        assertTrue(store.load().isEmpty())
    }

    @Test
    fun trainingHistorySkipsEmptySessions() {
        val store = TrainingHistoryStore(File(temporaryFolder.root, "history"))

        val session = store.save(startedAtMillis = 1_000, endedAtMillis = 2_000, jumps = emptyList())

        assertEquals(null, session)
        assertTrue(store.load().isEmpty())
    }

    @Test
    fun jumpStoreReplacesEditedResults() {
        val file = temporaryFolder.newFile("jumps-edited.csv")
        val store = JumpFileStore(file)
        val original = DetectedJump(detectedAtMillis = 1_000, flightTimeMillis = 400, heightCm = 20.0)

        store.append(original)
        store.replaceAll(listOf(original.copy(referenceHeightCm = 22.5)))

        val restored = store.load().single()
        assertEquals(22.5, restored.referenceHeightCm!!, 0.001)
    }

    @Test
    fun trainingHistoryUpdatesJumpsAndDeletesEmptySession() {
        val store = TrainingHistoryStore(File(temporaryFolder.root, "editable-history"))
        val jump = DetectedJump(detectedAtMillis = 1_500, flightTimeMillis = 400, heightCm = 20.0)
        val session = store.save(1_000, 2_000, listOf(jump))!!

        val updated = store.updateJumps(session.id, listOf(jump.copy(referenceHeightCm = 23.0)))

        assertEquals(23.0, updated?.jumps?.single()?.referenceHeightCm!!, 0.001)
        assertEquals(23.0, store.load().single().jumps.single().referenceHeightCm!!, 0.001)
        assertEquals(null, store.updateJumps(session.id, emptyList()))
        assertTrue(store.load().isEmpty())
    }

    private fun sample(timestampMillis: Long) = SensorSample(
        timestampNanos = timestampMillis * 1_000_000,
        accelerationG = Vector3(z = 1.0),
        angularVelocityDps = Vector3(),
        angleDegrees = Vector3(),
        rawHex = "",
    )
}
