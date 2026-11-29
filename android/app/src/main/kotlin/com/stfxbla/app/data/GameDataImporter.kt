package com.stfxbla.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

data class ImportProgress(
    val phase: String,
    val copiedFiles: Int = 0,
    val totalFiles: Int = 0,
    val currentFile: String = "",
    val percent: Int = 0,
)

sealed interface ImportResult {
    data class Success(val copiedFiles: Int, val targetDir: File) : ImportResult
    data class Error(val message: String) : ImportResult
    data object Cancelled : ImportResult
}

private data class SafCopyEntry(
    val source: DocumentFile,
    val relativePath: String,
    val size: Long,
)

/**
 * Coroutine Storage Access Framework importer that copies `_unpacked` assets into
 * `<externalFilesDir>/_unpacked/` via an atomic staging swap and validates `default.xex`.
 */
object GameDataImporter {

    private const val BUFFER_BYTES = 64 * 1024

    suspend fun importFromTreeUri(
        context: Context,
        treeUri: Uri,
        onProgress: suspend (ImportProgress) -> Unit,
    ): ImportResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(
                treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }

        var stagingDir: File? = null
        try {
            withContext(Dispatchers.Main) {
                onProgress(ImportProgress(phase = "Scanning selected directory..."))
            }

            val pickedRoot = DocumentFile.fromTreeUri(appContext, treeUri)
            if (pickedRoot == null || !pickedRoot.isDirectory) {
                return@withContext ImportResult.Error("Selected URI is not a readable directory.")
            }

            val gameSourceRoot = resolveSourceRoot(pickedRoot)
                ?: return@withContext ImportResult.Error(
                    "Could not find 'default.xex' in the selected folder (or inside an '_unpacked' subfolder). Please select the unpacked game folder containing default.xex."
                )

            val entries = mutableListOf<SafCopyEntry>()
            collectFiles(gameSourceRoot, "", entries)
            currentCoroutineContext().ensureActive()

            if (entries.isEmpty()) {
                return@withContext ImportResult.Error("No files found inside the selected directory.")
            }

            val targetDir = AppSettings.getUnpackedDir(appContext)
            val parentDir = targetDir.parentFile
            if (parentDir != null && !parentDir.exists() && !parentDir.mkdirs()) {
                return@withContext ImportResult.Error("Unable to create storage directory: $parentDir")
            }

            stagingDir = File(parentDir, "_unpacked_staging").also {
                it.deleteRecursively()
                if (!it.mkdirs()) {
                    return@withContext ImportResult.Error("Unable to create temporary staging directory.")
                }
            }

            val totalBytes = entries.sumOf { it.size.coerceAtLeast(0L) }
            val totalFiles = entries.size
            val resolver = appContext.contentResolver
            val buffer = ByteArray(BUFFER_BYTES)
            var copiedBytes = 0L
            var copiedFiles = 0

            withContext(Dispatchers.Main) {
                onProgress(ImportProgress(phase = "Copying $totalFiles game files...", totalFiles = totalFiles))
            }

            for (entry in entries) {
                currentCoroutineContext().ensureActive()

                val destFile = File(stagingDir, entry.relativePath)
                destFile.parentFile?.let { destParent ->
                    if (!destParent.exists() && !destParent.mkdirs()) {
                        throw IOException("Failed to create folder: $destParent")
                    }
                }

                val rawIn = resolver.openInputStream(entry.source.uri)
                    ?: throw IOException("Cannot open input stream for ${entry.relativePath}")
                BufferedInputStream(rawIn, buffer.size).use { input ->
                    BufferedOutputStream(FileOutputStream(destFile, false), buffer.size).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buffer)
                            if (n == -1) break
                            output.write(buffer, 0, n)
                            copiedBytes += n
                        }
                        output.flush()
                    }
                }

                copiedFiles++
                val percent = if (totalBytes > 0L) {
                    ((copiedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                } else {
                    ((copiedFiles * 100) / totalFiles.coerceAtLeast(1)).coerceIn(0, 100)
                }

                val snapshot = ImportProgress(
                    phase = "Importing ($copiedFiles / $totalFiles files • $percent%)",
                    copiedFiles = copiedFiles,
                    totalFiles = totalFiles,
                    currentFile = entry.relativePath,
                    percent = percent,
                )
                withContext(Dispatchers.Main) {
                    onProgress(snapshot)
                }
            }

            val stagedXex = File(stagingDir, "default.xex")
            if (!stagedXex.isFile || stagedXex.length() <= 0L) {
                stagingDir.deleteRecursively()
                return@withContext ImportResult.Error("Validation failed: imported folder is missing a valid default.xex.")
            }

            withContext(Dispatchers.Main) {
                onProgress(ImportProgress(phase = "Finalizing game data...", copiedFiles = copiedFiles, totalFiles = totalFiles, percent = 100))
            }

            val backupDir = File(parentDir, "_unpacked_prev").apply { deleteRecursively() }
            if (targetDir.exists() && !targetDir.renameTo(backupDir)) {
                targetDir.deleteRecursively()
            }
            if (!stagingDir.renameTo(targetDir)) {
                if (backupDir.exists() && !targetDir.exists()) {
                    backupDir.renameTo(targetDir)
                }
                throw IOException("Failed to move staged data to $targetDir")
            }
            backupDir.deleteRecursively()

            ImportResult.Success(copiedFiles = copiedFiles, targetDir = targetDir)
        } catch (_: CancellationException) {
            stagingDir?.deleteRecursively()
            ImportResult.Cancelled
        } catch (ex: Exception) {
            stagingDir?.deleteRecursively()
            ImportResult.Error("Import failed: ${ex.message ?: "unknown error"}")
        }
    }

    private fun resolveSourceRoot(root: DocumentFile): DocumentFile? {
        if (findChildIgnoreCase(root, "default.xex") != null) return root
        val nested = findChildIgnoreCase(root, "_unpacked")
        if (nested != null && nested.isDirectory && findChildIgnoreCase(nested, "default.xex") != null) {
            return nested
        }
        return null
    }

    private fun findChildIgnoreCase(dir: DocumentFile, expectedName: String): DocumentFile? {
        dir.findFile(expectedName)?.let { return it }
        return dir.listFiles().firstOrNull { it.name?.equals(expectedName, ignoreCase = true) == true }
    }

    private suspend fun collectFiles(
        dir: DocumentFile,
        prefix: String,
        out: MutableList<SafCopyEntry>,
    ) {
        for (child in dir.listFiles()) {
            currentCoroutineContext().ensureActive()
            var name = child.name?.takeIf { it.isNotEmpty() } ?: continue
            if (prefix.isEmpty() && name.equals("default.xex", ignoreCase = true)) {
                name = "default.xex"
            }
            val rel = if (prefix.isEmpty()) name else "$prefix/$name"
            if (child.isDirectory) {
                collectFiles(child, rel, out)
            } else if (child.isFile) {
                out += SafCopyEntry(child, rel, child.length())
            }
        }
    }
}
