package com.frameboost.app

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.frameboost.app.ui.debug.DebugToolScreenHost
import com.frameboost.app.ui.debug.isDebugToolAvailable
import com.frameboost.app.ui.navigation.FrameBoostNavHost
import com.frameboost.app.ui.theme.FrameBoostTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * Primary launcher activity hosting the FrameBoost Compose UI hierarchy.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        setContent {
            FrameBoostTheme {
                var showDebugTool by rememberSaveable { mutableStateOf(false) }
                if (isDebugToolAvailable && showDebugTool) {
                    DebugToolScreenHost(
                        onBack = { showDebugTool = false },
                    )
                } else {
                    FrameBoostNavHost(
                        onOpenDebugScreen = { showDebugTool = true },
                    )
                }
            }
        }
    }
}
