package com.wa.beastclient.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.data.db.PollEntity
import com.wa.beastclient.data.db.PollVoteEntity
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize
import kotlinx.coroutines.delay
import org.json.JSONArray

/** Option names stored as a JSON array; bad data gives an empty list instead of a crash. */
internal fun parsePollOptions(json: String): List<String> = runCatching {
    val arr = JSONArray(json)
    (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
}.getOrDefault(emptyList())

/** Who picked what, ignoring options that aren't in the poll and voters who took their vote back. */
internal data class PollTally(
    val votersByOption: Map<String, List<PollVoteEntity>>,
    val totalVoters: Int,
    val myChoices: Set<String>
)

internal fun tallyPoll(options: List<String>, votes: List<PollVoteEntity>): PollTally {
    val byOption = options.associateWith { mutableListOf<PollVoteEntity>() }
    var voters = 0
    var mine = emptySet<String>()
    for (vote in votes) {
        val picked = parsePollOptions(vote.optionsJson).filter { it in byOption }.toSet()
        if (vote.voter == PollVoteEntity.ME) mine = picked
        if (picked.isEmpty()) continue
        voters++
        picked.forEach { byOption.getValue(it).add(vote) }
    }
    return PollTally(byOption.mapValues { (_, v) -> v.sortedByDescending { it.updatedAt } }, voters, mine)
}

/** What a tap on [option] turns your choice into. Single-answer polls swap, or clear on a second tap. */
internal fun nextPollChoice(current: Set<String>, option: String, multiple: Boolean): Set<String> = when {
    option in current -> current - option
    multiple -> current + option
    else -> setOf(option)
}

/**
 * A poll in a chat (#443): the question, each option with its vote count and bar, and a
 * "View votes" list of who picked what. Taps change your choice right away; the vote is sent
 * after a short pause so a few quick taps go out as one vote.
 */
@Composable
fun PollMessageCard(
    question: String,
    poll: PollEntity?,
    votes: List<PollVoteEntity>,
    isFromMe: Boolean,
    canVote: Boolean,
    voterName: (PollVoteEntity) -> String,
    onVote: (List<String>) -> Unit,
    onLongClick: () -> Unit,
    onBlockedTap: () -> Unit = {}
) {
    val colors = LocalWaColors.current
    val options = remember(poll?.optionsJson) { poll?.optionsJson?.let(::parsePollOptions).orEmpty() }
    val multiple = (poll?.selectableCount ?: 1) > 1
    val tally = remember(options, votes) { tallyPoll(options, votes) }
    // Your taps show at once; null means "follow what's stored".
    var pendingChoice by remember(poll?.messageId) { mutableStateOf<Set<String>?>(null) }
    val shownChoice = pendingChoice ?: tally.myChoices
    var showVotes by remember { mutableStateOf(false) }

    val storedChoice by rememberUpdatedState(tally.myChoices)
    LaunchedEffect(pendingChoice) {
        val choice = pendingChoice ?: return@LaunchedEffect
        delay(900L)
        if (choice != storedChoice) onVote(options.filter { it in choice })
        // Normally the saved vote catches up first; this only stops a failed send from sticking.
        delay(8_000L)
        pendingChoice = null
    }
    LaunchedEffect(tally.myChoices) {
        if (pendingChoice == tally.myChoices) pendingChoice = null
    }

    // Counts include your unsent tap so the bars move with your finger.
    val counts = remember(tally, shownChoice) {
        options.associateWith { opt ->
            val others = tally.votersByOption[opt].orEmpty().count { it.voter != PollVoteEntity.ME }
            others + if (opt in shownChoice) 1 else 0
        }
    }
    val totalVoters = remember(tally, shownChoice) {
        val othersVoted = votesOtherThanMe(tally)
        othersVoted + if (shownChoice.isNotEmpty()) 1 else 0
    }
    val accent = colors.accentGreen

    Column(
        modifier = Modifier
            .widthIn(min = 230.dp, max = 320.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Rounded.BarChart, null, tint = accent, modifier = Modifier.size(18.dp).padding(top = 2.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = question.ifBlank { stringResource(R.string.poll_label) },
                color = colors.textPrimary,
                fontSize = WuppTextSize.Body,
                fontWeight = FontWeight.SemiBold
            )
        }
        Text(
            text = stringResource(
                when {
                    options.isEmpty() -> R.string.poll_options_unavailable
                    multiple -> R.string.poll_select_one_or_more
                    else -> R.string.poll_select_one
                }
            ),
            color = colors.textSecondary,
            fontSize = WuppTextSize.Label
        )

        options.forEach { option ->
            val selected = option in shownChoice
            val count = counts[option] ?: 0
            val fraction by animateFloatAsState(
                targetValue = if (totalVoters == 0) 0f else count.toFloat() / totalVoters.toFloat(),
                label = "poll_bar"
            )
            val stateText = stringResource(if (selected) R.string.poll_state_selected else R.string.poll_state_not_selected)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WuppRadius.Medium))
                    .combinedClickable(
                        onClick = {
                            if (canVote) pendingChoice = nextPollChoice(shownChoice, option, multiple)
                            else onBlockedTap()
                        },
                        onLongClick = onLongClick
                    )
                    .semantics {
                        role = if (multiple) Role.Checkbox else Role.RadioButton
                        stateDescription = stateText
                    }
                    .padding(vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PollChoiceMark(selected = selected, square = multiple, color = accent, idleColor = colors.textSecondary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = option,
                        color = colors.textPrimary,
                        fontSize = WuppTextSize.BodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = count.toString(),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Label,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .padding(start = 28.dp)
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(WuppRadius.XSmall))
                        .background(colors.textSecondary.copy(alpha = 0.18f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction.coerceIn(0f, 1f))
                            .height(5.dp)
                            .clip(RoundedCornerShape(WuppRadius.XSmall))
                            .background(accent.copy(alpha = if (isFromMe) 0.9f else 0.8f))
                    )
                }
            }
        }

        if (options.isNotEmpty()) {
            HorizontalDivider(color = colors.textSecondary.copy(alpha = 0.18f))
            TextButton(
                onClick = { showVotes = true },
                enabled = totalVoters > 0,
                modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 36.dp)
            ) {
                Text(
                    text = if (totalVoters > 0) stringResource(R.string.poll_view_votes) else stringResource(R.string.poll_no_votes_yet),
                    color = if (totalVoters > 0) accent else colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    if (showVotes) {
        AlertDialog(
            onDismissRequest = { showVotes = false },
            containerColor = colors.elevatedBar,
            title = {
                Column {
                    Text(question, color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = WuppTextSize.Title)
                    Text(
                        pluralStringResource(R.plurals.poll_voters_count, tally.totalVoters, tally.totalVoters),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Label
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    options.forEach { option ->
                        val voters = tally.votersByOption[option].orEmpty()
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    option,
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = WuppTextSize.BodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    pluralStringResource(R.plurals.poll_votes_count, voters.size, voters.size),
                                    color = colors.textSecondary,
                                    fontSize = WuppTextSize.Label
                                )
                            }
                            if (voters.isEmpty()) {
                                Text(stringResource(R.string.poll_no_votes_yet), color = colors.textSecondary, fontSize = WuppTextSize.Label)
                            }
                            voters.forEach { vote ->
                                Text(
                                    text = voterName(vote),
                                    color = colors.textPrimary,
                                    fontSize = WuppTextSize.BodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVotes = false }) {
                    Text(stringResource(R.string.common_close), color = accent)
                }
            }
        )
    }
}

private fun votesOtherThanMe(tally: PollTally): Int =
    tally.totalVoters - if (tally.myChoices.isNotEmpty()) 1 else 0

@Composable
private fun PollChoiceMark(selected: Boolean, square: Boolean, color: Color, idleColor: Color) {
    val shape = if (square) RoundedCornerShape(WuppRadius.XSmall) else CircleShape
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(shape)
            .then(
                if (selected) Modifier.background(color)
                else Modifier.border(2.dp, idleColor.copy(alpha = 0.7f), shape)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
    }
}
