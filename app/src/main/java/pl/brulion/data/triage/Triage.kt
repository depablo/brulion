package pl.brulion.data.triage

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Light on-device triage of a message or announcement: is it for this account (the child or
 * their class), and is it urgent. Plain rules over a handful of signals (audience size, the
 * child's name or class, grade ranges, dates near the send date, requests), no model file and no
 * network. Chosen over a trained classifier: on ~290 real items it scored as well for "for me"
 * (about 95% right) and better for "urgent", and every verdict can be explained.
 */
object Triage {

    /** Bumped whenever the rules change, so feedback can be matched to the rules that judged it. */
    const val RULES_VERSION = 1

    data class Input(
        val subject: String,
        /** Plain text; for unread messages only the list preview is known. */
        val text: String,
        val sender: String,
        /** Null while unknown (unread messages, announcements). */
        val receiversCount: Int?,
        /** The same message reached another child of the user: sent to many. */
        val reachedOtherChild: Boolean,
        val automatic: Boolean,
        /** Epoch seconds. */
        val sentAt: Long,
        val childFirstName: String,
        /** E.g. "6a"; null when not known. */
        val className: String?,
        val announcement: Boolean,
        /** Only the list preview was judged, not the whole text. */
        val previewOnly: Boolean = false,
    )

    data class Verdict(
        val forMe: Boolean,
        val urgent: Boolean,
        /** Last day the "urgent" mark makes sense; null when not urgent. */
        val urgentUntil: LocalDate?,
    ) {
        fun urgentOn(today: LocalDate): Boolean = urgent && urgentUntil != null && !today.isAfter(urgentUntil)
    }

    fun classify(input: Input, zone: ZoneId = ZoneId.systemDefault()): Verdict {
        val s = Signals.of(input, zone)
        val forMe = !s.notMine && (
            s.childNamed || s.classNamed || s.gradeIn ||
                (!s.broadAudience && (s.rcPersonal || s.rcFew || s.rcClass || s.autoAboutChild || s.personal))
            )
        val sentDay = Instant.ofEpochSecond(input.sentAt).atZone(zone).toLocalDate()
        var until: LocalDate? = null
        fun extend(day: LocalDate) {
            if (until == null || day.isAfter(until)) until = day
        }
        if (forMe && !s.thanksOnly) {
            if (s.nearAction) extend(sentDay.plusDays(s.nearestDay.toLong()))
            if (s.personalWaiting || s.personalNear) extend(sentDay.plusDays(2))
            if (s.rejected) extend(sentDay.plusDays(3))
        }
        if (s.urgentWord && !s.notMine) extend(sentDay.plusDays(maxOf(1, minOf(s.nearestDay, 3)).toLong()))
        return Verdict(forMe, until != null, until)
    }

    /**
     * What the rules saw, for feedback reports: the verdict, the signals that were set and the
     * words the patterns matched. No names or text: the child's name shows as "[imię]".
     */
    data class Explanation(val verdict: Verdict, val signals: String, val matches: List<String>)

    fun explain(input: Input, zone: ZoneId = ZoneId.systemDefault()): Explanation {
        val s = Signals.of(input, zone)
        val facts = buildList {
            add("odbiorców=${input.receiversCount ?: "?"}")
            if (input.reachedOtherChild) add("reachedOtherChild")
            if (input.automatic) add("automatic")
            if (input.announcement) add("announcement")
            if (input.previewOnly) add("previewOnly")
            add("klasa=${input.className ?: "?"}")
            add("długość=${ownPart(input.text).length}")
        }
        return Explanation(classify(input, zone), (facts + s.describe()).joinToString(" "), matches(input))
    }

    /** Fragments the patterns matched, labelled; the child's and other children's names are masked. */
    internal fun matches(input: Input): List<String> {
        val own = ownPart(input.text)
        val low = (input.subject + "\n" + own).lowercase()
        val out = mutableListOf<String>()
        fun add(label: String, regex: Regex, text: String = low) {
            // Patterns often match a stem ("jutr"); the report shows the whole word.
            regex.findAll(text).map { m ->
                var end = m.range.last + 1
                while (end < text.length && text[end].isLetterOrDigit()) end++
                text.substring(m.range.first, end).trim()
            }.distinct().take(3).forEach { out += "$label: \"$it\"" }
        }
        if (childNamePattern(input.childFirstName)?.containsMatchIn(low) == true) out += "imię: [imię]"
        if (OTHER_CHILD.containsMatchIn(own)) out += "inne dziecko: \"[imię] ma do\""
        add("liceum", LYCEUM)
        add("liceum", LYCEUM_CASED, input.subject + "\n" + own)
        add("zakres klas", RANGE)
        add("zakres klas", FROM)
        add("zakres klas", SINGLE)
        add("prośba", REQUEST)
        add("zgoda", CONSENT)
        add("pieniądze", MONEY)
        add("odwołanie", CANCEL)
        add("termin", DEADLINE)
        add("pilne w temacie", URGENT_SUBJECT, input.subject.lowercase())
        add("pilne w treści", URGENT_BODY, own.lowercase())
        add("data", TODAY)
        add("data", TOMORROW)
        add("data", DAY_AFTER)
        add("data", WEEKDAY)
        add("data", DAY_MONTH_NAME)
        add("data", DAY_MONTH_DOT)
        add("data", ISO_DATE)
        add("data", DAY_MONTH_ROMAN)
        return out
    }

    /** The signals the rules look at; internal for tests. */
    internal class Signals private constructor(
        val rcPersonal: Boolean,
        val rcFew: Boolean,
        val rcClass: Boolean,
        val broadAudience: Boolean,
        val personal: Boolean,
        val autoAboutChild: Boolean,
        val childNamed: Boolean,
        val classNamed: Boolean,
        val gradeIn: Boolean,
        val notMine: Boolean,
        val nearestDay: Int,
        val nearAction: Boolean,
        val personalWaiting: Boolean,
        val personalNear: Boolean,
        val urgentWord: Boolean,
        val thanksOnly: Boolean,
        val rejected: Boolean,
    ) {
        /** The signals that are set, as short names. */
        fun describe(): List<String> = buildList {
            if (rcPersonal) add("rcPersonal")
            if (rcFew) add("rcFew")
            if (rcClass) add("rcClass")
            if (broadAudience) add("broadAudience")
            if (personal) add("personal")
            if (autoAboutChild) add("autoAboutChild")
            if (childNamed) add("childNamed")
            if (classNamed) add("classNamed")
            if (gradeIn) add("gradeIn")
            if (notMine) add("notMine")
            if (nearestDay != NO_DAY) add("nearestDay=$nearestDay")
            if (nearAction) add("nearAction")
            if (personalWaiting) add("personalWaiting")
            if (personalNear) add("personalNear")
            if (urgentWord) add("urgentWord")
            if (thanksOnly) add("thanksOnly")
            if (rejected) add("rejected")
        }

        companion object {
            fun of(input: Input, zone: ZoneId): Signals {
                val own = ownPart(input.text)
                val subject = input.subject.lowercase()
                val low = (input.subject + "\n" + own).lowercase()
                val rc = input.receiversCount
                val reply = subject.startsWith("re:") || subject.startsWith("odp:") || QUOTE.containsMatchIn(input.text)
                val system = input.sender == "SuperAdministrator" || "usunięta przez nadawcę" in low
                val autoAboutChild = input.automatic || input.sender == "e-Usprawiedliwienia"
                val broadAudience = (rc != null && rc >= 50) || (rc == null && input.reachedOtherChild)

                val childNamed = childNamePattern(input.childFirstName)?.containsMatchIn(low) == true
                val otherChildNamed = OTHER_CHILD.containsMatchIn(own)
                val grade = input.className?.firstOrNull()?.digitToIntOrNull()
                val classNamed = input.className != null && classNamed(low, input.className)
                val ranges = gradeRanges(low)
                val gradeIn = grade != null && ranges.any { grade in it }
                val gradeOut = grade != null && ranges.isNotEmpty() && !gradeIn
                val lyceum = !gradeIn && (LYCEUM.containsMatchIn(low) || LYCEUM_CASED.containsMatchIn(input.subject + "\n" + own))
                val notMine = system || gradeOut || lyceum || otherChildNamed

                val sentDay = Instant.ofEpochSecond(input.sentAt).atZone(zone).toLocalDate()
                val nearest = referencedDays(low, sentDay).filter { it >= 0 }.minOrNull() ?: NO_DAY
                val near = nearest <= 1
                val request = REQUEST.containsMatchIn(low)
                val consent = CONSENT.containsMatchIn(low)
                val money = MONEY.containsMatchIn(low)
                val cancel = CANCEL.containsMatchIn(low)
                val deadline = DEADLINE.containsMatchIn(low)
                val thanksOnly = own.length < 120 && "dziękuj" in low
                val personal = (rc == 1 || (rc == null && reply && !input.reachedOtherChild && !input.announcement)) &&
                    !autoAboutChild && !system
                return Signals(
                    rcPersonal = rc == 1,
                    rcFew = rc != null && rc in 2..9,
                    rcClass = rc != null && rc in 10..49,
                    broadAudience = broadAudience,
                    personal = personal,
                    autoAboutChild = autoAboutChild,
                    childNamed = childNamed,
                    classNamed = classNamed,
                    gradeIn = gradeIn,
                    notMine = notMine,
                    nearestDay = nearest,
                    nearAction = near && (request || consent || money || cancel || deadline),
                    personalWaiting = personal && !thanksOnly && ('?' in own || request),
                    personalNear = personal && near,
                    urgentWord = URGENT_SUBJECT.containsMatchIn(subject) || URGENT_BODY.containsMatchIn(own.lowercase()),
                    thanksOnly = thanksOnly,
                    rejected = "odrzucon" in low,
                )
            }
        }
    }

    private const val NO_DAY = 99

    // Java and Android disagree on whether \b and \w know Polish letters, so word edges are spelled out.
    private const val START = "(?<![\\p{L}\\p{N}])"
    private const val END = "(?![\\p{L}\\p{N}])"

    /** Librus appends the earlier messages of a thread, or a copy note, after a "-----" line. */
    private val QUOTE_SPLIT = Regex("\n-----\\s*\n(?:Użytkownik:|Kopia powyższej)")
    private val QUOTE = Regex("-----\\s*\nUżytkownik:")

    internal fun ownPart(text: String): String = QUOTE_SPLIT.split(text, 2)[0]

    private val OTHER_CHILD = Regex("${START}\\p{Lu}\\p{Ll}+(?:ka|ek|sia|siu|nia)\\s+ma\\s+do")
    private val LYCEUM = Regex("licealist|maturaln|${START}liceum$END")
    private val LYCEUM_CASED = Regex("${START}LO$END|klas[ay]? 4P")
    private val REQUEST = Regex(
        "proszę o (kontakt|potwierdzenie|informację|wskazanie|podejście|dokument)|bardzo proszę,? aby|proszę,? aby|należy|przynieś|przyniosły|prosimy o",
    )
    private val CONSENT = Regex("zgod[yaę]|podpisan")
    private val MONEY = Regex("\\d+\\s?zł|wpłat|płatnoś|należnoś")
    private val CANCEL = Regex("nie odbęd|odwołan|nie ma zajęć|przeniesion|zmiana terminu|nieobowiązując")
    private val DEADLINE = Regex("najpóźniej|do dnia|nieprzekraczaln|termin\\p{L}* (płatności|zapisu)|do (poniedział|wtork|środ|czwart|piąt)")
    private val URGENT_SUBJECT = Regex("pilne|pilnie|ważne|!!!")
    private val URGENT_BODY = Regex("${START}(pilne|pilnie)$END|jak najszybciej|natychmiast")

    /** Common short forms; the stem of the full name already covers its inflected forms. */
    private val DIMINUTIVES = mapOf(
        "aleksandra" to listOf("ola", "oli", "olę", "olą", "olu"),
        "aleksander" to listOf("olek", "olka", "olku"),
        "anna" to listOf("ania", "anię", "anią", "aniu"),
        "antonina" to listOf("antosia", "antosi", "antosię", "antosiu", "tosia", "tosi", "tosię", "tosiu"),
        "antoni" to listOf("antek", "antka", "antku"),
        "barbara" to listOf("basia", "basi"),
        "franciszek" to listOf("franek", "franka", "franku"),
        "hanna" to listOf("hania", "hani", "haniu"),
        "jakub" to listOf("kuba", "kuby", "kubo"),
        "jan" to listOf("janek", "janka", "jasiu", "jasia"),
        "julia" to listOf("julka", "julki", "julciu"),
        "katarzyna" to listOf("kasia", "kasi", "kasiu"),
        "magdalena" to listOf("magda", "magdy", "madzi"),
        "maja" to listOf("majka", "majki"),
        "małgorzata" to listOf("małgosia", "małgosi", "małgosię", "gosia", "gosi", "gosię", "gosiu"),
        "maria" to listOf("marysia", "marysi", "marysiu"),
        "michał" to listOf("michaś", "michasi"),
        "natalia" to listOf("natalka", "natalki"),
        "piotr" to listOf("piotrek", "piotrka", "piotrusi"),
        "stanisław" to listOf("staś", "stasia", "stasiu"),
        "szymon" to listOf("szymek", "szymka"),
        "wiktoria" to listOf("wiktorka", "wiki"),
        "wojciech" to listOf("wojtek", "wojtka", "wojtku"),
        "zofia" to listOf("zosia", "zosi", "zosię", "zosią", "zosiu"),
        "zuzanna" to listOf("zuzia", "zuzi", "zuzię", "zuzią", "zuziu"),
    )

    /**
     * The name's stem at the start of a word catches its inflected forms ("Zosi", "Zofią"); short
     * forms must match whole words, so "Ola" doesn't fire on "olimpiada".
     */
    internal fun childNamePattern(firstName: String): Regex? {
        val name = firstName.trim().lowercase()
        if (name.length < 3) return null
        val stem = if (name.length > 4) name.dropLast(1) else name
        val short = DIMINUTIVES[name].orEmpty().joinToString("") { "|" + Regex.escape(it) + END }
        return Regex("$START(?:${Regex.escape(stem)}$short)")
    }

    private val ROMAN = listOf("", "i", "ii", "iii", "iv", "v", "vi", "vii", "viii")

    private fun classNamed(low: String, className: String): Boolean {
        val cls = className.lowercase().filterNot { it.isWhitespace() }
        if (cls.length < 2) return false
        val number = cls.dropLast(1)
        val letter = cls.last()
        val roman = number.toIntOrNull()?.let { ROMAN.getOrNull(it) }
        val numberAlt = if (roman != null && roman.isNotEmpty()) "(?:$number|$roman)" else Regex.escape(number)
        return Regex("$START$numberAlt\\s?$letter$END").containsMatchIn(low) ||
            Regex("${START}klas[ayi]?\\s+$numberAlt$END(?!\\s*[-–])").containsMatchIn(low)
    }

    private const val G = "(viii|vii|vi|iv|v|iii|ii|i|\\d)"
    private val RANGE = Regex("${START}kl(?:as[ayi]?|\\.)?\\s+$G$END\\s*(?:-|–|i|do)\\s*$G$END")
    private val FROM = Regex("${START}od\\s+kl(?:as[ayi]?|\\.)?\\s*(\\d)")
    private val SINGLE = Regex("${START}dla\\s+(?:uczniów\\s+)?klas[ayi]?\\s+$G$END(?!\\s*[-–\\p{L}])")

    private fun gradeNumber(token: String): Int? = token.toIntOrNull() ?: ROMAN.indexOf(token).takeIf { it > 0 }

    /** Grade ranges the text is addressed to: "klas 1-3", "kl. IV-VIII", "klas VII i VIII", "od kl. 2". */
    internal fun gradeRanges(low: String): List<IntRange> {
        val out = mutableListOf<IntRange>()
        RANGE.findAll(low).forEach { m ->
            val a = gradeNumber(m.groupValues[1])
            val b = gradeNumber(m.groupValues[2])
            if (a != null && b != null && a <= b) out += a..b
        }
        FROM.findAll(low).forEach { out += it.groupValues[1].toInt()..8 }
        SINGLE.findAll(low).forEach { m -> gradeNumber(m.groupValues[1])?.let { out += it..it } }
        return out
    }

    private val MONTHS = listOf(
        "stycz" to 1, "lut" to 2, "mar" to 3, "kwie" to 4, "maj" to 5, "czerw" to 6, "lip" to 7, "sierp" to 8,
        "wrze" to 9, "paźdz" to 10, "pażdz" to 10, "listop" to 11, "grud" to 12,
    )
    private val WEEKDAYS = listOf("poniedział" to 1, "wtor" to 2, "środ" to 3, "czwart" to 4, "piąt" to 5, "sobot" to 6, "niedziel" to 7)
    private val TODAY = Regex("${START}(dziś|dzisiaj|dzisiejsz|teraz|właśnie|za około godzinę)")
    private val TOMORROW = Regex("${START}(jutr|jutrzejsz)")
    private val DAY_AFTER = Regex("${START}pojutrze")
    private val WEEKDAY = Regex(
        "${START}(?:w|we|na|do|najbliższ\\p{L}*|ten|tę|ta)\\s+(" + WEEKDAYS.joinToString("|") { it.first } + ")",
    )
    private val DAY_MONTH_NAME = Regex("$START(\\d{1,2})\\s+(" + MONTHS.joinToString("|") { it.first } + ")")
    private val DAY_MONTH_DOT = Regex("$START(\\d{1,2})\\.(\\d{1,2})(?:\\.\\d{2,4})?")
    private val ISO_DATE = Regex("${START}20\\d\\d-(\\d\\d)-(\\d\\d)")
    private val DAY_MONTH_ROMAN = Regex("$START(\\d{1,2})\\s+(xii|xi|x|ix|viii|vii|vi|v|iv|iii|ii|i)$END")
    private val ROMAN_MONTHS = listOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x", "xi", "xii")

    /** Days from the send date to each date the text names (0 = that day). */
    internal fun referencedDays(low: String, sent: LocalDate): List<Int> {
        val days = mutableListOf<Int>()
        if (TODAY.containsMatchIn(low)) days += 0
        if (TOMORROW.containsMatchIn(low)) days += 1
        if (DAY_AFTER.containsMatchIn(low)) days += 2
        WEEKDAY.findAll(low).forEach { m ->
            val wd = WEEKDAYS.first { it.first == m.groupValues[1] }.second
            val delta = Math.floorMod(wd - sent.dayOfWeek.value, 7)
            days += if (delta == 0) 7 else delta
        }
        DAY_MONTH_NAME.findAll(low).forEach { m ->
            delta(sent, m.groupValues[1].toInt(), MONTHS.first { it.first == m.groupValues[2] }.second)?.let { days += it }
        }
        DAY_MONTH_DOT.findAll(low).forEach { m -> delta(sent, m.groupValues[1].toInt(), m.groupValues[2].toInt())?.let { days += it } }
        ISO_DATE.findAll(low).forEach { m -> delta(sent, m.groupValues[2].toInt(), m.groupValues[1].toInt())?.let { days += it } }
        DAY_MONTH_ROMAN.findAll(low).forEach { m ->
            delta(sent, m.groupValues[1].toInt(), ROMAN_MONTHS.indexOf(m.groupValues[2]) + 1)?.let { days += it }
        }
        return days
    }

    /** Days to the nearest such date around [sent]; dates without a year may fall in the next or last year. */
    private fun delta(sent: LocalDate, day: Int, month: Int): Int? {
        if (month !in 1..12 || day !in 1..31) return null
        for (year in listOf(sent.year, sent.year + 1, sent.year - 1)) {
            val date = runCatching { LocalDate.of(year, month, day) }.getOrNull() ?: return null
            val d = java.time.temporal.ChronoUnit.DAYS.between(sent, date).toInt()
            if (d in -199..199) return d
        }
        return null
    }
}
