package dev.omalauncher.craka

import android.app.Activity
import android.content.Intent
import android.os.Bundle

class AiTaskShareActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val draft = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.take(MAX_AGENT_TASK)
            if (!draft.isNullOrBlank()) CrakaActivity.open(this, CrakaActivity.AI, draft, reviewTask = true)
        }
        finish()
    }
}
