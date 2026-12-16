package com.sgsfix.vivologin

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 备用日志通道：当目标进程因包可见性限制无法调用 ContentProvider 时，通过显式广播回传日志。
 */
class LogReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_LOG = "com.sgsfix.vivologin.ACTION_LOG"
        const val EXTRA_LOG = "log_line"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_LOG) return
        val logText = intent.getStringExtra(EXTRA_LOG) ?: return
        LogStore.append(context, logText)
    }
}
