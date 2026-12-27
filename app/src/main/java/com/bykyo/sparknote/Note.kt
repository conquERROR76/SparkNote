package com.bykyo.sparknote

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

fun sampleSize(longestEdge:Int,target:Int):Int {
    require(target>0)
    var factor=1
    while(longestEdge/factor>target && factor<=Int.MAX_VALUE/2) factor*=2
    return factor
}

enum class Kind { PAGE, FOLDER, BOOK }
data class Note(
    val id: Long = UUID.randomUUID().mostSignificantBits.and(Long.MAX_VALUE),
    val kind: Kind = Kind.PAGE,
    val parent: Long = 0,
    val title: String = "",
    val body: String = "",
    val inbox: Boolean = false,
    val trash: Long = 0,
    val source: String = "",
    val images: List<String> = emptyList(),
    val modified: Long = System.currentTimeMillis(),
    val sheet: Sheet = Sheet(),
    val audio: List<String> = emptyList()
)

fun captureTitle(en: Boolean, now: LocalDateTime = LocalDateTime.now()): String {
    val locale = if (en) Locale.ENGLISH else Locale.forLanguageTag("tr-TR")
    return now.format(DateTimeFormatter.ofPattern("dd(EEEE).MM(MMMM).yyyy / HH.mm", locale))
}

fun List<Note>.branch(root: Long): Set<Long> {
    val children = groupBy { it.parent }
    val ids = mutableSetOf<Long>()
    val queue = ArrayDeque<Long>()
    queue.add(root)
    while (queue.isNotEmpty()) {
        val next = queue.removeFirst()
        if (ids.add(next)) children[next]?.forEach { queue.add(it.id) }
    }
    return ids
}

fun List<Note>.folderTree(): List<Pair<Note,Int>> {
    val children=filter { it.kind!=Kind.PAGE }.groupBy { it.parent }
    val stack=ArrayDeque<Pair<Note,Int>>()
    val result=mutableListOf<Pair<Note,Int>>()
    fun push(parent:Long,depth:Int) {
        children[parent].orEmpty().asReversed().forEach { stack.addLast(it to depth) }
    }
    push(0,0)
    while(stack.isNotEmpty()) {
        val pair=stack.removeLast()
        result.add(pair)
        push(pair.first.id,pair.second+1)
    }
    return result
}

fun List<Note>.destinations(note: Note): List<Note> {
    val blocked = branch(note.id)
    return filter { it.trash == 0L && it.id !in blocked &&
        (it.kind == Kind.FOLDER || it.kind == Kind.BOOK && note.kind == Kind.PAGE) }
}

fun reminderTime(option: Int, now: LocalDateTime = LocalDateTime.now()): LocalDateTime {
    val today = now.toLocalDate()
    return when (option) {
        0 -> now.plusMinutes(30)
        1 -> today.atTime(20, 0).let { if (it > now) it else it.plusDays(1) }
        else -> today.plusDays(1).atTime(9, 0)
    }
}