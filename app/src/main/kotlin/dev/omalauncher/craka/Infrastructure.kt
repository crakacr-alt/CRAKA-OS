package dev.omalauncher.craka

import com.jcraft.jsch.ChannelExec
import dev.omalauncher.R
import dev.omalauncher.linux.shellQuote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.OutputStream

internal enum class InfrastructureKind(val title: Int) {
    Docker(R.string.craka_auto_containers),
    Vm(R.string.craka_auto_vms),
}

internal enum class ContainerTemplate(val key: String, val label: String, val image: String) {
    Web("nginx", "NGINX", "nginx:stable-alpine"),
    Python("python", "Python 3", "python:3.13-slim"),
    Node("node", "Node.js", "node:22-bookworm-slim"),
}

internal data class InfraDraft(
    val name: String = "",
    val template: ContainerTemplate = ContainerTemplate.Web,
    val iso: String = "",
    val memory: String = "2048",
    val cpu: String = "2",
    val disk: String = "20",
)

private val resourceName = Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,62}")
private val isoFile = Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,110}\\.iso", RegexOption.IGNORE_CASE)

internal data class InfraResource(val name: String, val status: String)
internal data class InfraExecution(val code: Int, val output: String)

internal fun infrastructureList(kind: InfrastructureKind): List<String> = when (kind) {
    InfrastructureKind.Docker -> listOf("docker", "ps", "-a", "--format", "{{.Names}}\t{{.Status}}")
    InfrastructureKind.Vm -> listOf("virsh", "-c", "qemu:///system", "list", "--all", "--name")
}

internal fun parseInfrastructureResources(kind: InfrastructureKind, text: String): List<InfraResource> =
    text.lineSequence().mapNotNull { line ->
        val name = line.substringBefore('\t').trim()
        if (!resourceName.matches(name)) null
        else InfraResource(name, if (kind == InfrastructureKind.Docker) line.substringAfter('\t', "").trim() else "")
    }.distinctBy { it.name }.take(100).toList()

internal fun infrastructurePower(kind: InfrastructureKind, name: String, start: Boolean): List<String> {
    require(resourceName.matches(name))
    return when (kind) {
        InfrastructureKind.Docker -> listOf("docker", if (start) "start" else "stop", "--", name)
        InfrastructureKind.Vm -> listOf("virsh", "-c", "qemu:///system", if (start) "start" else "shutdown", "--domain", name)
    }
}

internal fun infrastructureCreate(kind: InfrastructureKind, data: InfraDraft): List<String> {
    val name = data.name.trim()
    require(resourceName.matches(name))
    if (kind == InfrastructureKind.Docker) {
        val template = data.template
        return listOf(
            "docker", "run", "-d", "--name", name, "--cap-drop=ALL",
            "--security-opt=no-new-privileges", "--pids-limit=128", "--memory=512m",
            "--read-only", "--tmpfs", "/tmp:rw,noexec,nosuid,size=64m",
        ) + when (template) {
            ContainerTemplate.Web -> listOf("--tmpfs", "/var/cache/nginx:rw,nosuid,size=64m",
                "--tmpfs", "/var/run:rw,nosuid,size=16m", "--cap-add=NET_BIND_SERVICE", "--cap-add=CHOWN",
                "--cap-add=SETUID", "--cap-add=SETGID", "--cap-add=DAC_OVERRIDE", template.image)
            ContainerTemplate.Node, ContainerTemplate.Python -> listOf(template.image, "sleep", "infinity")
        }
    }
    val iso = data.iso.trim()
    require(isoFile.matches(iso))
    val ram = data.memory.toIntOrNull()?.takeIf { it in 512..32768 } ?: throw IllegalArgumentException()
    val cores = data.cpu.toIntOrNull()?.takeIf { it in 1..16 } ?: throw IllegalArgumentException()
    val space = data.disk.toIntOrNull()?.takeIf { it in 4..512 } ?: throw IllegalArgumentException()
    return listOf(
        "virt-install", "--connect", "qemu:///system", "--name", name, "--memory", ram.toString(),
        "--vcpus", cores.toString(), "--disk", "pool=default,size=" + space + ",format=qcow2",
        "--cdrom", "/var/lib/libvirt/images/" + iso, "--osinfo", "detect=on,require=off",
        "--network", "network=default", "--graphics", "vnc,listen=127.0.0.1", "--noautoconsole", "--wait", "0",
    )
}

internal fun infrastructurePlanInstruction(kind: InfrastructureKind): String = when (kind) {
    InfrastructureKind.Docker -> "Output one JSON object with exactly name and template. Use template nginx, python, or node. Name must be ASCII alphanumeric, dash, or underscore. This is a development container. Do not output commands."
    InfrastructureKind.Vm -> "Output one JSON object with exactly name, iso, memory, cpu, disk. Use only an ISO filename already provided by the user. Memory is MiB from 512 to 32768, cpu 1 to 16, disk GiB from 4 to 512. Name must be ASCII alphanumeric, dash or underscore. Do not output commands."
}

internal fun parseInfrastructurePlan(kind: InfrastructureKind, answer: String): InfraDraft {
    val source = answer.trim().removePrefix("```json").removeSuffix("```").trim()
    val token = JSONTokener(source)
    val raw = token.nextValue() as JSONObject
    require(token.nextClean() == 0.toChar())
    val expected = if (kind == InfrastructureKind.Docker) setOf("name", "template") else setOf("name", "iso", "memory", "cpu", "disk")
    require(raw.keys().asSequence().toSet() == expected)
    val draft = if (kind == InfrastructureKind.Docker) {
        InfraDraft(raw.getString("name"), ContainerTemplate.entries.single { it.key == raw.getString("template") })
    } else {
        InfraDraft(
            name = raw.getString("name"), iso = raw.getString("iso"), memory = raw.get("memory").toString(),
            cpu = raw.get("cpu").toString(), disk = raw.get("disk").toString(),
        )
    }
    infrastructureCreate(kind, draft)
    return draft
}

internal fun infrastructureCommand(arguments: List<String>): String = arguments.joinToString(" ", transform = ::shellQuote)

internal suspend fun runInfrastructure(
    profile: ServerProfile,
    secret: ServerSecret,
    args: List<String>,
): InfraExecution = withContext(Dispatchers.IO) {
    withTimeout(300_000) {
        val session = connectSsh(profile, secret)
        try {
            val channel = session.openChannel("exec") as ChannelExec
            val output = LimitedSshOutput()
            try {
                channel.setCommand(infrastructureCommand(args))
                channel.setOutputStream(output, true)
                channel.setErrStream(output, true)
                channel.connect(10_000)
                while (!channel.isClosed) delay(100)
                InfraExecution(channel.exitStatus, output.text())
            } finally {
                channel.disconnect()
            }
        } finally {
            session.disconnect()
        }
    }
}

private class LimitedSshOutput : OutputStream() {
    private val data = ByteArrayOutputStream()
    private val limit = 64 * 1024

    @Synchronized
    override fun write(value: Int) {
        if (data.size() < limit) data.write(value)
    }

    @Synchronized
    override fun write(buffer: ByteArray, offset: Int, count: Int) {
        data.write(buffer, offset, minOf(count, limit - data.size()))
    }

    @Synchronized
    fun text(): String = data.toByteArray().decodeToString().filter { it in listOf('\n', '\r', '\t') || !it.isISOControl() }
}
