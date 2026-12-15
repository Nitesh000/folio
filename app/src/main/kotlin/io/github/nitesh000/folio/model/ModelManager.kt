package io.github.nitesh000.folio.model

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import androidx.core.content.getSystemService
import io.github.nitesh000.folio.data.Settings
import io.github.nitesh000.folio.llama.LlamaEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** A model Folio can download. All defaults are Apache-2.0 licensed, so they are fine in a published app. */
data class ModelInfo(
    val file: String,
    val name: String,
    val description: String,
    val url: String,
    val sizeBytes: Long,
    val minRamGb: Int,
    val license: String,
)

sealed interface ModelState {
    data object Missing : ModelState

    data class Downloading(
        val progress: Float,
    ) : ModelState

    data object Ready : ModelState
}

/**
 * Finds, downloads and imports GGUF models. Models live in the app's own external files folder (no storage
 * permission needed, removed with the app) and are downloaded by the system DownloadManager, which resumes after
 * network drops and doesn't keep Folio running.
 */
class ModelManager(
    private val context: Context,
    private val settings: Settings,
) {
    val dir: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "models").apply { mkdirs() }
    private val downloads = context.getSystemService<DownloadManager>()!!
    private val prefs = context.getSharedPreferences("downloads", Context.MODE_PRIVATE)

    val catalog =
        listOf(
            ModelInfo(
                file = "Qwen3-4B-Instruct-2507-Q4_K_M.gguf",
                name = "Qwen3 4B Instruct",
                description = "Best quality. For phones with 8 GB of RAM or more.",
                url = "https://huggingface.co/unsloth/Qwen3-4B-Instruct-2507-GGUF/resolve/main/Qwen3-4B-Instruct-2507-Q4_K_M.gguf",
                sizeBytes = 2_500_000_000,
                minRamGb = 8,
                license = "Apache-2.0",
            ),
            ModelInfo(
                file = "Qwen3-1.7B-Q4_K_M.gguf",
                name = "Qwen3 1.7B",
                description = "Lighter and faster, less accurate. For phones with 4-6 GB of RAM.",
                url = "https://huggingface.co/unsloth/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf",
                sizeBytes = 1_110_000_000,
                minRamGb = 4,
                license = "Apache-2.0",
            ),
        )

    /** Total RAM in GB, rounded. */
    val deviceRamGb: Int by lazy {
        val info = ActivityManager.MemoryInfo()
        context.getSystemService<ActivityManager>()!!.getMemoryInfo(info)
        ((info.totalMem + 500_000_000) / 1_000_000_000).toInt()
    }

    val deviceSupported: Boolean get() = LlamaEngine.isSupported()

    fun installed(): List<File> = dir.listFiles { f -> f.name.endsWith(".gguf") }?.sortedBy { it.name }.orEmpty()

    fun selected(): File? =
        settings.app.value.modelFile
            ?.let { File(dir, it) }
            ?.takeIf { it.exists() }

    fun select(file: File?) = settings.updateApp { it.copy(modelFile = file?.name) }

    /** Recommended model for this phone's memory. */
    fun recommended(): ModelInfo = catalog.firstOrNull { deviceRamGb >= it.minRamGb } ?: catalog.last()

    fun state(model: ModelInfo): ModelState {
        if (File(dir, model.file).exists()) return ModelState.Ready
        val id = prefs.getLong(model.file, -1)
        if (id < 0) return ModelState.Missing
        downloads.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (!c.moveToFirst()) return ModelState.Missing
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)).takeIf { it > 0 } ?: model.sizeBytes
            return when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    finishDownload(model)
                }

                DownloadManager.STATUS_FAILED -> {
                    prefs.edit().remove(model.file).apply()
                    ModelState.Missing
                }

                else -> {
                    ModelState.Downloading(done.toFloat() / total)
                }
            }
        }
    }

    private fun finishDownload(model: ModelInfo): ModelState {
        val part = File(dir, model.file + ".part")
        if (part.exists()) part.renameTo(File(dir, model.file))
        prefs.edit().remove(model.file).apply()
        if (selected() == null) select(File(dir, model.file))
        return if (File(dir, model.file).exists()) ModelState.Ready else ModelState.Missing
    }

    fun download(model: ModelInfo) {
        val request =
            DownloadManager
                .Request(Uri.parse(model.url))
                .setTitle("Folio: ${model.name}")
                .setDescription("AI model for Codex (${model.sizeBytes / 1_000_000} MB)")
                .setDestinationUri(Uri.fromFile(File(dir, model.file + ".part")))
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setAllowedOverMetered(false)
                .setRequiresCharging(false)
        prefs.edit().putLong(model.file, downloads.enqueue(request)).apply()
    }

    fun cancel(model: ModelInfo) {
        val id = prefs.getLong(model.file, -1)
        if (id >= 0) downloads.remove(id)
        prefs.edit().remove(model.file).apply()
        File(dir, model.file + ".part").delete()
    }

    fun delete(file: File) {
        if (selected()?.name == file.name) select(null)
        file.delete()
    }

    /** Copies a .gguf file the user picked into the models folder. */
    suspend fun import(uri: Uri): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val name =
                    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                        val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (i >= 0 && c.moveToFirst()) c.getString(i) else null
                    } ?: "imported.gguf"
                require(name.endsWith(".gguf", ignoreCase = true)) { "Choose a .gguf model file" }
                val target = File(dir, name)
                context.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it, 1 shl 20) } }
                if (selected() == null) select(target)
                target
            }
        }
}
