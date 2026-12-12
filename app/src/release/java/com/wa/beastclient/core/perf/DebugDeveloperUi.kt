package com.wa.beastclient.core.perf

import android.content.Context
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Release no-op stub for [DebugDeveloperTools] so zero seeder code is packaged in release APKs.
 */
object DebugDeveloperTools {
    const val isAvailable: Boolean = false
    private val disabledFlow = MutableStateFlow(false)

    fun observeSeedBypass(context: Context): StateFlow<Boolean> = disabledFlow

    fun setSeedBypass(context: Context, enabled: Boolean) = Unit
}

@Composable
fun DebugDeveloperDialog(
    isLinked: Boolean,
    onDismiss: () -> Unit
) = Unit
