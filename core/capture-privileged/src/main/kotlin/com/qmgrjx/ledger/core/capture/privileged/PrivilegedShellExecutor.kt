package com.qmgrjx.ledger.core.capture.privileged

import android.content.Context
import android.content.pm.PackageManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

enum class PrivilegedMode(val displayNameZh: String) {
    AUTO("自动优选 (Shizuku > Root)"),
    SHIZUKU("仅 Shizuku"),
    ROOT("仅 Root (su)"),
}

enum class ShizukuStatus(val displayNameZh: String) {
    NOT_INSTALLED("未安装 Shizuku"),
    SERVICE_NOT_RUNNING("Shizuku 服务未启动"),
    PERMISSION_DENIED("已运行 · 待授权"),
    READY("Shizuku 已授权就绪"),
}

data class PrivilegedEnvironmentStatus(
    val shizukuStatus: ShizukuStatus = ShizukuStatus.SERVICE_NOT_RUNNING,
    val hasRoot: Boolean = false,
    val activeBackend: String = "未检测到高权限环境",
) {
    val isReady: Boolean get() = shizukuStatus == ShizukuStatus.READY || hasRoot
}

@Singleton
class PrivilegedShellExecutor @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    suspend fun probeEnvironment(preferredMode: PrivilegedMode = PrivilegedMode.AUTO): PrivilegedEnvironmentStatus =
        withContext(Dispatchers.IO) {
            val shizukuStatus = checkShizukuStatus()
            val hasRoot = checkRootAvailable()
            val active = when (preferredMode) {
                PrivilegedMode.SHIZUKU -> if (shizukuStatus == ShizukuStatus.READY) "Shizuku" else "Shizuku 未就绪"
                PrivilegedMode.ROOT -> if (hasRoot) "Root (su)" else "Root 不可用"
                PrivilegedMode.AUTO -> when {
                    shizukuStatus == ShizukuStatus.READY -> "Shizuku"
                    hasRoot -> "Root (su)"
                    else -> "未检测到高权限环境"
                }
            }
            PrivilegedEnvironmentStatus(
                shizukuStatus = shizukuStatus,
                hasRoot = hasRoot,
                activeBackend = active,
            )
        }

    fun checkShizukuStatus(): ShizukuStatus {
        val installed = runCatching {
            context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
            true
        }.getOrDefault(false)

        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            return if (installed) ShizukuStatus.SERVICE_NOT_RUNNING else ShizukuStatus.NOT_INSTALLED
        }
        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        return if (granted) ShizukuStatus.READY else ShizukuStatus.PERMISSION_DENIED
    }

    fun requestShizukuPermission(requestCode: Int = 4001): Boolean = runCatching {
        if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            Shizuku.requestPermission(requestCode)
            true
        } else {
            false
        }
    }.getOrDefault(false)

    suspend fun executeShell(
        command: String,
        preferredMode: PrivilegedMode = PrivilegedMode.AUTO,
    ): Result<String> = withContext(Dispatchers.IO) {
        val shizukuReady = checkShizukuStatus() == ShizukuStatus.READY
        val useShizuku = when (preferredMode) {
            PrivilegedMode.SHIZUKU -> true
            PrivilegedMode.ROOT -> false
            PrivilegedMode.AUTO -> shizukuReady
        }

        if (useShizuku) {
            if (!shizukuReady) return@withContext Result.failure(IllegalStateException("Shizuku 未运行或未授权"))
            return@withContext executeViaShizuku(command)
        }

        executeViaRoot(command)
    }

    private fun checkRootAvailable(): Boolean = runCatching {
        val process = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
        val finished = process.waitFor(2, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            return@runCatching false
        }
        val out = process.inputStream.bufferedReader().readText()
        process.exitValue() == 0 && out.contains("uid=0")
    }.getOrDefault(false)

    private fun executeViaRoot(command: String): Result<String> = runCatching {
        val process = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        val finished = process.waitFor(8, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            error("Root 命令执行超时")
        }
        if (process.exitValue() != 0) error("Root 命令退出码 ${process.exitValue()}: ${output.take(160)}")
        output
    }

    private fun executeViaShizuku(command: String): Result<String> = runCatching {
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        ).apply { isAccessible = true }
        val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
        val output = process.inputStream.bufferedReader().use { it.readText() }
        val finished = process.waitFor(8, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            error("Shizuku 命令执行超时")
        }
        output
    }
}
