package pl.brulion.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * The user's own verdict on how [pl.brulion.data.triage.Triage] judged a message or announcement.
 * It overrides the rules on this phone and goes into the diagnostics report. What the rules saw is
 * kept as signals and matched words; the text itself only when the user chose to include it.
 */
@Entity(
    tableName = "triage_feedback",
    primaryKeys = ["profileId", "kind", "itemId"],
    foreignKeys = [ForeignKey(ProfileEntity::class, ["id"], ["profileId"], onDelete = ForeignKey.CASCADE)],
)
data class TriageFeedbackEntity(
    val profileId: Long,
    val kind: String,
    /** Message id or announcement id. */
    val itemId: String,
    val ruleForMe: Boolean,
    val ruleUrgent: Boolean,
    val forMe: Boolean,
    val urgent: Boolean,
    val rulesVersion: Int,
    val signals: String,
    /** One matched fragment per line. */
    val matches: String,
    val comment: String?,
    /** Subject and text, only when the user agreed to send them. */
    val text: String?,
    /** Epoch seconds. */
    val createdAt: Long,
    /** When it last went into a report; null until then. */
    val reportedAt: Long?,
) {
    val agrees: Boolean get() = forMe == ruleForMe && urgent == ruleUrgent

    companion object {
        const val MESSAGE = "message"
        const val ANNOUNCEMENT = "announcement"
    }
}

@Dao
interface TriageFeedbackDao {
    @Upsert
    suspend fun upsert(row: TriageFeedbackEntity)

    @Query("SELECT * FROM triage_feedback WHERE profileId = :profileId")
    fun observe(profileId: Long): Flow<List<TriageFeedbackEntity>>

    @Query("SELECT * FROM triage_feedback WHERE profileId = :profileId AND kind = :kind AND itemId = :itemId")
    fun observeOne(profileId: Long, kind: String, itemId: String): Flow<TriageFeedbackEntity?>

    @Query("SELECT * FROM triage_feedback WHERE profileId = :profileId AND kind = :kind AND itemId = :itemId")
    suspend fun get(profileId: Long, kind: String, itemId: String): TriageFeedbackEntity?

    @Query("SELECT * FROM triage_feedback WHERE reportedAt IS NULL ORDER BY createdAt")
    suspend fun unreported(): List<TriageFeedbackEntity>

    @Query("SELECT COUNT(*) FROM triage_feedback WHERE reportedAt IS NULL")
    fun observeUnreportedCount(): Flow<Int>

    @Query("UPDATE triage_feedback SET reportedAt = :at WHERE reportedAt IS NULL AND createdAt <= :upTo")
    suspend fun markReported(upTo: Long, at: Long)

    @Query("DELETE FROM triage_feedback WHERE profileId = :profileId AND kind = :kind AND itemId = :itemId")
    suspend fun delete(profileId: Long, kind: String, itemId: String)
}
