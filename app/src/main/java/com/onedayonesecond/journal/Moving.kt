package com.onedayonesecond.journal

import com.onedayonesecond.data.Workout
import java.time.LocalDate

/** The line icon drawn for an activity, in the mood-face style. */
enum class WorkoutIcon { STRENGTH, RUNNING, WALKING, SWIMMING, CYCLING, YOGA, PULSE }

/**
 * What kind of activity something is. Two names of the same kind are the same activity
 * (writing "gym" and Health Connect's "Strength training"); different kinds are
 * different ones (freediving and running).
 */
enum class ActivityKind(val icon: WorkoutIcon) {
    STRENGTH(WorkoutIcon.STRENGTH),
    RUNNING(WorkoutIcon.RUNNING),
    WALKING(WorkoutIcon.WALKING),
    HIKING(WorkoutIcon.WALKING),
    SWIMMING(WorkoutIcon.SWIMMING),
    CYCLING(WorkoutIcon.CYCLING),
    YOGA(WorkoutIcon.YOGA),
    PILATES(WorkoutIcon.YOGA),
    DANCING(WorkoutIcon.PULSE),
    CLIMBING(WorkoutIcon.PULSE),
    MARTIAL_ARTS(WorkoutIcon.PULSE),
    RACKET(WorkoutIcon.PULSE),
    TEAM_SPORT(WorkoutIcon.PULSE),
    OTHER(WorkoutIcon.PULSE),
}

/**
 * The fixed list of activities Kilasan knows: Health Connect's exercise names and the
 * words an entry's tags may use. A tag that is not in it is not an activity, and stays
 * a topic.
 */
object Activities {

    /**
     * A word from the user's writing. [specific] names say more than Health Connect's
     * (freediving rather than swimming): on a day both have, the user's name is shown.
     */
    data class Word(val name: String, val kind: ActivityKind, val specific: Boolean = false)

    private val WORDS: Map<String, Word> = listOf(
        Word("Gym", ActivityKind.STRENGTH), Word("Strength", ActivityKind.STRENGTH),
        Word("Strength training", ActivityKind.STRENGTH), Word("Weights", ActivityKind.STRENGTH),
        Word("Weightlifting", ActivityKind.STRENGTH), Word("Lifting", ActivityKind.STRENGTH),
        Word("Calisthenics", ActivityKind.STRENGTH), Word("Crossfit", ActivityKind.STRENGTH, specific = true),
        Word("Running", ActivityKind.RUNNING), Word("Run", ActivityKind.RUNNING), Word("Jogging", ActivityKind.RUNNING),
        Word("Jog", ActivityKind.RUNNING), Word("Treadmill", ActivityKind.RUNNING),
        Word("Marathon", ActivityKind.RUNNING, specific = true), Word("Trail running", ActivityKind.RUNNING, specific = true),
        Word("Walking", ActivityKind.WALKING), Word("Walk", ActivityKind.WALKING), Word("Walks", ActivityKind.WALKING),
        Word("Hiking", ActivityKind.HIKING), Word("Hike", ActivityKind.HIKING),
        Word("Swimming", ActivityKind.SWIMMING), Word("Swim", ActivityKind.SWIMMING),
        Word("Freediving", ActivityKind.SWIMMING, specific = true), Word("Diving", ActivityKind.SWIMMING, specific = true),
        Word("Snorkeling", ActivityKind.SWIMMING, specific = true), Word("Surfing", ActivityKind.SWIMMING, specific = true),
        Word("Cycling", ActivityKind.CYCLING), Word("Bike", ActivityKind.CYCLING), Word("Biking", ActivityKind.CYCLING),
        Word("Spinning", ActivityKind.CYCLING, specific = true),
        Word("Yoga", ActivityKind.YOGA), Word("Stretching", ActivityKind.YOGA, specific = true),
        Word("Pilates", ActivityKind.PILATES),
        Word("Dancing", ActivityKind.DANCING), Word("Dance", ActivityKind.DANCING),
        Word("Climbing", ActivityKind.CLIMBING), Word("Bouldering", ActivityKind.CLIMBING, specific = true),
        Word("Boxing", ActivityKind.MARTIAL_ARTS), Word("Martial arts", ActivityKind.MARTIAL_ARTS),
        Word("Muay thai", ActivityKind.MARTIAL_ARTS, specific = true), Word("Silat", ActivityKind.MARTIAL_ARTS, specific = true),
        Word("Badminton", ActivityKind.RACKET), Word("Tennis", ActivityKind.RACKET), Word("Padel", ActivityKind.RACKET),
        Word("Squash", ActivityKind.RACKET), Word("Table tennis", ActivityKind.RACKET),
        Word("Football", ActivityKind.TEAM_SPORT), Word("Futsal", ActivityKind.TEAM_SPORT, specific = true),
        Word("Basketball", ActivityKind.TEAM_SPORT), Word("Volleyball", ActivityKind.TEAM_SPORT),
        Word("Exercise", ActivityKind.OTHER), Word("Workout", ActivityKind.OTHER),
    ).associateBy { it.name.lowercase() }

    private val WORKOUT_KINDS: Map<String, ActivityKind> = mapOf(
        "Strength training" to ActivityKind.STRENGTH, "Weightlifting" to ActivityKind.STRENGTH,
        "Calisthenics" to ActivityKind.STRENGTH, "Boot camp" to ActivityKind.STRENGTH,
        "Running" to ActivityKind.RUNNING, "Treadmill" to ActivityKind.RUNNING,
        "Walking" to ActivityKind.WALKING, "Stairs" to ActivityKind.WALKING, "Stair machine" to ActivityKind.WALKING,
        "Hiking" to ActivityKind.HIKING, "Snowshoeing" to ActivityKind.HIKING,
        "Swimming" to ActivityKind.SWIMMING, "Open water swim" to ActivityKind.SWIMMING, "Diving" to ActivityKind.SWIMMING,
        "Surfing" to ActivityKind.SWIMMING, "Water polo" to ActivityKind.SWIMMING,
        "Cycling" to ActivityKind.CYCLING, "Indoor cycling" to ActivityKind.CYCLING,
        "Yoga" to ActivityKind.YOGA, "Stretching" to ActivityKind.YOGA, "Breathing" to ActivityKind.YOGA,
        "Pilates" to ActivityKind.PILATES, "Dancing" to ActivityKind.DANCING, "Climbing" to ActivityKind.CLIMBING,
        "Boxing" to ActivityKind.MARTIAL_ARTS, "Martial arts" to ActivityKind.MARTIAL_ARTS,
        "Badminton" to ActivityKind.RACKET, "Tennis" to ActivityKind.RACKET, "Squash" to ActivityKind.RACKET,
        "Table tennis" to ActivityKind.RACKET, "Racquetball" to ActivityKind.RACKET,
        "Football" to ActivityKind.TEAM_SPORT, "Basketball" to ActivityKind.TEAM_SPORT,
        "Volleyball" to ActivityKind.TEAM_SPORT, "Handball" to ActivityKind.TEAM_SPORT,
    )

    /** The activity a tag names, or null when the tag is not about moving. */
    fun fromWriting(tag: String): Word? = WORDS[tag.trim().lowercase()]

    fun isActivity(tag: String): Boolean = fromWriting(tag) != null

    /** The kind of a Health Connect workout, by Kilasan's name for its type. */
    fun kindOfWorkout(type: String): ActivityKind = WORKOUT_KINDS[type] ?: ActivityKind.OTHER

    fun iconOfWorkout(type: String): WorkoutIcon = kindOfWorkout(type).icon
}

enum class MoveSource { HEALTH_CONNECT, WRITING }

/** One activity on a day. [minutes] is known only from Health Connect. */
data class Activity(val name: String, val kind: ActivityKind, val minutes: Int?, val source: MoveSource)

/** A day the user moved, with every activity it held. It counts once, whatever the number of activities. */
data class MovedDay(val date: LocalDate, val activities: List<Activity>) {
    val fromHealthConnect: Boolean get() = activities.any { it.source == MoveSource.HEALTH_CONNECT }

    /** The activity shown for the day: the longest from Health Connect, else the first from the writing. */
    val main: Activity
        get() = activities.filter { it.source == MoveSource.HEALTH_CONNECT }.maxByOrNull { it.minutes ?: 0 }
            ?: activities.first()
}

/**
 * Which days the user moved, from Health Connect first and their writing as the
 * fallback:
 *
 * 1. Health Connect has a workout that day: it is used (type, minutes).
 * 2. Health Connect has nothing that day: the activities in the day's tags are used.
 * 3. Both, naming different activities: both count; the day still counts once.
 * 4. Both, naming the same activity: Health Connect only, except that a more specific
 *    name in the writing (freediving for swimming) replaces Health Connect's name and
 *    keeps its minutes.
 */
object Moving {

    fun of(
        dates: Iterable<LocalDate>,
        workouts: Map<LocalDate, List<Workout>>,
        writing: Map<LocalDate, List<String>>,
    ): Map<LocalDate, MovedDay> = dates.mapNotNull { date ->
        day(date, workouts[date].orEmpty(), writing[date].orEmpty())?.let { date to it }
    }.toMap()

    fun day(date: LocalDate, workouts: List<Workout>, tags: List<String>): MovedDay? {
        val fromHc = workouts.map { Activity(it.type, Activities.kindOfWorkout(it.type), it.minutes, MoveSource.HEALTH_CONNECT) }
            .toMutableList()
        val words = tags.mapNotNull(Activities::fromWriting).distinctBy { it.name.lowercase() }
        val fromWriting = mutableListOf<Activity>()
        for (word in words) {
            val same = fromHc.indexOfFirst { it.kind == word.kind }
            when {
                same < 0 -> if (fromWriting.none { it.kind == word.kind }) {
                    fromWriting += Activity(word.name, word.kind, null, MoveSource.WRITING)
                }
                word.specific && !fromHc[same].name.equals(word.name, ignoreCase = true) ->
                    fromHc[same] = fromHc[same].copy(name = word.name)
            }
        }
        val all = fromHc + fromWriting
        return if (all.isEmpty()) null else MovedDay(date, all)
    }
}
