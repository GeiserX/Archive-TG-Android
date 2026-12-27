package io.github.geiserx.tgarchive.feature.archives

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.feature.settings.SettingsViewModel
import io.github.geiserx.tgarchive.session.Role
import io.github.geiserx.tgarchive.session.SavedArchive
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** What a row says: the host, and who the login is there. */
internal data class ArchiveText(val host: String, val who: String) {
    /** Both in one sentence, for a question and for TalkBack. */
    val full: String get() = listOf(host, who).filter { it.isNotEmpty() }.joinToString(", ")
}

/** The account name and the role, as Settings shows them. A share link has its label in its role. */
@Composable
internal fun roleText(role: Role, username: String?, between: String = " · "): String {
    val link = SettingsViewModel.shareLinkName(username).takeIf { role == Role.TOKEN }
    val name = if (link != null) stringResource(R.string.settings_role_token_named, link) else stringResource(SettingsViewModel.roleLabel(role))
    return listOfNotNull(SettingsViewModel.accountName(role, username), name).joinToString(between)
}

/** The text of each row, by its id. No two read the same. */
@Composable
internal fun archiveTexts(archives: List<SavedArchive>): Map<String, ArchiveText> {
    val unreadable = stringResource(R.string.archives_unreadable)
    val plain = archives.associate {
        it.id to if (it.readable) ArchiveText(it.host, roleText(it.role, it.username)) else ArchiveText(unreadable, "")
    }
    val (date, time) = dayAndTime()
    return toldApart(archives, plain, date, time)
}

@Composable
private fun dayAndTime(): Pair<(Long) -> String, (Long) -> String> {
    val locale = LocalLocale.current.platformLocale
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withZone(ZoneId.systemDefault())
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(locale).withZone(ZoneId.systemDefault())
    return Pair({ date.format(Instant.ofEpochMilli(it)) }, { time.format(Instant.ofEpochMilli(it)) })
}

/** Adds to rows that read the same what tells them apart: the path, then the day each was added, then the time, then a number. */
internal fun toldApart(
    archives: List<SavedArchive>, plain: Map<String, ArchiveText>, date: (Long) -> String, time: (Long) -> String,
): Map<String, ArchiveText> {
    val texts = LinkedHashMap(plain)
    fun add(extra: (SavedArchive, Int) -> String, onto: (ArchiveText, String) -> ArchiveText) {
        for (same in archives.groupBy { texts.getValue(it.id) }.values.filter { it.size > 1 }) {
            val extras = same.mapIndexed { index, archive -> extra(archive, index) }
            if (extras.distinct().size < 2) continue
            same.forEachIndexed { index, archive ->
                if (extras[index].isNotEmpty()) texts[archive.id] = onto(texts.getValue(archive.id), extras[index])
            }
        }
    }
    val after = { text: ArchiveText, extra: String -> text.copy(who = listOf(text.who, extra).filter { it.isNotEmpty() }.joinToString(" · ")) }
    add({ archive, _ -> archive.prefix }) { text, extra -> text.copy(host = text.host + "/" + extra) }
    add({ archive, _ -> if (archive.added > 0) date(archive.added) else "" }, after)
    add({ archive, _ -> if (archive.added > 0) time(archive.added) else "" }, after)
    add({ _, index -> "${index + 1}" }, after)
    return texts
}

/** The name on the button in Chats. [apart] is what tells it from an archive of the same name, and is never cut off for [name]. */
internal data class ShortName(val name: String, val apart: String = "")

/** One short name for each archive that can be read: the link's label or the account, else the host. */
@Composable
internal fun shortNames(archives: List<SavedArchive>): Map<String, ShortName> {
    val (date, time) = dayAndTime()
    return shortNames(archives, date, time)
}

/** Archives of one name also say the first of these that no other of them has: host, path, port, both, all, day, time, number. */
internal fun shortNames(archives: List<SavedArchive>, date: (Long) -> String, time: (Long) -> String): Map<String, ShortName> {
    class Named(val archive: SavedArchive) {
        val label = if (archive.role == Role.TOKEN) SettingsViewModel.shareLinkName(archive.username)
        else SettingsViewModel.accountName(archive.role, archive.username)
        val port = archive.base.toHttpUrlOrNull()?.port ?: 0
        val hostname = archive.host.removeSuffix(":$port")
        val path = "/" + archive.prefix
        fun at(host: String) = if (label == null) host else "$label, $host"
        fun with(extra: String) = if (label == null) ShortName(hostname, extra) else ShortName(label, ", $extra")
        fun after(extra: String) = ShortName(label ?: archive.host, ", $extra")
    }
    val ways = listOf<(Named) -> ShortName?>(
        { if (it.label != null) ShortName(it.at(it.hostname)) else null },
        { if (it.archive.prefix.isNotEmpty()) it.with(it.path) else null },
        { it.with(":${it.port}") },
        { it.with(it.path) },
        { it.with(":${it.port}${it.path}") },
        { ShortName(it.at(it.hostname), ":${it.port}${it.path}") },
        { if (it.archive.added > 0) it.after(date(it.archive.added)) else null },
        { if (it.archive.added > 0) it.after(time(it.archive.added)) else null },
    )
    return archives.filter { it.readable }.map(::Named).groupBy { it.label ?: it.hostname }.values.flatMap { same ->
        same.mapIndexed { index, one ->
            one.archive.id to when {
                same.size == 1 -> ShortName(one.label ?: one.archive.host)
                else -> ways.firstNotNullOfOrNull { way -> way(one)?.takeIf { short -> same.count { way(it) == short } == 1 } }
                    ?: one.after("${index + 1}")
            }
        }
    }.toMap()
}
