package io.github.geiserx.tgarchive.media

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.session.Session
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The FileProvider side of staged files: a non-exported provider scoped to
 * the staging directory (`res/xml/share_paths.xml`), and one temporary read
 * grant per content URI. The private URL and the cookie never leave the app.
 */
object MediaIntents {
    /** The staging directory inside the app's cache, matching `share_paths.xml`. */
    const val DIRECTORY = "media-files"

    /** The paths the provider exposes; lane G names it in the manifest. */
    val PATHS = R.xml.share_paths

    fun authority(context: Context) = "${context.packageName}.media"

    /** The app's staged files, under its private cache. */
    fun files(context: Context): MediaFiles {
        val app = context.applicationContext
        return MediaFiles(
            root = File(app.cacheDir, DIRECTORY),
            assets = { path -> app.assets.open(path) },
            byExtension = { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) },
        )
    }

    fun uri(context: Context, file: StagedFile): Uri = FileProvider.getUriForFile(context, authority(context), file.file)

    /** Opens a document in an app that reads its type. */
    fun view(context: Context, file: StagedFile): Intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri(context, file), file.mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    /** The system share sheet, with the file's name and preview. */
    fun share(context: Context, file: StagedFile): Intent {
        val uri = uri(context, file)
        val send = Intent(Intent.ACTION_SEND)
            .setType(file.mimeType)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TITLE, file.displayName)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newUri(context.contentResolver, file.displayName, uri)
        return Intent.createChooser(send, null)
    }

    /** Copies a staged file to the place the user picked in Save As. */
    suspend fun copy(context: Context, file: StagedFile, destination: Uri) = withContext(Dispatchers.IO) {
        val output = context.contentResolver.openOutputStream(destination) ?: throw MediaFileException(FileFailure.FAILED)
        output.use { out -> file.file.inputStream().use { it.copyTo(out) } }
    }
}

/** Save As: the system's create-document screen, with the file's own name and type. */
class SaveAsDocument : ActivityResultContract<StagedFile, Uri?>() {
    override fun createIntent(context: Context, input: StagedFile): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(input.mimeType)
            .putExtra(Intent.EXTRA_TITLE, input.displayName)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = intent?.data
}

/**
 * Open, Share and Save As for one session's media, for a thread's document
 * cells and the viewer's Share button. Staging shows as [busy]; a failure
 * shows as [message] until [dismissMessage]. Picking no app or cancelling the
 * picker is not an error.
 */
@Stable
class MediaFileActions internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val files: MediaFiles,
    private val session: () -> Session?,
    private val launchSave: (StagedFile) -> Unit,
) {
    /** The item being staged, or null. */
    var busy by mutableStateOf<MediaTarget?>(null)
        private set

    /** The failure to show, or null. */
    var message by mutableStateOf<FileFailure?>(null)
        private set

    private var job: Job? = null

    fun open(target: MediaTarget) = stageThen(target) { file ->
        context.startActivity(MediaIntents.view(context, file).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun share(target: MediaTarget) = stageThen(target) { file ->
        context.startActivity(MediaIntents.share(context, file).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun saveAs(target: MediaTarget) = stageThen(target) { file -> launchSave(file) }

    fun dismissMessage() {
        message = null
    }

    internal fun saved(file: StagedFile, destination: Uri?) {
        if (destination == null) return
        scope.launch {
            try {
                MediaIntents.copy(context, file, destination)
            } catch (_: Exception) {
                message = FileFailure.FAILED
            }
        }
    }

    private fun stageThen(target: MediaTarget, action: (StagedFile) -> Unit) {
        val active = session() ?: return
        job?.cancel()
        message = null
        busy = target
        job = scope.launch {
            try {
                val file = files.stage(active, target, session)
                action(file)
            } catch (e: MediaFileException) {
                message = e.failure
            } catch (_: ActivityNotFoundException) {
                message = FileFailure.NO_APP
            } catch (_: IllegalArgumentException) {
                // The provider is not declared, or the file left its directory.
                message = FileFailure.FAILED
            } finally {
                if (busy == target) busy = null
            }
        }
    }
}

/** File actions for [session]'s media, bound to this screen's lifetime. */
@Composable
fun rememberMediaFileActions(session: Session?, files: MediaFiles): MediaFileActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(session)
    // The picker can outlive a rotation, so the staged file it saves is kept as text.
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val holder = remember { arrayOfNulls<MediaFileActions>(1) }
    val launcher = rememberLauncherForActivityResult(SaveAsDocument()) { destination ->
        val parts = pending?.split('\u0000')
        pending = null
        if (parts != null && parts.size == 3) holder[0]?.saved(StagedFile(File(parts[0]), parts[1], parts[2]), destination)
    }
    val actions = remember(context, scope, files) {
        MediaFileActions(context, scope, files, { current }) { file ->
            pending = listOf(file.file.path, file.mimeType, file.displayName).joinToString("\u0000")
            launcher.launch(file)
        }
    }
    holder[0] = actions
    return actions
}

/** A file failure as the user reads it. */
@Composable
fun FileFailure.text(): String = stringResource(
    when (this) {
        FileFailure.DOWNLOADS_OFF -> R.string.media_downloads_off
        FileFailure.MISSING -> R.string.chat_file_missing
        FileFailure.SESSION_ENDED -> R.string.api_error_unauthorized
        FileFailure.NO_APP, FileFailure.FAILED -> R.string.media_failed
    },
)
