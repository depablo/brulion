package pl.brulion.data.triage

import kotlinx.coroutines.flow.first
import pl.brulion.data.childKey
import pl.brulion.data.db.AnnouncementEntity
import pl.brulion.data.db.BrulionDatabase
import pl.brulion.data.db.FeedEntryEntity
import pl.brulion.data.db.FeedKind
import pl.brulion.data.db.InboxMessage
import pl.brulion.data.db.ProfileEntity
import pl.brulion.librus.MessageHtml
import java.time.ZoneId

/**
 * [Triage] for a received message as seen from [profile]. [body] is the full text when the message
 * was opened (or fetched after being read); without it only the list preview is judged.
 */
fun InboxMessage.triage(profile: ProfileEntity, profiles: List<ProfileEntity>, body: String?): Triage.Verdict {
    val byId = profiles.associateBy { it.id }
    val own = childKey(profile)
    // The other account of the same child gets the same messages; only another child means "many".
    val otherChild = alsoIn.mapNotNull(byId::get).any { childKey(it) != own }
    return Triage.classify(
        Triage.Input(
            subject = message.subject,
            text = MessageHtml.toPlainText(body ?: message.preview),
            sender = message.senderName,
            receiversCount = receiversCount,
            reachedOtherChild = otherChild,
            automatic = message.automatic,
            sentAt = message.sentAt,
            childFirstName = profile.studentName.substringBefore(' '),
            className = profile.className,
            announcement = false,
        ),
        ZoneId.systemDefault(),
    )
}

fun AnnouncementEntity.triage(profile: ProfileEntity): Triage.Verdict = Triage.classify(
    Triage.Input(
        subject = subject,
        text = content,
        sender = authorName.orEmpty(),
        receiversCount = null,
        reachedOtherChild = false,
        automatic = false,
        sentAt = addedAt,
        childFirstName = profile.studentName.substringBefore(' '),
        className = profile.className,
        announcement = true,
    ),
    ZoneId.systemDefault(),
)

/**
 * [Triage] for the message or announcement behind a feed entry; null for other kinds or when the
 * record is gone. Used where only the feed is at hand, such as notifications.
 */
suspend fun BrulionDatabase.triageFor(entry: FeedEntryEntity, profiles: List<ProfileEntity>): Triage.Verdict? {
    val profile = profiles.firstOrNull { it.id == entry.profileId } ?: return null
    return when (entry.kind) {
        FeedKind.MESSAGE -> {
            val id = entry.targetId ?: return null
            val message = messageDao().observeInboxMessage(profile.id, id).first() ?: return null
            message.triage(profile, profiles, messageDao().observeBody(profile.id, id).first()?.body)
        }
        FeedKind.ANNOUNCEMENT ->
            announcementDao().observeAll(profile.id).first().firstOrNull { it.id == entry.refKey }?.triage(profile)
        else -> null
    }
}
