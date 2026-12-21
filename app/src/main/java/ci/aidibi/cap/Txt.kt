package ci.aidibi.cap

import java.time.LocalDate

/** Every UI string of the app, in Arabic. Screens read from here and never write text inline. */
object Txt {
    const val TAB_TODAY = "اليوم"
    const val TAB_TALK = "تحدّث"
    const val TAB_WORDS = "المفردات"
    const val TAB_PROGRESS = "التقدّم"

    // Home screen
    const val TODAY_PLAN = "خطّة اليوم"
    const val STEP_LESSON = "درس اليوم"
    const val STEP_SENTENCES = "جُمل يومك"
    const val STEP_MISSION = "مهمّة اليوم"
    const val STEP_LISTEN = "الاستماع والترديد"
    const val STEP_TALK = "محادثة"
    const val STEP_TELL = "احكِ يومك"
    const val STEP_REVIEW = "مراجعة"
    const val GOAL_DONE = "أنجزتَ هدف اليوم"

    /** What is left of today's goal, with the Arabic number agreement. */
    fun minutesLeft(n: Int): String = when {
        n <= 0 -> GOAL_DONE
        n == 1 -> "تبقّت دقيقة"
        n == 2 -> "تبقّى دقيقتان"
        n <= 10 -> "تبقّى $n دقائق"
        else -> "تبقّى $n دقيقة"
    }

    fun dayName(d: LocalDate): String =
        listOf("الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")[d.dayOfWeek.value - 1]
}
