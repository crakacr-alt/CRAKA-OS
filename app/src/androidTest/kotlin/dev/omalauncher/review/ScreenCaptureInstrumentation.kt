package dev.omalauncher.review

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import java.io.File

class ScreenCaptureInstrumentation : Instrumentation() {
    private var args = Bundle()

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        args = arguments ?: Bundle()
        start()
    }

    override fun onStart() {
        val result = Bundle()
        try {
            val context = targetContext
            check(context.packageName == "io.craka.os.community.preview")
            check(args.getString("accept_test_device") == "yes") { "Use a fresh isolated test profile with no private data." }
            check(context.getSharedPreferences("craka-personal", 0).getString("profiles", "[]") == "[]") {
                "Saved server profiles exist. Use an isolated test installation."
            }
            val directory = File(context.cacheDir, "craka-screen-review")
            check(directory.isDirectory || directory.mkdirs())
            val manifest = mutableListOf("screen\tvisible_package\tfile\tstatus")
            val routes = linkedMapOf(
                "01_owl" to main(false),
                "02_cli" to main(true),
                "03_assistant" to assistant(false, false),
                "04_compact_activity" to assistant(true, false),
                "05_assistant_settings" to assistant(false, true),
                "06_ai" to tool("ai"),
                "07_servers" to tool("servers"),
                "08_ssh_empty" to tool("ssh"),
                "09_sftp_empty" to tool("sftp"),
                "10_monitor" to tool("server_monitor"),
                "11_network" to tool("network"),
                "12_git" to tool("git"),
                "13_infrastructure" to tool("infrastructure"),
                "14_aura" to tool("aura"),
                "15_setup" to tool("setup"),
                "16_workspace_pack" to tool("workspace_pack"),
                "17_diagnostics" to tool("system_readiness"),
                "18_workspace_settings" to tool("settings"),
            )
            for ((name, intent) in routes) {
                try {
                    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    SystemClock.sleep(2500)
                    val visible = uiAutomation.rootInActiveWindow?.packageName?.toString().orEmpty()
                    val bitmap = checkNotNull(uiAutomation.takeScreenshot())
                    val image = File(directory, "$name.png")
                    try {
                        image.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    } finally { bitmap.recycle() }
                    manifest += "$name\t$visible\t${image.name}\t" +
                        if (visible == context.packageName) "captured; visual review required" else "unexpected window; review required"
                } catch (_: Exception) {
                    manifest += "$name\t\t\tfailed"
                }
            }
            File(directory, "manifest.tsv").writeText(manifest.joinToString("\n") + "\n")
            result.putString("stream", "Captured route attempts: ${routes.size}. Read manifest.tsv; screenshots are not automatic acceptance.")
            finish(Activity.RESULT_OK, result)
        } catch (e: Exception) {
            result.putString("stream", e.message ?: "Screen capture failed.")
            finish(Activity.RESULT_CANCELED, result)
        }
    }

    private fun main(cli: Boolean): Intent = Intent("io.craka.os.SHOW_WORKSPACE")
        .setClassName(targetContext.packageName, "dev.omalauncher.MainActivity")
        .putExtra("craka.workspace.linux", cli)

    private fun assistant(compact: Boolean, settings: Boolean): Intent = Intent()
        .setClassName(targetContext.packageName, "dev.omalauncher.craka.AssistantActivity")
        .putExtra("craka.assistant.compact", compact)
        .putExtra("craka.assistant.session.settings", settings)

    private fun tool(route: String): Intent = Intent()
        .setClassName(targetContext.packageName, "dev.omalauncher.craka.CrakaActivity")
        .putExtra("craka.tool", route)
}
