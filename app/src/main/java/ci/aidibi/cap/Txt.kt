package ci.aidibi.cap

import java.time.LocalDate

/** Every UI string of the app, in Arabic. Screens read from here and never write text inline. */
object Txt {
    const val TAB_TODAY = "اليوم"
    const val TAB_TALK = "تحدّث"
    const val TAB_WORDS = "المفردات"
    const val TAB_PROGRESS = "التقدّم"

    // Home screen
    const val TODAY_PLAN = "مسار اليوم"
    const val HELLO = "مرحباً"
    const val GOAL_TODAY = "هدف اليوم"
    const val STEP_MAKEUP = "تعويض"
    const val STEP_LESSON = "درس اليوم"
    const val STEP_SENTENCES = "جُمل يومك"
    const val STEP_MISSION = "مهمّة اليوم"
    const val STEP_LISTEN = "الاستماع والترديد"
    const val STEP_TALK = "محادثة"
    const val STEP_TELL = "احكِ يومك"
    const val STEP_REVIEW = "مراجعة"
    const val GOAL_DONE = "أنجزتَ هدف اليوم"
    /** Followed by the next step's name and a full stop. */
    const val NEXT_NOW = "الجلسة التالية الآن: "
    const val MAKEUP_FIRST = "يوم فائت: ابدأ بالتعويض."
    const val SLOT_MORNING = "الصباح"
    const val SLOT_NOON = "الظهر"
    const val SLOT_EVENING = "المساء"
    const val SLOT_WORK = "خلال العمل"
    const val STEP_DONE = "تمّ"
    const val STEP_NOW = "الآن"
    const val START = "ابدأ"
    const val MISSION_USED = "استعملتُها"
    const val LISTEN_PHRASE = "استمع إلى الجملة"
    const val SETTINGS = "الإعدادات"
    const val SOON = "قريباً"

    // What each step is, under its name on the card of the step to do now
    const val HINT_MAKEUP = "لا درس جديد قبل تعويض جلسة الأمس"
    const val HINT_LESSON = "قاعدة واحدة ومثالان من عملك"
    const val HINT_SENTENCES = "قل ما ينتظرك اليوم، وخذ جملاً بالفرنسية"
    const val HINT_LISTEN = "12 جملة من عملك"
    const val HINT_TALK = "محادثة بصوتك على موقف من عملك"
    const val HINT_TELL = "دقيقتان عن يومك، ثم النسخة الصحيحة"
    const val HINT_REVIEW = "القوالب التي حان وقت مراجعتها"

    // Practice screens (lesson, Mon jour)
    const val BACK = "رجوع"
    const val LISTEN = "استمع"
    const val SLOW = "ببطء"
    const val HOLD_TO_TALK = "اضغط مطوّلاً وتحدّث"
    const val RECORDING = "أسمعك… اترك الزر حين تنتهي"
    const val NOT_HEARD = "لم أسمع شيئاً، أعد المحاولة"
    const val HEARING = "لحظة، أكتب ما سمعتُه…"
    const val HEARD_YOU = "سمعتُك تقول:"
    const val OFFLINE = "لا يوجد اتصال، جرّب لاحقاً"
    const val RESEND = "أعد الإرسال"
    const val MIC_DENIED = "اسمح للتطبيق باستعمال الميكروفون"
    const val UNEXPECTED = "حدث خطأ غير متوقَّع، أعد المحاولة."

    // Lesson (artboard 2)
    const val TEMPLATE = "القالب"
    const val LISTEN_TEMPLATE = "استمع إلى القالب"
    const val LISTEN_EXAMPLE = "استمع إلى المثال"
    const val FROM_WORK = "من عملك"
    const val WATCH_OUT = "انتبه"
    const val WRONG = "خطأ"
    const val RIGHT = "صح"
    const val TRY_VOICE = "جرّب بصوتك"
    const val GOT_IT_NEXT = "فهمت · التالي"
    const val TRY_FIRST = "جرّب الجملة بصوتك أولاً."
    const val TRY_COUNTED = "حُسبت محاولتك. قارنها بنفسك بالجملة النموذجية."
    const val GEMINI_TO_HEAR = "أضف مفتاح Gemini من الإعدادات لترى ما سمعتُه."
    const val MODEL_SENTENCE = "الجملة النموذجية:"
    const val LISTEN_MODEL = "استمع إلى الجملة النموذجية"

    // Mon jour
    const val YESTERDAY_BETTER = "النسخة الأفضل من قصة الأمس"
    const val REPEAT = "ردّد"
    const val REPEATED = "ردّدتَها"
    const val DAY_QUESTION = "ماذا ينتظرك اليوم؟"
    const val DAY_HINT_VOICE = "قلها بالعربية بصوتك، أو اكتبها."
    const val DAY_HINT_TYPE = "اكتب بالعربية ما ينتظرك اليوم."
    const val DAY_EXAMPLE = "مثلاً: اجتماع مع مكتب الرقابة حول الكميات"
    const val DAY_EMPTY = "قل أو اكتب ما ينتظرك اليوم أولاً."
    const val PREPARE = "حضّر جملي"
    const val PREPARING = "Claude يحضّر جملك…"
    const val ADD_CLAUDE_KEY = "أضف مفتاح Claude من الإعدادات"
    const val YOUR_PHRASES = "جملك لليوم"
    const val MJ_GOAL = "استمع إلى ثلاث جمل على الأقل وردّد كلاً منها."

    /** «الدرس 1 من 20» */
    fun lessonOf(n: Int, of: Int): String = "الدرس $n من $of"

    /** How far Mon jour is: phrases heard and repeated, out of the three needed. */
    fun monJourCount(heard: Int, repeated: Int): String = "سمعتَ $heard من 3 · ردّدتَ $repeated من 3"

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

    /** A number of minutes with the Arabic number agreement: دقيقة، دقيقتان، 3 دقائق، 11 دقيقة. */
    fun minutes(n: Int): String = when {
        n == 1 -> "دقيقة"
        n == 2 -> "دقيقتان"
        n in 3..10 -> "$n دقائق"
        else -> "$n دقيقة"
    }

    /** A number of days with the Arabic number agreement: يوم واحد، يومان، 6 أيام، 11 يوماً. */
    fun days(n: Int): String = when {
        n == 1 -> "يوم واحد"
        n == 2 -> "يومان"
        n in 3..10 -> "$n أيام"
        n >= 11 -> "$n يوماً"
        else -> "$n يوم"
    }

    fun dayName(d: LocalDate): String =
        listOf("الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")[d.dayOfWeek.value - 1]

    /** The month as said in the Levant, 1 = كانون الثاني. */
    fun monthName(month: Int): String =
        listOf(
            "كانون الثاني", "شباط", "آذار", "نيسان", "أيار", "حزيران",
            "تموز", "آب", "أيلول", "تشرين الأول", "تشرين الثاني", "كانون الأول",
        )[month - 1]
}
