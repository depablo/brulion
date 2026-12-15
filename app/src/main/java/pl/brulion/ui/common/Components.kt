package pl.brulion.ui.common

import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import pl.brulion.R

/** A titled card used to group content on the main screens. */
@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 8.dp)) {
                if (icon != null) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (action != null && onAction != null) {
                    TextButton(onClick = onAction) { Text(action) }
                }
            }
            Column(Modifier.padding(end = 8.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                content()
            }
        }
    }
}

/** Centered hint for screens without data. */
@Composable
fun EmptyState(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(48.dp),
            )
            Spacer(Modifier.size(12.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Small "nowe" marker for things that arrived since the last summary. */
@Composable
fun NewBadge(modifier: Modifier = Modifier) {
    Badge(modifier = modifier, containerColor = MaterialTheme.colorScheme.tertiary) {
        Text("nowe")
    }
}

/**
 * Marks a message or announcement that [pl.brulion.data.triage.Triage] found urgent. [past] is the
 * muted form for one whose deadline has gone by, shown only while filtering for urgent ones.
 */
@Composable
fun UrgentBadge(modifier: Modifier = Modifier, past: Boolean = false) {
    if (past) {
        Badge(
            modifier = modifier,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ) { Text(stringResource(R.string.triage_urgent_past)) }
    } else {
        Badge(modifier = modifier, containerColor = MaterialTheme.colorScheme.error) {
            Text(stringResource(R.string.triage_urgent))
        }
    }
}

/** The "Do mnie" and "Pilne" filters above messages and announcements. */
@Composable
fun TriageFilterChips(
    forMeOnly: Boolean,
    onForMeOnly: (Boolean) -> Unit,
    urgentOnly: Boolean,
    onUrgentOnly: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = forMeOnly,
            onClick = { onForMeOnly(!forMeOnly) },
            label = { Text(stringResource(R.string.triage_for_me)) },
        )
        FilterChip(
            selected = urgentOnly,
            onClick = { onUrgentOnly(!urgentOnly) },
            label = { Text(stringResource(R.string.triage_urgent_filter)) },
        )
    }
}
