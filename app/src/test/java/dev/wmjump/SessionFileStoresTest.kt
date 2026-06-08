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

    private fun sample(timestampMillis: Long) = SensorSample(
        timestampNanos = timestampMillis * 1_000_000,
        accelerationG = Vector3(z = 1.0),
        angularVelocityDps = Vector3(),
        angleDegrees = Vector3(),
        rawHex = "",
    )
}
