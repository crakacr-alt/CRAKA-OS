package dev.omalauncher.craka

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import dev.omalauncher.R

internal fun openCrakaVision(context: Context) {
    val intent = Intent().setClassName("io.craka.os.vision", "io.craka.os.vision.VisionActivity")
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.craka_vision_install, Toast.LENGTH_LONG).show()
    } catch (_: SecurityException) {
        Toast.makeText(context, R.string.craka_vision_install, Toast.LENGTH_LONG).show()
    }
}
