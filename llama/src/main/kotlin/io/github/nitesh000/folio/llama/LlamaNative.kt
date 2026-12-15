package io.github.nitesh000.folio.llama

/** Raw JNI bindings. Use [LlamaEngine] instead. */
internal object LlamaNative {
    @JvmStatic external fun load(
        path: String,
        contextTokens: Int,
        threads: Int,
    ): Long

    @JvmStatic external fun complete(
        handle: Long,
        system: String?,
        user: String,
        maxTokens: Int,
        temperature: Float,
        grammar: String?,
    ): ByteArray

    @JvmStatic external fun cancel(handle: Long)

    @JvmStatic external fun free(handle: Long)
}
