package com.bykyo.sparknote

import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDateTime

class NoteTest {
    private val now = LocalDateTime.of(2026,12,27,22,35)
    @Test fun thumbnailSamplingStartsAtOne() {
        assertEquals(1,sampleSize(-1,168))
        assertEquals(1,sampleSize(160,168))
        assertEquals(16,sampleSize(2560,168))
        assertEquals(32,sampleSize(4096,168))
    }
    @Test fun localizedTitle() {
        assertEquals("27(Pazar).12(Aralık).2026 / 22.35", captureTitle(false,now))
        assertEquals("27(Sunday).12(December).2026 / 22.35", captureTitle(true,now))
    }
    @Test fun remindersNeverInPast() {
        assertEquals(now.plusMinutes(30),reminderTime(0,now))
        assertEquals(now.plusDays(1).withHour(20).withMinute(0),reminderTime(1,now))
        assertEquals(now.plusDays(1).withHour(9).withMinute(0),reminderTime(2,now))
    }
    @Test fun noCyclesOrBooksInsideBooks() {
        val root=Note(1,Kind.FOLDER)
        val tree=listOf(root,Note(2,Kind.FOLDER,1),Note(3,Kind.BOOK,2),Note(4,parent=3),
            Note(5,Kind.BOOK),Note(6,Kind.FOLDER,trash=6))
        assertEquals(setOf(1L,2L,3L,4L),tree.branch(1))
        assertTrue(tree.destinations(root).isEmpty())
        assertEquals(listOf(1L,2L,3L,5L),tree.destinations(tree[3]).map { it.id })
    }
    @Test fun deepTreeDoesNotOverflow() {
        val tree=(1L..10000L).map { Note(it,Kind.FOLDER,it-1) }
        assertEquals(10000,tree.branch(1).size)
    }
}