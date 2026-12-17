package com.frameboost.app.ui.debug

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

const val isDebugToolAvailable: Boolean = false

@Composable
fun DebugToolHomeSection(
    onOpenDebugScreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
}

@Composable
fun DebugToolScreenHost(
    onBack: () -> Unit,
) {
}
