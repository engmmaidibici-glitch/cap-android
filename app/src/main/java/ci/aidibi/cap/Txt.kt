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

    // Gemini errors
    const val GEMINI_BAD_KEY = "مفتاح Gemini غير صالح. غيّره من الإعدادات."
    const val GEMINI_NO_PERMISSION = "مفتاح Gemini مرفوض أو لا يملك الصلاحية. تحقّق منه في الإعدادات."
    const val GEMINI_QUOTA = "انتهت حصّة Gemini أو رصيدها. أعد المحاولة لاحقاً."
    const val GEMINI_BUSY = "خدمة Gemini مشغولة الآن. أعد المحاولة لاحقاً."
    /** Followed by the HTTP status code. */
    const val GEMINI_ERROR = "تعذّر الطلب من Gemini، رمز الخطأ"
    const val GEMINI_NO_MODEL = "لم يُعثر على نموذج Gemini مناسب لهذا المفتاح."
    const val GEMINI_NO_AUDIO = "لم يُرسل Gemini أي صوت. أعد المحاولة."

    // Claude errors
    const val CLAUDE_NO_KEY = "لا يوجد مفتاح Claude. أضِفه من الإعدادات."
    const val CLAUDE_BAD_KEY = "مفتاح Claude غير صالح أو منتهي، غيّره من الإعدادات"
    /** 429: too many requests or no credit left; the API does not always tell which. */
    const val CLAUDE_LIMIT = "طلبات كثيرة على مفتاح Claude أو نفد الرصيد. حاول بعد قليل، وإن تكرّر الخطأ فتحقّق من رصيد المفتاح."
    const val CLAUDE_NO_CREDIT = "نفد رصيد Claude. اشحن الرصيد في Claude Console ثم أعد المحاولة."
    const val CLAUDE_BUSY = "خدمة Claude مشغولة الآن، حاول بعد قليل"
    /** Followed by the HTTP status code. */
    const val CLAUDE_ERROR = "تعذّر الطلب من Claude، رمز الخطأ"
    const val CLAUDE_BAD_ANSWER = "ردّ Claude غير مفهوم. أعد المحاولة."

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
