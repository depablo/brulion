package pl.brulion.ui.messages

import pl.brulion.data.db.TriageFeedbackEntity
import pl.brulion.data.triage.TriageFeedback
import pl.brulion.data.triage.correctedBy
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Attachment
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.brulion.R
import pl.brulion.data.childKey
import pl.brulion.data.db.InboxMessage
import pl.brulion.data.db.MessageAudience
import pl.brulion.data.db.ProfileEntity
import pl.brulion.data.db.SentMessageEntity
import pl.brulion.data.matchesQuery
import pl.brulion.data.triage.triage
import pl.brulion.librus.MessageHtml
import pl.brulion.ui.common.NameAvatar
import pl.brulion.ui.common.SearchField
import pl.brulion.ui.common.UrgentBadge
import pl.brulion.ui.common.TriageFilterChips
import pl.brulion.ui.common.appContainer
import pl.brulion.ui.common.formatTimestamp
import pl.brulion.ui.common.rememberToday

/** The inbox ("Odebrane") and the sent folder ("Wysłane") of the messages tab. */
enum class MessageFolder { INBOX, SENT }

@Composable
fun MessagesTab(profileId: Long, onOpen: (messageId: Long) -> Unit, onOpenSent: (messageId: Long) -> Unit, onCompose: () -> Unit) {
    val db = appContainer().database
    val messages by remember(profileId) { db.messageDao().observeInbox(profileId) }.collectAsStateWithLifecycle(null)
    val sent by remember(profileId) { db.sentMessageDao().observeAll(profileId) }.collectAsStateWithLifecycle(null)
    val profiles by appContainer().accounts.allProfiles.collectAsStateWithLifecycle(emptyList())
    val bodies by remember(profileId) { db.messageDao().observeBodies(profileId) }.collectAsStateWithLifecycle(emptyList())
    var query by rememberSaveable(profileId) { mutableStateOf("") }
    var folder by rememberSaveable(profileId) { mutableStateOf(MessageFolder.INBOX) }
    var forMeOnly by rememberSaveable(profileId) { mutableStateOf(false) }
    var urgentOnly by rememberSaveable(profileId) { mutableStateOf(false) }
    val triageEnabled by appContainer().settings.triageEnabled.collectAsStateWithLifecycle()
    val today = rememberToday()
    val all = messages ?: return
    // Bodies are only known for messages opened or fetched in the background.
    val bodyOf = remember(bodies) { bodies.associate { it.messageId to it.body } }
    val profile = profiles.firstOrNull { it.id == profileId }
    val feedbackStore = appContainer().triageFeedback
    val feedback by remember(profileId) { feedbackStore.observe(profileId) }.collectAsStateWithLifecycle(emptyMap())
    val verdicts = remember(all, bodyOf, profiles, triageEnabled, feedback) {
        if (!triageEnabled || profile == null) emptyMap()
        else all.associate {
            val corrected = feedback[TriageFeedback.key(TriageFeedbackEntity.MESSAGE, it.message.id.toString())]
            it.message.id to it.triage(profile, profiles, bodyOf[it.message.id]).correctedBy(corrected)
        }
    }
    val filterForMe = triageEnabled && forMeOnly
    val filterUrgent = triageEnabled && urgentOnly
    val list = remember(all, bodyOf, query, verdicts, filterForMe, filterUrgent) {
        all.filter {
            (!filterForMe || verdicts[it.message.id]?.forMe == true) &&
                (!filterUrgent || verdicts[it.message.id]?.urgent == true) &&
                matchesQuery(query, it.message.senderName, it.message.subject, it.message.preview, bodyOf[it.message.id])
        }
    }
    val sentList = remember(sent, query) {
        sent.orEmpty().filter { matchesQuery(query, it.recipients, it.subject, it.preview) }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 88.dp)) {
            item(key = "folders") {
                FolderChips(
                    selected = folder,
                    onSelect = { folder = it },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            item(key = "search") {
                SearchField(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = stringResource(R.string.messages_search),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (folder == MessageFolder.INBOX) {
                if (triageEnabled) {
                    item(key = "triageFilters") {
                        TriageFilterChips(
                            forMeOnly = forMeOnly,
                            onForMeOnly = { forMeOnly = it },
                            urgentOnly = urgentOnly,
                            onUrgentOnly = { urgentOnly = it },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                }
                if (all.isEmpty()) item { EmptyLine(R.string.messages_empty) }
                if (all.isNotEmpty() && list.isEmpty()) {
                    val empty = when {
                        query.isNotBlank() -> R.string.search_nothing
                        filterUrgent -> R.string.triage_urgent_empty
                        filterForMe -> R.string.triage_for_me_empty
                        else -> R.string.search_nothing
                    }
                    item { EmptyLine(empty) }
                }
                items(list, key = { it.message.id }) { item ->
                    val verdict = verdicts[item.message.id]
                    val urgent = verdict?.urgentOn(today) == true
                    // Past deadlines only show while looking for urgent ones, to check the rules.
                    val urgentPast = filterUrgent && !urgent && verdict?.urgent == true
                    MessageRow(item, profiles, Modifier.clickable { onOpen(item.message.id) }, urgent = urgent, urgentPast = urgentPast)
                }
            } else {
                if (sent.isNullOrEmpty()) item { EmptyLine(R.string.messages_sent_empty) }
                if (!sent.isNullOrEmpty() && sentList.isEmpty()) item { EmptyLine(R.string.search_nothing) }
                items(sentList, key = { it.id }) { SentRow(it, Modifier.clickable { onOpenSent(it.id) }) }
            }
        }
        ExtendedFloatingActionButton(
            onClick = onCompose,
            icon = { Icon(Icons.Outlined.Edit, null) },
            text = { Text(stringResource(R.string.compose_title)) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolderChips(
    selected: MessageFolder,
    onSelect: (MessageFolder) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = selected == MessageFolder.INBOX,
            onClick = { onSelect(MessageFolder.INBOX) },
            label = { Text(stringResource(R.string.messages_folder_inbox)) },
        )
        FilterChip(
            selected = selected == MessageFolder.SENT,
            onClick = { onSelect(MessageFolder.SENT) },
            label = { Text(stringResource(R.string.messages_folder_sent)) },
        )
    }
}

@Composable
private fun EmptyLine(text: Int) {
    Text(stringResource(text), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Who has read a sent message, as one line: a count for several recipients, else the date. */
@Composable
internal fun sentReadStatus(message: SentMessageEntity): String {
    val readBy = message.readCount
    val receivers = message.receiversCount
    val read = message.readAt
    return when {
        receivers != null && receivers > 1 && readBy != null && readBy > 0 ->
            stringResource(R.string.messages_read_by, readBy, receivers)
        receivers != null && receivers > 1 && readBy == 0 -> stringResource(R.string.messages_unread_sent)
        read != null -> stringResource(R.string.messages_read_at, formatTimestamp(read))
        else -> stringResource(R.string.messages_unread_sent)
    }
}

/** A sent message: who got it, and whether anyone has read it yet. */
@Composable
private fun SentRow(message: SentMessageEntity, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = message.subject.ifBlank { stringResource(R.string.messages_no_subject) },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(formatTimestamp(message.sentAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            text = stringResource(R.string.messages_sent_to, message.recipients.ifBlank { stringResource(R.string.messages_recipient_unknown) }),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = sentReadStatus(message),
            style = MaterialTheme.typography.bodySmall,
            color = if (message.readAt != null || (message.readCount ?: 0) > 0) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
fun MessageRow(
    item: InboxMessage,
    profiles: List<ProfileEntity>,
    modifier: Modifier = Modifier,
    urgent: Boolean = false,
    urgentPast: Boolean = false,
) {
    val message = item.message
    val unread = item.unread
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
        NameAvatar(message.senderName, size = 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = message.senderName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (urgent || urgentPast) UrgentBadge(Modifier.padding(start = 8.dp), past = !urgent)
                AudienceBadge(item.audience)
                Text(
                    text = formatTimestamp(message.sentAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (unread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = message.subject,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (message.hasAttachments) {
                    Icon(
                        Icons.Outlined.Attachment,
                        contentDescription = stringResource(R.string.messages_attachment),
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (unread) {
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                }
            }
            alsoInText(item, profiles)?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            if (message.preview.isNotBlank()) {
                Text(
                    text = MessageHtml.toPlainText(message.preview).replace('\n', ' '),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Short hint next to the date: written to me only, or roughly to how many people. */
@Composable
private fun AudienceBadge(audience: MessageAudience) {
    val icon = when (audience) {
        MessageAudience.Direct -> Icons.Outlined.Person
        is MessageAudience.Group, MessageAudience.Several -> Icons.Outlined.Groups
        MessageAudience.Unknown -> return
    }
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.padding(start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = audienceText(audience), modifier = Modifier.size(14.dp), tint = color)
        val label = when (audience) {
            MessageAudience.Direct -> stringResource(R.string.audience_direct_short)
            is MessageAudience.Group -> when (audience.size) {
                MessageAudience.GroupSize.Few -> stringResource(R.string.audience_few_short)
                MessageAudience.GroupSize.Class -> stringResource(R.string.audience_class_short)
                MessageAudience.GroupSize.Many -> stringResource(R.string.audience_many_short)
            }
            else -> null
        }
        if (label != null) {
            Spacer(Modifier.width(3.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = color)
        }
    }
}

@Composable
fun audienceText(audience: MessageAudience): String? = when (audience) {
    MessageAudience.Direct -> stringResource(R.string.audience_direct)
    is MessageAudience.Group -> stringResource(R.string.audience_group, audience.count)
    MessageAudience.Several -> stringResource(R.string.audience_several)
    MessageAudience.Unknown -> null
}

/**
 * "Też u: Ola, Zosia" when the same message reached the user's other children; the
 * other account of the same child doesn't count.
 */
@Composable
fun alsoInText(item: InboxMessage, profiles: List<ProfileEntity>): String? {
    if (item.alsoIn.isEmpty()) return null
    val byId = profiles.associateBy { it.id }
    val own = byId[item.message.profileId]?.let(::childKey)
    val names = item.alsoIn.mapNotNull(byId::get)
        .filter { childKey(it) != own }
        .distinctBy(::childKey)
        .map { it.studentName.substringBefore(' ') }
    if (names.isEmpty()) return null
    return stringResource(R.string.messages_also_in, names.joinToString(", "))
}
