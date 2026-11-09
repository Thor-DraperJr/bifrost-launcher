package de.mm20.launcher2.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.search.Tag
import de.mm20.launcher2.services.tags.TagsService
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.launcher.sheets.LocalBottomSheetManager
import de.mm20.launcher2.ui.layout.TopReversed
import org.koin.compose.koinInject

@Composable
fun FavoritesTagSelector(
    tags: List<Tag>,
    selectedTag: String?,
    editButton: Boolean,
    reverse: Boolean,
    onSelectTag: (String?) -> Unit,
    scrollState: ScrollState,
    compact: Boolean,
    expanded: Boolean,
    onExpand: (Boolean) -> Unit,
    showFavorites: Boolean
) {
    val sheetManager = LocalBottomSheetManager.current
    val tagsService: TagsService = koinInject()
    val allTagNames by remember { tagsService.getAllTags() }.collectAsState(emptyList())
    val listedTagNames = remember(tags) { tags.map { it.tag }.toSet() }
    val unlistedTags = remember(allTagNames, listedTagNames) {
        val preferred = listOf("Daily", "Microsoft", "Commute", "Entertainment", "Sports", "Personal")
        (preferred + allTagNames).distinct().filter { it !in listedTagNames }
    }
    val selectorTags = remember(tags, allTagNames) {
        val preferred = listOf("Daily", "Microsoft", "Commute", "Entertainment", "Sports", "Personal")
        (tags.map { it.tag } + preferred + allTagNames).distinct()
    }
    val activeUnlistedTag = selectedTag?.takeIf { it !in listedTagNames }
    val hasSelector = unlistedTags.isNotEmpty() || activeUnlistedTag != null
    if (!editButton && tags.isEmpty() && !hasSelector) return
    var showTagMenu by remember { mutableStateOf(false) }

    @Composable
    fun TagSelectorChip(modifier: Modifier = Modifier) {
        androidx.compose.foundation.layout.Box(modifier = modifier) {
            FilterChip(
                selected = activeUnlistedTag != null,
                onClick = { showTagMenu = true },
                leadingIcon = {
                    Icon(
                        painter = painterResource(
                            if (activeUnlistedTag != null) R.drawable.tag_20px else R.drawable.unfold_more_24px
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                    )
                },
                label = {
                    if (activeUnlistedTag != null) {
                        Text(activeUnlistedTag)
                    } else if (!compact) {
                        Text(
                            if (unlistedTags.isNotEmpty()) "+${unlistedTags.size}"
                            else stringResource(R.string.customize_item_tags)
                        )
                    }
                },
                trailingIcon = if (activeUnlistedTag != null) {
                    {
                        Icon(
                            painter = painterResource(R.drawable.arrow_drop_down_24px),
                            contentDescription = null,
                            modifier = Modifier.size(FilterChipDefaults.IconSize),
                        )
                    }
                } else null
            )
            DropdownMenuPopup(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                expanded = showTagMenu,
                onDismissRequest = { showTagMenu = false }
            ) {
                DropdownMenuGroup(
                    shapes = MenuDefaults.groupShapes()
                ) {
                    val totalCount = selectorTags.size + if (showFavorites) 1 else 0
                    var itemIdx = 0
                    if (showFavorites) {
                        SelectableDropdownMenuItem(
                            selected = selectedTag == null,
                            shapes = MenuDefaults.itemShape(itemIdx++, totalCount),
                            text = { Text(stringResource(R.string.favorites)) },
                            onClick = {
                                showTagMenu = false
                                onSelectTag(null)
                            },
                            selectedLeadingIcon = {
                                Icon(painterResource(R.drawable.check_24px), null)
                            }
                        )
                    }
                    selectorTags.forEach { tagName ->
                        SelectableDropdownMenuItem(
                            selected = selectedTag == tagName,
                            shapes = MenuDefaults.itemShape(itemIdx++, totalCount),
                            text = { Text(tagName) },
                            onClick = {
                                showTagMenu = false
                                onSelectTag(tagName)
                            },
                            selectedLeadingIcon = {
                                Icon(painterResource(R.drawable.check_24px), null)
                            }
                        )
                    }
                }
            }
        }
    }

    AnimatedContent(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = 4.dp,
                bottom = 4.dp,
                end = if (editButton) 8.dp else 0.dp
            ),
        targetState = expanded,
    ) {
        if (!it) {
            val canScroll by remember {
                derivedStateOf { scrollState.canScrollForward || scrollState.canScrollBackward }
            }
            Row {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(scrollState)
                        .padding(end = 12.dp),
                ) {
                    if (showFavorites) {
                        FilterChip(
                            modifier = Modifier
                                .padding(start = 16.dp),
                            selected = selectedTag == null,
                            onClick = { onSelectTag(null) },
                            leadingIcon = if (compact) null else {
                                {
                                    Icon(
                                        painter = painterResource(R.drawable.star_20px_filled),
                                        contentDescription = null,
                                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                                    )
                                }
                            },
                            label = {
                                if (compact) {
                                    Icon(
                                        painter = painterResource(R.drawable.star_20px_filled),
                                        contentDescription = null,
                                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                                    )
                                } else {
                                    Text(stringResource(R.string.favorites))
                                }
                            }
                        )
                    }
                    for ((i, tag) in tags.withIndex()) {
                        TagChip(
                            modifier = Modifier
                                .padding(start = if (!showFavorites && i == 0) 16.dp else 8.dp),
                            tag = tag,
                            selected = selectedTag == tag.tag,
                            onClick = {
                                if (selectedTag == tag.tag && showFavorites) {
                                    onSelectTag(null)
                                } else {
                                    onSelectTag(tag.tag)
                                }
                            },
                            compact = compact,
                            onLongClick = {
                                sheetManager.showEditTagSheet(tag.tag)
                            }
                        )
                    }
                    if (unlistedTags.isNotEmpty() || activeUnlistedTag != null) {
                        TagSelectorChip(
                            modifier = Modifier
                                .padding(start = if (!showFavorites && tags.isEmpty()) 16.dp else 8.dp)
                        )
                    }
                }

                if (canScroll) {
                    val rot by transition.animateFloat {
                        if (it == EnterExitState.Visible) 0f else 180f
                    }
                    IconButton(
                        modifier = Modifier
                            .rotate(rot),
                        onClick = { onExpand(true) }) {
                        Icon(painterResource(R.drawable.arrow_drop_down_24px), null)
                    }
                }

                if (editButton) {
                    FilledTonalIconButton(
                        onClick = { sheetManager.showEditFavoritesSheet() },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.edit_24px),
                            contentDescription = null
                        )
                    }
                }
            }
        } else {
            Row(
                verticalAlignment = if (reverse) Alignment.Top else Alignment.Bottom,
            ) {
                FlowRow(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    if (showFavorites) {
                        FilterChip(
                            selected = selectedTag == null,
                            onClick = { onSelectTag(null) },
                            leadingIcon = if (compact) null else {
                                {
                                    Icon(
                                        painter = painterResource(R.drawable.star_20px_filled),
                                        contentDescription = null,
                                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                                    )
                                }
                            },
                            label = {
                                if (compact) {
                                    Icon(
                                        painter = painterResource(R.drawable.star_20px_filled),
                                        contentDescription = null,
                                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                                    )
                                } else {
                                    Text(stringResource(R.string.favorites))
                                }
                            }
                        )
                    }
                    for (tag in tags) {
                        TagChip(
                            tag = tag,
                            compact = compact,
                            selected = selectedTag == tag.tag,
                            onClick = {
                                if (selectedTag == tag.tag && showFavorites) {
                                    onSelectTag(null)
                                } else {
                                    onSelectTag(tag.tag)
                                }
                            },
                            onLongClick = {
                                sheetManager.showEditTagSheet(tag.tag)
                            }
                        )
                    }
                    if (unlistedTags.isNotEmpty() || activeUnlistedTag != null) {
                        TagSelectorChip()
                    }
                }

                if (editButton) {
                    Column(
                        modifier = Modifier.fillMaxHeight(),
                        verticalArrangement = if (reverse) Arrangement.TopReversed else Arrangement.Bottom,
                    ) {
                        FilledTonalIconButton(
                            onClick = { sheetManager.showEditFavoritesSheet() },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.edit_24px),
                                contentDescription = null
                            )
                        }
                    }
                }
            }
        }
    }
}

