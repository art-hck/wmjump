package dev.wmjump.jump

import dev.wmjump.sensor.SensorSample
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class ActivityLabel(
    val csvValue: String,
    val displayName: String,
) {
    Rest("rest", "Покой"),
    Walk("walk", "Ходьба"),
    Lateral("lateral", "Боковые"),
    Jump("jump", "Прыжки"),
}

data class DiagnosticSample(
    val elapsedMillis: Long,
    val recordedAtMillis: Long,
    val activity: ActivityLabel,
    val sensor: SensorSample,
)

object DiagnosticCsvExporter {
    const val HEADER =
        "elapsed_ms,recorded_at,activity," +
            "acc_x_g,acc_y_g,acc_z_g,acc_magnitude_g," +
            "gyro_x_dps,gyro_y_dps,gyro_z_dps,gyro_magnitude_dps," +
            "angle_x_deg,angle_y_deg,angle_z_deg"

    private val timeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
        .withZone(ZoneId.systemDefault())

    fun create(samples: List<DiagnosticSample>): String = buildString {
        appendLine(HEADER)
        samples.forEach { row ->
            appendLine(row(row))
        }
    }

    fun row(row: DiagnosticSample): String {
        val sample = row.sensor
        return listOf(
            row.elapsedMillis.toString(),
            timeFormatter.format(Instant.ofEpochMilli(row.recordedAtMillis)),
            row.activity.csvValue,
            number(sample.accelerationG.x),
            number(sample.accelerationG.y),
            number(sample.accelerationG.z),
            number(sample.accelerationG.magnitude),
            number(sample.angularVelocityDps.x),
            number(sample.angularVelocityDps.y),
            number(sample.angularVelocityDps.z),
            number(sample.angularVelocityDps.magnitude),
            number(sample.angleDegrees.x),
            number(sample.angleDegrees.y),
            number(sample.angleDegrees.z),
        ).joinToString(",")
    }

    private fun number(value: Double): String = String.format(Locale.US, "%.6f", value)
}
