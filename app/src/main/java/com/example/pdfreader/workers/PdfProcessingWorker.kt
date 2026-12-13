package com.example.pdfreader.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.pdfreader.pdf.processing.PdfManipulationEngine
import com.example.pdfreader.utils.AppLogger
import java.io.File
import java.util.UUID

/**
 * WorkManager background worker for heavy PDF processing tasks (compress, merge)
 * so large document operations survive configuration changes and stay off the main thread.
 */
class PdfProcessingWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val op = inputData.getString(KEY_OPERATION) ?: return Result.failure()
        val engine = PdfManipulationEngine()

        return try {
            setProgress(workDataOf(KEY_PROGRESS to 15))
            when (op) {
                OP_COMPRESS -> {
                    val srcPath = inputData.getString(KEY_SOURCE_PATH) ?: return Result.failure()
                    val dstPath = inputData.getString(KEY_DEST_PATH) ?: return Result.failure()
                    val quality = inputData.getFloat(KEY_QUALITY, 0.55f)
                    val res = engine.compressPdf(File(srcPath), File(dstPath), jpegQuality = quality)
                    res.fold(
                        onSuccess = { stats ->
                            setProgress(workDataOf(KEY_PROGRESS to 100))
                            Result.success(
                                workDataOf(
                                    KEY_DEST_PATH to stats.outputFile.absolutePath,
                                    KEY_SAVED_PERCENT to stats.savedPercent
                                )
                            )
                        },
                        onFailure = { err ->
                            AppLogger.e("PdfProcessingWorker", "Compress worker failed", err)
                            Result.failure(workDataOf(KEY_ERROR to (err.message ?: "Compression failed")))
                        }
                    )
                }
                OP_MERGE -> {
                    val paths = inputData.getStringArray(KEY_SOURCE_PATHS)?.toList().orEmpty()
                    val dstPath = inputData.getString(KEY_DEST_PATH) ?: return Result.failure()
                    val res = engine.mergePdfs(paths.map { File(it) }, File(dstPath))
                    res.fold(
                        onSuccess = { outFile ->
                            setProgress(workDataOf(KEY_PROGRESS to 100))
                            Result.success(workDataOf(KEY_DEST_PATH to outFile.absolutePath))
                        },
                        onFailure = { err ->
                            AppLogger.e("PdfProcessingWorker", "Merge worker failed", err)
                            Result.failure(workDataOf(KEY_ERROR to (err.message ?: "Merge failed")))
                        }
                    )
                }
                else -> Result.failure(workDataOf(KEY_ERROR to "Unsupported worker operation"))
            }
        } catch (e: Throwable) {
            AppLogger.e("PdfProcessingWorker", "Unexpected worker crash", e)
            Result.failure(workDataOf(KEY_ERROR to (e.message ?: "Background job interrupted")))
        }
    }

    companion object {
        const val KEY_OPERATION = "operation"
        const val KEY_SOURCE_PATH = "source_path"
        const val KEY_SOURCE_PATHS = "source_paths"
        const val KEY_DEST_PATH = "dest_path"
        const val KEY_QUALITY = "quality"
        const val KEY_PROGRESS = "progress"
        const val KEY_SAVED_PERCENT = "saved_percent"
        const val KEY_ERROR = "error"

        const val OP_COMPRESS = "compress"
        const val OP_MERGE = "merge"

        fun enqueueCompress(context: Context, source: File, dest: File, quality: Float): UUID {
            val request = OneTimeWorkRequestBuilder<PdfProcessingWorker>()
                .setInputData(
                    Data.Builder()
                        .putString(KEY_OPERATION, OP_COMPRESS)
                        .putString(KEY_SOURCE_PATH, source.absolutePath)
                        .putString(KEY_DEST_PATH, dest.absolutePath)
                        .putFloat(KEY_QUALITY, quality)
                        .build()
                )
                .build()
            WorkManager.getInstance(context).enqueue(request)
            return request.id
        }
    }
}
