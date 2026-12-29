package com.bykyo.sparknote

import android.content.Context
import androidx.compose.runtime.*
import java.io.File
import kotlinx.coroutines.*

class Library(val context: Context) {
    internal val store = NoteStore(context)
    internal val io = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings = context.getSharedPreferences("settings",0)
    var notes by mutableStateOf(emptyList<Note>())
        private set
    var agenda by mutableStateOf(emptyList<AgendaItem>())
        private set
    var ready by mutableStateOf(false)
        private set
    init {
        scope.launch {
            val loaded=withContext(io) { store.summaries().filterNot { it.source==PRIVATE } }
            val loadedAgenda=withContext(io) { AgendaStore.load(context) }
            val changed=notes.map { it.id }.toSet()
            notes=notes+loaded.filterNot { it.id in changed }
            if (agenda.isEmpty()) agenda = loadedAgenda
            ready=true
        }
    }
    fun saveAgenda(item: AgendaItem) {
        val updated = agenda.filterNot { it.id == item.id } + item.copy(modified = System.currentTimeMillis())
        agenda = updated.sortedWith(compareBy<AgendaItem> { it.date }.thenBy { if (it.allDay) -1 else it.startMinutes })
        val snapshot = agenda
        scope.launch(io) { AgendaStore.save(context, snapshot) }
    }
    fun deleteAgenda(id: Long) {
        agenda = agenda.filterNot { it.id == id }
        val snapshot = agenda
        scope.launch(io) { AgendaStore.save(context, snapshot) }
    }
    fun toggleAgendaDone(item: AgendaItem, date: java.time.LocalDate) {
        saveAgenda(item.toggleCompletedOn(date))
    }
    internal val drive by lazy { DriveSync(this) }
    internal val cloud by lazy { AccountSync(this) }
    internal suspend fun refreshLibrary() {
        withContext(Dispatchers.Main) {
            do {
                val before=notes
                val loaded=withContext(io) { store.summaries().filterNot { it.source==PRIVATE } }
                if(before===notes) { notes=loaded;break }
            } while(true)
        }
    }
    suspend fun full(id:Long)=withContext(io) { store.full(id)?.takeUnless { it.source==PRIVATE } }
    suspend fun matches(q:String)=withContext(Dispatchers.IO) {
        store.matches(q,en)+HandwritingIndexStore.searchAllNotes(context,q)
    }
    internal suspend fun backlinks(token:String):Set<Long> {
        delay(300)
        return withContext(Dispatchers.IO) { store.matches(token,en) }
    }
    var pins by mutableStateOf(Alerts.loadPinned(context).keys.toSet())
    var appLock by mutableStateOf(flag("appLock"))
    var lockedFolders by mutableStateOf(settings.getStringSet("lockedFolders",emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet())
    fun lockFolder(id:Long) {
        lockedFolders=if(id in lockedFolders) lockedFolders-id else lockedFolders+id
        settings.edit().putStringSet("lockedFolders",lockedFolders.map { it.toString() }.toSet()).apply()
    }
    val en get() = Lang.code != "tr"
    fun flag(key: String) = settings.getBoolean(key, key == "screenshot" || key == "auto" || key == "source" || key == "penOn")
    fun toggle(key: String, value: Boolean) {
        settings.edit().putBoolean(key,value).apply()
        appLock=flag("appLock")
    }
    fun setLanguage(code: String) {
        Lang.select(context, code)
        Alerts.restoreAll(context)
        QuickInputWidget.refreshAll(context)
        syncAppMode(context)
    }
    fun t(tr: String, english: String, vararg args: Any?) = tx(tr, english, *args)
    fun find(id: Long) = notes.find { it.id == id }
    fun newCapture(id:Long,key:String,text:String):Note {
        val folder=settings.getLong("route_$key",0)
        val parent=find(folder)?.takeIf {it.kind!=Kind.PAGE && it.trash==0L}?.id ?: 0L
        val tag=settings.getString("tag_$key","").orEmpty().trim().trimStart('#')
        val body=if(tag.isBlank()) text else (text+"\n#"+tag).trimStart()
        return Note(id=id,inbox=parent==0L,parent=parent,title=captureTitle(en),body=body)
    }
    fun label(n: Note) = n.title.ifBlank { t("Başlıksız","Untitled") }
    // Cancel only queued snapshots. An SQLite transaction already in progress
    // completes before the next write on the same serial dispatcher.
    private val snapshots = mutableMapOf<Long,Job>()
    fun checkpoint(draft: Note) {
        val current=find(draft.id)
        if(current!=null && current.trash!=0L) return
        val n=draft.copy(parent=current?.parent ?: draft.parent,
            inbox=current?.inbox ?: draft.inbox,modified=System.currentTimeMillis())
        snapshots.remove(n.id)?.cancel()
        snapshots[n.id]=scope.launch(io) {
            try {
                store.applyChanges(listOf(n),purge=false,full=true)
            } catch(e:android.database.SQLException) {
                withContext(Dispatchers.Main) { toast(t("Yazma hatası. Depolamayı kontrol et.","Write failed. Check storage.")) }
            }
        }
    }
    fun save(n: Note) = update(listOf(n.copy(modified=System.currentTimeMillis())),full=true)
    fun relocate(n:Note,parent:Long)=update(listOf(n.copy(parent=parent,inbox=false)))
    private fun update(items: List<Note>, purge: Boolean = false, full:Boolean=false) {
        val dated=if(full) items else items.map { it.copy(modified=System.currentTimeMillis()) }
        val ids=items.map { it.id }.toSet()
        ids.forEach { id ->
            val pending=snapshots.remove(id)
            if(full || purge) pending?.cancel()
        }
        val summaries=dated.map { it.copy(body=it.body.take(160),sheet=it.sheet.copy(lines=emptyList())) }
        notes=notes.filterNot { it.id in ids } + if(purge) emptyList() else summaries
        scope.launch(io) {
            try {
                store.applyChanges(dated,purge,full)
                if(purge) items.forEach { Replay.purge(context,it.id);PdfNotebookStore.detachPdf(context,it.id);FloatingTextBoxStore.purge(context,it.id) }
                if(purge) items.flatMap { it.images+it.audio }.forEach { File(context.filesDir,it).delete() }
            } catch(e:android.database.SQLException) {
                withContext(Dispatchers.Main) { toast(t("Kaydedilemedi. Depolamayı kontrol et.","Save failed. Check storage.")) }
            }
        }
    }
    fun trash(n: Note) {
        val ids = notes.branch(n.id)
        val affected = notes.filter { it.id in ids && it.trash == 0L }
        affected.forEach { Alerts.cancel(context,it.id) }
        pins = pins - ids
        update(affected.map { it.copy(trash=n.id) })
    }
    fun restore(n: Note) {
        val validParent = find(n.parent)?.trash == 0L
        update(notes.filter { it.trash == n.id }.map {
            it.copy(trash=0, parent=if (it.id == n.id && !validParent) 0 else it.parent)
        })
    }
    fun purge(n: Note) = update(notes.filter { it.trash == n.id && it.trash != 0L }, true)
    fun pin(n: Note) {
        Alerts.pin(context,n.id,label(n),n.id !in pins)
        pins = Alerts.loadPinned(context).keys.toSet()
    }

    companion object {
        private var instance: Library? = null
        fun get(ctx: Context) = instance ?: Library(ctx.applicationContext).also { instance = it }
    }
}