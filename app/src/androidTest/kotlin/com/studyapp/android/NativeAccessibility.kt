package com.studyapp.android

import android.app.UiAutomation
import android.view.accessibility.AccessibilityNodeInfo

/** Traverse virtual descendants too; provider text-search is not implemented by every toolkit. */
internal object NativeAccessibility {
    fun find(automation:UiAutomation,text:String):AccessibilityNodeInfo? {
        val root=automation.rootInActiveWindow ?: return null
        val pending=java.util.ArrayDeque<AccessibilityNodeInfo>();pending.add(root)
        var visited=0
        while(pending.isNotEmpty() && visited++<10000){
            val node=pending.removeFirst()
            if(node.isVisibleToUser && (node.text?.toString()?.contains(text)==true || node.contentDescription?.toString()?.contains(text)==true))return node
            for(i in 0 until node.childCount)node.getChild(i)?.let(pending::addLast)
        }
        return null
    }
}
