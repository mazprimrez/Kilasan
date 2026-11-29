package com.onedayonesecond.journal

import com.onedayonesecond.data.HealthDay
import com.onedayonesecond.data.Workout
import java.text.NumberFormat
import java.util.Locale

/**
 * A day's line of Health Connect numbers: "45 min strength training · 11,240 steps".
 * Today's starts "So far: ", since the day is not over. Null when there is nothing.
 */
object HealthLine {

    data class Line(val text: String, val icon: WorkoutIcon?) {
        /** What a screen reader hears: "From Health Connect: 45 min strength training · 11,240 steps". */
        val description: String get() = "From Health Connect: $text"
    }

    fun of(workouts: List<Workout>, health: HealthDay?, isToday: Boolean, locale: Locale = Locale.getDefault()): Line? {
        val longest = workouts.maxByOrNull { it.minutes }
        val parts = listOfNotNull(
            longest?.let { "${it.minutes} min ${it.type.lowercase(locale)}" },
            health?.steps?.takeIf { it > 0 }?.let { "${NumberFormat.getIntegerInstance(locale).format(it)} steps" },
        )
        if (parts.isEmpty()) return null
        val text = parts.joinToString(" · ")
        return Line(if (isToday) "So far: $text" else text, longest?.let { Activities.iconOfWorkout(it.type) })
    }
}
