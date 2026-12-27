package com.bykyo.sparknote

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

// All calls run on the library's serial IO dispatcher. Only the editor requests full text.
internal class NoteStore(private val ctx:Context):SQLiteOpenHelper(ctx,"notes.db",null,4) {
    init { setWriteAheadLoggingEnabled(true) }
    override fun onCreate(db:SQLiteDatabase) {
        db.execSQL("""CREATE TABLE notes(id INTEGER PRIMARY KEY, kind TEXT, parent INTEGER,
            title TEXT, body TEXT, inbox INTEGER, trash INTEGER, source TEXT, images TEXT, modified INTEGER)""")
        db.execSQL("CREATE INDEX notes_updated ON notes(modified DESC)")
        addPaper(db)
        addVault(db)
        addDrive(db)
        // Import the initial internal prototype once, without modifying the source.
        ctx.getSharedPreferences("library",0).all.values.forEach {
            val o=JSONObject(it as String)
            val images=o.getJSONArray("images")
            write(db,Note(o.getLong("id"),Kind.valueOf(o.getString("kind")),o.getLong("parent"),
                o.getString("title"),o.getString("body"),o.getBoolean("inbox"),o.getLong("trash"),
                o.getString("source"),List(images.length()) { i->images.getString(i) },o.getLong("modified")),true)
        }
    }
    override fun onUpgrade(db:SQLiteDatabase, oldVersion:Int, newVersion:Int) {
        if(oldVersion<2) addPaper(db)
        if(oldVersion<3) addVault(db)
        if(oldVersion<4) addDrive(db)
    }
    private fun addDrive(db:SQLiteDatabase) {
        db.execSQL("CREATE TABLE drive_version(id INTEGER PRIMARY KEY, rev TEXT NOT NULL, stamp INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE drive_branch(hash TEXT PRIMARY KEY, copy INTEGER NOT NULL)")
    }
    fun driveVersions():Map<Long,Pair<String,Long>> =
        readableDatabase.rawQuery("SELECT id,rev,stamp FROM drive_version",null).use { c ->
            buildMap {while(c.moveToNext()) put(c.getLong(0),c.getString(1) to c.getLong(2))}
        }
    fun seenBranch(hash:String)=readableDatabase.rawQuery("SELECT 1 FROM drive_branch WHERE hash=?",arrayOf(hash)).use {it.moveToFirst()}
    fun markDrive(id:Long,revision:String,stamp:Long) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO drive_version VALUES(?,?,?)",arrayOf<Any>(id,revision,stamp))
    }
    fun importDrive(n:Note,rev:String,branch:Boolean,attach:()->Unit) {
        restoreAtomic {save->
            save(n)
            markDrive(n.id,if(branch) "0" else rev,n.modified)
            if(branch) writableDatabase.execSQL("INSERT INTO drive_branch VALUES(?,?)",arrayOf<Any>(rev,n.id))
            attach()
        }
    }
    private fun addVault(db:SQLiteDatabase) {
        db.execSQL("ALTER TABLE notes ADD COLUMN audio TEXT NOT NULL DEFAULT '[]'")
        db.execSQL("ALTER TABLE notes ADD COLUMN preview TEXT")
        val ids=db.rawQuery("SELECT id FROM notes",null).use { c ->
            buildList { while(c.moveToNext()) add(c.getLong(0)) }
        }
        for(id in ids) {
            val args=arrayOf(id.toString())
            db.rawQuery("SELECT title,body,source FROM notes WHERE id=?",args).use { c ->
                check(c.moveToFirst())
                db.update("notes",ContentValues().apply {
                    put("title",Vault.encode(c.getString(0)))
                    put("body",Vault.encode(c.getString(1)))
                    put("preview",Vault.encode(c.getString(1).take(160)))
                    put("source",Vault.encode(c.getString(2)))
                },"id=?",args)
            }
            db.rawQuery("SELECT pos,data FROM ink WHERE note=?",args).use { c ->
                while(c.moveToNext()) db.execSQL("UPDATE ink SET data=? WHERE note=? AND pos=?",
                    arrayOf(Vault.seal(c.getBlob(1)),id,c.getInt(0)))
            }
        }
    }
    private fun addPaper(db:SQLiteDatabase) {
        db.execSQL("ALTER TABLE notes ADD COLUMN light INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE notes ADD COLUMN pattern INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE notes ADD COLUMN pageWidth REAL NOT NULL DEFAULT 0")
        db.execSQL("""CREATE TABLE ink(note INTEGER, pos INTEGER, uid INTEGER, data BLOB,
            PRIMARY KEY(note,pos))""")
    }
    private fun strokes(id:Long):List<Stroke> = readableDatabase.rawQuery(
        "SELECT uid,data FROM ink WHERE note=? ORDER BY pos",arrayOf(id.toString())
    ).use { c -> buildList { while(c.moveToNext()) add(Stroke.decode(c.getLong(0),Vault.open(c.getBlob(1)))) } }

    // Only the changed tail is written. A text edit never re-encodes an unchanged drawing.
    private fun updateStrokes(db:SQLiteDatabase,n:Note) {
        val lines=n.sheet.lines
        var common=0
        db.rawQuery("SELECT uid FROM ink WHERE note=? ORDER BY pos",arrayOf(n.id.toString())).use { c ->
            while(c.moveToNext()) {
                if(common>=lines.size || c.getLong(0)!=lines[common].uid) {
                    db.delete("ink","note=? AND pos>=?",arrayOf(n.id.toString(),common.toString()))
                    break
                }
                common++
            }
        }
        for(i in common until lines.size) {
            val s=lines[i]
            db.execSQL("INSERT INTO ink(note,pos,uid,data) VALUES(?,?,?,?)",arrayOf(n.id,i,s.uid,Vault.seal(s.encode())))
        }
    }

    private fun Cursor.readNote():Note {
        val images=JSONArray(getString(8))
        val audio=JSONArray(getString(13))
        return Note(getLong(0),Kind.valueOf(getString(1)),getLong(2),Vault.decode(getString(3)),Vault.decode(getString(4)),
            getInt(5)!=0,getLong(6),Vault.decode(getString(7)),List(images.length()) { images.getString(it) },getLong(9),
            Sheet(getInt(10)!=0,getInt(11),getFloat(12)),List(audio.length()) { audio.getString(it) })
    }
    fun summaries():List<Note> = readableDatabase.rawQuery(
        """SELECT id,kind,parent,title,preview,inbox,trash,source,images,modified,light,pattern,pageWidth,audio
           FROM notes ORDER BY modified DESC""",null).use { c ->
        buildList { while(c.moveToNext()) add(c.readNote()) }
    }
    fun full(id:Long):Note? = readableDatabase.rawQuery("SELECT * FROM notes WHERE id=?",arrayOf(id.toString()))
        .use { if(it.moveToFirst()) it.readNote().let { n -> n.copy(sheet=n.sheet.copy(lines=strokes(id))) } else null }
    fun matches(query:String,en:Boolean):Set<Long> {
        val locale=if(en) java.util.Locale.ENGLISH else java.util.Locale.forLanguageTag("tr")
        val term=query.lowercase(locale)
        return readableDatabase.rawQuery("SELECT id,title,body,source FROM notes",null).use { cursor ->
            buildSet {
                while(cursor.moveToNext()) {
                    if((1..3).any { Vault.decode(cursor.getString(it)).lowercase(locale).contains(term) }) add(cursor.getLong(0))
                }
            }
        }
    }
    private fun write(db:SQLiteDatabase,n:Note,full:Boolean) {
        // A real local edit must be visible even when two timestamps are identical.
        db.execSQL("UPDATE drive_version SET stamp=-1 WHERE id=? AND stamp!=-1",arrayOf(n.id))
        val values=ContentValues().apply {
            put("modified",n.modified);put("parent",n.parent);put("inbox",n.inbox);put("trash",n.trash)
            if(full) {
                put("light",n.sheet.light);put("pattern",n.sheet.pattern);put("pageWidth",n.sheet.pageWidth)
                put("id",n.id);put("kind",n.kind.name);put("title",Vault.encode(n.title))
                put("body",Vault.encode(n.body));put("source",Vault.encode(n.source))
                put("preview",Vault.encode(n.body.take(160)))
                put("audio",JSONArray(n.audio).toString())
                put("images",JSONArray(n.images).toString())
            }
        }
        if(full) {
            check(db.insertWithOnConflict("notes",null,values,SQLiteDatabase.CONFLICT_REPLACE)!=-1L)
            updateStrokes(db,n)
        }
        else check(db.update("notes",values,"id=?",arrayOf(n.id.toString()))==1)
    }
    fun restoreAtomic(block:((Note)->Unit)->Unit) {
        val db=writableDatabase
        db.beginTransaction()
        try {
            block { write(db,it,true) }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun applyChanges(items:List<Note>,purge:Boolean,full:Boolean) {
        val db=writableDatabase
        db.beginTransaction()
        try {
            items.forEach {
                if(purge) {
                    db.delete("ink","note=?",arrayOf(it.id.toString()))
                    db.delete("notes","id=?",arrayOf(it.id.toString()))
                }
                else write(db,it,full)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
}