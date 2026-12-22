package app.tracksss.backup

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import app.tracksss.R
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface FileStatus {
    data object Idle : FileStatus

    data object Working : FileStatus

    /** @property message a string resource. */
    data class Finished(val message: Int) : FileStatus

    /** The file is fine, and restoring it waits for the user to agree. */
    class ConfirmRestore(val backup: Backup) : FileStatus
}

/** Saves and reads files the user picked. Outlives the screen, so closing it never leaves a file half written. */
class FileActions(
    private val scope: CoroutineScope,
    private val files: ContentResolver,
    private val createBackup: suspend () -> ByteArray,
    private val onBackedUp: suspend () -> Unit,
    private val createCsv: suspend () -> ByteArray,
    private val readBackup: (java.io.InputStream) -> Backup,
    private val restoreBackup: suspend (Backup) -> Unit
) {
    private val mutableStatus = MutableStateFlow<FileStatus>(FileStatus.Idle)
    val status: StateFlow<FileStatus> = mutableStatus.asStateFlow()

    fun backUp(to: Uri) = run(R.string.file_not_saved) {
        save(to, createBackup())
        onBackedUp()
        FileStatus.Finished(R.string.backup_saved)
    }

    fun exportCsv(to: Uri) = run(R.string.file_not_saved) {
        save(to, createCsv())
        FileStatus.Finished(R.string.export_saved)
    }

    fun openBackup(from: Uri) = run(R.string.file_not_opened) {
        val input = files.openInputStream(from) ?: throw IOException()
        FileStatus.ConfirmRestore(input.use(readBackup))
    }

    fun restore(backup: Backup) = run(R.string.file_not_opened) {
        restoreBackup(backup)
        FileStatus.Finished(R.string.restore_done)
    }

    fun dismiss() {
        mutableStatus.value = FileStatus.Idle
    }

    private fun run(failure: Int, action: suspend () -> FileStatus) {
        if (mutableStatus.value == FileStatus.Working) return
        mutableStatus.value = FileStatus.Working
        scope.launch(Dispatchers.IO) {
            mutableStatus.value = try {
                action()
            } catch (e: BackupException) {
                FileStatus.Finished(
                    when (e.problem) {
                        BackupProblem.NOT_A_BACKUP -> R.string.restore_bad_file
                        BackupProblem.NEWER_APP -> R.string.restore_newer
                    }
                )
            } catch (_: IOException) {
                FileStatus.Finished(failure)
            } catch (_: SecurityException) {
                FileStatus.Finished(failure)
            }
        }
    }

    /** Reads the file back, because a backup that was only half saved is worse than none. */
    private fun save(to: Uri, bytes: ByteArray) {
        try {
            // "t" empties a file that already exists, or the end of a longer old one would stay behind.
            files.openOutputStream(to, "wt")?.use { it.write(bytes) } ?: throw IOException()
            val saved = files.openInputStream(to)?.use { it.readBytes() }
            if (saved == null || !saved.contentEquals(bytes)) throw IOException()
        } catch (e: IOException) {
            runCatching { DocumentsContract.deleteDocument(files, to) }
            throw e
        }
    }
}
