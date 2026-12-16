package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R

const val TELEGRAM_COMMUNITY_URL = "https://t.me/+Y_63UGK8tgxjMjE0"
const val PREF_TELEGRAM_COMMUNITY_PROMPTED = "telegram_community_prompted_v1"
const val PREF_TELEGRAM_SETTINGS_HIGHLIGHT_DONE = "telegram_settings_highlight_done_v1"

internal fun shouldPromptTelegramCommunity(
    setupDone: Boolean,
    isLoggedIn: Boolean,
    isAppLocked: Boolean,
    alreadyPrompted: Boolean,
    hasActiveChatOpen: Boolean,
    isCallActive: Boolean,
    hasHigherPriorityDialog: Boolean
): Boolean = setupDone &&
    isLoggedIn &&
    !isAppLocked &&
    !alreadyPrompted &&
    !hasActiveChatOpen &&
    !isCallActive &&
    !hasHigherPriorityDialog

internal fun shouldHighlightTelegramInSettings(
    setupDone: Boolean,
    isLoggedIn: Boolean,
    alreadyHighlighted: Boolean
): Boolean = setupDone && isLoggedIn && !alreadyHighlighted

fun openTelegramCommunity(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(TELEGRAM_COMMUNITY_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }.onFailure {
        Toast.makeText(
            context,
            appString(R.string.telegram_community_unable_to_open_link_visit, TELEGRAM_COMMUNITY_URL),
            Toast.LENGTH_LONG
        ).show()
    }
}

@Composable
fun TelegramCommunityDialog(
    onJoin: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        shape = RoundedCornerShape(WuppRadius.XXLarge),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.brightGreen.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Groups,
                        contentDescription = null,
                        tint = colors.brightGreen,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.ui_telegram_community_join_wupp_community),
                    fontSize = WuppTextSize.TitleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.ui_telegram_community_get_release_updates_share_feedback),
                    fontSize = WuppTextSize.Body,
                    lineHeight = 20.sp,
                    color = colors.textSecondary
                )
                Text(
                    text = stringResource(R.string.ui_telegram_community_you_can_also_find_this),
                    fontSize = WuppTextSize.BodySmall,
                    color = colors.textSecondary.copy(alpha = 0.8f)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onJoin,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brightGreen,
                    contentColor = colors.brightGreen.contrastingContentColor()
                ),
                shape = RoundedCornerShape(WuppRadius.Large)
            ) {
                Text(
                    text = stringResource(R.string.ui_telegram_community_join_telegram),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.ui_telegram_community_not_now),
                    color = colors.textSecondary
                )
            }
        }
    )
}
