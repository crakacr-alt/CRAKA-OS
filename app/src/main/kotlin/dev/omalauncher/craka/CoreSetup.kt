package dev.omalauncher.craka

import android.content.Context
import dev.omalauncher.Runtime
import dev.omalauncher.linux.LinuxState
import dev.omalauncher.linux.Proot
import dev.omalauncher.upgrade.writeAtomically
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private val engineInstall = Mutex()

internal fun coreEngineReady(proot: Proot): Boolean = runCatching {
    File(modelDir(proot), "$CORE_ENGINE_DIR/llama-server").let { it.isFile && it.canExecute() }
}.getOrDefault(false)

internal suspend fun installCoreEngine(context: Context, proot: Proot) = engineInstall.withLock {
    withContext(Dispatchers.IO) {
        if (coreEngineReady(proot)) return@withContext
        val path = File(modelDir(proot), "install-local-model.sh")
        val bytes = context.assets.open("craka/install-local-model.sh").use { it.readBoundedBytes(64_000) }
        writeAtomically(path, bytes)
        val process = proot.process("bash /root/$CORE_MODEL_HOME/install-local-model.sh --engine-only").start()
        val captured = ArrayDeque<String>(10)
        try {
            coroutineScope {
                val reader = launch(Dispatchers.IO) {
                    process.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach {
                            if (captured.size == 10) captured.removeFirst()
                            captured.addLast(it.take(160))
                        }
                    }
                }
                try {
                    withTimeout(12 * 60_000L) { while (process.isAlive) delay(150) }
                    reader.join()
                } finally {
                    if (process.isAlive) process.destroyForcibly()
                }
            }
            check(process.exitValue() == 0 && coreEngineReady(proot)) {
                "llama.cpp setup failed. " + captured.takeLast(3).joinToString(" ")
            }
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }
}

internal suspend fun ensureCoreArch(runtime: Runtime) {
    if (!runtime.linuxRunning) {
        when {
            runtime.linuxStopped -> runtime.startLinux()
            runtime.bootstrap.state.value == LinuxState.NotInstalled -> runtime.installLinux(emptyList())
            runtime.bootstrap.state.value is LinuxState.Failed -> runtime.retryLinux()
        }
        withTimeout(18 * 60_000L) {
            delay(600)
            val state = runtime.bootstrap.state.first { it == LinuxState.Installed || it is LinuxState.Failed }
            if (state is LinuxState.Failed) error(state.message)
            while (!runtime.linuxRunning) delay(100)
        }
    }
}
