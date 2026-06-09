package dev.wmjump

import dev.wmjump.jump.ActivityLabel
import dev.wmjump.jump.CsvExporter
import dev.wmjump.jump.DetectedJump
import dev.wmjump.jump.DiagnosticCsvExporter
import dev.wmjump.jump.DiagnosticSample
import dev.wmjump.sensor.SensorSample
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.io.OutputStream

class TrainingHistoryStore(
    private val directory: File,
) {
    @Synchronized
    fun save(startedAtMillis: Long, endedAtMillis: Long, jumps: List<DetectedJump>): TrainingSession? {
        if (jumps.isEmpty()) return null
        val session = TrainingSession(
            id = "$startedAtMillis-$endedAtMillis",
            startedAtMillis = startedAtMillis,
            endedAtMillis = endedAtMillis,
            jumps = jumps.sortedByDescending { it.detectedAtMillis },
        )
        directory.mkdirs()
        fileFor(session.id).writeText(CsvExporter.create(session.jumps))
        return session
    }

    @Synchronized
    fun load(): List<TrainingSession> {
        if (!directory.exists()) return emptyList()
        return directory.listFiles()
            .orEmpty()
            .mapNotNull(::loadSession)
            .sortedByDescending { it.startedAtMillis }
    }

    @Synchronized
    fun delete(id: String): Boolean = fileForOrNull(id)?.delete() == true

    @Synchronized
    fun updateJumps(id: String, jumps: List<DetectedJump>): TrainingSession? {
        val existing = fileForOrNull(id)?.takeIf(File::isFile)?.let(::loadSession) ?: return null
        if (jumps.isEmpty()) {
            delete(id)
            return null
        }
        val updated = existing.copy(jumps = jumps.sortedByDescending { it.detectedAtMillis })
        fileFor(id).writeText(CsvExporter.create(updated.jumps))
        return updated
    }

    @Synchronized
    fun writeTo(id: String, output: OutputStream): Boolean {
        val file = fileForOrNull(id)?.takeIf(File::isFile) ?: return false
        file.inputStream().use { it.copyTo(output) }
        return true
    }

    private fun loadSession(file: File): TrainingSession? {
        val match = FILE_PATTERN.matchEntire(file.name) ?: return null
        val jumps = CsvExporter.parse(file.readText()).sortedByDescending { it.detectedAtMillis }
        if (jumps.isEmpty()) return null
        return TrainingSession(
            id = match.groupValues[1],
            startedAtMillis = match.groupValues[2].toLong(),
            endedAtMillis = match.groupValues[3].toLong(),
            jumps = jumps,
        )
    }

    private fun fileFor(id: String): File = File(directory, "training-$id.csv")

    private fun fileForOrNull(id: String): File? =
        id.takeIf { ID_PATTERN.matches(it) }?.let(::fileFor)

    companion object {
        private val ID_PATTERN = Regex("""\d+-\d+""")
        private val FILE_PATTERN = Regex("""training-((\d+)-(\d+))\.csv""")
    }
}

class DiagnosticFileStore(
    private val file: File,
) {
    private var writer: BufferedWriter? = null
    private var segmentStartNanos: Long? = null
    private var segmentOffsetMillis = 0L
    private var samplesSinceFlush = 0

    var sampleCount: Int = 0
        private set

    var durationMillis: Long = 0
        private set

    val hasData: Boolean
        get() = sampleCount > 0

    init {
        loadMetadata()
    }

    @Synchronized
    fun append(sample: SensorSample, activity: ActivityLabel, recordedAtMillis: Long) {
        ensureWriter()
        val start = segmentStartNanos ?: sample.timestampNanos.also { segmentStartNanos = it }
        val elapsedMillis = segmentOffsetMillis + (sample.timestampNanos - start) / 1_000_000
        writer?.apply {
            write(
                DiagnosticCsvExporter.row(
                    DiagnosticSample(
                        elapsedMillis = elapsedMillis,
                        recordedAtMillis = recordedAtMillis,
                        activity = activity,
                        sensor = sample,
                    ),
                ),
            )
            newLine()
        }
        sampleCount += 1
        durationMillis = elapsedMillis
        samplesSinceFlush += 1
        if (samplesSinceFlush >= FLUSH_INTERVAL_SAMPLES) {
            writer?.flush()
            samplesSinceFlush = 0
        }
    }

    @Synchronized
    fun flush() {
        writer?.flush()
    }

    @Synchronized
    fun closeSegment() {
        writer?.flush()
    }

    @Synchronized
    fun clear() {
        writer?.close()
        writer = null
        segmentStartNanos = null
        segmentOffsetMillis = 0
        samplesSinceFlush = 0
        sampleCount = 0
        durationMillis = 0
        file.delete()
    }

    fun writeTo(output: OutputStream) {
        val snapshotLength = synchronized(this) {
            writer?.flush()
            file.takeIf(File::exists)?.length()
        }
        if (snapshotLength != null) {
            copyPrefix(file, snapshotLength, output)
        } else {
            output.writer().use { it.write("${DiagnosticCsvExporter.HEADER}\n") }
        }
    }

    @Synchronized
    fun close() {
        writer?.close()
        writer = null
    }

    private fun ensureWriter() {
        if (writer != null) return
        file.parentFile?.mkdirs()
        val newFile = !file.exists() || file.length() == 0L
        writer = BufferedWriter(OutputStreamWriter(FileOutputStream(file, true), Charsets.UTF_8), 64 * 1024)
        if (newFile) {
            writer?.apply {
                write(DiagnosticCsvExporter.HEADER)
                newLine()
            }
        } else if (segmentStartNanos == null) {
            segmentOffsetMillis = durationMillis + SAMPLE_PERIOD_MILLIS
        }
    }

    private fun loadMetadata() {
        if (!file.exists()) return
        file.useLines { lines ->
            lines.drop(1).filter { it.isNotBlank() }.forEach { line ->
                sampleCount += 1
                durationMillis = line.substringBefore(',').toLongOrNull() ?: durationMillis
            }
        }
        segmentOffsetMillis = if (sampleCount == 0) 0 else durationMillis + SAMPLE_PERIOD_MILLIS
    }

    companion object {
        private const val SAMPLE_PERIOD_MILLIS = 5L
        private const val FLUSH_INTERVAL_SAMPLES = 200
    }
}

class JumpFileStore(
    private val file: File,
) {
    private var writer: BufferedWriter? = null

    @Synchronized
    fun append(jump: DetectedJump) {
        ensureWriter()
        writer?.apply {
            write(CsvExporter.row(jump))
            newLine()
            flush()
        }
    }

    @Synchronized
    fun clear() {
        writer?.close()
        writer = null
        file.delete()
    }

    @Synchronized
    fun replaceAll(jumps: List<DetectedJump>) {
        writer?.close()
        writer = null
        if (jumps.isEmpty()) {
            file.delete()
        } else {
            file.parentFile?.mkdirs()
            file.writeText(CsvExporter.create(jumps))
        }
    }

    fun writeTo(output: OutputStream, fallback: List<DetectedJump>) {
        val snapshotLength = synchronized(this) {
            writer?.flush()
            file.takeIf(File::exists)?.length()
        }
        if (snapshotLength != null) {
            copyPrefix(file, snapshotLength, output)
        } else {
            output.writer().use { it.write(CsvExporter.create(fallback)) }
        }
    }

    @Synchronized
    fun load(): List<DetectedJump> {
        writer?.flush()
        return if (file.exists()) CsvExporter.parse(file.readText()) else emptyList()
    }

    @Synchronized
    fun close() {
        writer?.close()
        writer = null
    }

    private fun ensureWriter() {
        if (writer != null) return
        file.parentFile?.mkdirs()
        val newFile = !file.exists() || file.length() == 0L
        writer = BufferedWriter(OutputStreamWriter(FileOutputStream(file, true), Charsets.UTF_8), 8 * 1024)
        if (newFile) {
            writer?.apply {
                write(CsvExporter.HEADER)
                newLine()
                flush()
            }
        }
    }
}

private fun copyPrefix(file: File, length: Long, output: OutputStream) {
    file.inputStream().use { input ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var remaining = length
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read < 0) break
            output.write(buffer, 0, read)
            remaining -= read
        }
    }
}
