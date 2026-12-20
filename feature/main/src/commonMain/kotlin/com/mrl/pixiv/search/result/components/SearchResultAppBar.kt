package com.mrl.pixiv.search.result.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DateRangePickerDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.repository.requireUserInfoFlow
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.throttleClick
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.bookmark_range
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.confirm
import com.mrl.pixiv.strings.date_range
import com.mrl.pixiv.strings.filter
import com.mrl.pixiv.strings.label_default
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDateRange
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

@Composable
internal fun SearchResultAppBar(
    searchWords: String,
    bookmarkNumRange: IntRange?,
    bookmarkStringRange: String?,
    searchDateRange: LocalDateRange?,
    onBookmarkNumRangeChanged: (IntRange?) -> Unit,
    onBookmarkStringRangeChanged: (String?) -> Unit,
    onSearchDateRangeChanged: (LocalDateRange?) -> Unit,
    popBack: () -> Unit,
    onSearchClick: () -> Unit,
    showBottomSheet: () -> Unit,
    modifier: Modifier = Modifier,
    showFilterAction: Boolean = true,
) {
    var showBookmarkMenu by rememberSaveable { mutableStateOf(false) }
    var showDateRangePicker by rememberSaveable { mutableStateOf(false) }
    val isPremium by requireUserInfoFlow.map { it.profile.isPremium }
        .collectAsStateWithLifecycle(false)

    SearchResultAppBarContent(
        searchWords = searchWords,
        hasDateRange = searchDateRange != null,
        hasBookmarkRange = bookmarkNumRange != null,
        onBack = popBack,
        onSearchClick = onSearchClick,
        onDateRangeClick = { showDateRangePicker = true },
        onBookmarkRangeClick = { showBookmarkMenu = true },
        onFilterClick = showBottomSheet,
        modifier = modifier,
        showFilterAction = showFilterAction,
    ) {
        if (isPremium) {
            PremiumBookmarkRangeSelector(
                expanded = showBookmarkMenu,
                onDismissRequest = { showBookmarkMenu = false },
                bookmarkNumRange = bookmarkNumRange,
                onBookmarkNumRangeChanged = onBookmarkNumRangeChanged,
            )
        } else {
            NonPremiumBookmarkRangeSelector(
                expanded = showBookmarkMenu,
                onDismissRequest = { showBookmarkMenu = false },
                selectedRange = bookmarkStringRange,
                onBookmarkStringRangeChanged = onBookmarkStringRangeChanged,
            )
        }
    }
    if (showDateRangePicker) {
        val selectableDates = remember {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    return utcTimeMillis <= Clock.System.now().minus(1.days).toEpochMilliseconds()
                }

                override fun isSelectableYear(year: Int): Boolean {
                    return year <= Clock.System.now()
                        .toLocalDateTime(TimeZone.currentSystemDefault()).year
                }
            }
        }
        val dateRangePickerState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = searchDateRange?.start?.atStartOfDayIn(TimeZone.UTC)
                ?.toEpochMilliseconds(),
            initialSelectedEndDateMillis = searchDateRange?.endInclusive?.atStartOfDayIn(TimeZone.UTC)
                ?.toEpochMilliseconds(),
            selectableDates = selectableDates
        )
        DatePickerDialog(
            onDismissRequest = { showDateRangePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val startDate = dateRangePickerState.selectedStartDateMillis?.let {
                            Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date
                        }
                        val endDate = dateRangePickerState.selectedEndDateMillis?.let {
                            Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date
                        }
                        if (startDate != null && endDate != null) {
                            onSearchDateRangeChanged(LocalDateRange(startDate, endDate))
                        } else {
                            onSearchDateRangeChanged(null)
                        }
                        showDateRangePicker = false
                    },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(text = stringResource(RStrings.confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDateRangePicker = false },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(text = stringResource(RStrings.cancel))
                }
            }
        ) {
            val datePickerFormatter = remember { DatePickerDefaults.dateFormatter() }
            val colors = DatePickerDefaults.colors()
            DateRangePicker(
                state = dateRangePickerState,
                modifier = Modifier.padding(top = 20.dp),
                dateFormatter = datePickerFormatter,
                colors = colors,
                title = {
                    DateRangePickerDefaults.DateRangePickerTitle(
                        displayMode = dateRangePickerState.displayMode,
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp),
                        contentColor = colors.titleContentColor,
                    )
                },
                headline = {
                    ProvideTextStyle(MaterialTheme.typography.titleMedium) {
                        DateRangePickerDefaults.DateRangePickerHeadline(
                            selectedStartDateMillis = dateRangePickerState.selectedStartDateMillis,
                            selectedEndDateMillis = dateRangePickerState.selectedEndDateMillis,
                            displayMode = dateRangePickerState.displayMode,
                            dateFormatter = datePickerFormatter,
                            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                            contentColor = colors.headlineContentColor,
                        )
                    }
                }
            )
        }
    }
}

@Composable
internal fun SearchResultAppBarContent(
    searchWords: String,
    hasDateRange: Boolean,
    hasBookmarkRange: Boolean,
    onBack: () -> Unit,
    onSearchClick: () -> Unit,
    onDateRangeClick: () -> Unit,
    onBookmarkRangeClick: () -> Unit,
    onFilterClick: () -> Unit,
    modifier: Modifier = Modifier,
    showFilterAction: Boolean = true,
    bookmarkMenu: @Composable () -> Unit = {},
) {
    TopAppBar(
        modifier = modifier,
        title = {
            Text(
                text = searchWords,
                modifier = Modifier.fillMaxWidth().throttleClick(onClick = onSearchClick),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(RStrings.back))
            }
        },
        actions = {
            if (showFilterAction) {
                SearchRangeButton(
                    active = hasDateRange,
                    onClick = onDateRangeClick,
                    icon = Icons.Rounded.CalendarMonth,
                    contentDescription = stringResource(RStrings.date_range),
                )
                Box {
                    SearchRangeButton(
                        active = hasBookmarkRange,
                        onClick = onBookmarkRangeClick,
                        icon = Icons.Rounded.CollectionsBookmark,
                        contentDescription = stringResource(RStrings.bookmark_range),
                    )
                    bookmarkMenu()
                }
                IconButton(onClick = onFilterClick, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.FilterAlt, contentDescription = stringResource(RStrings.filter))
                }
            }
        },
    )
}

@Composable
private fun SearchRangeButton(
    active: Boolean,
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
) {
    if (active) {
        FilledTonalIconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
            Icon(icon, contentDescription = contentDescription)
        }
    } else {
        IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
            Icon(icon, contentDescription = contentDescription)
        }
    }
}

@Composable
private fun PremiumBookmarkRangeSelector(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    bookmarkNumRange: IntRange?,
    onBookmarkNumRangeChanged: (IntRange?) -> Unit
) {
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = onDismissRequest
    ) {
        val ranges = listOf(
            stringResource(RStrings.label_default) to null,
            "10~29" to (10..29),
            "30~49" to (30..49),
            "50~99" to (50..99),
            "100~299" to (100..299),
            "300~499" to (300..499),
            "500~999" to (500..999),
            "1000~4999" to (1000..4999),
            "5000~9999" to (5000..9999),
            "10000~49999" to (10000..49999),
            ">50000" to (50000..Int.MAX_VALUE)
        )

        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
            ranges.forEachIndexed { index, [label, range] ->
                val isSelected = range == bookmarkNumRange
                SelectableDropdownMenuItem(
                    selected = isSelected,
                    onClick = {
                        onBookmarkNumRangeChanged(range)
                        onDismissRequest()
                    },
                    text = { Text(text = label) },
                    shapes = MenuDefaults.itemShape(index, ranges.size),
                    trailingContent = menuCheckMark(isSelected),
                )
            }
        }
    }
}

@Composable
private fun NonPremiumBookmarkRangeSelector(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    selectedRange: String?,
    onBookmarkStringRangeChanged: (String?) -> Unit
) {
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
    ) {
        val ranges = listOf(
            stringResource(RStrings.label_default) to null,
            "100 users入り" to "100 users入り",
            "250 users入り" to "250 users入り",
            "500 users入り" to "500 users入り",
            "1000 users入り" to "1000 users入り",
            "5000 users入り" to "5000 users入り",
            "7500 users入り" to "7500 users入り",
            "10000 users入り" to "10000 users入り",
            "20000 users入り" to "20000 users入り",
            "30000 users入り" to "30000 users入り",
            "50000 users入り" to "50000 users入り",
        )

        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
            ranges.forEachIndexed { index, [label, range] ->
                val isSelected = range == selectedRange
                SelectableDropdownMenuItem(
                    selected = isSelected,
                    onClick = {
                        onBookmarkStringRangeChanged(range)
                        onDismissRequest()
                    },
                    text = { Text(text = label) },
                    shapes = MenuDefaults.itemShape(index, ranges.size),
                    trailingContent = menuCheckMark(isSelected),
                )
            }
        }
    }
}

internal fun menuCheckMark(selected: Boolean): (@Composable () -> Unit)? =
    if (selected) {
        { Icon(Icons.Rounded.Check, contentDescription = null) }
    } else {
        null
    }
