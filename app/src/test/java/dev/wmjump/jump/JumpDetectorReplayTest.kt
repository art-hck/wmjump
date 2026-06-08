package dev.wmjump.jump

import dev.wmjump.sensor.SensorSample
import dev.wmjump.sensor.Vector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class JumpDetectorReplayTest {
    @Test
    fun replaysSavedDiagnosticCorpusWithoutCountRegressions() {
        val expectedCounts = mapOf(
            "wmjump-diagnostic-20260608-1338.csv" to 10,
            "wmjump-diagnostic-20260608-1416.csv" to 6,
            "wmjump-diagnostic-20260608-1437.csv" to 8,
            "wmjump-diagnostic-20260608-1525.csv" to 4,
        )

        expectedCounts.forEach { (name, expectedCount) ->
            val result = replay(projectFile(name))

            assertEquals("$name jump count", expectedCount, result.jumps.size)
            assertTrue(
                "$name false positive labels: ${result.labels.filter { it != ActivityLabel.Jump }}",
                result.labels.all { it == ActivityLabel.Jump },
            )
        }
    }

    @Test
    fun preservesAvailableVideoSessionDetectorTimings() {
        val session1525 = replay(projectFile("wmjump-diagnostic-20260608-1525.csv"))
        val video = listOf(525L, 583L, 558L, 375L)
        val detected = session1525.jumps.map { it.flightTimeMillis }

        assertEquals(listOf(590L, 520L, 515L, 475L), session1525.jumps.map { it.flightTimeMillis })
        assertEquals(67.8, meanAbsoluteError(video, detected), 0.1)
        assertEquals(14.8, signedBias(video, detected), 0.1)
    }

    private fun replay(file: File): ReplayResult {
        val detector = JumpDetector()
        val gravityEstimator = GravityEstimator()
        val jumps = mutableListOf<DetectedJump>()
        val labels = mutableListOf<ActivityLabel>()
        var calibrated = false

        file.useLines { lines ->
            lines.drop(1).filter { it.isNotBlank() }.forEach { line ->
                val columns = line.split(',')
                val sample = SensorSample(
                    timestampNanos = columns[0].toLong() * 1_000_000,
                    accelerationG = Vector3(
                        x = columns[3].toDouble(),
                        y = columns[4].toDouble(),
                        z = columns[5].toDouble(),
                    ),
                    angularVelocityDps = Vector3(
                        x = columns[7].toDouble(),
                        y = columns[8].toDouble(),
                        z = columns[9].toDouble(),
                    ),
                    angleDegrees = Vector3(
                        x = columns[11].toDouble(),
                        y = columns[12].toDouble(),
                        z = columns[13].toDouble(),
                    ),
                    rawHex = "",
                )
                if (!calibrated) {
                    gravityEstimator.process(sample)?.let { axis ->
                        detector.setGravityAxis(axis)
                        calibrated = true
                    }
                }
                detector.process(sample, wallClockMillis = columns[0].toLong())?.let { jump ->
                    jumps += jump
                    labels += ActivityLabel.entries.first { it.csvValue == columns[2] }
                }
            }
        }

        assertTrue("${file.name} never calibrated", calibrated)
        return ReplayResult(jumps, labels)
    }

    private fun projectFile(name: String): File {
        return generateSequence(File(checkNotNull(System.getProperty("user.dir"))).absoluteFile) { it.parentFile }
            .flatMap { root -> sequenceOf(File(root, "reports/$name"), File(root, name)) }
            .firstOrNull(File::isFile)
            ?: error("Project regression file not found: $name")
    }

    private fun meanAbsoluteError(expected: List<Long>, actual: List<Long>): Double =
        expected.zip(actual).sumOf { (truth, measured) -> kotlin.math.abs(measured - truth).toDouble() } / expected.size

    private fun signedBias(expected: List<Long>, actual: List<Long>): Double =
        expected.zip(actual).sumOf { (truth, measured) -> (measured - truth).toDouble() } / expected.size

    private data class ReplayResult(
        val jumps: List<DetectedJump>,
        val labels: List<ActivityLabel>,
    )
}
