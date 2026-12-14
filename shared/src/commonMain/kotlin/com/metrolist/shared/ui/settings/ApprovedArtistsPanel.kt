@file:Suppress("ktlint:standard:no-wildcard-imports")

package com.metrolist.shared.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.*
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.SearchFilter
import com.metrolist.shared.settings.ApprovedArtistIdResolver
import com.metrolist.shared.settings.ApprovedAudience
import com.metrolist.shared.settings.ApprovedArtistsPin
import com.metrolist.shared.settings.ApprovedArtistsRemote
import com.metrolist.shared.settings.BlockedContent
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.utils.setText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private enum class ArtistSearchStatus {
    IDLE,
    LOADING,
    DONE,
    FAILED,
}

/** Lets the user search artists and manage the approved list; every change needs the code. */
@Composable
internal fun ApprovedArtistsPanel(
    onOpenArtist: (String) -> Unit,
    onSettingValueChanged: () -> Unit,
) {
    val settings = Settings.shared
    val scope = rememberCoroutineScope()
    val version by BlockedContent.version.collectAsState()
    val approved = remember(version) { BlockedContent.approvedArtists().sortedBy { it.name.lowercase() } }
    val audience = settings.approvedAudience
    val queryState = remember { TextFieldState() }
    var results by remember { mutableStateOf<List<ArtistItem>>(emptyList()) }
    var status by remember { mutableStateOf(ArtistSearchStatus.IDLE) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var fromSource by remember { mutableStateOf(ApprovedArtistsRemote.isConfigured) }
    val repoState = remember { TextFieldState(settings.approvedArtistsSourceRepo) }
    val pathState = remember { TextFieldState(settings.approvedArtistsSourcePath) }
    val tokenState = remember { TextFieldState() }
    var sourceMessage by remember { mutableStateOf<SourceMessage?>(null) }

    val clipboard = LocalClipboard.current
    var resolving by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var resolved by remember { mutableStateOf<ApprovedArtistIdResolver.Result?>(null) }

    fun resolveIds() {
        scope.launch {
            resolved = null
            val result =
                ApprovedArtistIdResolver.resolve(BlockedContent.approvedArtists()) { done, total -> resolving = done to total }
            resolving = null
            resolved = result
        }
    }

    fun refreshSource() {
        scope.launch {
            val result = ApprovedArtistsRemote.refresh(force = true)
            sourceMessage =
                result.fold(
                    onSuccess = { count -> SourceMessage(Res.string.approved_artists_source_loaded, count, isError = false) },
                    onFailure = { SourceMessage(Res.string.approved_artists_source_failed, null, isError = true) },
                )
        }
    }

    pendingAction?.let { action ->
        ApprovedArtistsCodeDialog(
            onVerified = {
                pendingAction = null
                action()
                onSettingValueChanged()
            },
            onDismiss = { pendingAction = null },
        )
    }

    fun search() {
        val query = queryState.text.toString().trim()
        if (query.isEmpty()) return
        scope.launch {
            status = ArtistSearchStatus.LOADING
            status =
                try {
                    results =
                        GlobalYouTubeRepository.instance
                            .searchFiltered(query, SearchFilter.ARTIST)
                            .items
                            .filterIsInstance<ArtistItem>()
                            .take(MAX_RESULTS)
                    ArtistSearchStatus.DONE
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    ArtistSearchStatus.FAILED
                }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (audience.isNotEmpty()) {
            Text(
                stringResource(
                    Res.string.approved_audience_chosen,
                    stringResource(
                        if (audience == ApprovedAudience.BOTH) Res.string.approved_audience_both else Res.string.approved_audience_haredi,
                    ),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (ApprovedArtistsRemote.builtInUrl.isNotBlank()) {
            TextButton(onClick = ::refreshSource, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.approved_artists_source_refresh))
            }
            sourceMessage?.let { message ->
                Text(
                    text = message.count?.let { stringResource(message.text, it) } ?: stringResource(message.text),
                    color = if (message.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        if (!fromSource) {
            OutlinedTextField(
                state = queryState,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(Res.string.approved_artists_search_hint)) },
                lineLimits = TextFieldLineLimits.SingleLine,
            )
            Button(onClick = ::search, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.approved_artists_search))
            }
            when (status) {
                ArtistSearchStatus.LOADING -> Text("…")
                ArtistSearchStatus.FAILED ->
                    Text(stringResource(Res.string.approved_artists_search_failed), color = MaterialTheme.colorScheme.error)
                ArtistSearchStatus.DONE ->
                    if (results.isEmpty()) {
                        Text(stringResource(Res.string.approved_artists_no_results))
                    }
                ArtistSearchStatus.IDLE -> Unit
            }
            val approvedIds = approved.map { it.id }.toSet()
            results.forEach { artist ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(artist.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    if (artist.id in approvedIds) {
                        Text(stringResource(Res.string.approved_artists_approved), color = MaterialTheme.colorScheme.primary)
                    } else {
                        TextButton(
                            onClick = {
                                pendingAction = {
                                    BlockedContent.approveArtist(id = artist.id, name = artist.title, thumbnail = artist.thumbnail)
                                }
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) { Text(stringResource(Res.string.approved_artists_approve)) }
                    }
                }
            }

        }

        if (approved.isEmpty()) {
            Text(stringResource(Res.string.approved_artists_empty), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(Res.string.approved_artists_empty_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            // An artist can have several approved channels (YouTube Music topic plus official), but is listed once.
            approved.distinctBy { it.name }.forEach { artist ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = artist.name,
                        modifier = Modifier.weight(1f).clickable { onOpenArtist(artist.id) },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (!fromSource) {
                        IconButton(
                            onClick = {
                                pendingAction = {
                                    approved.filter { it.name == artist.name }.forEach { BlockedContent.unapproveArtist(it.id) }
                                }
                            },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(MetrolistIcons.Filled.Remove, stringResource(Res.string.remove_approval))
                        }
                    }
                }
            }
        }

        if (fromSource) {
            Text(stringResource(Res.string.approved_artists_resolve_desc), style = MaterialTheme.typography.bodyMedium)
            val progress = resolving
            if (progress != null) {
                Text(stringResource(Res.string.approved_artists_resolve_progress, progress.first, progress.second))
            } else {
                TextButton(onClick = ::resolveIds, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(Res.string.approved_artists_resolve))
                }
            }
            resolved?.let { result ->
                Text(stringResource(Res.string.approved_artists_resolve_done, result.resolved, result.total))
                TextButton(
                    onClick = { scope.launch { clipboard.setText(result.text) } },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(Res.string.approved_artists_resolve_copy)) }
            }
        }
        if (ApprovedArtistsRemote.builtInUrl.isNotBlank()) return@Column
        Text(stringResource(Res.string.approved_artists_source_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(Res.string.approved_artists_source_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            state = repoState,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(Res.string.approved_artists_source_repo_hint)) },
            lineLimits = TextFieldLineLimits.SingleLine,
        )
        OutlinedTextField(
            state = pathState,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(Res.string.approved_artists_source_path_hint)) },
            lineLimits = TextFieldLineLimits.SingleLine,
        )
        OutlinedSecureTextField(
            state = tokenState,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(Res.string.approved_artists_source_token_hint)) },
        )
        if (fromSource) Text(stringResource(Res.string.approved_artists_source_token_saved))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val repo = repoState.text.toString().trim()
                    val path = pathState.text.toString().trim()
                    val token = tokenState.text.toString().trim().ifBlank { settings.approvedArtistsSourceToken }
                    if (ApprovedArtistsRemote.isValidSource(repo, path) && token.isNotBlank()) {
                        pendingAction = {
                            ApprovedArtistsRemote.saveSource(repo, path, token)
                            tokenState.setTextAndPlaceCursorAtEnd("")
                            fromSource = true
                            refreshSource()
                        }
                    } else {
                        sourceMessage = SourceMessage(Res.string.approved_artists_source_invalid, null, isError = true)
                    }
                },
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(Res.string.approved_artists_source_save)) }
            if (fromSource) {
                TextButton(onClick = ::refreshSource, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(Res.string.approved_artists_source_refresh))
                }
                TextButton(
                    onClick = {
                        pendingAction = {
                            ApprovedArtistsRemote.clearSource()
                            fromSource = false
                            BlockedContent.contentFiltersChanged()
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(Res.string.approved_artists_source_clear)) }
            }
        }
        sourceMessage?.let { message ->
            Text(
                text = message.count?.let { stringResource(message.text, it) } ?: stringResource(message.text),
                color = if (message.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun ApprovedArtistsCodeDialog(
    onVerified: () -> Unit,
    onDismiss: () -> Unit,
) {
    val creating = remember { !ApprovedArtistsPin.isSet }
    val codeState = remember { TextFieldState() }
    val repeatState = remember { TextFieldState() }
    var error by remember { mutableStateOf<StringResource?>(null) }

    fun submit() {
        val code = codeState.text.toString()
        if (creating) {
            error =
                when {
                    code.length < ApprovedArtistsPin.MIN_LENGTH -> Res.string.approved_artists_code_short
                    code != repeatState.text.toString() -> Res.string.approved_artists_code_mismatch
                    else -> null
                }
            if (error == null) {
                ApprovedArtistsPin.set(code)
                onVerified()
            }
        } else if (ApprovedArtistsPin.verify(code)) {
            onVerified()
        } else {
            error = Res.string.approved_artists_code_wrong
        }
    }

    SettingsDialogSurface(onDismiss) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(if (creating) Res.string.approved_artists_code_set_title else Res.string.approved_artists_code_enter),
                style = MaterialTheme.typography.headlineSmall,
            )
            if (creating) Text(stringResource(Res.string.approved_artists_code_set_desc))
            OutlinedSecureTextField(
                state = codeState,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(Res.string.approved_artists_code_hint)) },
            )
            if (creating) {
                OutlinedSecureTextField(
                    state = repeatState,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(Res.string.approved_artists_code_repeat_hint)) },
                )
            }
            error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(Res.string.cancel)) }
                TextButton(onClick = ::submit, shapes = ButtonDefaults.shapes()) { Text(stringResource(Res.string.done)) }
            }
        }
    }
}

private class SourceMessage(
    val text: StringResource,
    val count: Int?,
    val isError: Boolean,
)

private const val MAX_RESULTS = 8
