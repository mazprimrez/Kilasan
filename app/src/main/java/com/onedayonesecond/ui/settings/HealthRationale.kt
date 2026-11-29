package com.onedayonesecond.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.onedayonesecond.journal.CycleWords
import com.onedayonesecond.ui.theme.BackBar
import com.onedayonesecond.ui.theme.BodyText
import com.onedayonesecond.ui.theme.HeadingText
import com.onedayonesecond.ui.theme.ScreenPadding

/**
 * Health Connect's "Why does Kilasan want this?": what is read, what is written, and
 * where it goes. Opened from Health Connect's permission screen.
 */
@Composable
fun HealthRationale(onClose: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        BackBar(onClose, backLabel = "Close", title = "Kilasan and Health Connect")
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = ScreenPadding, end = ScreenPadding, bottom = 40.dp),
        ) {
            HeadingText("What Kilasan reads", Modifier.padding(top = 8.dp))
            BodyText(
                "Your workouts, active calories and steps: for a small icon next to your mood, a line on each day, " +
                    "and how moving sat next to your mood in your recap. Your periods, from your cycle app: to show " +
                    "where each day was in your cycle.",
                Modifier.padding(top = 6.dp),
            )
            HeadingText("What Kilasan writes", Modifier.padding(top = 20.dp))
            BodyText(
                "Only the period days you mark in Kilasan, so your other apps see them too. Kilasan never changes " +
                    "or deletes another app's records.",
                Modifier.padding(top = 6.dp),
            )
            HeadingText("Where it goes", Modifier.padding(top = 20.dp))
            BodyText(
                "Everything is counted on your phone. To write your letters, the letter writer sees each day's " +
                    "activity, minutes, active calories and steps, and which phase a day was in only when " +
                    "“Use your cycle in letters” is on. Never your period history. Nothing is used for ads, " +
                    "sold or shared. Period days you mark are in your Drive backup; workouts are not.",
                Modifier.padding(top = 6.dp),
            )
            HeadingText("Changing your mind", Modifier.padding(top = 20.dp))
            BodyText(
                "Change what Kilasan may read in Health Connect at any time, or switch each part off in Settings → Health.",
                Modifier.padding(top = 6.dp),
            )
            BodyText(CycleWords.DISCLAIMER, Modifier.padding(top = 20.dp))
        }
    }
}
