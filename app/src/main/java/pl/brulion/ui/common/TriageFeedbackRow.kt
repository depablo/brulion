package pl.brulion.ui.common

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.Surface
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.brulion.R
import pl.brulion.data.db.TriageFeedbackEntity
import pl.brulion.data.triage.Triage

/**
 * How Brulion judged this item ("do mnie", "pilne") and a way to say whether that's right. The
 * answer overrides the rules on this phone and goes into the diagnostics report.
 */
@Composable
fun TriageFeedbackRow(profileId: Long, kind: String, itemId: String, input: Triage.Input, modifier: Modifier = Modifier) {
    val container = appContainer()
    val enabled by container.settings.triageEnabled.collectAsStateWithLifecycle()
    val rating by container.settings.triageFeedback.collectAsStateWithLifecycle()
    if (!enabled || !rating) return
    val feedbackStore = container.triageFeedback
    val feedback by remember(profileId, kind, itemId) { feedbackStore.observeOne(profileId, kind, itemId) }
        .collectAsStateWithLifecycle(null)
    val rules = remember(input) { Triage.classify(input) }
    val scope = rememberCoroutineScope()
    var editing by rememberSaveable(itemId) { mutableStateOf(false) }

    // A tinted strip with a label: this is a test feature, not part of the message.
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Science, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.triage_feedback_label) + " · " +
                        stringResource(R.string.triage_feedback_rules, verdictText(rules.forMe, rules.urgent)),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            val current = feedback
            if (current == null) {
                FlowRow(itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.triage_feedback_question), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = {
                        scope.launch {
                            feedbackStore.save(profileId, kind, itemId, input, rules.forMe, rules.urgent, comment = null, includeText = false)
                        }
                    }) {
                        Icon(Icons.Outlined.ThumbUp, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.triage_feedback_agree))
                    }
                    TextButton(onClick = { editing = true }) {
                        Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.triage_feedback_correct))
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (current.agrees) stringResource(R.string.triage_feedback_agreed)
                        else stringResource(R.string.triage_feedback_yours, verdictText(current.forMe, current.urgent)),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { editing = true }) { Text(stringResource(R.string.triage_feedback_change)) }
                }
            }
        }
    }

    if (editing) {
        TriageFeedbackDialog(
            rules = rules,
            current = feedback,
            onDismiss = { editing = false },
            onRemove = {
                editing = false
                scope.launch { feedbackStore.remove(profileId, kind, itemId) }
            },
            onSave = { forMe, urgent, comment, includeText ->
                editing = false
                scope.launch { feedbackStore.save(profileId, kind, itemId, input, forMe, urgent, comment, includeText) }
            },
        )
    }
}

@Composable
private fun verdictText(forMe: Boolean, urgent: Boolean): String =
    stringResource(if (forMe) R.string.triage_for_me_yes else R.string.triage_for_me_no) + " · " +
        stringResource(if (urgent) R.string.triage_urgent_yes else R.string.triage_urgent_no)

@Composable
private fun TriageFeedbackDialog(
    rules: Triage.Verdict,
    current: TriageFeedbackEntity?,
    onDismiss: () -> Unit,
    onRemove: () -> Unit,
    onSave: (forMe: Boolean, urgent: Boolean, comment: String, includeText: Boolean) -> Unit,
) {
    // Starts from the earlier answer, or from the rules: the user flips what's wrong.
    var forMe by rememberSaveable { mutableStateOf(current?.forMe ?: rules.forMe) }
    var urgent by rememberSaveable { mutableStateOf(current?.urgent ?: rules.urgent) }
    var comment by rememberSaveable { mutableStateOf(current?.comment.orEmpty()) }
    var includeText by rememberSaveable { mutableStateOf(current?.text != null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.triage_feedback_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.triage_feedback_rules, verdictText(rules.forMe, rules.urgent)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SwitchRow(stringResource(R.string.triage_feedback_for_me), forMe) { forMe = it }
                SwitchRow(stringResource(R.string.triage_feedback_urgent), urgent) { urgent = it }
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    label = { Text(stringResource(R.string.triage_feedback_comment)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.fillMaxWidth().clickable { includeText = !includeText },
                    verticalAlignment = Alignment.Top,
                ) {
                    Checkbox(checked = includeText, onCheckedChange = { includeText = it })
                    Column(Modifier.padding(top = 12.dp)) {
                        Text(stringResource(R.string.triage_feedback_include_text), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(R.string.triage_feedback_include_text_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(forMe, urgent, comment, includeText) }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                if (current != null) TextButton(onClick = onRemove) { Text(stringResource(R.string.triage_feedback_remove)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
