package pl.brulion.data.triage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class TriageTest {
    private val zone = ZoneId.of("Europe/Warsaw")

    // Thursday 2026-12-03, 14:00.
    private val thursday = LocalDateTime.of(2026, 12, 3, 14, 0).atZone(zone).toEpochSecond()

    private fun verdict(
        subject: String,
        text: String,
        receivers: Int? = 25,
        sender: String = "Anna Nowak",
        child: String = "Zofia",
        className: String? = "4a",
        otherChild: Boolean = false,
        automatic: Boolean = false,
        announcement: Boolean = false,
        sentAt: Long = thursday,
    ) = Triage.classify(
        Triage.Input(subject, text, sender, receivers, otherChild, automatic, sentAt, child, className, announcement),
        zone,
    )

    @Test
    fun `class message asking for something tomorrow is for me and urgent`() {
        val v = verdict("Wycieczka", "Szanowni Państwo,\nproszę, aby dzieci przyniosły jutro podpisane zgody oraz 20 zł.")
        assertTrue(v.forMe)
        assertTrue(v.urgent)
        assertEquals(LocalDate.of(2026, 12, 4), v.urgentUntil)
        assertTrue(v.urgentOn(LocalDate.of(2026, 12, 4)))
        assertFalse(v.urgentOn(LocalDate.of(2026, 12, 5)))
    }

    @Test
    fun `school-wide invitation is neither for me nor urgent`() {
        val v = verdict("Spotkanie z Rodzicami", "Drodzy Rodzice! Serdecznie zapraszam na wykład 14 stycznia.", receivers = 460)
        assertFalse(v.forMe)
        assertFalse(v.urgent)
    }

    @Test
    fun `personal reply that waits for an answer is urgent, a thank-you is not`() {
        val asks = verdict(
            "Re: Spotkanie",
            "Dzień dobry,\nproszę o potwierdzenie terminu spotkania.\n\n-----\nUżytkownik: Rodzic 4a napisał:\nDzień dobry",
            receivers = 1,
        )
        assertTrue(asks.forMe)
        assertTrue(asks.urgent)
        val thanks = verdict("Re: Re: Spotkanie", "Dziękuję za informację.\n\n-----\nUżytkownik: Rodzic 4a napisał:\nDo jutra", receivers = 1)
        assertTrue(thanks.forMe)
        assertFalse(thanks.urgent)
    }

    @Test
    fun `quoted text of my own message does not count`() {
        val v = verdict(
            "Re: Pytanie",
            "Dziękuję.\n\n-----\nUżytkownik: Rodzic 4a napisał:\nCzy jutro trzeba przynieść zgodę? PILNE",
            receivers = 1,
        )
        assertFalse(v.urgent)
    }

    @Test
    fun `announcement for another grade range is not for me`() {
        val other = verdict("Konkurs", "Zapraszamy uczniów klas VII i VIII do udziału w konkursie.", receivers = null, announcement = true)
        assertFalse(other.forMe)
        val mine = verdict("Konkurs", "Zapraszamy uczniów klas IV-VIII do udziału w konkursie.", receivers = null, announcement = true)
        assertTrue(mine.forMe)
        val lyceum = verdict("Olimpiada", "Zapraszamy licealistów do udziału.", receivers = null, announcement = true)
        assertFalse(lyceum.forMe)
    }

    @Test
    fun `announcement about tomorrow for my grades is urgent`() {
        val v = verdict("Dzień kolorowy", "Jutro 4 grudnia dla klas 1-3 dzień kolorowy, proszę przynieść kredki.", receivers = null, className = "2b", announcement = true)
        assertTrue(v.forMe)
        assertTrue(v.urgentOn(LocalDate.of(2026, 12, 4)))
    }

    @Test
    fun `naming the child makes it mine even when sent to many`() {
        val v = verdict("Zajęcia", "Zosia może przyjść na zajęcia wyrównawcze.", receivers = 120)
        assertTrue(v.forMe)
    }

    @Test
    fun `a message about another pupil sent to the class is not mine`() {
        val v = verdict("Zaległe kartkówki", "Szanowni Państwo,\nJagódka ma do napisania 2 zaległe kartkówki.")
        assertFalse(v.forMe)
    }

    @Test
    fun `unread message that also reached another child counts as broadcast`() {
        val v = verdict("Obiady", "Szanowni Państwo, w załączeniu przesyłam menu", receivers = null, otherChild = true)
        assertFalse(v.forMe)
    }

    @Test
    fun `rejected justification needs action`() {
        val v = verdict(
            "Odrzucone usprawiedliwienie Zofia Nowak (4a)",
            "Rodzicu, wychowawca odrzucił usprawiedliwienie nieobecności ucznia Zofia Nowak (4a) za dzień 2026-12-01.",
            receivers = 1,
            sender = "e-Usprawiedliwienia",
        )
        assertTrue(v.forMe)
        assertTrue(v.urgent)
    }

    @Test
    fun `accepted justification is mine but calm`() {
        val v = verdict(
            "Zaakceptowane usprawiedliwienie Zofia Nowak (4a)",
            "Rodzicu, wychowawca usprawiedliwił nieobecność ucznia Zofia Nowak (4a) za dzień 2026-12-01.",
            receivers = 1,
            sender = "e-Usprawiedliwienia",
        )
        assertTrue(v.forMe)
        assertFalse(v.urgent)
    }

    @Test
    fun `explicit urgency in the subject`() {
        val v = verdict("Ważne!!! Bezpieczeństwo", "Proszę rozważyć pozostanie dzieci w domach.", receivers = 450)
        assertTrue(v.urgent)
    }

    @Test
    fun `dates are read relative to the send date`() {
        val sent = LocalDate.of(2026, 12, 3) // Thursday
        assertEquals(listOf(1), Triage.referencedDays("jutro nie ma lekcji", sent))
        assertEquals(listOf(4), Triage.referencedDays("w poniedziałek o 8:30", sent))
        assertEquals(listOf(4), Triage.referencedDays("dnia 7 grudnia", sent))
        assertEquals(listOf(4), Triage.referencedDays("dnia 07.12.2026", sent))
        assertEquals(listOf(-2), Triage.referencedDays("za dzień 2026-12-01", sent))
        assertEquals(listOf(29), Triage.referencedDays("1 stycznia", sent))
        assertEquals(listOf(2), Triage.referencedDays("w sobotę", sent))
    }

    @Test
    fun `grade ranges`() {
        assertEquals(listOf(1..3), Triage.gradeRanges("dla klas 1-3"))
        assertEquals(listOf(4..8), Triage.gradeRanges("uczniów klas iv-viii"))
        assertEquals(listOf(7..8), Triage.gradeRanges("klas vii i viii"))
        assertEquals(listOf(2..8), Triage.gradeRanges("dla uczniów sp (od kl. 2)"))
        assertEquals(emptyList<IntRange>(), Triage.gradeRanges("zajęcia w sali 14"))
    }

    @Test
    fun `child names include inflections and short forms`() {
        val zuzanna = Triage.childNamePattern("Zuzanna")!!
        assertTrue(zuzanna.containsMatchIn("zuzi nie było"))
        assertTrue(zuzanna.containsMatchIn("z zuzanną"))
        assertTrue(Triage.childNamePattern("Jadwiga")!!.containsMatchIn("zeszyt jadwigi"))
        val ola = Triage.childNamePattern("Aleksandra")!!
        assertTrue(ola.containsMatchIn("ola przyniesie"))
        assertFalse(ola.containsMatchIn("olimpiada biologiczna"))
    }
}
