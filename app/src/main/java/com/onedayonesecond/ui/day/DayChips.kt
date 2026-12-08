package com.onedayonesecond.ui.day

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.onedayonesecond.data.DayChip
import com.onedayonesecond.ui.theme.AppSheet
import com.onedayonesecond.ui.theme.Chip
import com.onedayonesecond.ui.theme.Corners
import com.onedayonesecond.ui.theme.LineIcons
import com.onedayonesecond.ui.theme.Palette
import com.onedayonesecond.ui.theme.ScreenPadding
import com.onedayonesecond.ui.theme.SwitchRow
import com.onedayonesecond.ui.theme.TextAction

/**
 * "What happened": one chip per tracked topic, ticked ones first, then a "+" for the Sheet.
 * A tap flips the chip and keeps it as the user's choice.
 */
@Composable
fun WhatHappenedChips(
    chips: List<DayChip>,
    onToggle: (DayChip) -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ordered = chips.sortedByDescending { it.ticked }
    LazyRow(
        modifier.fillMaxWidth().testTag("whatHappened"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = ScreenPadding),
    ) {
        items(ordered, key = { it.topic.id }) { chip ->
            Chip(chip.topic.name, chip.ticked, { onToggle(chip) }, quietWhenOff = true)
        }
        item(key = "more") {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(Corners.Chip)
                    .border(1.dp, Palette.FrameLine, Corners.Chip)
                    .clickable(role = Role.Button, onClick = onMore)
                    .testTag("whatHappenedMore"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(LineIcons.Plus, contentDescription = "What happened", tint = Palette.Rose, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** The Sheet behind "+": a switch per topic, a way to the topics, and Reset to automatic. */
@Composable
fun WhatHappenedSheet(
    chips: List<DayChip>,
    onToggle: (DayChip) -> Unit,
    onEditTopics: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    AppSheet(onDismiss = onDismiss, title = "What happened", scrimColor = Palette.Ink.copy(alpha = 0.4f)) {
        chips.forEach { chip ->
            SwitchRow(chip.topic.name, chip.ticked, { onToggle(chip) })
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp)) {
            TextAction("Edit topics and activities", onEditTopics)
            if (chips.any { it.manual }) TextAction("Reset to automatic", onReset, color = Palette.Muted)
        }
    }
}
