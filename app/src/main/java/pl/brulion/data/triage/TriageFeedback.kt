package pl.brulion.data.triage

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import pl.brulion.data.Diagnostics
import pl.brulion.data.db.BrulionDatabase
import pl.brulion.data.db.TriageFeedbackEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * The user's corrections to [Triage]: they override the rules on this phone and are listed in the
 * diagnostics report, so the rules can be tuned on cases from other schools.
 */
class TriageFeedback(private val db: BrulionDatabase) : Diagnostics.Section {
    private val dao get() = db.triageFeedbackDao()

    /** Feedback of one profile, keyed by [key]. */
    fun observe(profileId: Long): Flow<Map<String, TriageFeedbackEntity>> =
        dao.observe(profileId).map { rows -> rows.associateBy { key(it.kind, it.itemId) } }

    fun observeOne(profileId: Long, kind: String, itemId: String): Flow<TriageFeedbackEntity?> =
        dao.observeOne(profileId, kind, itemId)

    val unreportedCount: Flow<Int> get() = dao.observeUnreportedCount()

    suspend fun get(profileId: Long, kind: String, itemId: String): TriageFeedbackEntity? = dao.get(profileId, kind, itemId)

    /**
     * Saves the user's verdict next to what the rules saw. [includeText] adds the subject and the
     * message's own text (without quoted earlier messages) to the report.
     */
    suspend fun save(
        profileId: Long,
        kind: String,
        itemId: String,
        input: Triage.Input,
        forMe: Boolean,
        urgent: Boolean,
        comment: String?,
        includeText: Boolean,
    ) {
        val explanation = Triage.explain(input)
        dao.upsert(
            TriageFeedbackEntity(
                profileId = profileId,
                kind = kind,
                itemId = itemId,
                ruleForMe = explanation.verdict.forMe,
                ruleUrgent = explanation.verdict.urgent,
                forMe = forMe,
                urgent = urgent,
                rulesVersion = Triage.RULES_VERSION,
                signals = explanation.signals,
                matches = explanation.matches.joinToString("\n"),
                comment = comment?.trim()?.takeIf { it.isNotEmpty() },
                text = if (includeText) (input.subject + "\n" + Triage.ownPart(input.text)).take(MAX_TEXT) else null,
                createdAt = Instant.now().epochSecond,
                reportedAt = null,
            ),
        )
    }

    suspend fun remove(profileId: Long, kind: String, itemId: String) = dao.delete(profileId, kind, itemId)

    private var builtAt = 0L

    override suspend fun reportText(): String? {
        val rows = dao.unreported()
        builtAt = Instant.now().epochSecond
        if (rows.isEmpty()) return null
        return buildString {
            val corrected = rows.count { !it.agrees }
            appendLine("Ocena reguł (wersja ${Triage.RULES_VERSION}): ${rows.size}, w tym poprawionych $corrected")
            rows.forEachIndexed { index, row ->
                appendLine()
                val day = Instant.ofEpochSecond(row.createdAt).atZone(ZoneId.systemDefault()).format(Day)
                val what = if (row.kind == TriageFeedbackEntity.ANNOUNCEMENT) "ogłoszenie" else "wiadomość"
                appendLine("${index + 1}. $day, $what, reguły v${row.rulesVersion}${if (row.agrees) ", zgodne" else ""}")
                appendLine("   reguły:      ${describe(row.ruleForMe, row.ruleUrgent)}")
                appendLine("   użytkownik:  ${describe(row.forMe, row.urgent)}")
                appendLine("   sygnały:     ${row.signals}")
                if (row.matches.isNotBlank()) appendLine("   dopasowania: ${row.matches.lines().joinToString("; ")}")
                row.comment?.let { appendLine("   komentarz:   ${it.replace("\n", " ")}") }
                row.text?.let { appendLine("   treść:\n" + it.lines().joinToString("\n") { line -> "     | $line" }) }
            }
        }
    }

    override suspend fun reported() = dao.markReported(upTo = builtAt, at = Instant.now().epochSecond)

    private fun describe(forMe: Boolean, urgent: Boolean) =
        (if (forMe) "do mnie" else "nie do mnie") + ", " + (if (urgent) "pilne" else "niepilne")

    companion object {
        private const val MAX_TEXT = 3000
        private val Day = DateTimeFormatter.ofPattern("yyyy-MM-dd")

        fun key(kind: String, itemId: String) = "$kind:$itemId"
    }
}

/**
 * The verdict as the user corrected it. Marked urgent by the user alone, it stays urgent through
 * the next day; the rules' own deadline is kept when both agree.
 */
fun Triage.Verdict.correctedBy(feedback: TriageFeedbackEntity?, zone: ZoneId = ZoneId.systemDefault()): Triage.Verdict {
    if (feedback == null) return this
    val until: LocalDate? = when {
        !feedback.urgent -> null
        urgent && urgentUntil != null -> urgentUntil
        else -> Instant.ofEpochSecond(feedback.createdAt).atZone(zone).toLocalDate().plusDays(1)
    }
    return Triage.Verdict(feedback.forMe, feedback.urgent, until)
}
