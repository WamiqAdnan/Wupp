package com.wa.beastclient.core.perf

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.data.db.WaUiDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Debug-only Developer tools hook. Release builds compile against a no-op stub
 * with the same signatures so zero seeder code ships in release APKs.
 */
object DebugDeveloperTools {
    const val isAvailable: Boolean = true

    private val _seedBypass = MutableStateFlow(false)
    @Volatile
    private var bypassLoaded = false

    fun observeSeedBypass(context: Context): StateFlow<Boolean> {
        if (!bypassLoaded) {
            synchronized(this) {
                if (!bypassLoaded) {
                    _seedBypass.value = DebugDatabaseSeeder.isBypassLinkScreenEnabled(context)
                    bypassLoaded = true
                }
            }
        }
        return _seedBypass.asStateFlow()
    }

    fun setSeedBypass(context: Context, enabled: Boolean) {
        DebugDatabaseSeeder.setBypassLinkScreenEnabled(context, enabled)
        bypassLoaded = true
        _seedBypass.value = enabled
    }
}

@Composable
fun DebugDeveloperDialog(
    isLinked: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val seedBypass by remember(context) { DebugDeveloperTools.observeSeedBypass(context) }
        .collectAsStateWithLifecycle()

    var summary by remember { mutableStateOf<DebugDatabaseSeeder.SeedSummary?>(null) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var progress by remember { mutableStateOf<DebugDatabaseSeeder.Progress?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    suspend fun refreshSummary() {
        summary = runCatching {
            DebugDatabaseSeeder.getSeedSummary(WaUiDatabase.getInstance(context))
        }.getOrNull()
    }

    LaunchedEffect(Unit) {
        refreshSummary()
    }

    val isRunning = activeJob?.isActive == true

    fun startSeed(preset: DebugDatabaseSeeder.Preset) {
        if (isRunning) return
        statusMessage = null
        progress = DebugDatabaseSeeder.Progress("Starting…", 0, preset.messageCount)
        activeJob = scope.launch {
            try {
                val db = WaUiDatabase.getInstance(context)
                val result = DebugDatabaseSeeder.seed(
                    context = context,
                    db = db,
                    preset = preset,
                    onProgress = { progress = it }
                )
                refreshSummary()
                val secs = String.format(Locale.US, "%.2f", result.elapsedMs / 1000.0)
                statusMessage =
                    "Seeded ${result.chatsInserted} chats, ${result.messagesInserted} messages, " +
                        "${result.mediaRowsInserted} media rows in ${secs}s."
            } catch (_: CancellationException) {
                statusMessage = "Seeding cancelled."
            } catch (t: Throwable) {
                statusMessage = "Seed failed: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                progress = null
                activeJob = null
            }
        }
    }

    fun clearSeeded() {
        if (isRunning) return
        statusMessage = null
        progress = DebugDatabaseSeeder.Progress("Clearing seeded data…", 0, 1)
        activeJob = scope.launch {
            try {
                val db = WaUiDatabase.getInstance(context)
                val ms = DebugDatabaseSeeder.clearSeededData(context, db)
                DebugDeveloperTools.setSeedBypass(context, false)
                refreshSummary()
                val secs = String.format(Locale.US, "%.2f", ms / 1000.0)
                statusMessage = "Cleared all seeded rows in ${secs}s."
            } catch (t: Throwable) {
                statusMessage = "Clear failed: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                progress = null
                activeJob = null
            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!isRunning) onDismiss()
        },
        title = {
            Text(
                text = "Developer — Seed database",
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Debug-only tool (A1.2). Writes directly to Room on this phone and never talks to WhatsApp servers. Every seeded row uses a seed_ prefix so real chats stay untouched.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val current = summary
                if (current != null) {
                    Text(
                        text = "Current seeded rows: ${current.seededChats} chats, ${current.seededMessages} messages",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (progress != null) {
                    val p = progress!!
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = p.stage,
                            style = MaterialTheme.typography.bodySmall
                        )
                        LinearProgressIndicator(
                            progress = { p.fraction },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Text(
                        text = statusMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }

                HorizontalDivider()

                DebugDatabaseSeeder.Preset.entries.forEach { preset ->
                    FilledTonalButton(
                        onClick = { startSeed(preset) },
                        enabled = !isRunning,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        ) {
                            Text(
                                text = preset.label,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = preset.subtitle,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                HorizontalDivider()

                FilledTonalButton(
                    onClick = {
                        if (isRunning) return@FilledTonalButton
                        statusMessage = null
                        progress = DebugDatabaseSeeder.Progress("Generating 10k event JSONL…", 0, 10_000)
                        activeJob = scope.launch {
                            try {
                                val db = WaUiDatabase.getInstance(context)
                                val jsonl = DebugEventReplay.generateDeterministicBurstFile(
                                    context = context,
                                    messageCount = 10_000
                                )
                                val result = DebugEventReplay.replayJsonlFile(
                                    file = jsonl,
                                    db = db,
                                    onProgress = { done, _ ->
                                        progress = DebugDatabaseSeeder.Progress(
                                            "Replaying events ($done / 10,000)…",
                                            done,
                                            10_000
                                        )
                                    }
                                )
                                refreshSummary()
                                val secs = String.format(Locale.US, "%.2f", result.elapsedMs / 1000.0)
                                statusMessage =
                                    "Replayed ${result.messagesApplied} events across ${result.chatsTouched} chats " +
                                        "(dropped=${result.droppedEvents}) in ${secs}s."
                            } catch (_: CancellationException) {
                                statusMessage = "Event replay cancelled."
                            } catch (t: Throwable) {
                                statusMessage = "Replay failed: ${t.message ?: t.javaClass.simpleName}"
                            } finally {
                                progress = null
                                activeJob = null
                            }
                        }
                    },
                    enabled = !isRunning,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                    ) {
                        Text(
                            text = "Event Replay (10k sync burst)",
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Feeds deterministic JSONL events into Room (A1.3, offline)",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                if (!isLinked) {
                    HorizontalDivider()
                    val canOpenSeeded = (summary?.seededChats ?: 0) > 0
                    if (!seedBypass) {
                        Button(
                            onClick = {
                                DebugDeveloperTools.setSeedBypass(context, true)
                                onDismiss()
                            },
                            enabled = !isRunning && canOpenSeeded,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Open app on seeded DB (offline)")
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                DebugDeveloperTools.setSeedBypass(context, false)
                                onDismiss()
                            },
                            enabled = !isRunning,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Exit offline seeded mode")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isRunning) {
                        OutlinedButton(
                            onClick = { activeJob?.cancel() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Cancel")
                        }
                    } else {
                        OutlinedButton(
                            onClick = { clearSeeded() },
                            enabled = (summary?.seededChats ?: 0) > 0 || (summary?.seededMessages ?: 0) > 0,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Clear seeded data")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isRunning
            ) {
                Text("Close")
            }
        }
    )
}
