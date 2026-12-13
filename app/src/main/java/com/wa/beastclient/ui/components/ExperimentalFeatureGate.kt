package com.wa.beastclient.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize
import kotlinx.coroutines.delay

/**
 * One-time "experimental" notice before a feature that may not work everywhere (#349). The
 * Continue button unlocks after a short countdown, and each feature asks only once.
 */
object ExperimentalFeatures {
    private const val PREFS = "wupp_experimental_seen"
    const val COUNTDOWN_SECONDS = 5

    const val CALL_RECORDING = "call_recording"
    const val VIEW_ONCE_LINKING = "view_once_linking"

    fun hasSeen(context: Context, key: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(key, false)

    fun markSeen(context: Context, key: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(key, true).apply()
    }
}

@Composable
fun ExperimentalFeatureDialog(
    featureName: String,
    onContinue: () -> Unit,
    onCancel: () -> Unit
) {
    val colors = LocalWaColors.current
    var secondsLeft by remember { mutableIntStateOf(ExperimentalFeatures.COUNTDOWN_SECONDS) }
    LaunchedEffect(Unit) {
        while (secondsLeft > 0) {
            delay(1_000L)
            secondsLeft--
        }
    }
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = colors.elevatedBar,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.experimental_badge),
                    color = colors.warningAmber,
                    fontSize = WuppTextSize.Caption,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .background(colors.warningAmber.copy(alpha = 0.14f), RoundedCornerShape(WuppRadius.Small))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Text(featureName, fontWeight = FontWeight.SemiBold)
            }
        },
        text = {
            Column {
                Text(stringResource(R.string.experimental_feature_body), fontSize = WuppTextSize.Body)
            }
        },
        confirmButton = {
            TextButton(enabled = secondsLeft == 0, onClick = onContinue) {
                Text(
                    text = if (secondsLeft > 0) {
                        stringResource(R.string.experimental_continue_in, secondsLeft)
                    } else {
                        stringResource(R.string.experimental_continue)
                    },
                    color = if (secondsLeft > 0) colors.textSecondary else colors.brightGreen,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
            }
        }
    )
}
