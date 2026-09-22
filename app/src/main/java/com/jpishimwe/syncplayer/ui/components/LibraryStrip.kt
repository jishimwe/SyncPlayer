package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.shared.SortOrder
import com.jpishimwe.syncplayer.ui.theme.IconSize
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.MonoTabularNumerals
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.ui.theme.metaLabel
import java.util.Locale

/** Identifies the filter field to instrumented tests, which have no stable text to match on. */
const val LIBRARY_STRIP_FILTER_FIELD_TEST_TAG = "library_strip_filter_field"

/**
 * Filter + sort + shuffle strip shown above a library list. Replaces `SortFilterBar` (task 14).
 *
 * Two things `SortFilterBar` had that this deliberately does not:
 * - **No Play All.** On Songs/Faves it was identical to tapping the first row; on Albums/Artists
 *   it played the whole library ignoring the active filter. Shuffle stays as the one "play
 *   everything" action.
 * - **No glass, no gradient border.** Square, opaque `surface`.
 *
 * **Mount this above the list, not over it.** Task 16 took it out of the overlay it inherited from
 * `SortFilterBar`: Compose pins a sticky header at the top of the viewport *behind* the top content
 * padding, so an overlaid strip hides every letter header for exactly as long as it is stuck. As a
 * plain sibling in a `Column` it also needs no self-measured height fed back into `contentPadding`,
 * and so no first frame laid out at zero height.
 *
 * The `n of N` count (14e) and a clear (×) control render as trailing content inside the filter
 * field itself, only while [query] is non-empty. The IME Search key just dismisses the keyboard —
 * filtering is already live on every keystroke.
 */
@Composable
fun LibraryStrip(
    query: String,
    onQueryChange: (String) -> Unit,
    filteredCount: Int,
    totalCount: Int,
    selectedSort: SortOrder,
    onSortClick: (SortOrder) -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
    sortOptions: List<SortOrder> = SortOrder.entries.toList(),
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fieldTextStyle =
            MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
        val focusManager = LocalFocusManager.current

        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f).testTag(LIBRARY_STRIP_FILTER_FIELD_TEST_TAG),
            textStyle = fieldTextStyle,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
            // BasicTextField renders no placeholder and has no trailingIcon slot (34a/34b),
            // so the placeholder, the n of N count and the clear (×) control are all drawn
            // here by hand. The magnifier is not: E's mockup has none, and the placeholder
            // already says "Filter", so the icon only restated the field's own label (34c).
            decorationBox = { innerTextField ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = stringResource(R.string.library_strip_filter_placeholder),
                                style = fieldTextStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        innerTextField()
                    }
                    if (query.isNotEmpty()) {
                        Text(
                            text =
                                stringResource(
                                    R.string.library_strip_filtered_count,
                                    filteredCount,
                                    totalCount,
                                ),
                            style = MonoTabularNumerals,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Box(
                            // Material3 1.4.0's IconButton clamps itself to a 40dp container,
                            // overriding an outer minimumInteractiveComponentSize(). Hold the
                            // 48dp Material touch target explicitly on a plain clickable, with
                            // the drawn icon centred in it (A11Y, #62).
                            modifier =
                                Modifier
                                    .size(48.dp)
                                    .clickable(role = Role.Button) { onQueryChange("") },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.cd_clear),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(IconSize.sm),
                            )
                        }
                    }
                }
            },
        )

        Spacer(Modifier.width(Spacing.sm))

        SortControl(
            selectedSort = selectedSort,
            sortOptions = sortOptions,
            onSortClick = onSortClick,
        )

        IconButton(onClick = onShuffle) {
            Icon(
                imageVector = Icons.Default.Shuffle,
                contentDescription = stringResource(R.string.cd_library_shuffle),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(IconSize.md),
            )
        }
    }
}

/**
 * The active sort label — `labelSmall` mono at 600 weight with `.13em` tracking, uppercase, per
 * §Visual specification's "Strip labels" row. Tinted with the semantic accent
 * (`accentColor.color`, never `brandAccent` — decided in the plan's Wave 1 carry-forward note).
 *
 * [SortOrder.labelRes] is resolved as-is. `BY_TITLE`/`BY_ALBUM` used to read as nouns ("Songs",
 * "Albums") rather than sorts — the mismatch 14g logged for Wave 5 — reworded to "Title"/"Album"
 * in task 28c; the other four labels already read correctly.
 */
@Composable
private fun SortControl(
    selectedSort: SortOrder,
    sortOptions: List<SortOrder>,
    onSortClick: (SortOrder) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val accent = LocalExtendedColorScheme.current.accentColor.color
    val sortDescription = stringResource(R.string.cd_library_sort)

    Box {
        Row(
            modifier =
                Modifier
                    // Reserve the 48dp Material minimum around the tap target -- the drawn
                    // icon + label stay their size, centred in it (A11Y, #62).
                    .minimumInteractiveComponentSize()
                    .clickable(onClickLabel = sortDescription) { expanded = true }
                    .padding(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Sort,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(IconSize.sm),
            )
            Spacer(Modifier.width(Spacing.xs))
            Text(
                // Deliberately Locale.ROOT, not rememberDisplayLocale(): a fixed sort-order label
                // from a small app-defined set, not library content, so a stable casing is the
                // stated choice rather than a coin flip (I18N, #70 / #160).
                text = stringResource(selectedSort.labelRes).uppercase(Locale.ROOT),
                // `labelSmall`'s size (12sp) and line height, the shared meta-label recipe for
                // the rest -- unchanged from the inline copy this replaced (VIS-11).
                style = metaLabel(12.sp).copy(lineHeight = 16.sp),
                color = accent,
            )
        }

        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            sortOptions.forEach { order ->
                DropdownMenuItem(
                    text = { Text(stringResource(order.labelRes)) },
                    onClick = {
                        onSortClick(order)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun LibraryStripPreview() {
    SyncPlayerTheme(darkTheme = true) {
        LibraryStrip(
            query = "",
            onQueryChange = {},
            filteredCount = 0,
            totalCount = 1284,
            selectedSort = SortOrder.BY_TITLE,
            onSortClick = {},
            onShuffle = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun LibraryStripFilteredPreview() {
    SyncPlayerTheme(darkTheme = true) {
        LibraryStrip(
            query = "beat",
            onQueryChange = {},
            filteredCount = 12,
            totalCount = 1284,
            selectedSort = SortOrder.BY_ARTIST,
            onSortClick = {},
            onShuffle = {},
        )
    }
}
