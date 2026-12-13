package com.fluidisland.app.shizuku

import android.content.Context
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Lives in the privileged Shizuku process. The status bar is hidden with `cmd statusbar send-disable-flag`
 * (the same thing `adb shell` can do) and always restored with `send-disable-flag none`.
 *
 * Fail-safes inside this process: a JVM shutdown hook, and destroy() which Shizuku calls when the app process dies.
 */
class StatusBarUserService() : IStatusBarService.Stub() {

    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context) : this()

    @Volatile private var hidden = false
    private var shell: Process? = null
    private var shellOut: OutputStream? = null

    init {
        try {
            Runtime.getRuntime().addShutdownHook(Thread { restoreBlocking() })
        } catch (e: Throwable) {
            // already shutting down
        }
    }

    override fun destroy() {
        restoreBlocking()
        try {
            shell?.destroy()
        } catch (e: Throwable) {
            // ignore
        }
        exitProcess(0)
    }

    override fun hideStatusBar(hideClock: Boolean, hideIcons: Boolean) {
        val flags = ArrayList<String>()
        if (hideClock) flags.add("clock")
        if (hideIcons) {
            flags.add("system-icons")
            flags.add("notification-icons")
        }
        if (flags.isEmpty()) return
        hidden = true
        send("cmd statusbar send-disable-flag " + flags.joinToString(" "))
    }

    override fun restoreStatusBar() {
        hidden = false
        send("cmd statusbar send-disable-flag none")
    }

    override fun isHidden(): Boolean = hidden

    override fun exec(command: String?): String {
        if (command.isNullOrBlank()) return ""
        return try {
            val p = ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
            val text = p.inputStream.bufferedReader().use { it.readText() }
            p.waitFor(4, TimeUnit.SECONDS)
            text
        } catch (t: Throwable) {
            "error: " + t.message
        }
    }

    /** Persistent `sh` so the command is dispatched without paying for a new process on every morph. */
    @Synchronized
    private fun send(cmd: String) {
        try {
            var p = shell
            if (p == null || !p.isAlive) {
                p = ProcessBuilder("sh").redirectErrorStream(true).start()
                shell = p
                shellOut = p.outputStream
                val input = p.inputStream
                Thread {
                    try {
                        val buf = ByteArray(1024)
                        while (input.read(buf) >= 0) {
                            // drain so the pipe never fills up
                        }
                    } catch (e: Throwable) {
                        // process ended
                    }
                }.apply { isDaemon = true }.start()
            }
            val out = shellOut ?: return
            out.write((cmd + "\n").toByteArray())
            out.flush()
        } catch (t: Throwable) {
            shell = null
            shellOut = null
        }
    }

    /** Synchronous restore used on the way out (shutdown hook / destroy). */
    private fun restoreBlocking() {
        if (!hidden) return
        try {
            val p = ProcessBuilder("sh", "-c", "cmd statusbar send-disable-flag none").redirectErrorStream(true).start()
            p.waitFor(2, TimeUnit.SECONDS)
            hidden = false
        } catch (t: Throwable) {
            // nothing else we can do from here
        }
    }
}
