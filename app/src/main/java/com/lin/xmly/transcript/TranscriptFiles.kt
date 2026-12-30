package com.lin.xmly.transcript

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal const val BLOCK_MS = 20_000L
internal fun blockAt(ms: Long) = ms.coerceAtLeast(0) / BLOCK_MS * BLOCK_MS

// Prioritize speech just before the playhead. Only a whole, ordered block may be persisted.
internal fun decodeOrder(start: Long, stop: Long, target: Long): List<LongRange> {
    val split = target - 1800L
    return if (target in (start + 6000L) until stop && stop - split >= 2200L)
        listOf(split until stop, start until split)
    else listOf(start until stop)
}

// Start at the requested time, run forward and then fill any earlier holes.
internal fun nextBlock(position: Long, duration: Long, done: Set<Long>): Long? {
    if (duration <= 0) return null
    val first = blockAt(position.coerceAtMost(duration - 1))
    return (first until duration step BLOCK_MS).firstOrNull { it !in done }
        ?: (0L until first step BLOCK_MS).firstOrNull { it !in done }
}

internal data class SavedTranscript(val id: Long, val title: String, val bytes: Long, val complete: Boolean)

internal data class Draft(val duration: Long, val blocks: MutableMap<Long, List<Paragraph>>) {
    fun ordered() = blocks.toSortedMap().values.flatten().joinFragments()
}

internal class TranscriptFiles(private val dir: File) {
    private fun final(id: Long) = File(dir, "$id.txt")
    private fun draft(id: Long) = File(dir, "$id.draft")
    private fun title(id: Long) = File(dir, "$id.name")

    private fun write(file: File, lines: Sequence<String>) {
        val parent = file.parentFile!!
        parent.mkdirs()
        val temp = File.createTempFile("save-", ".part", parent)
        try {
            temp.bufferedWriter().use { out -> lines.forEach { out.write(it); out.newLine() } }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
    }

    private fun read(file: File): List<Paragraph> = file.useLines { lines ->
        lines.map(Paragraph::decode).toList().also { rows ->
            require(rows.all { it.start >= 0 && it.end > it.start && it.text.isNotBlank() })
            require(rows.zipWithNext().all { (a, b) -> a.start <= b.start })
        }
    }

    fun completed(id: Long): List<Paragraph>? {
        val file = final(id)
        if (!file.isFile) return null
        return try { read(file).takeIf { it.isNotEmpty() } } catch (_: IllegalArgumentException) {
            null
        } catch (_: IndexOutOfBoundsException) {
            null
        }
    }

    fun name(id: Long, name: String) {
        if (name.isNotBlank() && !title(id).exists()) write(title(id), sequenceOf(name))
    }

    fun restore(id: Long): Draft {
        val folder = draft(id)
        val duration = File(folder, "duration").takeIf { it.isFile }?.readText()?.trim()?.toLongOrNull() ?: 0L
        val blocks = mutableMapOf<Long, List<Paragraph>>()
        for (file in folder.listFiles().orEmpty()) {
            if (file.extension != "block") continue
            val start = file.nameWithoutExtension.toLongOrNull() ?: continue
            if (start < 0 || start != blockAt(start) || start >= duration) continue
            // Empty files represent successfully decoded silence. Invalid files are retried.
            val rows = runCatching { read(file) }.getOrNull() ?: continue
            if (rows.all { it.start in start until start + BLOCK_MS }) blocks[start] = rows
        }
        return Draft(duration, blocks)
    }

    fun save(id: Long, duration: Long, start: Long, rows: List<Paragraph>) {
        require(start in 0 until duration && blockAt(start) == start)
        val folder = draft(id)
        val length = File(folder, "duration")
        if (!length.exists() || length.readText().trim().toLongOrNull() != duration)
            write(length, sequenceOf(duration.toString()))
        write(File(folder, "$start.block"), rows.asSequence().map(Paragraph::encode))
    }

    fun finish(id: Long, draft: Draft): List<Paragraph> {
        check(draft.duration > 0 && nextBlock(0, draft.duration, draft.blocks.keys) == null)
        val rows = draft.ordered()
        if (rows.isNotEmpty()) write(final(id), rows.asSequence().map(Paragraph::encode))
        else title(id).delete()
        draft(id).deleteRecursively()
        return rows
    }

    fun list(): List<SavedTranscript> = dir.listFiles().orEmpty().asSequence()
        .filter { it.extension == "txt" || it.extension == "draft" }
        .mapNotNull { it.nameWithoutExtension.toLongOrNull() }.distinct()
        .map { id ->
            val name = runCatching { title(id).takeIf { it.isFile }?.readText()?.trim() }.getOrNull().orEmpty()
            val bytes = final(id).length() + draft(id).walk().filter { it.isFile }.sumOf { it.length() }
            SavedTranscript(id, name.ifBlank { "节目 $id" }, bytes, final(id).isFile)
        }.sortedByDescending { maxOf(final(it.id).lastModified(), draft(it.id).lastModified()) }.toList()

    fun delete(id: Long) {
        final(id).delete()
        draft(id).deleteRecursively()
        title(id).delete()
    }

    fun clear() { dir.deleteRecursively() }
}
