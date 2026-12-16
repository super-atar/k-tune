package com.metrolist.shared.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.suggest_artist_desc
import com.metrolist.shared.generated.resources.suggest_artist_github
import com.metrolist.shared.generated.resources.suggest_artist_github_note
import com.metrolist.shared.generated.resources.suggest_artist_google
import com.metrolist.shared.generated.resources.suggest_artist_issue_body
import com.metrolist.shared.generated.resources.suggest_artist_issue_title
import com.metrolist.shared.settings.ApprovedArtistsRemote
import io.ktor.http.encodeURLParameter
import org.jetbrains.compose.resources.stringResource

private const val SUGGEST_ISSUE_URL = "https://github.com/super-atar/k-tune/issues/new"

/** Lets any user suggest a singer, through a Google form or a GitHub issue. Nothing is added without a review. */
@Composable
internal fun SuggestArtistPanel() {
    val uriHandler = LocalUriHandler.current
    var formUrl by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { formUrl = ApprovedArtistsRemote.fetchSuggestFormUrl() }

    val issueTitle = stringResource(Res.string.suggest_artist_issue_title)
    val issueBody = stringResource(Res.string.suggest_artist_issue_body)

    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(Res.string.suggest_artist_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // The Google form is offered only once its link is published next to the approved artists file.
        formUrl?.let { url ->
            Button(onClick = { uriHandler.openUri(url) }, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.suggest_artist_google))
            }
        }
        TextButton(
            onClick = {
                uriHandler.openUri(
                    "$SUGGEST_ISSUE_URL?title=${issueTitle.encodeURLParameter()}&body=${issueBody.encodeURLParameter()}",
                )
            },
            shapes = ButtonDefaults.shapes(),
        ) {
            Text(stringResource(Res.string.suggest_artist_github))
        }
        Text(
            stringResource(Res.string.suggest_artist_github_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
