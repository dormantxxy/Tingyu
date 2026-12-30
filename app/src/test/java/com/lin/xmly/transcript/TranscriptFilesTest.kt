package com.lin.xmly.transcript

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class TranscriptFilesTest {
    private fun inLibrary(test: (TranscriptFiles, File) -> Unit) {
        val dir = Files.createTempDirectory("tingyu-transcript").toFile()
        try { test(TranscriptFiles(dir), dir) } finally { dir.deleteRecursively() }
    }

    @Test fun seekPrioritizesUnfinishedBlocksAndWraps() {
        val done = mutableSetOf<Long>()
        val order = listOf(44_120L, 1020L, 69_999L, 30_000L).map {
            val next = nextBlock(it, 65_000, done)!!
            done.add(next)
            next
        }
        assertEquals(listOf(40_000L, 0L, 60_000L, 20_000L), order)
        assertNull(nextBlock(0, 65_000, done))
        assertEquals(0L, nextBlock(-150, 40000, emptySet()))
        assertEquals(20000L, nextBlock(40000, 40000, emptySet()))
        assertEquals(0L, nextBlock(44000, 45000, setOf(40000L)))
    }

    @Test fun laterSeeksStartNearPlayheadAndCoverTheEntireBlockOnce() {
        val order = decodeOrder(40000, 60000, 57000)
        assertEquals(55200L, order.first().first)
        assertEquals((40000L until 60000L).toList(), order.flatMap { it.toList() }.sorted())
        assertEquals(listOf(40000L until 60000L), decodeOrder(40000, 60000, 42000))
        assertEquals(listOf(40000L until 60000L), decodeOrder(40000, 60000, 80000))
        assertEquals(listOf(60000L until 60200L), decodeOrder(60000, 60200, 60199))
    }

    @Test fun interruptedOutOfOrderRecognitionSurvivesRestart() = inLibrary { cache, dir ->
        val early = Paragraph(50, 450, "早。", listOf(WordCue(50, 450, 0, 1)))
        val late = Paragraph(42000, 42500, "晚。")
        cache.name(3, "夜航")
        cache.save(3, 45000, 40000, listOf(late))
        cache.save(3, 45000, 20000, emptyList())
        File(dir, "3.draft/unwritten.part").writeText("partial")
        val reopened = TranscriptFiles(dir)
        val draft = reopened.restore(3)
        assertEquals(setOf(20000L, 40000L), draft.blocks.keys)
        assertEquals("夜航", reopened.list().single().title)
        assertFalse(reopened.list().single().complete)
        assertNull(reopened.completed(3))
        assertThrows(IllegalStateException::class.java) { reopened.finish(3, draft) }
        reopened.save(3, 45000, 0, listOf(early))
        val result = reopened.finish(3, reopened.restore(3))
        assertEquals(listOf(early, late), result)
        assertEquals(result, reopened.completed(3))
        assertTrue(reopened.list().single().complete)
        assertFalse(File(dir, "3.draft").exists())
    }

    @Test fun deletionIsIsolatedAndOldTranscriptsRemainReadable() = inLibrary { cache, dir ->
        File(dir, "8.txt").writeText("12\t789\t老文稿\n")
        cache.save(9, 20000, 0, listOf(Paragraph(1, 150, "新文稿")))
        cache.delete(9)
        assertEquals("老文稿", cache.completed(8)!!.single().text)
        assertEquals(listOf(8L), cache.list().map { it.id })
        cache.clear()
        assertTrue(cache.list().isEmpty())
    }

    @Test fun damagedChunkLeavesAHoleInsteadOfCompleting() = inLibrary { cache, dir ->
        cache.save(5, 40000, 0, emptyList())
        File(dir, "5.draft/20000.block").writeText("corrupt")
        val draft = cache.restore(5)
        assertEquals(20000L, nextBlock(30000, draft.duration, draft.blocks.keys))
    }

    @Test fun questionPunctuationAndWordTiming() {
        val output = mutableListOf<Paragraph>()
        val builder = Paragraphs { output.add(it) }
        builder.word("你想听故事", 100, 840)
        builder.word("吗", 845, 1000)
        builder.word("我们出发", 1220, 2100)
        builder.flush()
        assertEquals(listOf("你想听故事吗？", "我们出发。"), output.map { it.text })
        assertEquals(1220L, output.last().cues.first().from)
    }
}
