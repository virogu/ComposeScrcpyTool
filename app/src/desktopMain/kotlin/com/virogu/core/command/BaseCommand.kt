/*
 * Copyright 2022-2026 Virogu
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */

package com.virogu.core.command

import com.virogu.core.Common
import com.virogu.core.config.ConfigStores
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * 带退出码的命令执行结果。
 * [exitCode] 为宿主进程（adb/hdc 客户端）的退出码；设备端 shell 命令的真实退出码
 * 由 [DeviceShell] 的标记机制获取（Android 5/6 的 adb shell 不回传退出码）。
 */
data class ShellResult(
    val exitCode: Int,
    val output: String,
)

/**
 * @author Virogu
 * @since 2024-03-27 下午 5:00
 **/
open class BaseCommand(val configStores: ConfigStores) {

    protected open val workDir: File? = null
    private val processMap = HashMap<Long, Process>()
    protected var active = true
        private set
    private val mutex = Mutex()

    private val tmpDir by lazy {
        Common.projectTmpDir
    }

    @OptIn(ExperimentalUuidApi::class)
    private val defaultRedirectFile: File
        get() {
            val random = Uuid.random().toString()
            return File(tmpDir, "${System.currentTimeMillis()}_${random}")
        }

    open suspend fun exec(
        vararg command: String,
        workDir: File? = this.workDir,
        redirectFile: File? = null,
        env: Map<String, String>? = null,
        showLog: Boolean = false,
        consoleLog: Boolean = Common.isDebug,
        timeout: Long = 5L,
        inputCharset: Charset = Charsets.UTF_8,
        outCharset: Charset = Charsets.UTF_8
    ): Result<String> = mutex.withLock {
        val redirect = redirectFile ?: defaultRedirectFile
        val autoDeleteRedirect = redirectFile == null
        withContext(Dispatchers.IO) {
            var process: Process? = null
            try {
                if (command.isEmpty()) {
                    return@withContext Result.failure(IllegalArgumentException("command is empty!"))
                }
                val cmdString = command.joinToString(" ")
                // 将执行结果重定向到一个临时文件，执行结束后读取这个文件的内容，再把文件删除
                // 因为执行hdc命令时，inputStream read时总是会卡死
                // 这样操作虽然仍无法避免hdc inputStream卡死，但是卡死时不会影响正常运行，只是这个临时文件被hdc进程锁死无法删除
                // 程序正常关闭时会kill掉hdc服务，从而释放相关被锁定的文件，下次程序启动会自动清空临时目录
                val commandEncoded = if (inputCharset.name() == Charsets.UTF_8.name()) {
                    command
                } else {
                    command.map {
                        String(it.toByteArray(Charsets.UTF_8), inputCharset)
                    }.toTypedArray()
                }
                if (showLog) {
                    logger.info { "\n${commandEncoded.contentToString()} wait" }
                } else if (consoleLog) {
                    logger.debug { "\n${commandEncoded.contentToString()} wait" }
                }
                process = ProcessBuilder(*commandEncoded).fixEnv(env, workDir, redirect).start()
                if (timeout <= 0) {
                    process.waitFor()
                } else {
                    if (!process.waitFor(timeout, TimeUnit.SECONDS)) {
                        logger.debug { "\n[${process.pid()}] [$cmdString] time out after ${timeout}s" }
                        throw CancellationException("time out after ${timeout}s")
                    }
                }
                val result = if (autoDeleteRedirect) {
                    redirect.readText(outCharset).trim()
                } else {
                    ""
                }
                if (showLog) {
                    val msg = "\n" + formatLog(cmdString, result)
                    logger.info { msg }
                } else if (consoleLog) {
                    val msg = "\n" + formatLog(cmdString, result)
                    logger.debug { msg }
                }
                return@withContext Result.success(result)
            } catch (e: Throwable) {
                if (e is CancellationException) {
                    logger.debug { "job canceled, pid: ${process?.pid()}" }
                    return@withContext Result.success("")
                }
                //e.printStackTrace()
                logger.error { "run error. $e" }
                return@withContext Result.failure(e)
            } finally {
                process?.destroyRecursively()
                redirect.takeIf {
                    autoDeleteRedirect && it.exists()
                }?.delete()
            }
        }
    }

    /**
     * 与 [exec] 相同的执行机制，但返回宿主进程退出码，且失败语义严格：
     * - 超时返回 failure，而不是伪装成空输出成功
     * - 任务取消时向上抛出 CancellationException，由调用方的协程正常终止
     * 文件管理等需要可靠成败判定的链路使用本方法；旧的 [exec] 保持原语义不动。
     */
    open suspend fun execWithExitCode(
        vararg command: String,
        workDir: File? = this.workDir,
        redirectFile: File? = null,
        env: Map<String, String>? = null,
        showLog: Boolean = false,
        consoleLog: Boolean = Common.isDebug,
        timeout: Long = 5L,
        inputCharset: Charset = Charsets.UTF_8,
        outCharset: Charset = Charsets.UTF_8
    ): Result<ShellResult> = mutex.withLock {
        val redirect = redirectFile ?: defaultRedirectFile
        val autoDeleteRedirect = redirectFile == null
        withContext(Dispatchers.IO) {
            var process: Process? = null
            try {
                if (command.isEmpty()) {
                    return@withContext Result.failure(IllegalArgumentException("command is empty!"))
                }
                val cmdString = command.joinToString(" ")
                val commandEncoded = if (inputCharset.name() == Charsets.UTF_8.name()) {
                    command
                } else {
                    command.map {
                        String(it.toByteArray(Charsets.UTF_8), inputCharset)
                    }.toTypedArray()
                }
                if (showLog) {
                    logger.info { "\n${commandEncoded.contentToString()} wait" }
                } else if (consoleLog) {
                    logger.debug { "\n${commandEncoded.contentToString()} wait" }
                }
                process = ProcessBuilder(*commandEncoded).fixEnv(env, workDir, redirect).start()
                if (timeout <= 0) {
                    process.waitFor()
                } else {
                    if (!process.waitFor(timeout, TimeUnit.SECONDS)) {
                        throw TimeoutException("time out after ${timeout}s")
                    }
                }
                val exitCode = process.exitValue()
                val result = if (autoDeleteRedirect) {
                    redirect.readText(outCharset).trim()
                } else {
                    ""
                }
                if (showLog) {
                    val msg = "\n" + formatLog(cmdString, result)
                    logger.info { msg }
                } else if (consoleLog) {
                    val msg = "\n" + formatLog(cmdString, result)
                    logger.debug { msg }
                }
                return@withContext Result.success(ShellResult(exitCode, result))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.error { "run error. $e" }
                return@withContext Result.failure(e)
            } finally {
                process?.destroyRecursively()
                redirect.takeIf {
                    autoDeleteRedirect && it.exists()
                }?.delete()
            }
        }
    }

    open suspend fun execAsync(
        scope: CoroutineScope,
        vararg command: String,
        workDir: File? = this.workDir,
        env: Map<String, String>? = null,
        inputCharset: Charset = Charsets.UTF_8,
        outCharset: Charset = Charsets.UTF_8,
        onReadLine: suspend (String) -> Unit,
    ): Process? = withContext(Dispatchers.IO) {
        var progress: Process? = null
        try {
            if (command.isEmpty()) {
                return@withContext null
            }
            val commandEncoded = if (inputCharset.name() == Charsets.UTF_8.name()) {
                command
            } else {
                command.map {
                    String(it.toByteArray(Charsets.UTF_8), inputCharset)
                }.toTypedArray()
            }
            val processBuilder = ProcessBuilder(*commandEncoded).fixEnv(env, workDir)
            progress = processBuilder.start()
            val cmdString = command.joinToString(" ")
            logger.debug { "\n[${cmdString}] start" }
            scope.launch {
                progress.inputReader(outCharset).use {
                    it.lineSequence().forEach { s ->
                        println(s)
                        if (!isActive) {
                            progress?.destroy()
                            return@launch
                        }
                        onReadLine(s)
                    }
                    logger.debug { "\n[${cmdString}] end" }
                }
            }
            return@withContext progress
        } catch (e: Throwable) {
            progress?.destroyRecursively()
            logger.warn { "执行失败, ${e.localizedMessage}" }
            e.printStackTrace()
            return@withContext null
        }
    }

    private fun ProcessBuilder.fixEnv(
        extraEnv: Map<String, String>? = null,
        workDir: File? = null,
        redirect: File? = null
    ): ProcessBuilder {
        directory(workDir)
        redirectErrorStream(true)
        if (redirect != null) {
            redirectOutput(redirect)
            redirectError(redirect)
        } else {
            redirectOutput(ProcessBuilder.Redirect.PIPE)
            redirectError(ProcessBuilder.Redirect.PIPE)
        }
        extraEnv?.also {
            val ev = environment()
            ev.putAll(it)
        }
        return this
    }

    private fun formatLog(cmd: String, result: String): String {
        return """ ------
        | > $cmd
        | $result
        | ------ """.trimMargin()
    }

    private fun Process.destroyRecursively() {
        descendants().forEach {
            //println("destroy child [${it.pid()}]")
            it.destroy()
        }
        //println("destroy [${pid()}]")
        destroy()
    }

    suspend fun destroy() {
        active = false
        withTimeout(2.seconds) {
            killServer()
        }
        synchronized(processMap) {
            processMap.forEach {
                it.value.destroyRecursively()
            }
            processMap.clear()
        }
    }

    open suspend fun startServer() {

    }

    open suspend fun killServer() {

    }

    companion object {
        private val logger = KotlinLogging.logger { }
    }
}