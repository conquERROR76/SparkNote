package com.bykyo.sparknote

import android.app.*
import android.appwidget.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.TileService
import android.widget.RemoteViews

/** Private twin of [QuickEntry]. Only our own notification may ask for dictation. */
class NoticeEntry:QuickEntry()

open class QuickEntry:Activity() {
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        val locked=getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val shared=intent.action==Intent.ACTION_SEND
        if(!locked || (!shared && Library.get(this).flag("blind"))) {
            val text=if(shared) intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.take(64000) else null
            val id=AssistantSessionBridge.beginSession(locked,locked)
            startActivity(Intent(this,CaptureActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra("entryId",id)
                putExtra("text",text)
                putExtra("dictate",this@QuickEntry is NoticeEntry && intent.getBooleanExtra("dictate",false))
            })
        }
        finish()
    }
}

private fun quickPending(ctx:Context)=PendingIntent.getActivity(ctx,0,
    Intent(ctx,QuickEntry::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

class QuickTile:TileService() {
    @Suppress("DEPRECATION")
    override fun onClick() {
        super.onClick()
        if(Build.VERSION.SDK_INT>=34) startActivityAndCollapse(quickPending(this))
        else startActivityAndCollapse(Intent(this,QuickEntry::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

class QuickWidget:AppWidgetProvider() {
    override fun onUpdate(context:Context,manager:AppWidgetManager,ids:IntArray) {
        for(id in ids) {
            val view=RemoteViews(context.packageName,R.layout.quick_note)
            view.setOnClickPendingIntent(R.id.quick,quickPending(context))
            manager.updateAppWidget(id,view)
        }
    }
}