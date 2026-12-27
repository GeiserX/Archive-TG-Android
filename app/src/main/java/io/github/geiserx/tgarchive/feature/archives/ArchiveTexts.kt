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
    val locale = LocalLocale.current.platformLocale
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withZone(ZoneId.systemDefault())
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(locale).withZone(ZoneId.systemDefault())
    return toldApart(archives, plain, { date.format(Instant.ofEpochMilli(it)) }, { time.format(Instant.ofEpochMilli(it)) })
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

/** One short name for each archive: the link's label or the account, else the host. The host too when two would be equal. */
internal fun shortNames(archives: List<SavedArchive>): Map<String, String> {
    fun name(archive: SavedArchive): String? =
        if (archive.role == Role.TOKEN) SettingsViewModel.shareLinkName(archive.username)
        else SettingsViewModel.accountName(archive.role, archive.username)
    val names = archives.associate { it.id to (name(it) ?: it.host) }
    val twice = names.values.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    return archives.associate { archive ->
        val short = names.getValue(archive.id)
        archive.id to if (short in twice && short != archive.host) "$short, ${archive.host}" else short
    }
}
