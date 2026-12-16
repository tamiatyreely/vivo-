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
 * 将 vivo 游戏中心 (com.vivo.game) 与三国杀移动版 vivo 渠道服 (com.bf.sgs.hdexp.vivo)
 * 伪装为 iQOO 15 (VIVO / V2505A)，并隐藏小米 MIUI/澎湃特征属性，同时将运行日志回传至模块内方便导出。
 */
class VivoSgsLoginHook : IXposedHookLoadPackage {

    companion object {
        private const val TAG = "[VivoSgsFix]"
        private const val MODULE_PACKAGE = "com.sgsfix.vivologin"

        private val TARGET_PACKAGES = setOf(
            "com.vivo.game",
            "com.bf.sgs.hdexp.vivo"
        )

        // [templates.IQOO15]
        private const val SPOOF_MANUFACTURER = "VIVO"
        private const val SPOOF_BRAND = "VIVO"
        private const val SPOOF_MODEL = "V2505A"
        private const val SPOOF_DEVICE = "V2505A"
        private const val SPOOF_PRODUCT = "V2505A"
        private const val SPOOF_FINGERPRINT =
            "VIVO/V2505A/V2505A:15/AP3A.240905.015.A2/compiler01011200:user/release-keys"

        private val SPOOF_SYSTEM_PROPS = mapOf(
            "ro.product.manufacturer" to SPOOF_MANUFACTURER,
            "ro.product.system.manufacturer" to SPOOF_MANUFACTURER,
            "ro.product.vendor.manufacturer" to SPOOF_MANUFACTURER,
            "ro.product.odm.manufacturer" to SPOOF_MANUFACTURER,
            "ro.product.brand" to SPOOF_BRAND,
            "ro.product.system.brand" to SPOOF_BRAND,
            "ro.product.vendor.brand" to SPOOF_BRAND,
            "ro.product.odm.brand" to SPOOF_BRAND,
            "ro.product.model" to SPOOF_MODEL,
            "ro.product.system.model" to SPOOF_MODEL,
            "ro.product.vendor.model" to SPOOF_MODEL,
            "ro.product.odm.model" to SPOOF_MODEL,
            "ro.product.device" to SPOOF_DEVICE,
            "ro.product.system.device" to SPOOF_DEVICE,
            "ro.product.vendor.device" to SPOOF_DEVICE,
            "ro.product.name" to SPOOF_PRODUCT,
            "ro.build.product" to SPOOF_PRODUCT,
            "ro.build.fingerprint" to SPOOF_FINGERPRINT,
            "ro.vivo.os.name" to "Funtouch",
            "ro.vivo.os.version" to "15.0",
            "ro.vivo.os.build.display.id" to "OriginOS 5",
            "ro.vivo.product.model" to SPOOF_MODEL,
            "ro.vivo.product.version" to "PD2505_A_15.0.10.2.W10.V000L1",
            "ro.vivo.rom.version" to "rom_15.0"
        )
    }

    @Volatile
    private var appContext: Context? = null
    private val pendingLogs = CopyOnWriteArrayList<String>()
    private val loggedPropKeys = HashSet<String>()

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName !in TARGET_PACKAGES) return

        hookApplicationContext(lpparam.packageName)
        emitLog(
            lpparam.packageName,
            "注入成功 process=${lpparam.processName} -> 伪装为 iQOO 15 ($SPOOF_MANUFACTURER / $SPOOF_MODEL)"
        )

        hookBuildFields(lpparam.packageName)
        hookSystemProperties(lpparam.classLoader, lpparam.packageName)
        hookLoginIntentDiagnostics(lpparam.packageName)
        hookPackageQueryDiagnostics(lpparam.classLoader, lpparam.packageName)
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
                            flushPendingLogs()
                        }
                    }
                }
            )
        }.onFailure {
            XposedBridge.log("$TAG [$pkgName] Hook Application.attach 失败: ${it.message}")
        }
    }

    private fun hookBuildFields(pkgName: String) {
        runCatching {
            XposedHelpers.setStaticObjectField(Build::class.java, "MANUFACTURER", SPOOF_MANUFACTURER)
            XposedHelpers.setStaticObjectField(Build::class.java, "BRAND", SPOOF_BRAND)
            XposedHelpers.setStaticObjectField(Build::class.java, "MODEL", SPOOF_MODEL)
            XposedHelpers.setStaticObjectField(Build::class.java, "DEVICE", SPOOF_DEVICE)
            XposedHelpers.setStaticObjectField(Build::class.java, "PRODUCT", SPOOF_PRODUCT)
            XposedHelpers.setStaticObjectField(Build::class.java, "FINGERPRINT", SPOOF_FINGERPRINT)
            emitLog(
                pkgName,
                "Build 伪装完成: MANUFACTURER=${Build.MANUFACTURER}, BRAND=${Build.BRAND}, MODEL=${Build.MODEL}, DEVICE=${Build.DEVICE}, PRODUCT=${Build.PRODUCT}"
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

                // 1. 伪装 iQOO 15 / vivo 系统属性
                val spoofed = SPOOF_SYSTEM_PROPS[key]
                if (spoofed != null) {
                    param.result = spoofed
                    logPropOnce(pkgName, "SystemProperties[$key] -> $spoofed")
                    return
                }

                // 2. 隐藏小米 MIUI / 澎湃 OS 属性
                if (key.startsWith("ro.miui.") ||
                    key.startsWith("ro.mi.") ||
                    key.startsWith("ro.xiaomi.") ||
                    key.startsWith("persist.sys.miui")
                ) {
                    param.result = defaultVal
                    logPropOnce(pkgName, "隐藏小米属性[$key] -> \"$defaultVal\"")
                    return
                }

                // 3. 记录其他未覆盖的 vivo / bbk 属性读取，便于后续排错
                if (key.contains("vivo", ignoreCase = true) || key.contains("bbk", ignoreCase = true)) {
                    logPropOnce(pkgName, "未覆盖的 vivo 属性查询[$key] (default=$defaultVal)")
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
                            emitLog(
                                pkgName,
                                "拉起 Intent: action=$action, targetPkg=$targetPkg, component=${intent.component}"
                            )
                        }
                    }
                }
            )
        }
    }

    private fun hookPackageQueryDiagnostics(classLoader: ClassLoader, pkgName: String) {
        val apmClass = XposedHelpers.findClassIfExists(
            "android.app.ApplicationPackageManager",
            classLoader
        ) ?: return

        runCatching {
            XposedHelpers.findAndHookMethod(
                apmClass,
                "getPackageInfo",
                String::class.java,
                Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val queriedPkg = param.args[0] as? String ?: return
                        if (queriedPkg.contains("vivo", ignoreCase = true) ||
                            queriedPkg.contains("bbk", ignoreCase = true)
                        ) {
                            val result = if (param.throwable != null) {
                                "未找到(${param.throwable.javaClass.simpleName})"
                            } else {
                                "已安装"
                            }
                            logPropOnce(pkgName, "包检测 getPackageInfo($queriedPkg) -> $result")
                        }
                    }
                }
            )
        }
    }

    private fun logPropOnce(pkgName: String, detail: String) {
        val cacheKey = "$pkgName:$detail"
        synchronized(loggedPropKeys) {
            if (!loggedPropKeys.add(cacheKey)) return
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
