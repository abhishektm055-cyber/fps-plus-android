package com.frameboost.app.ui.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameboost.app.R
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.optimizer.DetectedGameApp
import com.frameboost.app.service.PerformanceOverlayService
import com.frameboost.app.ui.components.AppIconThumbnail
import com.frameboost.app.ui.components.ObsidianCard
import com.frameboost.app.ui.components.StatusPill
import com.frameboost.app.ui.theme.AmberWarning
import com.frameboost.app.ui.theme.AmberWarningContainer
import com.frameboost.app.ui.theme.ElectricCyan
import com.frameboost.app.ui.theme.ElectricCyanContainer
import com.frameboost.app.ui.theme.FrameBoostTheme
import com.frameboost.app.ui.theme.NeonMint
import com.frameboost.app.ui.theme.NeonMintContainer
import com.frameboost.app.ui.theme.ObsidianElevated
import com.frameboost.app.ui.theme.ObsidianOutline
import com.frameboost.app.ui.theme.ObsidianOutlineSubtle
import com.frameboost.app.ui.theme.TextOnAccent
import com.frameboost.app.ui.theme.ThermalRed

/**
 * Stateful Games Library route wired to [GamesViewModel].
 */
@Composable
fun GamesRoute(
    onOpenGameDetails: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GamesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    GamesContent(
        uiState = uiState,
        onSearchQueryChanged = viewModel::onSearchQueryChanged,
        onRescanGames = { viewModel.scanInstalledGames(silentIfNonEmpty = false) },
        onOpenManageApps = viewModel::openManageAppsPicker,
        onCloseManageApps = viewModel::closeManageAppsPicker,
        onToggleAppInLibrary = viewModel::toggleAppInLibrary,
        onOpenGameDetails = onOpenGameDetails,
        onLaunchGame = { game ->
            viewModel.launchGame(game) { pkg, expanded ->
                PerformanceOverlayService.startOverlay(
                    context = context,
                    targetPackage = pkg,
                    expandedByDefault = expanded,
                )
            }
        },
        modifier = modifier,
    )
}

/**
 * Stateless Games library composable supporting alphabetical search, installed game cards,
 * add/remove app picker, and empty/loading/error states.
 */
@Composable
internal fun GamesContent(
    uiState: GamesUiState,
    onSearchQueryChanged: (String) -> Unit,
    onRescanGames: () -> Unit,
    onOpenManageApps: () -> Unit,
    onCloseManageApps: () -> Unit,
    onToggleAppInLibrary: (DetectedGameApp) -> Unit,
    onOpenGameDetails: (String) -> Unit,
    onLaunchGame: (GameProfile) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (uiState.showManageAppsSheet) {
        ManageLibraryAppsDialog(
            launchableApps = uiState.launchableApps,
            savedPackages = uiState.allSavedGames.mapTo(HashSet()) { it.packageName },
            isScanning = uiState.isScanningApps,
            onToggleApp = onToggleAppInLibrary,
            onDismiss = onCloseManageApps,
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("games_list"),
        contentPadding = PaddingValues(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.nav_games),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = stringResource(R.string.games_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(
                        onClick = onRescanGames,
                        modifier = Modifier.testTag("games_rescan_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.games_rescan),
                            tint = ElectricCyan,
                        )
                    }
                    Button(
                        onClick = onOpenManageApps,
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("games_manage_button"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeonMintContainer,
                            contentColor = NeonMint,
                        ),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(text = stringResource(R.string.games_manage))
                    }
                }
            }
        }

        item(key = "search") {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchQueryChanged,
                singleLine = true,
                placeholder = { Text(text = stringResource(R.string.games_search_hint)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = stringResource(R.string.games_search_hint),
                    )
                },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChanged("") }) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Clear search",
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("games_search_field"),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeonMint,
                    unfocusedBorderColor = ObsidianOutline,
                    focusedContainerColor = ObsidianElevated,
                    unfocusedContainerColor = ObsidianElevated,
                ),
            )
        }

        if (uiState.isLoading || uiState.isScanningApps) {
            item(key = "loading") {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = NeonMint,
                    trackColor = ObsidianElevated,
                )
            }
        }

        uiState.feedbackMessage?.let { msg ->
            item(key = "feedback") {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NeonMint,
                )
            }
        }

        uiState.errorMessage?.let { err ->
            item(key = "error") {
                ObsidianCard(borderColor = ThermalRed.copy(alpha = 0.7f)) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ThermalRed,
                    )
                }
            }
        }

        if (!uiState.isLoading && uiState.visibleGames.isEmpty()) {
            item(key = "empty") {
                ObsidianCard {
                    Text(
                        text = stringResource(
                            if (uiState.searchQuery.isBlank()) {
                                R.string.games_empty_title
                            } else {
                                R.string.games_search_empty_title
                            },
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.games_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = onOpenManageApps,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text(text = stringResource(R.string.games_add_apps))
                    }
                }
            }
        } else {
            items(
                items = uiState.visibleGames,
                key = { it.packageName },
            ) { game ->
                GameLibraryCard(
                    game = game,
                    appSettings = uiState.appSettings,
                    isLaunching = uiState.launchingPackage == game.packageName,
                    onClickCard = { onOpenGameDetails(game.packageName) },
                    onLaunch = { onLaunchGame(game) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameLibraryCard(
    game: GameProfile,
    appSettings: AppSettings,
    isLaunching: Boolean,
    onClickCard: () -> Unit,
    onLaunch: () -> Unit,
) {
    val sbEnabled = game.effectiveSuperBoost(appSettings.superBoostEnabled)
    val overlayEnabled = game.effectiveAutoOverlay(appSettings.overlayEnabled)
    val scalePct = game.effectiveResolutionScalePercent()

    ObsidianCard(
        modifier = Modifier
            .clickable(onClick = onClickCard)
            .testTag("game_card_${game.packageName}"),
        borderColor = if (game.hasCustomOverrides()) ElectricCyan.copy(alpha = 0.45f) else ObsidianOutlineSubtle,
        contentPadding = 14.dp,
        verticalSpacing = 10.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIconThumbnail(
                packageName = game.packageName,
                contentDescription = game.displayName,
                size = 46.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = game.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = game.profile.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricCyan,
                )
            }
            Button(
                onClick = onLaunch,
                enabled = !isLaunching,
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .testTag("launch_${game.packageName}"),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = NeonMint,
                    contentColor = TextOnAccent,
                ),
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = "Launch ${game.displayName}",
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.games_launch),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StatusPill(
                label = if (sbEnabled) "SB: On" else "SB: Off",
                icon = Icons.Outlined.Speed,
                accentColor = if (sbEnabled) NeonMint else MaterialTheme.colorScheme.onSurfaceVariant,
                containerColor = if (sbEnabled) NeonMintContainer else ObsidianElevated,
            )
            StatusPill(
                label = if (overlayEnabled) "Overlay: On" else "Overlay: Off",
                icon = Icons.Outlined.Layers,
                accentColor = if (overlayEnabled) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                containerColor = if (overlayEnabled) ElectricCyanContainer else ObsidianElevated,
            )
            scalePct?.let { pct ->
                StatusPill(
                    label = String.format("%.1fx scale", pct / 100f),
                    icon = Icons.Outlined.Tune,
                    accentColor = AmberWarning,
                    containerColor = AmberWarningContainer,
                )
            }
            if (game.hasCustomOverrides()) {
                StatusPill(
                    label = stringResource(R.string.games_custom_overrides),
                    icon = Icons.Outlined.Tune,
                    accentColor = ElectricCyan,
                    containerColor = ElectricCyanContainer,
                )
            }
        }
    }
}

@Composable
private fun ManageLibraryAppsDialog(
    launchableApps: List<DetectedGameApp>,
    savedPackages: Set<String>,
    isScanning: Boolean,
    onToggleApp: (DetectedGameApp) -> Unit,
    onDismiss: () -> Unit,
) {
    var filter by remember { mutableStateOf("") }
    val filteredApps = remember(launchableApps, filter) {
        val q = filter.trim()
        if (q.isEmpty()) {
            launchableApps
        } else {
            launchableApps.filter {
                it.displayName.contains(q, ignoreCase = true) ||
                    it.packageName.contains(q, ignoreCase = true)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.games_manage_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.games_manage_dialog_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    singleLine = true,
                    placeholder = { Text(text = stringResource(R.string.games_search_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (isScanning) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    filteredApps.forEach { app ->
                        val isSaved = app.packageName in savedPackages
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleApp(app) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = isSaved,
                                onCheckedChange = { onToggleApp(app) },
                            )
                            AppIconThumbnail(
                                packageName = app.packageName,
                                contentDescription = app.displayName,
                                size = 32.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = app.packageName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(text = stringResource(android.R.string.ok))
            }
        },
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0E14)
@Composable
private fun GamesContentPreview() {
    FrameBoostTheme {
        GamesContent(
            uiState = GamesUiState(
                isLoading = false,
                visibleGames = listOf(
                    GameProfile(
                        packageName = "com.supercell.clashroyale",
                        displayName = "Clash Royale",
                        profile = PerformanceProfile.BALANCED,
                        superBoostOverride = true,
                        resolutionScalePercentOverride = 80,
                    ),
                    GameProfile(
                        packageName = "com.Psyonix.RL2D",
                        displayName = "RL Sideswipe",
                        profile = PerformanceProfile.MAX_PERFORMANCE,
                    ),
                ),
            ),
            onSearchQueryChanged = {},
            onRescanGames = {},
            onOpenManageApps = {},
            onCloseManageApps = {},
            onToggleAppInLibrary = {},
            onOpenGameDetails = {},
            onLaunchGame = {},
        )
    }
}
