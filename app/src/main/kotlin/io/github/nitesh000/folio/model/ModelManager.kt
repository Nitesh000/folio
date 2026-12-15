package io.github.nitesh000.folio.model

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import androidx.core.content.getSystemService
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import io.github.nitesh000.folio.data.Settings
import io.github.nitesh000.folio.llama.LlamaEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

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

    /** Waiting for a network that's allowed (Wi-Fi only by default) or for a retry. */
    data object Waiting : ModelState

    data class Downloading(
        val done: Long,
        val total: Long,
        val bytesPerSecond: Long,
    ) : ModelState {
        val progress: Float get() = if (total > 0) done.toFloat() / total else 0f
    }

    data object Ready : ModelState

    data object Failed : ModelState
}

/**
 * Finds, downloads and imports GGUF models. Models live in the app's own external files folder (no storage
 * permission needed, removed with the app). Downloads run in a foreground worker over several connections
 * ([ParallelDownload]) and resume after network drops.
 */
class ModelManager(
    private val context: Context,
    private val settings: Settings,
) {
    val dir: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "models").apply { mkdirs() }
    private val work by lazy { WorkManager.getInstance(context) }
    private val changed = MutableStateFlow(0)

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

    /** Whether the CPU can run the model. Cheap; doesn't load the native library. */
    val deviceSupported: Boolean get() = LlamaEngine.cpuSupported()

    fun installed(): List<File> = dir.listFiles { f -> f.name.endsWith(".gguf") }?.sortedBy { it.name }.orEmpty()

    fun selected(): File? =
        settings.app.value.modelFile
            ?.let { File(dir, it) }
            ?.takeIf { it.exists() }

    fun select(file: File?) {
        settings.updateApp { it.copy(modelFile = file?.name) }
        changed.update { it + 1 }
    }

    /** Recommended model for this phone's memory. */
    fun recommended(): ModelInfo = catalog.firstOrNull { deviceRamGb >= it.minRamGb } ?: catalog.last()

    /** Live state of every catalog model, from the download workers and the models folder. Off the main thread. */
    val states: Flow<Map<String, ModelState>> by lazy {
        val perModel =
            catalog.map { m ->
                var lastDone = 0L
                var lastAt = 0L
                var speed = 0L
                combine(work.getWorkInfosForUniqueWorkFlow(workName(m)), changed) { infos, _ ->
                    val info = infos.firstOrNull { !it.state.isFinished } ?: infos.firstOrNull()
                    when {
                        File(dir, m.file).exists() -> {
                            ModelState.Ready
                        }

                        info == null -> {
                            ModelState.Missing
                        }

                        info.state == WorkInfo.State.RUNNING -> {
                            val done = info.progress.getLong(ModelDownloadWorker.DONE, 0)
                            val total = info.progress.getLong(ModelDownloadWorker.TOTAL, m.sizeBytes)
                            val now = System.currentTimeMillis()
                            if (lastAt > 0 && now > lastAt && done >= lastDone) {
                                val instant = (done - lastDone) * 1000 / (now - lastAt)
                                speed = if (speed == 0L) instant else (speed * 3 + instant) / 4
                            }
                            lastDone = done
                            lastAt = now
                            ModelState.Downloading(done, total, speed)
                        }

                        info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.BLOCKED -> {
                            ModelState.Waiting
                        }

                        info.state == WorkInfo.State.FAILED -> {
                            ModelState.Failed
                        }

                        else -> {
                            ModelState.Missing
                        }
                    }
                }
            }
        combine(perModel) { arr -> catalog.map { it.file }.zip(arr).toMap() }.flowOn(Dispatchers.IO)
    }

    /** Starts (or resumes) a download. Wi-Fi only unless [mobileData]. */
    fun download(
        model: ModelInfo,
        mobileData: Boolean = false,
    ) {
        val request =
            OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .setInputData(workDataOf(ModelDownloadWorker.FILE to model.file))
                .setConstraints(
                    Constraints
                        .Builder()
                        .setRequiredNetworkType(if (mobileData) NetworkType.CONNECTED else NetworkType.UNMETERED)
                        .setRequiresStorageNotLow(true)
                        .build(),
                ).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .addTag("model-download")
                .build()
        work.enqueueUniqueWork(workName(model), ExistingWorkPolicy.REPLACE, request)
    }

    suspend fun cancel(model: ModelInfo) {
        work.cancelUniqueWork(workName(model))
        withContext(Dispatchers.IO) {
            File(dir, model.file + ".part").delete()
            File(dir, model.file + ".part.plan").delete()
        }
        changed.update { it + 1 }
    }

    /** Called by the worker when all bytes are in. */
    internal fun finish(
        model: ModelInfo,
        part: File,
    ) {
        val target = File(dir, model.file)
        check(part.renameTo(target)) { "Couldn't move the downloaded model into place" }
        if (selected() == null) select(target)
        changed.update { it + 1 }
    }

    suspend fun delete(file: File) {
        if (selected()?.name == file.name) select(null)
        withContext(Dispatchers.IO) { file.delete() }
        changed.update { it + 1 }
    }

    private fun workName(model: ModelInfo) = "model-${model.file}"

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
                changed.update { it + 1 }
                target
            }
        }
}
