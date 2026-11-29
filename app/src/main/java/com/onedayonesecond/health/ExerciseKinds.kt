package com.onedayonesecond.health

/**
 * Health Connect's exercise types as plain words. The library keeps its own table
 * private, so the common ones are named here; anything else is "Workout".
 */
object ExerciseKinds {

    const val OTHER = "Workout"

    private val NAMES = mapOf(
        2 to "Badminton", 4 to "Baseball", 5 to "Basketball", 8 to "Cycling", 9 to "Indoor cycling",
        10 to "Boot camp", 11 to "Boxing", 13 to "Calisthenics", 14 to "Cricket", 16 to "Dancing",
        25 to "Elliptical", 26 to "Exercise class", 27 to "Fencing", 28 to "American football",
        29 to "Australian football", 31 to "Frisbee", 32 to "Golf", 33 to "Breathing", 34 to "Gymnastics",
        35 to "Handball", 36 to "HIIT", 37 to "Hiking", 38 to "Ice hockey", 39 to "Ice skating",
        44 to "Martial arts", 46 to "Paddling", 47 to "Paragliding", 48 to "Pilates", 50 to "Racquetball",
        51 to "Climbing", 52 to "Roller hockey", 53 to "Rowing", 54 to "Rowing machine", 55 to "Rugby",
        56 to "Running", 57 to "Treadmill", 58 to "Sailing", 59 to "Diving", 60 to "Skating", 61 to "Skiing",
        62 to "Snowboarding", 63 to "Snowshoeing", 64 to "Football", 65 to "Softball", 66 to "Squash",
        68 to "Stairs", 69 to "Stair machine", 70 to "Strength training", 71 to "Stretching", 72 to "Surfing",
        73 to "Open water swim", 74 to "Swimming", 75 to "Table tennis", 76 to "Tennis", 78 to "Volleyball",
        79 to "Walking", 80 to "Water polo", 81 to "Weightlifting", 82 to "Wheelchair", 83 to "Yoga",
    )

    fun nameOf(type: Int): String = NAMES[type] ?: OTHER
}
