package com.rpchat.app.util

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 全局崩溃捕获：把未捕获异常写到应用私有目录 crash.log，便于无 adb 时定位闪退。
 * 日志路径：filesDir/crash.log
 */
class CrashHandler(private val context: Context) : Thread.UncaughtExceptionHandler {
    private val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
    private val logFile: File
        get() = File(context.filesDir, "crash.log")

    override fun uncaughtException(t: Thread, e: Throwable) {
        try {
            val sw = StringWriter()
            e.printStackTrace(PrintWriter(sw))
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            val header = "\n===== CRASH $time thread=${t.name} =====\n"
            logFile.appendText(header + sw.toString())
        } catch (_: Exception) { }
        // 交给系统默认处理，保证应用正常退出
        defaultHandler?.uncaughtException(t, e)
    }

    companion object {
        private var filesDirPath: String? = null

        fun install(context: Context) {
            val appContext = context.applicationContext
            filesDirPath = appContext.filesDir.absolutePath
            Thread.setDefaultUncaughtExceptionHandler(CrashHandler(appContext))
        }

        fun readLog(): String = try {
            val f = File(filesDirPath ?: return "未初始化", "crash.log")
            if (f.exists()) f.readText() else "暂无崩溃日志"
        } catch (e: Exception) { "读取失败：${e.message}" }
    }
}
