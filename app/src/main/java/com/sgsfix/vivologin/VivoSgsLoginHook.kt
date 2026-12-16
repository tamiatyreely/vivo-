package com.sgsfix.vivologin

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * LSPosed 模块入口：
 * 默认配置：伪装品牌 VIVO + 机型 V2505A + 隐藏小米 MIUI 属性 + 关闭 OriginOS 属性伪造，
 * 支持在模块界面实时切换开关，无需重新编译。
 */
class VivoSgsLoginHook : IXposedHookLoadPackage {

    companion object {
        private const val TAG = "[VivoSgsFix]"
        private const val MODULE_PACKAGE = "com.sgsfix.vivologin"
        private const val TARGET_GAME_PACKAGE = "com.bf.sgs.hdexp.vivo"

        // [templates.IQOO15]
        private const val SPOOF_MANUFACTURER = "VIVO"
        private const val SPOOF_BRAND = "VIVO"
        private const val SPOOF_MODEL = "V2505A"
        private const val SPOOF_DEVICE = "V2505A"
        private const val SPOOF_PRODUCT = "V2505A"

        private val ORIGIN_OS_PROPS = mapOf(
            "ro.vivo.os.name" to "Funtouch",
            "ro.vivo.os.version" to "15.0",
            "ro.vivo.os.build.display.id" to "OriginOS 5",
            "ro.vivo.product.model" to SPOOF_MODEL,
            "ro.vivo.product.version" to "PD2505_A_15.0.10.2.W10.V000L1",
            "ro.vivo.rom.version" to "rom_15.0"
        )
    }

    private val origManufacturer = Build.MANUFACTURER
    private val origBrand = Build.BRAND

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var spoofBrandVivo = true

    @Volatile
    private var hideMiuiProps = true

    @Volatile
    private var spoofOriginOs = false

    private val pendingLogs = CopyOnWriteArrayList<String>()
    private val loggedKeys = HashSet<String>()

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != TARGET_GAME_PACKAGE) return

        hookApplicationContext(lpparam.packageName)
        applyBuildFields(lpparam.packageName)
        hookSystemProperties(lpparam.classLoader, lpparam.packageName)
        hookLoginIntentDiagnostics(lpparam.packageName)
    }

    private fun hookApplicationContext(pkgName: String) {
        runCatching {
            XposedHelpers.findAndHookMethod(
                Application::class.java,
                "attach",
                Context::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val ctx = param.args[0] as? Context ?: return
                        if (appContext == null) {
                            appContext = ctx.applicationContext ?: ctx
                            loadConfigFromModule(appContext!!, pkgName)
                            applyBuildFields(pkgName)
                            flushPendingLogs()
                        }
                    }
                }
            )
        }.onFailure {
            XposedBridge.log("$TAG [$pkgName] Hook Application.attach 失败: ${it.message}")
        }
    }

    private fun loadConfigFromModule(context: Context, pkgName: String) {
        val bundle = runCatching {
            context.contentResolver.call(
                LogProvider.CONTENT_URI,
                LogProvider.METHOD_GET_CONFIG,
                null,
                null
            )
        }.getOrNull()

        if (bundle != null) {
            spoofBrandVivo = bundle.getBoolean(LogProvider.KEY_SPOOF_BRAND_VIVO, true)
            hideMiuiProps = bundle.getBoolean(LogProvider.KEY_HIDE_MIUI_PROPS, true)
            spoofOriginOs = bundle.getBoolean(LogProvider.KEY_SPOOF_ORIGIN_OS, false)
        }
        emitLog(
            pkgName,
            "配置加载完成: spoofBrandVivo=$spoofBrandVivo, hideMiuiProps=$hideMiuiProps, spoofOriginOs=$spoofOriginOs"
        )
    }

    private fun applyBuildFields(pkgName: String) {
        runCatching {
            val targetManufacturer = if (spoofBrandVivo) SPOOF_MANUFACTURER else origManufacturer
            val targetBrand = if (spoofBrandVivo) SPOOF_BRAND else origBrand
            XposedHelpers.setStaticObjectField(Build::class.java, "MANUFACTURER", targetManufacturer)
            XposedHelpers.setStaticObjectField(Build::class.java, "BRAND", targetBrand)
            XposedHelpers.setStaticObjectField(Build::class.java, "MODEL", SPOOF_MODEL)
            XposedHelpers.setStaticObjectField(Build::class.java, "DEVICE", SPOOF_DEVICE)
            XposedHelpers.setStaticObjectField(Build::class.java, "PRODUCT", SPOOF_PRODUCT)
            logOnce(
                pkgName,
                "Build 状态: BRAND=${Build.BRAND}, MANUFACTURER=${Build.MANUFACTURER}, MODEL=${Build.MODEL}, DEVICE=${Build.DEVICE}"
            )
        }.onFailure {
            emitLog(pkgName, "Hook Build 字段失败: ${it.message}")
        }
    }

    private fun hookSystemProperties(classLoader: ClassLoader, pkgName: String) {
        val sysPropClass = XposedHelpers.findClassIfExists("android.os.SystemProperties", classLoader)
            ?: return

        val propHook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val key = param.args.firstOrNull() as? String ?: return
                val defaultVal = if (param.args.size >= 2) param.args[1] as? String ?: "" else ""

                // 1. 机型 / 品牌属性
                when (key) {
                    "ro.product.model", "ro.product.system.model", "ro.product.vendor.model", "ro.product.odm.model" -> {
                        param.result = SPOOF_MODEL
                        logOnce(pkgName, "SystemProperties[$key] -> $SPOOF_MODEL")
                        return
                    }
                    "ro.product.device", "ro.product.system.device", "ro.product.vendor.device", "ro.product.name", "ro.build.product" -> {
                        param.result = SPOOF_DEVICE
                        logOnce(pkgName, "SystemProperties[$key] -> $SPOOF_DEVICE")
                        return
                    }
                    "ro.product.manufacturer", "ro.product.system.manufacturer", "ro.product.vendor.manufacturer", "ro.product.odm.manufacturer" -> {
                        if (spoofBrandVivo) {
                            param.result = SPOOF_MANUFACTURER
                            logOnce(pkgName, "SystemProperties[$key] -> $SPOOF_MANUFACTURER")
                            return
                        }
                    }
                    "ro.product.brand", "ro.product.system.brand", "ro.product.vendor.brand", "ro.product.odm.brand" -> {
                        if (spoofBrandVivo) {
                            param.result = SPOOF_BRAND
                            logOnce(pkgName, "SystemProperties[$key] -> $SPOOF_BRAND")
                            return
                        }
                    }
                }

                // 2. 隐藏小米 MIUI / 澎湃 OS 属性
                if (hideMiuiProps && (
                        key.startsWith("ro.miui.") ||
                            key.startsWith("ro.mi.") ||
                            key.startsWith("ro.xiaomi.") ||
                            key.startsWith("persist.sys.miui")
                        )
                ) {
                    param.result = defaultVal
                    logOnce(pkgName, "隐藏小米属性[$key] -> [$defaultVal]")
                    return
                }

                // 3. OriginOS 属性（默认关闭，仅在手动打开开关时注入）
                if (spoofOriginOs) {
                    val originVal = ORIGIN_OS_PROPS[key]
                    if (originVal != null) {
                        param.result = originVal
                        logOnce(pkgName, "OriginOS 属性[$key] -> $originVal")
                        return
                    }
                }
            }
        }

        runCatching {
            XposedHelpers.findAndHookMethod(sysPropClass, "get", String::class.java, propHook)
            XposedHelpers.findAndHookMethod(
                sysPropClass,
                "get",
                String::class.java,
                String::class.java,
                propHook
            )
        }.onFailure {
            emitLog(pkgName, "Hook SystemProperties 失败: ${it.message}")
        }
    }

    private fun hookLoginIntentDiagnostics(pkgName: String) {
        runCatching {
            XposedHelpers.findAndHookMethod(
                Activity::class.java,
                "startActivityForResult",
                Intent::class.java,
                Int::class.javaPrimitiveType,
                Bundle::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val intent = param.args[0] as? Intent ?: return
                        val targetPkg = intent.`package` ?: intent.component?.packageName ?: ""
                        val action = intent.action ?: ""
                        if (targetPkg.contains("vivo", ignoreCase = true) ||
                            targetPkg.contains("bbk", ignoreCase = true) ||
                            action.contains("vivo", ignoreCase = true)
                        ) {
                            val uriSummary = intent.data?.let { "${it.scheme}://${it.host}${it.path}" } ?: "null"
                            emitLog(
                                pkgName,
                                "拉起 Intent: action=$action, targetPkg=$targetPkg, component=${intent.component}, uri=$uriSummary"
                            )
                        }
                    }
                }
            )
        }
    }

    private fun logOnce(pkgName: String, detail: String) {
        val cacheKey = "$pkgName:$detail"
        synchronized(loggedKeys) {
            if (!loggedKeys.add(cacheKey)) return
        }
        emitLog(pkgName, detail)
    }

    private fun emitLog(pkgName: String, message: String) {
        val ts = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        val line = "$ts [$pkgName] $message"
        XposedBridge.log("$TAG $line")

        val ctx = appContext
        if (ctx == null) {
            pendingLogs.add(line)
            return
        }
        sendToModule(ctx, line)
    }

    private fun flushPendingLogs() {
        val ctx = appContext ?: return
        if (pendingLogs.isEmpty()) return
        val batch = pendingLogs.joinToString("\n")
        pendingLogs.clear()
        sendToModule(ctx, batch)
    }

    private fun sendToModule(context: Context, payload: String) {
        val sentByProvider = runCatching {
            context.contentResolver.call(
                LogProvider.CONTENT_URI,
                LogProvider.METHOD_APPEND,
                payload,
                null
            )
            true
        }.getOrDefault(false)

        if (!sentByProvider) {
            runCatching {
                val intent = Intent(LogReceiver.ACTION_LOG).apply {
                    component = ComponentName(MODULE_PACKAGE, "$MODULE_PACKAGE.LogReceiver")
                    putExtra(LogReceiver.EXTRA_LOG, payload)
                }
                context.sendBroadcast(intent)
            }
        }
    }
}
