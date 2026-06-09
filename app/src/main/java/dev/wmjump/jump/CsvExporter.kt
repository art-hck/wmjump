package dev.wmjump.jump

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object CsvExporter {
    const val HEADER =
        "jump_time,height_cm,flight_time_ms,takeoff_peak_g,flight_core_ms," +
            "minimum_acceleration_g,landing_acceleration_g,reference_height_cm"

    private val datePattern = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
    private val timeFormatter = datePattern.withZone(ZoneId.systemDefault())

    fun create(jumps: List<DetectedJump>): String = buildString {
        appendLine(HEADER)
        jumps.sortedBy { it.detectedAtMillis }.forEach { jump ->
            appendLine(row(jump))
        }
    }

    fun row(jump: DetectedJump): String = buildString {
        append(timeFormatter.format(Instant.ofEpochMilli(jump.detectedAtMillis)))
        append(',')
        append(String.format(Locale.US, "%.1f", jump.heightCm))
        append(',')
        append(jump.flightTimeMillis)
        append(',')
        append(String.format(Locale.US, "%.3f", jump.takeoffPeakG))
        append(',')
        append(jump.flightCoreMillis)
        append(',')
        append(String.format(Locale.US, "%.3f", jump.minimumAccelerationG))
        append(',')
        append(String.format(Locale.US, "%.3f", jump.landingAccelerationG))
        append(',')
        jump.referenceHeightCm?.let {
            append(String.format(Locale.US, "%.1f", it))
        }
    }

    fun parse(csv: String): List<DetectedJump> = csv.lineSequence()
        .drop(1)
        .filter { it.isNotBlank() }
        .mapNotNull { line ->
            val columns = line.split(',')
            if (columns.size < 7) return@mapNotNull null
            runCatching {
                DetectedJump(
                    detectedAtMillis = LocalDateTime.parse(columns[0], datePattern)
                        .atZone(ZoneId.systemDefault())
                        .toInstant()
                        .toEpochMilli(),
                    heightCm = columns[1].toDouble(),
                    flightTimeMillis = columns[2].toLong(),
                    takeoffPeakG = columns[3].toDouble(),
                    flightCoreMillis = columns[4].toLong(),
                    minimumAccelerationG = columns[5].toDouble(),
                    landingAccelerationG = columns[6].toDouble(),
                    referenceHeightCm = columns.getOrNull(7)?.takeIf { it.isNotBlank() }?.toDouble(),
                )
            }.getOrNull()
        }
        .toList()
}
