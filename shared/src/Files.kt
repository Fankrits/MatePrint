package com.fankrits.mateprint

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.FileKitMode
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.dialogs.compose.rememberFileSaverLauncher
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.readBytes
import io.github.vinceglb.filekit.size
import io.github.vinceglb.filekit.write
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A file the person chose: its name and everything in it. */
class Picked(val name: String, val bytes: ByteArray)

enum class PickKind { Image, Document }

/** The photo picker on phones; on desktop, a file dialog for every image format the app reads (FileKit's own list lacks WebP and HEIC). */
internal expect val imagePickerType: FileKitType

/** Files handed to the app from outside (Open with, Share, the command line). App opens them as soon as it sees some. */
var incoming by mutableStateOf<List<Picked>>(emptyList())

/**
 * Returns a function that opens the system file picker. Images can be picked several at a time (each becomes a page, in the
 * order picked); a document is one PDF, Word, text, Markdown or CSV file. [onPicked] gets an empty list when the person cancels; files that can't be read
 * are skipped and reported through [onError].
 */
@Composable
fun rememberFilePicker(kind: PickKind, onError: (String) -> Unit, onPicked: (List<Picked>) -> Unit): () -> Unit {
    val currentOnPicked by rememberUpdatedState(onPicked)
    val currentOnError by rememberUpdatedState(onError)
    val scope = rememberCoroutineScope()

    fun readAll(files: List<PlatformFile>?) {
        if (files.isNullOrEmpty()) {
            currentOnPicked(emptyList())
            return
        }
        scope.launch {
            val tooBig = mutableListOf<String>()
            val picked = withContext(Dispatchers.IO) {
                files.mapNotNull { file ->
                    try {
                        // Asked before reading: a file past the limit can't be opened, and reading it first could fill the memory.
                        if (file.size() > MAX_FILE_BYTES) {
                            tooBig += file.name
                            null
                        } else {
                            Picked(file.name, file.readBytes())
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
            }
            if (tooBig.isNotEmpty()) {
                currentOnError(tr("%s is too large to open here (the limit is 100 MB).", tooBig[0]))
            } else if (picked.size < files.size) {
                currentOnError(if (picked.isEmpty()) tr("Couldn't read that file.") else tr("%s of the files couldn't be read and were skipped.", files.size - picked.size))
            }
            currentOnPicked(picked)
        }
    }

    val launcher = when (kind) {
        PickKind.Image -> rememberFilePickerLauncher(
            type = imagePickerType,
            mode = FileKitMode.Multiple(),
            onError = { currentOnError(tr("The photo picker couldn't open.")) },
            onResult = { files -> readAll(files) },
        )
        PickKind.Document -> rememberFilePickerLauncher(
            type = FileKitType.File("pdf", "docx", "txt", "md", "markdown", "csv", "tsv"),
            mode = FileKitMode.Single,
            onError = { currentOnError(tr("The file picker couldn't open.")) },
            onResult = { file -> readAll(listOfNotNull(file)) },
        )
    }

    return remember(launcher) { { launcher.launch() } }
}

private class PendingSave {
    var bytes: ByteArray? = null
}

/**
 * Returns a function that opens the system "save as" dialog and writes the bytes there. [onDone] gets the saved file's
 * name, or null if the person cancelled; [onError] says what went wrong when the save dialog or the write failed.
 */
@Composable
fun rememberFileSaver(onError: (String) -> Unit, onDone: (String?) -> Unit): (suggestedName: String, bytes: ByteArray) -> Unit {
    val currentOnDone by rememberUpdatedState(onDone)
    val currentOnError by rememberUpdatedState(onError)
    val scope = rememberCoroutineScope()
    val pending = remember { PendingSave() }

    val launcher = rememberFileSaverLauncher(
        dialogSettings = FileKitDialogSettings.createDefault(),
        onError = {
            pending.bytes = null
            currentOnError(tr("The save dialog couldn't open."))
        },
        onResult = { file ->
            val bytes = pending.bytes
            pending.bytes = null
            if (file == null || bytes == null) {
                currentOnDone(null)
                return@rememberFileSaverLauncher
            }
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { file.write(bytes) }
                    currentOnDone(file.name)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    currentOnError(tr("Couldn't save the file there. Try another location."))
                }
            }
        },
    )

    return remember(launcher) {
        { suggestedName, bytes ->
            pending.bytes = bytes
            val dot = suggestedName.lastIndexOf('.')
            val (base, ext) = if (dot > 0 && dot < suggestedName.lastIndex) {
                suggestedName.substring(0, dot) to suggestedName.substring(dot + 1)
            } else {
                suggestedName to null
            }
            launcher.launch(suggestedName = base, defaultExtension = ext)
        }
    }
}
