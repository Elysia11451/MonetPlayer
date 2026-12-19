package top.yg.monetplayer

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import top.yg.monetplayer.netease.NeteaseSession

/**
 * 把未捕获异常和主线程卡死记录到应用私有目录，方便排查问题。
 *
 * 崩溃写入 monet-crash.txt，无响应写入 monet-anr.txt，
 * 路径：Android/data/<包名>/files/
 */
class MonetApp : Application() {

    override fun onCreate() {
        super.onCreate()
        NeteaseSession.init(this)
        MonetTrace.init(this)
        MonetTrace.log("app:onCreate")
        installCrashLog()
        installAnrWatch()
        publishExitReasons()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) MonetTrace.log("app:onTrimMemory level=$level")
    }

    /**
     * 上一次进程为什么没了。
     *
     * Java 崩溃有 crash 文件，但原生崩溃（REASON_CRASH_NATIVE）、被系统杀掉
     * （REASON_LOW_MEMORY，Android 17 的内存上限会记成 REASON_OTHER + "MemoryLimiter:..."）
     * 自己写不出任何文件——只有系统这份记录能说明原因。
     * 只在退出原因不是"正常退出/用户主动划掉"时才写一份到应用私有目录。
     */
    private fun publishExitReasons() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching {
            val am = getSystemService(ActivityManager::class.java) ?: return
            val list = am.getHistoricalProcessExitReasons(null, 0, 10)
            val latest = list.firstOrNull() ?: return
            if (latest.reason == ApplicationExitInfo.REASON_EXIT_SELF ||
                latest.reason == ApplicationExitInfo.REASON_USER_REQUESTED
            ) return
            val text = buildString {
                append("=== ").append(stamp()).append(" 进程退出原因 ===\n")
                list.forEach { i ->
                    append("process=").append(i.processName)
                    append("  reason=").append(i.reason)
                    append("  description=").append(i.description)
                    append("  status=").append(i.status)
                    append("  time=").append(fmt(i.timestamp))
                    append('\n')
                }
            }
            publish("monet-exit.txt", text)
            val trace = MonetTrace.dump()
            if (trace.isNotEmpty()) publish("monet-trace.txt", trace)
        }
    }

    private fun fmt(ms: Long): String =
        SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(Date(ms))

    private fun dir(): File = (getExternalFilesDir(null) ?: filesDir).also { it.mkdirs() }

    /** 把诊断文本写入应用私有目录。 */
    private fun publish(name: String, text: String) {
        runCatching { File(dir(), name).writeText(text) }
    }

    private fun stamp(): String =
        SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(Date())

    private fun installCrashLog() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                publish(
                    "monet-crash.txt",
                    buildString {
                        append("=== ").append(stamp()).append('\n')
                        append(thread.name).append('\n')
                        append(error.toString()).append('\n')
                        var t: Throwable? = error
                        var depth = 0
                        while (t != null && depth < 8) {
                            if (depth > 0) append("Caused by: ").append(t).append('\n')
                            t.stackTrace.forEach { append("\tat ").append(it).append('\n') }
                            t = t.cause
                            depth++
                        }
                        val trace = MonetTrace.dump()
                        if (trace.isNotEmpty()) {
                            append("\n=== 崩溃前最近的界面事件 ===\n").append(trace)
                        }
                    }
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /**
     * 主线程心跳看门狗：主线程每 250ms 打一次点，后台线程发现 6 秒没打点，
     * 就把主线程此刻的调用栈写进 anr.txt——那就是卡死的位置。
     */
    private fun installAnrWatch() {
        val beat = AtomicLong(SystemClock.uptimeMillis())
        val handler = Handler(Looper.getMainLooper())
        val tick = object : Runnable {
            override fun run() {
                beat.set(SystemClock.uptimeMillis())
                handler.postDelayed(this, 250)
            }
        }
        handler.post(tick)

        thread(isDaemon = true, name = "anr-watch") {
            while (true) {
                try {
                    Thread.sleep(2000)
                    val gap = SystemClock.uptimeMillis() - beat.get()
                    if (gap > 6000) {
                        beat.set(SystemClock.uptimeMillis())
                        runCatching {
                            val stack = Looper.getMainLooper().thread.stackTrace
                                .joinToString("\n") { "\tat $it" }
                            publish("monet-anr.txt", "=== ${stamp()}  主线程停滞 ${gap}ms\n$stack\n")
                        }
                    }
                } catch (_: InterruptedException) {
                    return@thread
                }
            }
        }
    }
}

/**
 * 最近发生过的界面事件（只记关键节点，不记歌词/文件路径）。
 *
 * ColorOS 上进程被系统收掉时不一定能留下 Java 崩溃记录，
 * 这份小文件能说明死亡前一刻在做什么：翻页、按切歌键、退到后台。
 */
object MonetTrace {
    @Volatile
    private var file: File? = null

    fun init(context: Context) {
        file = File(context.getExternalFilesDir(null) ?: context.filesDir, "monet-trace.txt")
    }

    @Synchronized
    fun log(event: String) {
        val f = file ?: return
        runCatching {
            f.parentFile?.mkdirs()
            if (f.length() > 64_000L) {
                val tail = f.readText().takeLast(32_000)
                f.writeText(tail)
            }
            val stamp = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.CHINA).format(Date())
            f.appendText("$stamp  $event\n")
        }
    }

    fun dump(): String = runCatching {
        val f = file ?: return ""
        if (f.exists()) f.readText().takeLast(6000) else ""
    }.getOrDefault("")
}
