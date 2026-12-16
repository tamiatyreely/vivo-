package com.sgsfix.vivologin

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle

class LogProvider : ContentProvider() {

    companion object {
        const val AUTHORITY = "com.sgsfix.vivologin.logprovider"
        val CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY")

        const val METHOD_APPEND = "append"
        const val METHOD_GET_CONFIG = "get_config"

        const val PREFS_CONFIG = "vivo_sgs_config"
        const val KEY_SPOOF_BRAND_VIVO = "spoof_brand_vivo"
        const val KEY_HIDE_MIUI_PROPS = "hide_miui_props"
        const val KEY_SPOOF_ORIGIN_OS = "spoof_origin_os"
        const val KEY_SPOOF_SDK_PLUGIN = "spoof_sdk_plugin"
    }

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val ctx = context ?: return null
        return when (method) {
            METHOD_APPEND -> {
                if (!arg.isNullOrBlank()) {
                    LogStore.append(ctx, arg)
                }
                Bundle.EMPTY
            }

            METHOD_GET_CONFIG -> {
                val prefs = ctx.getSharedPreferences(PREFS_CONFIG, Context.MODE_PRIVATE)
                Bundle().apply {
                    putBoolean(KEY_SPOOF_BRAND_VIVO, prefs.getBoolean(KEY_SPOOF_BRAND_VIVO, true))
                    putBoolean(KEY_HIDE_MIUI_PROPS, prefs.getBoolean(KEY_HIDE_MIUI_PROPS, true))
                    putBoolean(KEY_SPOOF_ORIGIN_OS, prefs.getBoolean(KEY_SPOOF_ORIGIN_OS, false))
                    putBoolean(KEY_SPOOF_SDK_PLUGIN, prefs.getBoolean(KEY_SPOOF_SDK_PLUGIN, true))
                }
            }

            else -> Bundle.EMPTY
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}
