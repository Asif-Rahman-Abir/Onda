package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.bitchord.data.podcasts.AudiobookItem
import com.music.bitchord.data.podcasts.PodcastCatalog
import com.music.bitchord.data.podcasts.PodcastEpisode
import com.music.bitchord.data.podcasts.PodcastShow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class PodcastDetailSelection(
    val id: String,
    val title: String,
    val author: String,
    val subtitle: String?,
    val artworkUrl: String?,
    val isPodcast: Boolean,
    val feedOrIdentifier: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PodcastsScreen(
    contentPadding: PaddingValues,
    onPodcastClick: (PodcastShow) -> Unit = {},
    onAudiobookClick: (AudiobookItem) -> Unit = {},
    onPlayEpisode: (title: String, author: String, audioUrl: String, artworkUrl: String?) -> Unit = { _, _, _, _ -> },
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Podcasts, 1 = Audiobooks
    var query by remember { mutableStateOf("") }

    var loading by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var podcasts by remember { mutableStateOf<List<PodcastShow>>(emptyList()) }
    var audiobooks by remember { mutableStateOf<List<AudiobookItem>>(emptyList()) }
    var hasSearchedPodcasts by remember { mutableStateOf(false) }
    var hasSearchedAudiobooks by remember { mutableStateOf(false) }
    var podcastsError by remember { mutableStateOf<String?>(null) }
    var audiobooksError by remember { mutableStateOf<String?>(null) }

    var selectedDetail by remember { mutableStateOf<PodcastDetailSelection?>(null) }
    var detailJob by remember { mutableStateOf<Job?>(null) }
    var detailLoading by remember { mutableStateOf(false) }
    var detailError by remember { mutableStateOf<String?>(null) }
    var detailEpisodes by remember { mutableStateOf<List<PodcastEpisode>>(emptyList()) }

    fun runSearch() {
        val term = query.trim()
        if (term.isEmpty()) return
        keyboardController?.hide()
        searchJob?.cancel()
        val tab = selectedTab
        searchJob = scope.launch {
            loading = true
            try {
                if (tab == 0) {
                    podcastsError = null
                    podcasts = PodcastCatalog.searchPodcasts(term)
                    hasSearchedPodcasts = true
                } else {
                    audiobooksError = null
                    audiobooks = PodcastCatalog.searchAudiobooks(term)
                    hasSearchedAudiobooks = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (tab == 0) {
                    podcastsError = "Couldn't load podcasts. Please try again."
                    hasSearchedPodcasts = true
                } else {
                    audiobooksError = "Couldn't load audiobooks. Please try again."
                    hasSearchedAudiobooks = true
                }
            } finally {
                loading = false
            }
        }
    }

    fun loadDetail(selection: PodcastDetailSelection) {
        detailJob?.cancel()
        detailJob = null
        detailEpisodes = emptyList()
        detailError = null
        detailLoading = true
        val request = scope.launch(start = CoroutineStart.LAZY) {
            val requestJob = checkNotNull(currentCoroutineContext()[Job])
            try {
                val items = if (selection.isPodcast) {
                    PodcastCatalog.fetchPodcastEpisodes(selection.feedOrIdentifier)
                } else {
                    PodcastCatalog.fetchAudiobookChapters(selection.feedOrIdentifier)
                }
                if (detailJob === requestJob) {
                    detailEpisodes = items
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (detailJob === requestJob) {
                    detailError = if (selection.isPodcast) {
                        "Couldn't load episodes. Check your connection and retry."
                    } else {
                        "Couldn't load chapters. Check your connection and retry."
                    }
                }
            } finally {
                if (detailJob === requestJob) {
                    detailLoading = false
                }
            }
        }
        detailJob = request
        request.start()
    }

    fun openDetail(selection: PodcastDetailSelection) {
        selectedDetail = selection
        loadDetail(selection)
    }

    fun dismissDetail() {
        detailJob?.cancel()
        detailJob = null
        selectedDetail = null
        detailLoading = false
        detailError = null
        detailEpisodes = emptyList()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 16.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            FilterChip(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                label = { Text("Podcasts") },
            )
            FilterChip(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                label = { Text("Audiobooks") },
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search",
                            )
                        }
                    }
                },
                placeholder = {
                    Text(
                        if (selectedTab == 0) "Search iTunes podcasts…"
                        else "Search LibriVox audiobooks…",
                    )
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = { runSearch() },
                enabled = query.isNotBlank() && !loading,
            ) {
                Text("Search")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        when {
            loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            selectedTab == 0 -> {
                when {
                    podcastsError != null -> StateMessage(
                        message = podcastsError.orEmpty(),
                        isError = true,
                        actionLabel = "Retry",
                        onAction = { runSearch() },
                    )
                    !hasSearchedPodcasts -> StateMessage(
                        message = "Search for podcasts to browse and play episodes.",
                    )
                    podcasts.isEmpty() -> StateMessage(
                        message = "No podcasts found. Check your connection or try another search.",
                        actionLabel = "Retry",
                        onAction = { runSearch() },
                    )
                    else -> {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(podcasts, key = { it.id }) { show ->
                                val subtitle = buildString {
                                    if (!show.genre.isNullOrBlank()) append(show.genre)
                                    if (show.episodeCount > 0) {
                                        if (isNotEmpty()) append(" • ")
                                        append("${show.episodeCount} episodes")
                                    }
                                }.ifBlank { null }
                                CatalogItemRow(
                                    title = show.title,
                                    author = show.author,
                                    subtitle = subtitle,
                                    artworkUrl = show.artworkUrl,
                                    onClick = {
                                        onPodcastClick(show)
                                        openDetail(
                                            PodcastDetailSelection(
                                                id = show.id,
                                                title = show.title,
                                                author = show.author,
                                                subtitle = subtitle,
                                                artworkUrl = show.artworkUrl,
                                                isPodcast = true,
                                                feedOrIdentifier = show.feedUrl,
                                            ),
                                        )
                                    },
                                )
                                HorizontalDivider(thickness = 0.5.dp)
                            }
                        }
                    }
                }
            }
            else -> {
                when {
                    audiobooksError != null -> StateMessage(
                        message = audiobooksError.orEmpty(),
                        isError = true,
                        actionLabel = "Retry",
                        onAction = { runSearch() },
                    )
                    !hasSearchedAudiobooks -> StateMessage(
                        message = "Search LibriVox for public-domain audiobooks.",
                    )
                    audiobooks.isEmpty() -> StateMessage(
                        message = "No audiobooks found. Check your connection or try another search.",
                        actionLabel = "Retry",
                        onAction = { runSearch() },
                    )
                    else -> {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(audiobooks, key = { it.identifier }) { book ->
                                CatalogItemRow(
                                    title = book.title,
                                    author = book.author,
                                    subtitle = book.description.ifBlank { null },
                                    artworkUrl = book.artworkUrl,
                                    onClick = {
                                        onAudiobookClick(book)
                                        openDetail(
                                            PodcastDetailSelection(
                                                id = book.identifier,
                                                title = book.title,
                                                author = book.author,
                                                subtitle = book.description.ifBlank { null },
                                                artworkUrl = book.artworkUrl,
                                                isPodcast = false,
                                                feedOrIdentifier = book.identifier,
                                            ),
                                        )
                                    },
                                )
                                HorizontalDivider(thickness = 0.5.dp)
                            }
                        }
                    }
                }
            }
        }
    }

    val activeDetail = selectedDetail
    if (activeDetail != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { dismissDetail() },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CatalogArtwork(
                        url = activeDetail.artworkUrl,
                        modifier = Modifier.size(64.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeDetail.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = activeDetail.author,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!activeDetail.subtitle.isNullOrBlank()) {
                            Text(
                                text = activeDetail.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(thickness = 0.5.dp)
                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = if (activeDetail.isPodcast) "Episodes" else "Chapters",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )

                when {
                    detailLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator()
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = if (activeDetail.isPodcast) "Loading episodes…" else "Loading chapters…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    detailError != null -> StateMessage(
                        message = detailError.orEmpty(),
                        isError = true,
                        actionLabel = "Retry",
                        onAction = { loadDetail(activeDetail) },
                    )
                    detailEpisodes.isEmpty() -> StateMessage(
                        message = if (activeDetail.isPodcast) {
                            "No playable episodes found for this podcast."
                        } else {
                            "No playable chapters found for this audiobook."
                        },
                        actionLabel = "Retry",
                        onAction = { loadDetail(activeDetail) },
                    )
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp),
                        ) {
                            items(detailEpisodes, key = { it.id }) { episode ->
                                val meta = formatEpisodeMeta(episode.durationMs, episode.publishedAtMs)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onPlayEpisode(
                                                episode.title,
                                                activeDetail.author,
                                                episode.audioUrl,
                                                episode.artworkUrl ?: activeDetail.artworkUrl,
                                            )
                                            dismissDetail()
                                        }
                                        .padding(vertical = 10.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = episode.title,
                                            style = MaterialTheme.typography.bodyLarge,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (meta != null) {
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = "Play",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                HorizontalDivider(thickness = 0.5.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogItemRow(
    title: String,
    author: String,
    subtitle: String?,
    artworkUrl: String?,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
    ) {
        CatalogArtwork(
            url = artworkUrl,
            modifier = Modifier.size(52.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = author,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CatalogArtwork(
    url: String?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun StateMessage(
    message: String,
    isError: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
    ) {
        if (isError) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(28.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(4.dp))
            TextButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

private fun formatEpisodeMeta(durationMs: Long, publishedAtMs: Long): String? {
    val parts = buildList {
        if (publishedAtMs > 0L) {
            val formatted = runCatching {
                SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(publishedAtMs))
            }.getOrNull()
            if (!formatted.isNullOrBlank()) add(formatted)
        }
        if (durationMs > 0L) {
            add(formatDuration(durationMs))
        }
    }
    return parts.joinToString(" • ").ifBlank { null }
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
