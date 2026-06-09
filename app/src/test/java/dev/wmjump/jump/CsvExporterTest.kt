package dev.wmjump.jump

import org.junit.Assert.assertTrue
import org.junit.Test

class CsvExporterTest {
    @Test
    fun exportsJumpCalibrationFeatures() {
        val csv = CsvExporter.create(
            listOf(
                DetectedJump(
                    detectedAtMillis = 0,
                    flightTimeMillis = 400,
                    heightCm = 20.0,
                    referenceHeightCm = 21.5,
                    takeoffPeakG = 2.4,
                    flightCoreMillis = 350,
                    minimumAccelerationG = 0.1,
                    landingAccelerationG = 3.2,
                ),
            ),
        )

        assertTrue(csv.contains("takeoff_peak_g,flight_core_ms,minimum_acceleration_g,landing_acceleration_g"))
        assertTrue(csv.contains(",400,2.400,350,0.100,3.200,21.5"))
        assertTrue(CsvExporter.parse(csv).single().referenceHeightCm == 21.5)
    }

    @Test
    fun parsesLegacyCsvWithoutReferenceHeight() {
        val csv = """
            jump_time,height_cm,flight_time_ms,takeoff_peak_g,flight_core_ms,minimum_acceleration_g,landing_acceleration_g
            1970-01-01 03:00:00.000,20.0,400,2.400,350,0.100,3.200
        """.trimIndent()

        assertTrue(CsvExporter.parse(csv).single().referenceHeightCm == null)
    }
}
