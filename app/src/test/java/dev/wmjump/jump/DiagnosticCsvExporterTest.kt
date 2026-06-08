package dev.wmjump.jump

import dev.wmjump.sensor.SensorSample
import dev.wmjump.sensor.Vector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticCsvExporterTest {
    @Test
    fun exportsActivityAndSensorValues() {
        val csv = DiagnosticCsvExporter.create(
            listOf(
                DiagnosticSample(
                    elapsedMillis = 25,
                    recordedAtMillis = 0,
                    activity = ActivityLabel.Lateral,
                    sensor = SensorSample(
                        timestampNanos = 25_000_000,
                        accelerationG = Vector3(1.0, 2.0, 2.0),
                        angularVelocityDps = Vector3(4.0, 0.0, 0.0),
                        angleDegrees = Vector3(10.0, 20.0, 30.0),
                        rawHex = "",
                    ),
                ),
            ),
        )

        val lines = csv.lineSequence().filter { it.isNotBlank() }.toList()
        assertEquals(2, lines.size)
        assertTrue(lines[1].contains(",lateral,1.000000,2.000000,2.000000,3.000000,"))
        assertTrue(lines[1].contains(",4.000000,0.000000,0.000000,4.000000,"))
    }
}
