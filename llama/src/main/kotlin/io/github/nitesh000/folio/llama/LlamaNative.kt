package io.github.nitesh000.folio.llama

/** Called from native code during [LlamaNative.completeMany]. */
internal interface ResultListener {
    /** An answer is finished. */
    fun onResult(
        index: Int,
        text: ByteArray,
    )

    /** Prompt tokens read so far and in all, and answer tokens written so far, in this call. */
    fun onProgress(
        read: Int,
        toRead: Int,
        written: Int,
    )
}

/** Raw JNI bindings. Use [LlamaEngine] instead. */
internal object LlamaNative {
    @JvmStatic external fun load(
        path: String,
        contextTokens: Int,
        threads: Int,
        lanes: Int,
    ): Long

    @JvmStatic external fun completeMany(
        handle: Long,
        system: String?,
        users: Array<String>,
        maxTokens: Int,
        temperature: Float,
        grammar: String?,
        listener: ResultListener?,
    ): Array<ByteArray>

    @JvmStatic external fun cancel(handle: Long)

    @JvmStatic external fun free(handle: Long)
}
