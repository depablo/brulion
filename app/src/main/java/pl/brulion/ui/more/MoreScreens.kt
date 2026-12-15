package pl.brulion.ui.more

import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material3.SwipeToDismissBoxState
import pl.brulion.ui.common.TriageFilterChips
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import pl.brulion.data.db.TriageFeedbackEntity
import pl.brulion.data.triage.TriageFeedback
import pl.brulion.data.triage.correctedBy
import pl.brulion.data.triage.triageInput
import pl.brulion.ui.common.TriageFeedbackRow
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.brulion.R
import pl.brulion.data.db.AnnouncementEntity
import pl.brulion.data.db.AttendanceCategory
import pl.brulion.data.db.AttendanceEntity
import pl.brulion.data.db.NoteEntity
import pl.brulion.data.db.NotePolarity
import pl.brulion.data.db.ProfileEntity
import pl.brulion.data.justifications.JUSTIFIABLE_CATEGORIES
import pl.brulion.data.matchesQuery
import pl.brulion.data.triage.triage
import pl.brulion.ui.common.EmptyState
import pl.brulion.ui.common.NewBadge
import pl.brulion.ui.common.ProfileDetailScaffold
import pl.brulion.ui.common.SearchField
import pl.brulion.ui.common.UrgentBadge
import pl.brulion.ui.common.appContainer
import pl.brulion.ui.common.formatLong
import pl.brulion.ui.common.formatShort
import pl.brulion.ui.common.formatTimestamp
import pl.brulion.ui.common.isFresh
import pl.brulion.ui.common.rememberCopier
import pl.brulion.ui.common.rememberLinkedText
import pl.brulion.ui.common.rememberToday
import pl.brulion.ui.events.EventRow
import java.time.LocalDate

private val ListPadding = PaddingValues(16.dp)

/** The tabs on the announcements screen, in the order they appear. */
private object AnnouncementTab {
    const val ALL = 0
    const val IMPORTANT = 1
    const val HIDDEN = 2
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnouncementsScreen(onBack: () -> Unit) {
    ProfileDetailScaffold(stringResource(R.string.section_announcements), onBack) { profile ->
        val container = appContainer()
        val announcements = container.announcements
        val scope = rememberCoroutineScope()
        val split by remember(profile.id) { announcements.observe(profile.id) }.collectAsStateWithLifecycle(null)
        val words by container.settings.mutedWords.collectAsStateWithLifecycle()
        var tab by rememberSaveable { mutableIntStateOf(AnnouncementTab.ALL) }
        var editWords by rememberSaveable { mutableStateOf(false) }
        var query by rememberSaveable { mutableStateOf("") }
        var forMeOnly by rememberSaveable(profile.id) { mutableStateOf(false) }
        var urgentOnly by rememberSaveable(profile.id) { mutableStateOf(false) }
        val snackbar = remember { SnackbarHostState() }
        val hiddenMessage = stringResource(R.string.announcements_hidden_snackbar)
        val undoLabel = stringResource(R.string.undo)
        // Hiding is easy to do by accident (a swipe while scrolling), so it can always be undone.
        val hide: (String) -> Unit = { id ->
            scope.launch {
                announcements.hide(id)
                snackbar.currentSnackbarData?.dismiss()
                val result = snackbar.showSnackbar(hiddenMessage, actionLabel = undoLabel, duration = SnackbarDuration.Long)
                if (result == SnackbarResult.ActionPerformed) announcements.show(id)
            }
        }
        val triageEnabled by container.settings.triageEnabled.collectAsStateWithLifecycle()
        val today = rememberToday()
        val (allVisible, hidden, important) = split ?: return@ProfileDetailScaffold
        val feedback by remember(profile.id) { container.triageFeedback.observe(profile.id) }.collectAsStateWithLifecycle(emptyMap())
        val verdicts = remember(allVisible, profile, triageEnabled, feedback) {
            if (!triageEnabled) emptyMap()
            else allVisible.associate {
                it.id to it.triage(profile).correctedBy(feedback[TriageFeedback.key(TriageFeedbackEntity.ANNOUNCEMENT, it.id)])
            }
        }
        val filterForMe = triageEnabled && forMeOnly && tab != AnnouncementTab.HIDDEN
        val filterUrgent = triageEnabled && urgentOnly && tab != AnnouncementTab.HIDDEN
        if (allVisible.isEmpty() && hidden.isEmpty()) {
            EmptyState(Icons.Outlined.Campaign, stringResource(R.string.announcements_empty))
            return@ProfileDetailScaffold
        }
        val matching = allVisible.filter {
            (!filterForMe || verdicts[it.id]?.forMe == true) &&
                (!filterUrgent || verdicts[it.id]?.urgent == true) &&
                matchesQuery(query, it.subject, it.content, it.authorName)
        }
        val shown = if (tab == AnnouncementTab.IMPORTANT) matching.filter { it.id in important } else matching
        val shownHidden = hidden.filter { matchesQuery(query, it.announcement.subject, it.announcement.content, it.announcement.authorName) }
        val tabLabels = listOf(
            stringResource(R.string.announcements_tab_count, stringResource(R.string.announcements_tab_all), allVisible.size),
            stringResource(R.string.announcements_tab_count, stringResource(R.string.announcements_tab_important), important.size),
            stringResource(R.string.announcements_tab_count, stringResource(R.string.announcements_tab_hidden), hidden.size),
        )
        Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item(key = "tabs") {
                    SecondaryTabRow(selectedTabIndex = tab) {
                        tabLabels.forEachIndexed { index, label ->
                            Tab(selected = tab == index, onClick = { tab = index }, text = { Text(label, maxLines = 1) })
                        }
                    }
                }
                item(key = "search") {
                    SearchField(query = query, onQueryChange = { query = it }, placeholder = stringResource(R.string.announcements_search))
                }
                if (triageEnabled && tab != AnnouncementTab.HIDDEN) {
                    item(key = "triageFilters") {
                        TriageFilterChips(
                            forMeOnly = forMeOnly,
                            onForMeOnly = { forMeOnly = it },
                            urgentOnly = urgentOnly,
                            onUrgentOnly = { urgentOnly = it },
                        )
                    }
                }
                if (tab == AnnouncementTab.HIDDEN) {
                    if (shownHidden.isEmpty()) {
                        item { Text(stringResource(if (hidden.isEmpty()) R.string.announcements_hidden_empty else R.string.search_nothing), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    items(shownHidden, key = { "h" + it.announcement.id }) { (announcement, mutedBy) ->
                        AnnouncementCard(announcement, dimmed = true) {
                            if (mutedBy == null) {
                                TextButton(onClick = { scope.launch { announcements.show(announcement.id) } }) {
                                    Text(stringResource(R.string.announcements_restore))
                                }
                            } else {
                                Text(
                                    stringResource(R.string.announcements_muted_by, mutedBy),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    if (shown.isEmpty()) {
                        val text = when {
                            query.isNotBlank() -> R.string.search_nothing
                            filterUrgent -> R.string.triage_urgent_empty
                            filterForMe -> R.string.triage_for_me_empty
                            tab == AnnouncementTab.IMPORTANT -> R.string.announcements_important_empty
                            else -> R.string.search_nothing
                        }
                        item { Text(stringResource(text), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    // A long swipe to the left hides the card; the snackbar and the hidden tab bring it back.
                    items(shown, key = { it.id }) { announcement ->
                        val isImportant = announcement.id in important
                        val verdict = verdicts[announcement.id]
                        val urgent = verdict?.urgentOn(today) == true
                        SwipeToHide(onHide = { hide(announcement.id) }) {
                            AnnouncementCard(
                                announcement,
                                important = isImportant,
                                urgent = urgent,
                                urgentPast = filterUrgent && !urgent && verdict?.urgent == true,
                                triage = {
                                    TriageFeedbackRow(
                                        profileId = profile.id,
                                        kind = TriageFeedbackEntity.ANNOUNCEMENT,
                                        itemId = announcement.id,
                                        input = remember(announcement, profile) { announcement.triageInput(profile) },
                                    )
                                },
                            ) {
                                TextButton(onClick = {
                                    scope.launch {
                                        if (isImportant) announcements.unmarkImportant(announcement.id)
                                        else announcements.markImportant(announcement.id)
                                    }
                                }) {
                                    Text(stringResource(if (isImportant) R.string.announcements_important_unmark else R.string.announcements_important_mark))
                                }
                                TextButton(onClick = { hide(announcement.id) }) {
                                    Text(stringResource(R.string.announcements_hide))
                                }
                            }
                        }
                    }
                }
                item(key = "words") {
                    TextButton(onClick = { editWords = true }) {
                        Text(
                            if (words.isEmpty()) stringResource(R.string.announcements_words_none)
                            else stringResource(R.string.announcements_words, words.joinToString(", "))
                        )
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
        if (editWords) {
            MutedWordsDialog(words, onDismiss = { editWords = false }) {
                container.settings.setMutedWords(it)
                editWords = false
            }
        }
    }
}

/**
 * Wraps a card so that a long swipe to the left hides it. Only one direction and more than half
 * the width count, so a sloppy vertical scroll doesn't hide anything; the caller offers an undo.
 * The card leaves the list when the database reports the change, so the swipe state needs no reset.
 */
private const val HIDE_FRACTION = 0.6f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToHide(onHide: () -> Unit, content: @Composable () -> Unit) {
    // The box would also dismiss on a quick flick, whatever its length; only the distance counts here.
    val width = remember { mutableIntStateOf(0) }
    val stateRef = remember { arrayOfNulls<SwipeToDismissBoxState>(1) }
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            val offset = stateRef[0]?.let { runCatching { it.requireOffset() }.getOrNull() } ?: 0f
            val farEnough = width.intValue > 0 && -offset >= width.intValue * HIDE_FRACTION
            if (value == SwipeToDismissBoxValue.EndToStart && farEnough) onHide()
            value == SwipeToDismissBoxValue.Settled || farEnough
        },
        positionalThreshold = { total -> total * HIDE_FRACTION },
    )
    stateRef[0] = state
    // A hidden card normally leaves the list. Still here a moment later means it was brought back
    // (undo), and the list restored its swiped-away state: slide it back in.
    // The slide back runs outside the effect: reaching Settled restarts the effect, which would cut it short.
    val resetScope = rememberCoroutineScope()
    LaunchedEffect(state.currentValue) {
        if (state.currentValue != SwipeToDismissBoxValue.Settled) {
            delay(1_500)
            resetScope.launch { state.reset() }
        }
    }
    SwipeToDismissBox(
        state = state,
        modifier = Modifier.onSizeChanged { width.intValue = it.width },
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(CardDefaults.shape)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Text(stringResource(R.string.announcements_hide), color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        },
    ) {
        content()
    }
}

@Composable
private fun MutedWordsDialog(words: List<String>, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(words.joinToString(", ")) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.announcements_words_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.announcements_words_hint), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(value = text, onValueChange = { text = it }, placeholder = { Text("matura, liceum, LO") })
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun AnnouncementCard(
    announcement: AnnouncementEntity,
    dimmed: Boolean = false,
    important: Boolean = false,
    urgent: Boolean = false,
    urgentPast: Boolean = false,
    triage: (@Composable () -> Unit)? = null,
    actions: @Composable () -> Unit = {},
) {
    var expanded by rememberSaveable(announcement.id) { mutableStateOf(false) }
    val copy = rememberCopier()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardDefaults.shape)
            .combinedClickable(
                onClick = { expanded = !expanded },
                onLongClick = { copy(announcement.subject + "\n\n" + announcement.content) },
            )
            .animateContentSize()
            .alpha(if (dimmed) 0.6f else 1f),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = announcement.subject,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (urgent || urgentPast) UrgentBadge(Modifier.padding(start = 8.dp), past = !urgent)
                if (important) {
                    Text(stringResource(R.string.announcements_important_badge), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                if (isFresh(announcement.firstSeenAt)) NewBadge()
            }
            Text(
                text = listOfNotNull(announcement.authorName, formatTimestamp(announcement.addedAt)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (expanded) triage?.invoke()
            Text(
                text = rememberLinkedText(announcement.content),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
            )
            // Actions only once opened, so the list stays calm.
            if (expanded) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { actions() }
            }
        }
    }
}

@Composable
fun EventsScreen(onBack: () -> Unit) {
    ProfileDetailScaffold(stringResource(R.string.section_events), onBack) { profile ->
        val db = appContainer().database
        val items by remember(profile.id) { db.eventDao().observeAll(profile.id) }.collectAsStateWithLifecycle(null)
        val list = items ?: return@ProfileDetailScaffold
        if (list.isEmpty()) {
            EmptyState(Icons.Outlined.EventAvailable, stringResource(R.string.events_empty))
            return@ProfileDetailScaffold
        }
        val today = rememberToday()
        val (upcoming, past) = list.partition { it.date >= today }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (upcoming.isEmpty()) {
                item { Text(stringResource(R.string.events_none_upcoming), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            upcoming.groupBy { it.date }.forEach { (date, events) ->
                item(key = "d$date") { DateHeader(date) }
                items(events, key = { it.id }) { EventRow(it, isNew = isFresh(it.firstSeenAt)) }
            }
            if (past.isNotEmpty()) {
                item(key = "past") {
                    Text(
                        text = stringResource(R.string.events_past),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
                past.asReversed().groupBy { it.date }.forEach { (date, events) ->
                    item(key = "p$date") { DateHeader(date) }
                    items(events, key = { it.id }) { EventRow(it) }
                }
            }
        }
    }
}

@Composable
internal fun DateHeader(date: LocalDate) {
    Text(
        text = date.formatLong(),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp),
    )
}

/**
 * Opens the e-Usprawiedliwienie form for [profile]. A null [date] opens it on today, for whole days;
 * a date opens that day as a whole; a [lessonNo] opens the lessons mode with that lesson picked.
 */
typealias OnJustify = (profile: ProfileEntity, date: LocalDate?, lessonNo: Int?) -> Unit

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AttendanceScreen(onBack: () -> Unit, onJustify: OnJustify) {
    ProfileDetailScaffold(stringResource(R.string.section_attendance), onBack) { profile ->
        val db = appContainer().database
        val items by remember(profile.id) { db.attendanceDao().observeAll(profile.id) }.collectAsStateWithLifecycle(null)
        val list = items ?: return@ProfileDetailScaffold
        // e-Usprawiedliwienia are for parents only, and stay open with no absences: they can cover future days.
        val canJustify = profile.isParent
        if (list.isEmpty()) {
            EmptyState(Icons.Outlined.FactCheck, stringResource(R.string.attendance_empty))
            if (canJustify) {
                Button(onClick = { onJustify(profile, null, null) }, Modifier.padding(horizontal = 16.dp)) {
                    Text(stringResource(R.string.attendance_justify))
                }
            }
            return@ProfileDetailScaffold
        }
        val counts = list.groupingBy { it.category }.eachCount()
        val notPresent = list.filter { it.category != AttendanceCategory.PRESENT }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        attendancePercent(counts)?.let {
                            Text(
                                text = stringResource(R.string.attendance_percent, it),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (category in AttendanceCategory.entries) {
                                if (category == AttendanceCategory.PRESENT) continue
                                val count = counts[category] ?: continue
                                Text("${stringResource(category.label)}: $count", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
            if (notPresent.isEmpty()) {
                item { Text(stringResource(R.string.attendance_all_present), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (canJustify) {
                item {
                    Button(onClick = { onJustify(profile, null, null) }) {
                        Text(stringResource(R.string.attendance_justify))
                    }
                }
            }
            notPresent.groupBy { it.date }.forEach { (date, entries) ->
                val justifiable = entries.any { it.category in JUSTIFIABLE_CATEGORIES }
                item(key = "d$date") {
                    if (canJustify && justifiable) {
                        JustifyDayHeader(date, onJustify = { onJustify(profile, date, null) })
                    } else {
                        DateHeader(date)
                    }
                }
                items(entries, key = { it.id }) { entry ->
                    AttendanceRow(
                        entry = entry,
                        onClick = if (canJustify && entry.category in JUSTIFIABLE_CATEGORIES && entry.lessonNo != null) {
                            { onJustify(profile, entry.date, entry.lessonNo) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}

/** A date header with a button to justify that whole day. */
@Composable
private fun JustifyDayHeader(date: LocalDate, onJustify: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = date.formatLong(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onJustify) { Text(stringResource(R.string.attendance_justify_day)) }
    }
}

/** Share of lessons attended (late and released count as attended); null without presence records. */
private fun attendancePercent(counts: Map<AttendanceCategory, Int>): Int? {
    val present = counts[AttendanceCategory.PRESENT] ?: return null
    val attended = present + (counts[AttendanceCategory.LATE] ?: 0) + (counts[AttendanceCategory.RELEASED] ?: 0)
    return attended * 100 / counts.values.sum()
}

@Composable
private fun AttendanceRow(entry: AttendanceEntity, onClick: (() -> Unit)?) {
    Row(
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(40.dp)
                .background(entry.typeColor?.let { Color(it) } ?: MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(6.dp))
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(entry.typeShort, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color.Black)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = listOfNotNull(entry.lessonNo?.let { stringResource(R.string.attendance_lesson, it) }, entry.subjectName)
                    .joinToString(" · ")
                    .ifEmpty { entry.typeName },
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(entry.typeName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (isFresh(entry.firstSeenAt)) NewBadge()
    }
}

private val AttendanceCategory.label: Int
    get() = when (this) {
        AttendanceCategory.PRESENT -> R.string.attendance_present
        AttendanceCategory.ABSENT -> R.string.attendance_absent
        AttendanceCategory.EXCUSED -> R.string.attendance_excused
        AttendanceCategory.LATE -> R.string.attendance_late
        AttendanceCategory.RELEASED -> R.string.attendance_released
        AttendanceCategory.OTHER -> R.string.attendance_other
    }

@Composable
fun NotesScreen(onBack: () -> Unit) {
    ProfileDetailScaffold(stringResource(R.string.section_notes), onBack) { profile ->
        val db = appContainer().database
        val items by remember(profile.id) { db.noteDao().observeAll(profile.id) }.collectAsStateWithLifecycle(null)
        val list = items ?: return@ProfileDetailScaffold
        if (list.isEmpty()) {
            EmptyState(Icons.Outlined.StickyNote2, stringResource(R.string.notes_empty))
            return@ProfileDetailScaffold
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { it.id }) { NoteCard(it) }
        }
    }
}

@Composable
private fun NoteCard(note: NoteEntity) {
    val accent = when (note.polarity) {
        NotePolarity.POSITIVE -> Color(0xFF3FA66B)
        NotePolarity.NEGATIVE -> MaterialTheme.colorScheme.error
        NotePolarity.NEUTRAL -> MaterialTheme.colorScheme.outline
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(accent))
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = listOfNotNull(note.categoryName, note.date.formatShort()).joinToString(" · "),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (isFresh(note.firstSeenAt)) NewBadge()
                }
                Text(note.text, style = MaterialTheme.typography.bodyLarge)
                note.teacherName?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
