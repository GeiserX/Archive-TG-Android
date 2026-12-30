package io.github.geiserx.tgarchive

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A sign-out that fails says nothing about the session on the server, so no text may promise how it ended. */
class SignOutTextTest {
    private fun text(folder: String, name: String): String {
        val xml = File("src/main/res/$folder/strings.xml").readText()
        return checkNotNull(Regex("""<string name="$name">(.*?)</string>""").find(xml)) { "$folder/$name" }.groupValues[1]
    }

    @Test fun signOutTextsSayOnlyWhatTheAppKnows() {
        val asks = mapOf("values" to Regex("asks (your|its|this|each) server"), "values-es" to Regex("pide (al|a (tu|su|este|cada)) servidor"))
        val claims = Regex("reached|stays open|contactar|sigue abierta")
        for ((folder, ask) in asks) {
            for (name in listOf("signin_footer_session", "settings_sign_out_confirm_message",
                "settings_sign_out_link_confirm_message", "archives_sign_out_message", "archives_sign_out_all_message")) {
                assertTrue("$folder/$name", ask.containsMatchIn(text(folder, name)))
            }
            assertFalse("$folder: no word on what the server does with other sessions",
                Regex("browser|navegador").containsMatchIn(text(folder, "signin_footer_session")))
            assertFalse(folder, claims.containsMatchIn(text(folder, "signin_notice_local_sign_out")))
            assertFalse("a copy can be in a cloud drive",
                Regex("device|dispositivo").containsMatchIn(text(folder, "media_saved_copy_note")))
        }
    }

    /** The app keeps the address and the username of a few servers after a sign-out, and forgets older ones. */
    @Test fun textsAboutOneArchiveSayThatTheAddressMayStay() {
        for ((folder, may) in mapOf("values" to Regex("server address .*may stay"), "values-es" to Regex("dirección del servidor .*puede"))) {
            for (name in listOf("archives_account_may_stay", "archives_address_may_stay")) assertTrue("$folder/$name", may.containsMatchIn(text(folder, name)))
            val all = Regex("deletes what it keeps|borra lo que guarda")
            assertFalse("$folder: not everything goes", all.containsMatchIn(text(folder, "archives_remove_message")))
        }
    }
}
