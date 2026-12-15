package pl.brulion.data.triage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.brulion.data.db.TriageFeedbackEntity
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class TriageFeedbackTest {
    private val zone = ZoneId.of("Europe/Warsaw")
    private val thursday = LocalDateTime.of(2026, 12, 3, 14, 0).atZone(zone).toEpochSecond()

    private fun input(subject: String, text: String, child: String = "Zofia") =
        Triage.Input(subject, text, "Anna Nowak", 25, false, false, thursday, child, "4a", false)

    private fun feedback(forMe: Boolean, urgent: Boolean, createdAt: Long = thursday) = TriageFeedbackEntity(
        profileId = 1, kind = TriageFeedbackEntity.MESSAGE, itemId = "7",
        ruleForMe = true, ruleUrgent = false, forMe = forMe, urgent = urgent,
        rulesVersion = Triage.RULES_VERSION, signals = "", matches = "", comment = null, text = null,
        createdAt = createdAt, reportedAt = null,
    )

    @Test
    fun `explanation lists signals and matched words but masks the child's name`() {
        val e = Triage.explain(input("Zosia jutro", "Proszę, aby Zosia przyniosła jutro 20 zł.\n\n-----\nUżytkownik: X napisał:\nstare"), zone)
        assertTrue(e.verdict.urgent)
        assertTrue("childNamed" in e.signals)
        assertTrue("nearestDay=1" in e.signals)
        assertTrue("odbiorców=25" in e.signals)
        assertTrue("imię: [imię]" in e.matches)
        assertTrue("data: \"jutro\"" in e.matches)
        assertTrue("pieniądze: \"20 zł\"" in e.matches)
        assertFalse(e.matches.any { "zosia" in it.lowercase() })
        // The quoted earlier message is not part of what the rules judged.
        assertFalse(e.matches.any { "stare" in it })
    }

    @Test
    fun `another child's name is masked too`() {
        val e = Triage.explain(input("Zeszyt", "Kasieńka ma do oddania zeszyt."), zone)
        assertTrue(e.matches.any { it.startsWith("inne dziecko") && "Kasie" !in it })
    }

    @Test
    fun `correction overrides the rules and keeps a sensible urgent window`() {
        val rules = Triage.Verdict(forMe = true, urgent = false, urgentUntil = null)
        val marked = rules.correctedBy(feedback(forMe = true, urgent = true), zone)
        assertTrue(marked.urgentOn(LocalDate.of(2026, 12, 4)))
        assertFalse(marked.urgentOn(LocalDate.of(2026, 12, 5)))

        val rulesUrgent = Triage.Verdict(forMe = true, urgent = true, urgentUntil = LocalDate.of(2026, 12, 10))
        assertEquals(LocalDate.of(2026, 12, 10), rulesUrgent.correctedBy(feedback(forMe = true, urgent = true), zone).urgentUntil)

        val cleared = rulesUrgent.correctedBy(feedback(forMe = false, urgent = false), zone)
        assertFalse(cleared.forMe)
        assertFalse(cleared.urgent)
        assertNull(cleared.urgentUntil)
        assertEquals(rules, rules.correctedBy(null, zone))
    }
}
