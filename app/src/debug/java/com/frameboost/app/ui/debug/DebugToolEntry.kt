package com.frameboost.app.ui.debug

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.frameboost.app.ui.theme.AmberWarning

/**
 * Compile-time flag exposing the temporary Stage 3 debug tool only in debug builds.
 */
const val isDebugToolAvailable: Boolean = true

/**
 * Temporary home-screen entry card allowing debug builds to open [OptimizerDebugScreen].
 */
@Composable
fun DebugToolHomeSection(
    onOpenDebugScreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        border = BorderStroke(1.dp, AmberWarning),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Temporary Stage 3 Verification Tool (Debug Build Only)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            OutlinedButton(
                onClick = onOpenDebugScreen,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = AmberWarning,
                ),
                border = BorderStroke(1.dp, AmberWarning),
            ) {
                Text(text = "TEMPORARY DEBUG TOOL")
            }
        }
    }
}

/**
 * Debug-build host rendering [OptimizerDebugScreen].
 */
@Composable
fun DebugToolScreenHost(
    onBack: () -> Unit,
) {
    OptimizerDebugScreen(onBack = onBack)
}
