package com.originhooks.app.data

import com.topjohnwu.superuser.Shell
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Centralized root shell wrapper powered by topjohnwu/libsu.
 * Reuses a persistent root shell session across Diagnostics, Font Manager, Bypass Charge,
 * and TempRoot Extras instead of spawning a new `su` process for every command.
 */
object RootShellHelper {

    data class ExecResult(
        val exitCode: Int,
        val output: String,
        val timedOut: Boolean = false,
    ) {
        val isSuccess: Boolean get() = !timedOut && exitCode == 0
    }

    private const val DEFAULT_TIMEOUT_SEC = 30L
    private const val DEFAULT_MAX_CHARS = 220_000

    private val directExecutor = Executor { runnable -> runnable.run() }

    @Volatile
    private var initialized = false

    fun init() {
        if (initialized) return
        initialized = true
        try {
            Shell.enableVerboseLogging = false
            Shell.setDefaultBuilder(
                Shell.Builder.create()
                    .setTimeout(15),
            )
        } catch (_: Throwable) {
            // Best-effort builder setup; falls back to libsu defaults if already initialized.
        }
    }

    /**
     * Executes a multi-line shell script inside a subshell on the shared root shell so that
     * `exit $RC` or local variables inside the script never terminate or pollute the shared shell.
     */
    fun execScript(
        script: String,
        timeoutSec: Long = DEFAULT_TIMEOUT_SEC,
        maxChars: Int = DEFAULT_MAX_CHARS,
    ): ExecResult {
        init()
        return runCatching {
            val out = Collections.synchronizedList(ArrayList<String>())
            val latch = CountDownLatch(1)
            val exitCode = AtomicInteger(-1)
            Shell.cmd("(\n$script\n)")
                .to(out, out)
                .submit(directExecutor) { result ->
                    exitCode.set(result.code)
                    latch.countDown()
                }
            val finished = latch.await(timeoutSec, TimeUnit.SECONDS)
            val sb = StringBuilder()
            synchronized(out) {
                for (line in out) {
                    if (sb.length >= maxChars) break
                    if (sb.isNotEmpty()) sb.append('\n')
                    sb.append(line)
                }
            }
            ExecResult(
                exitCode = if (finished) exitCode.get() else -1,
                output = sb.toString(),
                timedOut = !finished,
            )
        }.getOrElse { err ->
            ExecResult(exitCode = -1, output = err.message ?: "su error")
        }
    }

    /**
     * Executes one or more simple commands sequentially on the shared root shell.
     */
    fun execCommands(
        vararg commands: String,
        timeoutSec: Long = DEFAULT_TIMEOUT_SEC,
    ): ExecResult {
        if (commands.isEmpty()) return ExecResult(exitCode = 0, output = "")
        init()
        return runCatching {
            val out = Collections.synchronizedList(ArrayList<String>())
            val latch = CountDownLatch(1)
            val exitCode = AtomicInteger(-1)
            Shell.cmd(*commands)
                .to(out, out)
                .submit(directExecutor) { result ->
                    exitCode.set(result.code)
                    latch.countDown()
                }
            val finished = latch.await(timeoutSec, TimeUnit.SECONDS)
            val text = synchronized(out) { out.joinToString("\n") }
            ExecResult(
                exitCode = if (finished) exitCode.get() else -1,
                output = text,
                timedOut = !finished,
            )
        }.getOrElse { err ->
            ExecResult(exitCode = -1, output = err.message ?: "su error")
        }
    }
}
