package com.sgsfix.vivologin

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    companion object {
        private const val REQ_EXPORT_LOG = 1001
    }

    private lateinit var logTextView: TextView
    private lateinit var logCountView: TextView
    private lateinit var scrollView: ScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "三国杀 iQOO 15 伪装与日志"
        setContentView(buildContentView())
        refreshLogs()
    }

    override fun onResume() {
        super.onResume()
        refreshLogs()
    }

    private fun buildContentView(): LinearLayout {
        val prefs = getSharedPreferences(LogProvider.PREFS_CONFIG, Context.MODE_PRIVATE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val infoCard = TextView(this).apply {
            text = "伪装机型：iQOO 15（VIVO / V2505A）\n" +
                "LSPosed 作用域：勾选三国杀移动版 + vivo服务安全插件（勿勾选 vivo游戏中心）"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundColor(Color.parseColor("#EEF3FA"))
            setTextColor(Color.parseColor("#1D2A3A"))
        }
        root.addView(
            infoCard,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        )

        val switchPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setBackgroundColor(Color.parseColor("#F7F8FA"))
        }

        switchPanel.addView(
            makeSwitch(
                label = "伪装品牌为 VIVO（iQOO 15）",
                checked = prefs.getBoolean(LogProvider.KEY_SPOOF_BRAND_VIVO, true)
            ) { isChecked ->
                prefs.edit().putBoolean(LogProvider.KEY_SPOOF_BRAND_VIVO, isChecked).apply()
                toastRestartTip()
            }
        )

        switchPanel.addView(
            makeSwitch(
                label = "隐藏小米 MIUI/澎湃属性（秒登）",
                checked = prefs.getBoolean(LogProvider.KEY_HIDE_MIUI_PROPS, true)
            ) { isChecked ->
                prefs.edit().putBoolean(LogProvider.KEY_HIDE_MIUI_PROPS, isChecked).apply()
                toastRestartTip()
            }
        )

        switchPanel.addView(
            makeSwitch(
                label = "同步伪装 vivo 安全插件（统一收银台设备）",
                checked = prefs.getBoolean(LogProvider.KEY_SPOOF_SDK_PLUGIN, true)
            ) { isChecked ->
                prefs.edit().putBoolean(LogProvider.KEY_SPOOF_SDK_PLUGIN, isChecked).apply()
                toastRestartTip()
            }
        )

        switchPanel.addView(
            makeSwitch(
                label = "伪造 OriginOS 属性（测试大会员时可尝试开启）",
                checked = prefs.getBoolean(LogProvider.KEY_SPOOF_ORIGIN_OS, false)
            ) { isChecked ->
                prefs.edit().putBoolean(LogProvider.KEY_SPOOF_ORIGIN_OS, isChecked).apply()
                toastRestartTip()
            }
        )

        root.addView(
            switchPanel,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        )

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val btnRefresh = makeButton("刷新") { refreshLogs() }
        val btnExport = makeButton("导出日志") { startExportLog() }
        val btnCopy = makeButton("复制") { copyLogs() }
        val btnClear = makeButton("清空") {
            LogStore.clear(this)
            refreshLogs()
            Toast.makeText(this, "日志已清空", Toast.LENGTH_SHORT).show()
        }

        listOf(btnRefresh, btnExport, btnCopy, btnClear).forEach { btn ->
            btnRow.addView(
                btn,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(4)
                }
            )
        }
        root.addView(
            btnRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        )

        logCountView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.parseColor("#555555"))
        }
        root.addView(
            logCountView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        )

        logTextView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(Color.parseColor("#E6EDF3"))
            setBackgroundColor(Color.parseColor("#161B22"))
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setTextIsSelectable(true)
        }

        scrollView = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#161B22"))
            addView(
                logTextView,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        root.addView(
            scrollView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        return root
    }

    private fun makeSwitch(
        label: String,
        checked: Boolean,
        onChanged: (Boolean) -> Unit
    ): Switch {
        return Switch(this).apply {
            text = label
            isChecked = checked
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(0, dp(3), 0, dp(3))
            setOnCheckedChangeListener { _, isChecked -> onChanged(isChecked) }
        }
    }

    private fun toastRestartTip() {
        Toast.makeText(this, "已保存，请强行停止三国杀和vivo服务安全插件后重试", Toast.LENGTH_SHORT).show()
    }

    private fun makeButton(label: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setOnClickListener { onClick() }
        }
    }

    private fun refreshLogs() {
        val content = LogStore.readAll(this)
        if (content.isBlank()) {
            logCountView.text = "当前日志：0 条"
            logTextView.text = "暂无日志。\n请在 LSPosed 中勾选三国杀移动版与 vivo服务安全插件后重启游戏。"
        } else {
            val lineCount = content.lines().count { it.isNotBlank() }
            logCountView.text = "当前日志：$lineCount 条"
            logTextView.text = content
            scrollView.post { scrollView.fullScroll(ScrollView.FOCUS_DOWN) }
        }
    }

    private fun copyLogs() {
        val content = LogStore.readAll(this)
        if (content.isBlank()) {
            Toast.makeText(this, "暂无日志可复制", Toast.LENGTH_SHORT).show()
            return
        }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("VivoSgsFixLog", content))
        Toast.makeText(this, "已复制全部日志到剪贴板", Toast.LENGTH_SHORT).show()
    }

    private fun startExportLog() {
        val content = LogStore.readAll(this)
        if (content.isBlank()) {
            Toast.makeText(this, "暂无日志可导出", Toast.LENGTH_SHORT).show()
            return
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/plain"
            putExtra(Intent.EXTRA_TITLE, "VivoSgsFix_IQOO15_$stamp.txt")
        }
        startActivityForResult(intent, REQ_EXPORT_LOG)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_EXPORT_LOG && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val content = LogStore.readAll(this)
            runCatching {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, "日志导出成功", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(this, "导出失败: ${it.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
}
