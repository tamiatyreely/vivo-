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
 * 仅对三国杀移动版 vivo 渠道服 (com.bf.sgs.hdexp.vivo) 进行轻量机型伪装 (iQOO 15 / V2505A)，
 * 不伪造 OriginOS / ro.vivo.* 属性，并对 vivo 账号与支付 SDK 放行真实系统环境，
 * 避免触发 vivo 游戏中心账号损坏提示及收银台礼券/支付风控。
 */
class VivoSgsLoginHook : IXposedHookLoadPackage {

    companion object {
        private const val TAG = "[VivoSgsFix]"
        private const val MODULE_PACKAGE = "com.sgsfix.vivologin"
        private const val TARGET_GAME_PACKAGE = "com.bf.sgs.hdexp.vivo"

        // iQOO 15 机型标识（用于高帧率识别）
        private const val SPOOF_MANUFACTURER = "VIVO"
        private const val SPOOF_BRAND = "VIVO"
        private const val SPOOF_MODEL = "V2505A"
        private const val SPOOF_DEVICE = "V2505A"
        private const val SPOOF_PRODUCT = "V2505A"

        private val GAME_SPOOF_PROPS = mapOf(
            "ro.product.manufacturer" to SPOOF_MANUFACTURER,
            "ro.product.brand" to SPOOF_BRAND,
            "ro.product.model" to SPOOF_MODEL,
            "ro.product.device" to SPOOF_DEVICE,
            "ro.product.name" to SPOOF_PRODUCT,
            "ro.build.product" to SPOOF_PRODUCT
        )
    }

    @Volatile
    private var appContext: Context? = null
    private val pendingLogs = CopyOnWriteArrayList<String>()
    private val loggedKeys = HashSet<String>()

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != TARGET_GAME_PACKAGE) return

        hookApplicationContext(lpparam.packageName)
        emitLog(
            lpparam.packageName,
            "注入成功 process=${lpparam.processName} -> 轻量伪装 V2505A（vivo SDK 走原生非vivo通道）"
        )

        hookBuildModelOnly(lpparam.packageName)
        hookSystemPropertiesIsolated(lpparam.classLoader, lpparam.packageName)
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
                            flushPendingLogs()
                        }
                    }
                }
            )
        }.onFailure {
            XposedBridge.log("$TAG [$pkgName] Hook Application.attach 失败: ${it.message}")
        }
    }

    /**
     * 仅伪装 MODEL / DEVICE / PRODUCT 为 V2505A，保留真实 MANUFACTURER / BRAND / FINGERPRINT，
     * 防止 vivo Union SDK 误切到 OriginOS 系统账号/原生支付分支导致礼券失效。
     */
    private fun hookBuildModelOnly(pkgName: String) {
        runCatching {
            XposedHelpers.setStaticObjectField(Build::class.java, "MODEL", SPOOF_MODEL)
            XposedHelpers.setStaticObjectField(Build::class.java, "DEVICE", SPOOF_DEVICE)
            XposedHelpers.setStaticObjectField(Build::class.java, "PRODUCT", SPOOF_PRODUCT)
            emitLog(
                pkgName,
                "Build 轻量伪装完成: BRAND=${Build.BRAND}, MANUFACTURER=${Build.MANUFACTURER}, MODEL=${Build.MODEL}, DEVICE=${Build.DEVICE}"
            )
        }.onFailure {
            emitLog(pkgName, "Hook Build 字段失败: ${it.message}")
        }
    }

    /**
     * 按调用栈隔离 SystemProperties.get：
     * - vivo SDK (com.vivo / com.bbk / com.iqoo) 查询时原样放行，不触发 OriginOS 分支和风控；
     * - 游戏本体查询机型属性时返回 iQOO 15 (VIVO / V2505A)。
     */
    private fun hookSystemPropertiesIsolated(classLoader: ClassLoader, pkgName: String) {
        val sysPropClass = XposedHelpers.findClassIfExists("android.os.SystemProperties", classLoader)
            ?: return

        val propHook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val key = param.args.firstOrNull() as? String ?: return
                val spoofed = GAME_SPOOF_PROPS[key] ?: return

                if (isVivoSdkCaller()) {
                    logOnce(pkgName, "放行 vivo SDK 属性查询[$key]（使用真实设备值）")
                    return
                }

                param.result = spoofed
                logOnce(pkgName, "游戏侧伪装 SystemProperties[$key] -> $spoofed")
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

    private fun isVivoSdkCaller(): Boolean {
        val stack = Throwable().stackTrace
        for (frame in stack) {
            val cls = frame.className
            if (cls.startsWith("com.vivo.") ||
                cls.startsWith("com.bbk.") ||
                cls.startsWith("com.iqoo.")
            ) {
                return true
            }
        }
        return false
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
