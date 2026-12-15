package io.github.nitesh000.folio.llama

/** Called from native code as each answer of [LlamaNative.completeMany] finishes. */
internal fun interface ResultListener {
    fun onResult(
        index: Int,
        text: ByteArray,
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
