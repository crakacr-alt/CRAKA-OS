package io.craka.os.vision

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Capabilities
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.function.BooleanSupplier

class LocalQuestion {
    private val cancelled = AtomicBoolean()

    fun cancel() { cancelled.set(true) }

    fun isCancelled(): Boolean = cancelled.get()

    fun answer(
        modelPath: String,
        jpeg: ByteArray,
        prompt: String,
        instruction: String,
        stillSafe: BooleanSupplier,
    ): String {
        require(jpeg.isNotEmpty() && jpeg.size <= QuestionPolicy.MAX_JPEG)
        check(ModelAccess.LOCK.tryLock()) { "Local model is busy." }
        try {
            if (cancelled.get() || !stillSafe.asBoolean) throw CancellationException()
            require(supportsVision(modelPath)) { "This model lacks a vision modality." }
            Engine.setNativeMinLogSeverity(LogSeverity.ERROR)
            val config = EngineConfig(
                modelPath = modelPath,
                backend = Backend.CPU(),
                visionBackend = Backend.GPU(),
                maxNumTokens = 4096,
                maxNumImages = 1,
                cacheDir = ":nocache",
            )
            Engine(config).use { engine ->
                engine.initialize()
                if (cancelled.get() || !stillSafe.asBoolean) throw CancellationException()
                val conversationConfig = ConversationConfig(
                    systemInstruction = Contents.of(instruction),
                    automaticToolCalling = false,
                    maxOutputToken = 256,
                )
                engine.createConversation(conversationConfig).use { conversation ->
                    val done = CountDownLatch(1)
                    val error = AtomicReference<Throwable?>()
                    val response = StringBuilder()
                    val outputLimit = 12_000
                    val callback = object : MessageCallback {
                        override fun onMessage(message: Message) {
                            if (cancelled.get()) return
                            val text = visibleMessageText(message)
                            synchronized(response) {
                                if (response.length < outputLimit) {
                                    response.append(text.take(outputLimit - response.length))
                                }
                            }
                        }
                        override fun onDone() { done.countDown() }
                        override fun onError(throwable: Throwable) {
                            error.set(throwable)
                            done.countDown()
                        }
                    }
                    if (cancelled.get() || !stillSafe.asBoolean) throw CancellationException()
                    conversation.sendMessageAsync(
                        Contents.of(Content.ImageBytes(jpeg), Content.Text(prompt)),
                        callback,
                        maxOutputToken = 256,
                    )
                    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(180)
                    while (!done.await(250, TimeUnit.MILLISECONDS)) {
                        if (cancelled.get() || !stillSafe.asBoolean || System.nanoTime() >= deadline) {
                            cancelled.set(true)
                            conversation.cancelProcess()
                            done.await(20, TimeUnit.SECONDS)
                            throw CancellationException()
                        }
                    }
                    if (cancelled.get() || !stillSafe.asBoolean) throw CancellationException()
                    error.get()?.let { throw IllegalStateException("Local visual inference failed.", it) }
                    val text = synchronized(response) { response.toString().trim() }
                    check(text.isNotEmpty()) { "Local model returned no visible text." }
                    return text
                }
            }
        } finally {
            ModelAccess.LOCK.unlock()
        }
    }

    companion object {
        @JvmStatic
        fun supportsVision(modelPath: String): Boolean =
            Capabilities(modelPath).use { it.inputModalities().let { modality -> modality.text && modality.vision } }
    }
}

fun visibleMessageText(message: Message): String =
    message.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
