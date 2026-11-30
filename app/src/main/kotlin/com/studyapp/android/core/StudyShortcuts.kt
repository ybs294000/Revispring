package com.studyapp.android.core

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import com.studyapp.android.MainActivity
import com.studyapp.android.R

object StudyShortcuts {
    private fun definition(context:Context,id:String):ShortcutInfo {
        require(id in setOf("review","today"))
        val review=id=="review"
        return ShortcutInfo.Builder(context,id).setShortLabel(if(review)"Review" else "Today")
            .setLongLabel(if(review)"Open due reviews" else "Open today's study plan")
            .setIcon(Icon.createWithResource(context,if(review)R.drawable.ic_revision else R.drawable.ic_today))
            .setIntent(Intent(Intent.ACTION_VIEW).setClass(context,MainActivity::class.java).putExtra(if(review)"open_revision" else "open_today",true)).build()
    }
    fun update(context:Context):Boolean=runCatching {
        val manager=context.getSystemService(ShortcutManager::class.java) ?: return@runCatching false
        val wanted=listOf(definition(context,"review"),definition(context,"today"))
        val existing=manager.dynamicShortcuts.associateBy {it.id}
        if(existing.keys==setOf("review","today") && wanted.all {next->
            val old=existing[next.id];val intent=old?.intents?.lastOrNull();val wantedIntent=requireNotNull(next.intents).last()
            old!=null && intent!=null && old.shortLabel==next.shortLabel && intent.component==wantedIntent.component && intent.getBooleanExtra(if(next.id=="review")"open_revision" else "open_today",false)
        })return@runCatching true
        if(manager.isRateLimitingActive)return@runCatching false
        manager.setDynamicShortcuts(wanted)
    }.getOrDefault(false)
    fun pinSupported(context:Context)=context.getSystemService(ShortcutManager::class.java)?.isRequestPinShortcutSupported==true
    fun pin(context:Context,id:String):Boolean=context.getSystemService(ShortcutManager::class.java)?.requestPinShortcut(definition(context,id),null)==true
}
