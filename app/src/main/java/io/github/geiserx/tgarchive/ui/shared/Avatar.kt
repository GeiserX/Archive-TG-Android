package io.github.geiserx.tgarchive.ui.shared

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImagePainter
import coil3.compose.asPainter
import coil3.compose.rememberAsyncImagePainter
import coil3.memory.MemoryCache
import coil3.network.HttpException
import coil3.request.ImageRequest
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.ui.navigation.LocalSessionImageLoader
import java.text.BreakIterator
import java.util.Locale
import java.util.WeakHashMap

/**
 * The photos a session's server refused last, so every avatar of one hides it, also one that loaded it before.
 * A photo leaves this list when it loads again. The list goes with its loader. Main thread only.
 */
private val refusals = WeakHashMap<ImageLoader, SnapshotStateMap<MemoryCache.Key, Unit>>()

/** Test tags of [Avatar]. */
object AvatarTags {
    const val AVATAR = "avatar"
    const val INITIALS = "avatar.initials"
    const val IMAGE = "avatar.image"
}

/** The size of a list row's avatar at the default font scale, as on iOS. */
val AvatarDefaultSize: Dp = 52.dp

/** The avatar grows with the font scale but stops here, before it crowds the text. */
val AvatarMaxSize: Dp = 80.dp

/** How large a list row's avatar is at the reader's font scale. */
@Composable
internal fun avatarSide(): Dp = (AvatarDefaultSize * LocalDensity.current.fontScale).coerceAtMost(AvatarMaxSize)

/**
 * A round avatar: the chat's or sender's photo from the archive, or its
 * initials on a colour picked from [seed]: the chat, or in a thread the sender.
 *
 * The photo loads through the active session's image loader
 * ([LocalSessionImageLoader]), never Coil's singleton, with
 * [MediaRequest.Avatar] (`ref`, [messageId]) as the model. The session's
 * loader resolves that request with `session.repository.source(...)`, so a
 * list cell never builds a URL or a client.
 *
 * No request is sent when [enabled] is false (the row has no `avatar_url`) or
 * outside a session (no loader). The initials show until the photo has
 * loaded, and stay when it fails. A photo that showed once stays in the
 * loader's memory and shows while it loads again, and when the server is slow
 * or fails. Only a server that refuses it, or no longer has it, ends that.
 *
 * The default size is 52 dp scaled with the font, at most 80 dp. A size in
 * [modifier] wins, so the thread can draw smaller sender avatars. The avatar
 * is decorative: TalkBack reads the title next to it, not the picture.
 */
@Composable
fun Avatar(
    ref: String,
    title: String,
    messageId: Long?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    seed: String = ref,
) {
    val side = avatarSide()
    BoxWithConstraints(
        modifier = modifier
            .size(side)
            .clip(CircleShape)
            .testTag(AvatarTags.AVATAR),
        contentAlignment = Alignment.Center,
    ) {
        val loader = LocalSessionImageLoader.current
        val pixels = constraints.maxWidth.coerceAtLeast(1)
        if (enabled && loader != null) {
            val context = LocalContext.current
            val request = remember(ref, messageId, pixels) {
                ImageRequest.Builder(context)
                    .data(MediaRequest.Avatar(ref, messageId))
                    .size(pixels)
                    .build()
            }
            val painter = rememberAsyncImagePainter(model = request, imageLoader = loader)
            val state by painter.state.collectAsState()
            val kept = MemoryCache.Key("avatar:$ref:$messageId")
            val refused = remember(loader) { refusals.getOrPut(loader) { mutableStateMapOf() } }
            val gone = (state as? AsyncImagePainter.State.Error)?.result?.throwable?.isRefusal() == true
            LaunchedEffect(state, loader) {
                val image = (state as? AsyncImagePainter.State.Success)?.result?.image
                if (image != null) {
                    if (image.shareable) loader.memoryCache?.set(kept, MemoryCache.Value(image))
                    refused.remove(kept)
                }
                if (gone) {
                    loader.memoryCache?.remove(kept)
                    // Also when the cache had dropped it already: an avatar can still show it.
                    refused[kept] = Unit
                }
            }
            val shown = when {
                gone || kept in refused -> null
                state is AsyncImagePainter.State.Success -> painter
                else -> remember(state, kept, loader) { loader.memoryCache?.get(kept)?.image?.asPainter(context) }
            }
            if (shown != null) {
                Image(
                    painter = shown,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().testTag(AvatarTags.IMAGE),
                )
            } else {
                // The request has a fixed size, so the painter loads without being drawn.
                Initials(seed, title, maxWidth)
            }
        } else {
            Initials(seed, title, maxWidth)
        }
    }
}

/** The server answered that this login has no such picture. */
private fun Throwable.isRefusal() = this is HttpException && response.code in setOf(401, 403, 404, 410)

@Composable
private fun Initials(seed: String, title: String, side: Dp) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val base = AvatarPalette.color(seed, dark)
    val brush = remember(base) { Brush.verticalGradient(listOf(lerp(base, Color.White, 0.18f), base)) }
    val fontSize = with(LocalDensity.current) { (side * 0.38f).toSp() }
    Box(
        // Decorative: TalkBack reads the title beside the avatar, not "WH".
        modifier = Modifier
            .fillMaxSize()
            .background(brush)
            .clearAndSetSemantics { testTag = AvatarTags.INITIALS },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = AvatarInitials.of(title),
            color = Color.White,
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** The letters an avatar shows when there is no photo. */
object AvatarInitials {
    /**
     * Up to two letters: the first character of each of the first two words,
     * upper-cased. `@` separates words too, so "@orsonquill" gives "O". A
     * character is a whole grapheme, so an emoji or an accented letter stays
     * whole. Nothing left gives "?".
     */
    fun of(title: String): String {
        val words = title.split(Regex("[\\s@]+")).filter { it.isNotEmpty() }
        val letters = words.take(2).map { firstGrapheme(it).uppercase(Locale.ROOT) }
        return if (letters.isEmpty()) "?" else letters.joinToString("")
    }

    private fun firstGrapheme(word: String): String {
        val iterator = BreakIterator.getCharacterInstance()
        iterator.setText(word)
        val end = iterator.next()
        return if (end == BreakIterator.DONE) word else word.substring(0, end)
    }
}

/**
 * The initials' background: our own palette, never the messenger's blue. Each
 * colour keeps white initials readable in light and dark. These are iOS's
 * system red, orange, green, teal, indigo, purple, pink and brown.
 */
object AvatarPalette {
    private val light = listOf(
        Color(0xFFFF3B30), Color(0xFFFF9500), Color(0xFF34C759), Color(0xFF30B0C7),
        Color(0xFF5856D6), Color(0xFFAF52DE), Color(0xFFFF2D55), Color(0xFFA2845E),
    )
    private val dark = listOf(
        Color(0xFFFF453A), Color(0xFFFF9F0A), Color(0xFF30D158), Color(0xFF40C8E0),
        Color(0xFF5E5CE6), Color(0xFFBF5AF2), Color(0xFFFF375F), Color(0xFFAC8E68),
    )

    /** How many colours there are. */
    const val SIZE = 8

    /**
     * FNV-1a over the UTF-8 bytes of [seed], so a chat keeps its colour across
     * launches and matches the iOS app.
     */
    fun index(seed: String): Int {
        var hash = 2_166_136_261u
        for (byte in seed.encodeToByteArray()) {
            hash = hash xor byte.toUByte().toUInt()
            hash *= 16_777_619u
        }
        return (hash % SIZE.toUInt()).toInt()
    }

    fun color(seed: String, dark: Boolean): Color = (if (dark) this.dark else light)[index(seed)]
}
