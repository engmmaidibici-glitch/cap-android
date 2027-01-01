package ci.aidibi.cap

import java.time.LocalDate

/**
 * Every UI string of the app, in Arabic. Screens read from here and never write text inline.
 *
 * R68: what addresses the learner is said to a man or to a woman ([g]), and what speaks of the work site has a
 * daily-life wording on the home track ([w]); those strings are read each time (`val … get()`), never stored.
 * The rest stays `const val`. The masculine work wording is the owner's, word for word.
 */
object Txt {
    /** R68: the learner is a woman: what addresses her is said in the feminine. Set with the profile ([Prefs.applyProfile]). */
    @Volatile var female = false

    /** R68: [m] said to a man, [f] to a woman. */
    private fun g(m: String, f: String): String = if (female) f else m

    /** R68: [work] on the owner's work track, [daily] on the daily-life track ([Track.HOME]). */
    private fun w(work: String, daily: String): String = if (home) daily else work

    private val home: Boolean get() = Learner.profile.track == Track.HOME

    /** The minutes of this learner's conversation: the whole goal of a light day (R60, R66). */
    private val talkMin: Int get() = Learner.profile.minutesOf(StepKind.TALK)

    /** «عشر دقائق» in words in the reminders; a number the words do not cover is written in figures. */
    private fun inWords(n: Int): String = when (n) {
        5 -> "خمس دقائق"
        10 -> "عشر دقائق"
        else -> minutes(n)
    }

    const val TAB_TODAY = "اليوم"
    val TAB_TALK: String get() = g("تحدّث", "تحدّثي")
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
    val STEP_TELL: String get() = g("احكِ يومك", "احكي يومك")
    const val STEP_REVIEW = "مراجعة"
    val GOAL_DONE: String get() = g("أنجزتَ هدف اليوم", "أنجزتِ هدف اليوم")
    /** Followed by the next step's name and a full stop. */
    const val NEXT_NOW = "الجلسة التالية الآن: "
    val MAKEUP_FIRST: String get() = g("يوم فائت: ابدأ بالتعويض.", "يوم فائت: ابدئي بالتعويض.")
    /** R59: back after days away; followed by the next step when there is one. */
    val WELCOME_BACK: String get() = g(
        "أهلاً بعودتك. لا تعويض اليوم: تابِع من حيث توقّفت.",
        "أهلاً بعودتكِ. لا تعويض اليوم: تابِعي من حيث توقّفتِ.",
    )
    // R60: «يوم ورشة»; on the home track, «يوم مشغول»: a busy day at home
    val LIGHT_DAY: String get() = w("يوم ورشة", "يوم مشغول")
    val LIGHT_OFFER: String get() = w(
        g("يوم مزدحم بالعمل؟ اجعله «يوم ورشة»", "يوم مزدحم بالعمل؟ اجعليه «يوم ورشة»"),
        g("يومك مزدحم في البيت؟ اجعله «يوماً مشغولاً»", "يومك مزدحم في البيت؟ اجعليه «يوماً مشغولاً»"),
    ) + ": تكفي المحادثة وحدها اليوم (" + minutes(talkMin) + ")."
    val LIGHT_TAKE: String get() = w(
        g("اجعله يوم ورشة", "اجعليه يوم ورشة"),
        g("اجعله يوماً مشغولاً", "اجعليه يوماً مشغولاً"),
    )
    /** Followed by the next step when there is one. */
    val LIGHT_ON: String get() = LIGHT_DAY + ": تكفي المحادثة وحدها اليوم."
    val LIGHT_DONE: String get() = g("أنجزتَ", "أنجزتِ") + " المطلوب في " + w("يوم الورشة", "اليوم المشغول") + ". ما بقي اختياري."
    val LIGHT_CANCEL: String get() = "إلغاء " + w("يوم الورشة", "اليوم المشغول")
    val LIGHT_USED_UP: String get() = g("استعملتَ", "استعملتِ") + " " + w("أيام الورشة", "الأيام المشغولة") + " المتاحة لهذا الأسبوع."
    /** The widget's title once the light day's conversation is done. */
    val LIGHT_MET: String get() = LIGHT_DAY + " · " + g("أحسنت", "أحسنتِ")

    /** How many light days are left this week (1 or more). */
    fun lightLeft(n: Int): String = if (home) when (n) {
        1 -> "يبقى لك يوم مشغول واحد هذا الأسبوع."
        2 -> "يبقى لك يومان مشغولان هذا الأسبوع."
        else -> "يبقى لك $n أيام مشغولة هذا الأسبوع."
    } else when (n) {
        1 -> "يبقى لك يوم ورشة واحد هذا الأسبوع."
        2 -> "يبقى لك يوما ورشة هذا الأسبوع."
        else -> "يبقى لك $n أيام ورشة هذا الأسبوع."
    }

    // R61: the teacher cannot see him
    val SYNC_NO_TOKEN_HOME: String get() = "لا يصل تقريرك إلى الأستاذ: رمز GitHub غير مضبوط. " + g("اضغط", "اضغطي") + " هنا لضبطه."

    /** [n]: days since the last sync that worked (7 or more); null when none ever did. */
    fun syncStale(n: Int?): String {
        val tap = g("اضغط", "اضغطي") + " هنا ثم «مزامنة الآن»."
        return if (n == null) "لم تنجح أي مزامنة بعد، فلا يرى الأستاذ أسبوعك. $tap"
        else "آخر مزامنة ناجحة قبل " + days(n) + "، فلا يرى الأستاذ أسبوعك. " + tap
    }
    const val SLOT_MORNING = "الصباح"
    const val SLOT_NOON = "الظهر"
    const val SLOT_EVENING = "المساء"
    val SLOT_WORK: String get() = w("خلال العمل", "خلال اليوم")
    const val STEP_DONE = "تمّ"
    const val STEP_NOW = "الآن"
    /** A network step he moved past today (R51). */
    const val STEP_PASSED = "فاتت"
    val PASS_STEP: String get() = g("تابع بالخطوة التالية", "تابعي بالخطوة التالية")
    val START: String get() = g("ابدأ", "ابدئي")
    /** R63: a speaker that is speaking; a second touch stops it. */
    const val STOP = "إيقاف"
    /** R65: above what he said, his mistakes in red, and above the right form, what was missing in green. */
    val DIFF_SAID: String get() = g("قلتَ:", "قلتِ:")
    const val DIFF_RIGHT = "الصحيح:"
    const val MISSION_USED = "استعملتُها"
    val LISTEN_PHRASE: String get() = g("استمع إلى الجملة", "استمعي إلى الجملة")
    const val SETTINGS = "الإعدادات"
    const val SOON = "قريباً"

    // Settings
    const val SEC_YOU = "عنك"
    const val SEC_KEYS = "المفاتيح"
    const val SEC_REMINDERS = "أوقات التذكير"
    const val SEC_LOOK = "المظهر"
    const val SEC_SYNC = "المزامنة"
    const val NAME = "الاسم"
    val NAME_HINT: String get() = g("اسمك كما تريده في الترحيب", "اسمك كما تريدينه في الترحيب")
    const val CLAUDE_KEY = "مفتاح Claude"
    const val GEMINI_KEY = "مفتاح Gemini"
    const val GITHUB_TOKEN = "رمز GitHub"
    const val DATA_REPO = "مستودع البيانات"
    val DATA_REPO_HINT: String get() = "بصيغة owner/name. " + g("اتركه", "اتركيه") + " فارغاً للمستودع الافتراضي."
    const val KEY_EXPIRY = "تاريخ انتهاء المفتاح"
    const val KEY_EXPIRY_PICK = "تاريخ الانتهاء الظاهر في Claude Console"
    const val NOT_SET = "غير مضبوط"
    val PASTE_HINT: String get() = g("الصق المفتاح هنا.", "الصقي المفتاح هنا.")
    const val REMOVE = "إزالة"
    val REMOVE_NOTE: String get() = g("ما يحتاج إليه يتوقّف حتى تضيفه من جديد.", "ما يحتاج إليه يتوقّف حتى تضيفيه من جديد.")
    const val SAVE = "حفظ"
    const val CANCEL = "إلغاء"
    const val NO_DATE = "بلا تاريخ"
    const val REMIND_AT_MORNING = "تذكير الصباح"
    const val REMIND_AT_NOON = "تذكير الظهر"
    const val REMIND_AT_EVENING = "تذكير المساء"
    const val REMIND_AT_LAST = "التذكير الأخير"
    /** Shown only when the phone keeps exact alarms from the app (Android 12). */
    const val EXACT_ALARMS = "التنبيه في الدقيقة نفسها"
    val EXACT_OFF: String get() = g("غير مسموح، اضغط للسماح", "غير مسموح، اضغطي للسماح")
    const val LAST_ONLY_IF_OPEN = "التذكير الأخير لا يظهر إلا إذا لم تكتمل جلسة المساء أو الاستماع."
    const val DARK_MODE = "الوضع الداكن"
    /** «تابع» here names the mode (following the phone), like «فاتح» and «داكن»: it does not address the learner. */
    const val DARK_PHONE = "تابع الهاتف"
    const val DARK_LIGHT = "فاتح"
    const val DARK_DARK = "داكن"
    const val TEST_KEYS = "اختبار المفاتيح"
    const val TESTING_KEYS = "لحظة، أختبر المفاتيح…"
    const val KEY_WORKS = "يعمل"
    const val KEY_FAILS = "لا يعمل"
    const val BAD_KEY = "مفتاح غير صالح"
    const val NO_KEY = "لم يُضَف بعد"
    const val NO_NETWORK = "لا اتصال"
    const val KEY_LIMIT = "طلبات كثيرة أو نفد الرصيد"
    const val KEY_NO_CREDIT = "نفد الرصيد"
    const val KEY_NO_MODEL = "النموذج الذي يستعمله التطبيق غير متاح لهذا المفتاح"
    const val ERROR_CODE = "رمز الخطأ"
    const val SYNC_NOW = "مزامنة الآن"
    const val SYNCING = "لحظة، تجري المزامنة…"
    const val SYNC_DONE = "انتهت المزامنة."
    const val SYNC_FAILED = "فشلت المزامنة"
    const val SYNC_HINT = "يُرفع تقرير الأسبوع إلى مستودعك الخاص، ويُنزَّل منه ملف الأستاذ."
    val GITHUB_NO_TOKEN: String get() = g("أضِف رمز GitHub أولاً.", "أضيفي رمز GitHub أولاً.")
    const val GITHUB_BAD_TOKEN = "رمز GitHub غير صالح أو لا يملك صلاحية الكتابة في المستودع."
    const val GITHUB_ERROR = "تعذّر الطلب من GitHub، رمز الخطأ"
    const val GITHUB_BAD_ANSWER = "ردّ GitHub غير مفهوم."
    const val REPO_MISSING = "المستودع غير موجود"
    const val REPO_PUBLIC = "المستودع عام، والتقارير لا تُرفع إلا إلى مستودع خاص"
    const val TEACHER_BAD = "ملف الأستاذ teacher.json غير صالح."

    /** «إزالة مفتاح Claude؟» */
    fun removeAsk(name: String): String = "إزالة $name؟"

    /** The warning on «اليوم»: [days] left on the Claude key, below 0 once it has expired. */
    fun keyExpiry(days: Int): String {
        val make = g("أنشئ", "أنشئي") + " مفتاحاً جديداً في Claude Console"
        return when {
            days < 0 -> "انتهت صلاحية مفتاح Claude. " + make + g(" والصقه", " والصقيه") + " في الإعدادات."
            days == 0 -> "تنتهي صلاحية مفتاح Claude اليوم. $make."
            else -> "تنتهي صلاحية مفتاح Claude بعد " + days(days) + ". " + make + "."
        }
    }

    // What each step is, under its name on the card of the step to do now
    const val HINT_MAKEUP = "لا درس جديد قبل تعويض جلسة الأمس"
    val HINT_LESSON: String get() = "قاعدة واحدة ومثالان من " + w("عملك", "يومك")
    val HINT_SENTENCES: String get() = g("قل ما ينتظرك اليوم، وخذ جملاً بالفرنسية", "قولي ما ينتظرك اليوم، وخذي جملاً بالفرنسية")
    val HINT_LISTEN: String get() = "جمل من " + w("عملك", "يومك") + " على القواعد التي " + g("أخذتها", "أخذتِها")
    val HINT_TALK: String get() = "محادثة بصوتك على موقف من " + w("عملك", "يومك")
    const val HINT_TELL = "دقيقتان عن يومك، ثم النسخة الصحيحة"
    const val HINT_REVIEW = "القوالب التي حان وقت مراجعتها"

    // Practice screens (lesson, Mon jour)
    const val BACK = "رجوع"
    val LISTEN: String get() = g("استمع", "استمعي")
    const val SLOW = "ببطء"
    val HOLD_TO_TALK: String get() = g("اضغط مطوّلاً وتحدّث", "اضغطي مطوّلاً وتحدّثي")
    val RECORDING: String get() = g("أسمعك… اترك الزر حين تنتهي", "أسمعكِ… اتركي الزر حين تنتهين")
    val NOT_HEARD: String get() = g("لم أسمع شيئاً، أعد المحاولة", "لم أسمع شيئاً، أعيدي المحاولة")
    const val HEARING = "لحظة، أكتب ما سمعتُه…"
    val HEARD_YOU: String get() = g("سمعتُك تقول:", "سمعتُكِ تقولين:")
    val OFFLINE: String get() = g("لا يوجد اتصال، جرّب لاحقاً", "لا يوجد اتصال، جرّبي لاحقاً")
    val RESEND: String get() = g("أعد الإرسال", "أعيدي الإرسال")
    val MIC_DENIED: String get() = g("اسمح للتطبيق باستعمال الميكروفون", "اسمحي للتطبيق باستعمال الميكروفون")
    val UNEXPECTED: String get() = g("حدث خطأ غير متوقَّع، أعد المحاولة.", "حدث خطأ غير متوقَّع، أعيدي المحاولة.")

    // Lesson (artboard 2)
    const val TEMPLATE = "القالب"
    val LISTEN_TEMPLATE: String get() = g("استمع إلى القالب", "استمعي إلى القالب")
    val LISTEN_EXAMPLE: String get() = g("استمع إلى المثال", "استمعي إلى المثال")
    val FROM_WORK: String get() = w("من عملك", "من يومك")
    val WATCH_OUT: String get() = g("انتبه", "انتبهي")
    const val WRONG = "خطأ"
    const val RIGHT = "صح"
    val TRY_VOICE: String get() = g("جرّب بصوتك", "جرّبي بصوتك")
    const val GOT_IT_NEXT = "فهمت · التالي"
    val TRY_FIRST: String get() = g("جرّب الجملة بصوتك أولاً.", "جرّبي الجملة بصوتك أولاً.")
    val TRY_COUNTED: String get() = g(
        "حُسبت محاولتك. قارنها بنفسك بالجملة النموذجية.",
        "حُسبت محاولتك. قارنيها بنفسك بالجملة النموذجية.",
    )
    val GEMINI_TO_HEAR: String get() = g(
        "أضف مفتاح Gemini من الإعدادات لترى ما سمعتُه.",
        "أضيفي مفتاح Gemini من الإعدادات لتري ما سمعتُه.",
    )
    const val MODEL_SENTENCE = "الجملة النموذجية:"
    val LISTEN_MODEL: String get() = g("استمع إلى الجملة النموذجية", "استمعي إلى الجملة النموذجية")

    /** Under what was heard of a lesson try, until Claude's verdict. */
    const val TRY_KEPT = "حُسبت محاولتك."
    val VERDICT_WAIT: String get() = g("Claude يقيّم ما قلتَه…", "Claude يقيّم ما قلتِه…")
    const val VERDICT_OK = "صحيحة"
    const val VERDICT_OTHER = "صحيحة، لكنها مختلفة عن المطلوب"
    const val VERDICT_ERROR = "فيها خطأ"
    const val VERDICT_CHECK = "للتحقّق"
    const val VERDICT_CHECK_NOTE = "ربما سمعتُها خطأ. أحسمها في مراجعة الأحد."
    const val VERDICT_LATER = "لا تقييم الآن. محاولتك محفوظة، وسيراها الأستاذ في مراجعة الأحد."
    val SHOULD_SAY: String get() = g("قل:", "قولي:")

    // The lessons taken apart, their list, and «لماذا هكذا؟»
    const val WHY = "لماذا هكذا؟"
    const val COLOURS = "لكل لون عمل واحد في كل التطبيق:"
    const val ROLE_WHO = "من"
    const val ROLE_VERB = "الفعل"
    const val ROLE_SMALL = "كلمات صغيرة"
    const val ROLE_THING = "الشيء ووصفه"
    const val ROLE_TIME = "الزمان والمكان"
    const val ROLE_KEY = "نفي وسؤال وربط"
    const val TENSE_PRESENT = "الزمن: الحاضر"
    const val TENSE_PAST = "الزمن: الماضي"
    const val TENSE_FUTURE = "الزمن: الغد"
    const val TENSE_ORDER = "أمر"
    const val TENSE_POLITE = "طلب مهذّب"
    const val IN_SHORT = "الخلاصة"
    val TAP_A_WORD: String get() = g("اضغط أي كلمة لتسمعها.", "اضغطي أي كلمة لتسمعيها.")
    val TOUCH_A_WORD: String get() = g(
        "المس أي كلمة لترى معناها، واضغط عليها مطوّلاً لتضيفها إلى المفردات.",
        "المسي أي كلمة لتري معناها، واضغطي عليها مطوّلاً لتضيفيها إلى المفردات.",
    )
    const val THE_RULE = "القاعدة"
    val OPEN_LESSON: String get() = g("افتح الدرس", "افتحي الدرس")
    const val EXPLAINING = "Claude يفكّك الجملة…"
    const val CLOSE = "إغلاق"
    const val WORD_ADDED = "أُضيفت إلى المفردات"
    const val WORD_KNOWN = "موجودة في المفردات"
    val WORD_WITH_SENTENCE: String get() = g("احفظها مع جملتها", "احفظيها مع جملتها")
    const val MY_LESSONS = "دروسي"
    val MY_LESSONS_HINT: String get() = g("افتح أي درس أخذتَه لتراجعه.", "افتحي أي درس أخذتِه لتراجعيه.") + " المراجعة لا تغيّر مسار اليوم."
    const val SECTION_BASE = "الأساسيات"
    val SECTION_WORK: String get() = w("قوالب العمل", "قوالب الحياة اليومية")
    val LESSON_TAKEN: String get() = g("أخذتَه", "أخذتِه")
    const val LESSON_TODAY = "درس اليوم"
    const val LESSON_LATER = "لاحقاً"
    const val REVIEWING = "مراجعة، لا تُغيّر مسار اليوم"

    // A past day looked at again, and what it still misses
    const val DAY_NOTHING = "لا شيء محفوظ لهذا اليوم."
    const val BILAN_MISSING = "محادثتك محفوظة، ولم تصل حصيلتها."
    val ASK_BILAN: String get() = g("اطلب الحصيلة", "اطلبي الحصيلة")
    const val BETTER_MISSING = "قصتك محفوظة، ولم تصل نسختها الأفضل."
    val ASK_BETTER: String get() = g("اطلب النسخة الأفضل", "اطلبي النسخة الأفضل")
    val SHOW_LINES: String get() = g("اعرض المحادثة", "اعرضي المحادثة")
    val HIDE_LINES: String get() = g("أخفِ المحادثة", "أخفي المحادثة")
    const val YOUR_TRIES = "محاولاتك كما سمعتُها"
    const val NOT_JUDGED = "بلا تقييم بعد"
    const val PAST_DAYS = "أيامك السابقة"
    val PAST_DAYS_HINT: String get() = g(
        "افتح أي يوم لتراجع محادثته وقصته ومحاولاتك.",
        "افتحي أي يوم لتراجعي محادثته وقصته ومحاولاتك.",
    )

    fun tryNo(n: Int): String = "المحاولة $n"

    fun linesOf(n: Int): String = when (n) {
        1 -> "جملة واحدة"
        2 -> "جملتان"
        in 3..10 -> "$n جمل"
        else -> "$n جملة"
    }

    fun noErrorOf(n: Int): String = "بلا خطأ: $n"

    /** «الثلاثاء 22 كانون الأول» */
    fun dayTitle(d: LocalDate): String = dayName(d) + " " + d.dayOfMonth + " " + monthName(d.monthValue)

    /** On the home: what a past day still waits for. */
    fun missing(d: LocalDate, talk: Boolean, story: Boolean): String {
        val day = dayTitle(d)
        return when {
            talk && story -> "حصيلة محادثة $day ونسخة قصتها الأفضل لم تصلا بعد."
            talk -> "حصيلة محادثة $day لم تصل بعد."
            else -> "النسخة الأفضل من قصة $day لم تصل بعد."
        }
    }

    val OPEN_AND_ASK: String get() = g("افتح اليوم واطلبها", "افتحي اليوم واطلبيها")

    // «قبل النوم»
    const val NIGHT = "قبل النوم"
    val NIGHT_HINT: String get() =
        "صوت هادئ يعيد عليك ما " + g("أخذتَه", "أخذتِه") + "، مرّة بعد مرّة، والشاشة مطفأة. مراجعة فقط، ولا تُحسب من دقائق اليوم."
    const val NIGHT_CARD = "صوت هادئ يعيد عليك درس اليوم"
    val NIGHT_WHAT: String get() = g("ماذا تسمع؟", "ماذا تسمعين؟")
    /** R67: a learner without «جُمل يومك» (the home track) has the day's lesson only. */
    val NIGHT_TODAY: String get() = w("درس اليوم وجُمل يومك", "درس اليوم")
    const val NIGHT_ALL = "آخر خمسة دروس"
    const val NIGHT_HOW_LONG = "كم دقيقة؟"
    val NIGHT_START: String get() = g("ابدأ وأطفئ الشاشة", "ابدئي وأطفئي الشاشة")
    const val NIGHT_PREPARING = "أسجّل الصوت مرّة واحدة، ثم يبقى محفوظاً…"
    val NIGHT_OLD: String get() = g("تسمع الآن آخر مقطع محفوظ.", "تسمعين الآن آخر مقطع محفوظ.")
    val NIGHT_NOTHING: String get() = g("خذ درساً أولاً، ثم اسمعه هنا قبل النوم.", "خذي درساً أولاً، ثم اسمعيه هنا قبل النوم.")
    val NIGHT_NEED_GEMINI: String get() = "الصوت يحتاج مفتاح Gemini. " + g("أضِفه", "أضيفيه") + " من الإعدادات."
    const val NIGHT_BUSY = "تطبيق آخر يستعمل الصوت الآن."
    const val NIGHT_FADES = "يخفت الصوت في الدقيقة الأخيرة، ثم يتوقّف وحده."
    val TALK_OPEN: String get() = "لم تنتهِ هذه المحادثة بعد. " + g("أكملها", "أكمليها") + " من الشاشة الرئيسية."
    const val NO_WORD_MEANING = "لا معنى محفوظ لهذه الكلمة وحدها."
    val CHIPS_HINT: String get() = g(
        "المس الجملة لتسمعها، واضغط عليها مطوّلاً لتعرف: لماذا هكذا؟",
        "المسي الجملة لتسمعيها، واضغطي عليها مطوّلاً لتعرفي: لماذا هكذا؟",
    )
    val NIGHT_PHONES: String get() = g("إذا نزعتَ السمّاعة يتوقّف الصوت.", "إذا نزعتِ السمّاعة يتوقّف الصوت.")

    fun nightFor(minutes: Int): String = "يتوقّف وحده بعد " + minutes(minutes)

    fun nightLeft(minutes: Int): String = if (minutes <= 1) "يتوقّف خلال دقيقة" else "يتوقّف بعد " + minutes(minutes)

    // Mon jour
    const val YESTERDAY_BETTER = "النسخة الأفضل من قصة الأمس"
    val REPEAT: String get() = g("ردّد", "ردّدي")
    val REPEATED: String get() = g("ردّدتَها", "ردّدتِها")
    const val DAY_QUESTION = "ماذا ينتظرك اليوم؟"
    val DAY_HINT_VOICE: String get() = g("قلها بالعربية بصوتك، أو اكتبها.", "قوليها بالعربية بصوتك، أو اكتبيها.")
    val DAY_HINT_TYPE: String get() = g("اكتب", "اكتبي") + " بالعربية ما ينتظرك اليوم."
    val DAY_EXAMPLE: String get() = w("مثلاً: اجتماع مع مكتب الرقابة حول الكميات", "مثلاً: السوق صباحاً، ثم موعد مع معلّمة الأولاد")
    val DAY_EMPTY: String get() = g("قل أو اكتب ما ينتظرك اليوم أولاً.", "قولي أو اكتبي ما ينتظرك اليوم أولاً.")
    const val PREPARE = "حضّر جملي"
    const val PREPARING = "Claude يحضّر جملك…"
    val ADD_CLAUDE_KEY: String get() = g("أضف مفتاح Claude من الإعدادات", "أضيفي مفتاح Claude من الإعدادات")
    const val YOUR_PHRASES = "جملك لليوم"
    val MJ_GOAL: String get() = g(
        "استمع إلى ثلاث جمل على الأقل وردّد كلاً منها.",
        "استمعي إلى ثلاث جمل على الأقل وردّدي كلاً منها.",
    )
    /** R51: when Claude cannot prepare the phrases, today's lesson gives them. */
    val USE_LESSON_PHRASES: String get() = g("استعمل جمل درس اليوم", "استعملي جمل درس اليوم")
    const val LESSON_PHRASES = "جمل من درس اليوم"

    // Conversation (artboard 3)
    const val PRESSURE = "الضغط: "
    const val PRESSURE_LOW = "هادئ"
    const val PRESSURE_MID = "متوسط"
    const val PRESSURE_HIGH = "مرتفع"
    const val TRANSLATION = "الترجمة"
    const val UNCLEAR_WORD = "كلمة تحتاج انتباهاً:"
    val SAY_IN_ARABIC: String get() = g("قُلها بالعربية", "قوليها بالعربية")
    const val END = "إنهاء"
    val SOS_HINT: String get() = g("اضغط مطوّلاً وقل بالعربية ما تريد قوله.", "اضغطي مطوّلاً وقولي بالعربية ما تريدين قوله.")
    val SAY_THIS: String get() = g("قل:", "قولي:")
    val SOS_REPEAT: String get() = g("ردّدها الآن بالفرنسية: اضغط مطوّلاً وتحدّث.", "ردّديها الآن بالفرنسية: اضغطي مطوّلاً وتحدّثي.")
    const val REPLYING = "لحظة، يحضّر الطرف الآخر ردّه…"
    const val SOS_WORKING = "لحظة، أحضّر لك الجملة بالفرنسية…"
    const val BILAN_WORKING = "Claude يكتب حصيلة الجلسة…"
    val WAIT_TURN: String get() = g("لحظة، انتظر انتهاء الردّ ثم تحدّث.", "لحظة، انتظري انتهاء الردّ ثم تحدّثي.")
    const val RETRY = "إعادة المحاولة"
    val OFFLINE_KEPT: String get() = g(
        "لا يوجد اتصال. ما قلتَه محفوظ، أعد المحاولة حين يعود الاتصال.",
        "لا يوجد اتصال. ما قلتِه محفوظ، أعيدي المحاولة حين يعود الاتصال.",
    )
    val TALK_DONE: String get() = g("أنجزتَ محادثة اليوم. تابِع إن شئت.", "أنجزتِ محادثة اليوم. تابِعي إن شئتِ.")
    val MAKEUP_DONE: String get() = g("أنجزتَ التعويض. تابِع إن شئت.", "أنجزتِ التعويض. تابِعي إن شئتِ.")
    val NEED_GEMINI: String get() = "المحادثة تحتاج مفتاح Gemini ليسمعك التطبيق. " + g("أضِفه", "أضيفيه") + " من الإعدادات."
    val LAST_TIME: String get() = g("تذكّر تصحيحات المرة الماضية", "تذكّري تصحيحات المرة الماضية")
    /** R54: «إنهاء» or «رجوع» before the day's conversation is done. */
    const val END_TALK_ASK = "إنهاء المحادثة؟ لم تكتمل بعد"
    val KEEP_TALKING: String get() = g("تابِع المحادثة", "تابِعي المحادثة")

    // Review after the conversation (artboard 4)
    const val BILAN_TITLE = "حصيلة الجلسة"
    val SPOKE: String get() = g("تحدّثت", "تحدّثتِ")
    const val SENTENCES = "جملة"
    const val NO_ERROR = "بلا خطأ"
    val YOU_SAID: String get() = g("قلتَ:", "قلتِ:")
    val LISTEN_BETTER: String get() = g("استمع إلى الجملة الصحيحة", "استمعي إلى الجملة الصحيحة")
    const val NO_POINTS = "لا تصحيح مؤكَّد في هذه الجلسة."
    val REDO_TOMORROW: String get() = g("أعِدها غداً مع التصحيحات", "أعيديها غداً مع التصحيحات")

    // The evening story and Sunday's test
    val RACONTE_PROMPT: String get() =
        g("احكِ يومك بالفرنسية: ماذا فعلتَ اليوم", "احكي يومك بالفرنسية: ماذا فعلتِ اليوم") + w(" في العمل؟", "؟")
    val RACONTE_HINT: String get() = g(
        "تكلّم دقيقتين تقريباً، ولا تتوقّف لتصحّح نفسك. اضغط «ابدأ التسجيل»، ثم «إنهاء التسجيل» حين تنتهي.",
        "تكلّمي دقيقتين تقريباً، ولا تتوقّفي لتصحّحي نفسك. اضغطي «ابدئي التسجيل»، ثم «إنهاء التسجيل» حين تنتهين.",
    )
    val START_REC: String get() = g("ابدأ التسجيل", "ابدئي التسجيل")
    val TAP_TO_START: String get() = g("اضغط «ابدأ التسجيل» وتحدّث.", "اضغطي «ابدئي التسجيل» وتحدّثي.")
    const val STOP_REC = "إنهاء التسجيل"
    val RECORDING_LONG: String get() = g("أسمعك… اضغط «إنهاء التسجيل» حين تنتهي.", "أسمعكِ… اضغطي «إنهاء التسجيل» حين تنتهين.")
    val RACONTE_SHORT: String get() = "سُجّلت قصتك. " + g("احكِ", "احكي") + " دقيقة على الأقل ليُحسب التمرين."
    val RACONTE_DONE: String get() = g("أنجزتَ «احكِ يومك».", "أنجزتِ «احكي يومك».")
    val RACONTE_GOAL: String get() = g("سجّل", "سجّلي") + " دقيقة على الأقل من قصة يومك أولاً."
    val RACONTE_NEED_GEMINI: String get() = g(
        "حُسب تسجيلك. أضف مفتاح Gemini من الإعدادات لتحصل على النسخة الأفضل.",
        "حُسب تسجيلك. أضيفي مفتاح Gemini من الإعدادات لتحصلي على النسخة الأفضل.",
    )
    const val BETTER_WORKING = "Claude يكتب النسخة الأفضل…"
    const val BETTER_VERSION = "النسخة الأفضل"
    val BETTER_TOMORROW: String get() = g("ستسمعها", "ستسمعينها") + " صباح الغد في «جُمل يومك»."
    /** R58: the story was heard, but Claude's better version never came. */
    val BETTER_PENDING: String get() = "قصتك محفوظة، ولم تصل نسختها الأفضل بعد. " + g("أعد المحاولة.", "أعيدي المحاولة.")
    const val TEST_TITLE = "اختبار الأحد"
    val TEST_HINT: String get() = g(
        "تكلّم بحرّية ثلاث دقائق تقريباً. اضغط «ابدأ التسجيل»، ثم «إنهاء التسجيل» حين تنتهي.",
        "تكلّمي بحرّية ثلاث دقائق تقريباً. اضغطي «ابدئي التسجيل»، ثم «إنهاء التسجيل» حين تنتهين.",
    )
    val TEST_SHORT: String get() = "حُفظ التسجيل. " + g("تكلّم", "تكلّمي") + " دقيقتين على الأقل ليُحسب الاختبار."
    val TEST_DONE: String get() = g("أنجزتَ اختبار الأحد.", "أنجزتِ اختبار الأحد.")
    val TEST_GOAL: String get() = g("سجّل", "سجّلي") + " دقيقتين على الأقل من الكلام أولاً."
    const val TEST_KEPT = "عندك اليوم تسجيل أطول، وهو المحفوظ."
    val TEST_NOT_SAVED: String get() = "تعذّر حفظ التسجيل على الهاتف. " + g("أعد المحاولة.", "أعيدي المحاولة.")
    const val TEST_COUNTING = "لحظة، أعدّ كلماتك…"
    val TEST_OFFLINE: String get() = "لا يوجد اتصال. التسجيل محفوظ، " + g("أعد", "أعيدي") + " الإرسال لعدّ الكلمات."
    val TEST_NEED_GEMINI: String get() = "حُفظ التسجيل. " + g("أضف", "أضيفي") + " مفتاح Gemini من الإعدادات لعدّ الكلمات."
    const val EXAMINER_HINT = "ما المطلوب:"
    val WAIT_WORK: String get() = "لحظة، " + g("انتظر", "انتظري") + " حتى ينتهي العمل على تسجيلك."
    val WAIT_LEAVE: String get() = g("لحظة، انتظر وصول الردّ كي لا يضيع، ثم اخرج.", "لحظة، انتظري وصول الردّ كي لا يضيع، ثم اخرجي.")
    val TEST_UNCOUNTED: String get() = "لم تُعدّ كلمات اختبار اليوم بعد. " + g("أعد", "أعيدي") + " الإرسال لعدّها."
    const val TEST_NOT_READ = "تعذّرت قراءة تسجيل الاختبار من الهاتف."

    // The «تحدّث» tab
    val TALK_TAB_HINT: String get() =
        g("اختر موقفاً من ", "اختاري موقفاً من ") + w("عملك", "يومك") + g(" وتحدّث.", " وتحدّثي.") + " تُحسب الدقائق في محادثة اليوم."
    val TEST_CARD_HINT: String get() = "تسجيل واحد عن أسبوعك" + w(" في العمل", "")
    const val TALK_TAB_SUNDAY = "محادثة الأحد هي اختبار الأحد؛ المحادثات هنا تُحسب دقائق تدريب فقط."

    // Listening, review and the lexicon (artboard 5)
    val LISTEN_HINT: String get() = g("استمع، ثم اضغط مطوّلاً وردّد الجملة.", "استمعي، ثم اضغطي مطوّلاً وردّدي الجملة.")
    val SKIP: String get() = g("تخطّ", "تخطّي")
    const val NEXT = "التالي"
    const val SHADOW_COUNTED = "حُسب ترديدك."
    const val SHADOW_GOOD = "ترديد جيّد."
    val SHADOW_MISS: String get() = "لم أسمع أغلب كلمات الجملة، " + g("أعد المحاولة.", "أعيدي المحاولة.")
    val SAY_IN_FRENCH: String get() = g("قلها بالفرنسية:", "قوليها بالفرنسية:")
    val REVIEW_HINT: String get() = g("اضغط مطوّلاً وقلها، ثم أظهر الجواب.", "اضغطي مطوّلاً وقوليها، ثم أظهري الجواب.")
    val SHOW_ANSWER: String get() = g("أظهر الجواب", "أظهري الجواب")
    const val KNEW = "عرفتُها"
    const val DID_NOT_KNOW = "لم أعرفها"
    const val NOTHING_DUE = "لا شيء للمراجعة اليوم"
    const val NOTHING_HERE = "لا قوالب هنا بعد."
    const val NO_RESULTS = "لا نتيجة لهذا البحث."
    const val SEARCH = "بحث"
    val SEARCH_HINT: String get() = g("ابحث بالعربية أو بالفرنسية", "ابحثي بالعربية أو بالفرنسية")
    const val FROM_LESSONS = "من الدروس"
    const val FROM_TALKS = "من المحادثات"
    const val FROM_REPORTS = "من التقارير"
    const val SOURCE_LESSON = "درس"
    const val SOURCE_TALK = "محادثة"
    const val SOURCE_REPORT = "تقرير حادثة"
    const val SOURCE_TEST = "الاختبار"
    const val SOURCE_MEETING = "اجتماع"

    // Progress (artboard 6)
    const val LEVEL_EST = "المستوى التقديري"
    const val LEVEL_HINT = "تقدير يُحدَّث كل شهر بعد اختبار الحديث."
    /** The learner's own goal (R66): 30 minutes for the owner. */
    val DAILY_GOAL: String get() = "الهدف: " + minutes(Learner.profile.goalMin) + " يومياً"
    const val WPM = "كلمة في الدقيقة"
    const val PAUSES = "التوقّفات"
    const val MISSIONS = "المهمّات"
    const val BETTER = "أفضل"
    const val WORSE = "أسوأ"
    const val SAME = "بلا تغيّر"
    const val NO_COMPARISON = "لا مقارنة بعد"
    const val NONE_MISSED = "لم يفتك شيء"
    const val TEACHER_NOTE = "ملاحظة الأستاذ"
    const val NO_NOTE = "لا ملاحظة بعد. تصل بعد مراجعة مساء الأحد."
    const val TESTS_TITLE = "اختبارات الأحد"
    const val NO_TESTS = "لا اختبار بعد. اختبارك الأول يوم الأحد."
    const val NOT_COUNTED = "لم تُعدّ كلماته بعد"
    val PLAY: String get() = g("استمع", "استمعي")
    const val STOP_PLAY = "إيقاف"
    const val NOT_PLAYABLE = "تعذّرت قراءته"

    fun target(level: String): String = "الهدف: $level"

    /** «194 دقيقة هذا الأسبوع»، with the Arabic number agreement. */
    fun weekTotal(n: Int): String = (if (n == 0) "0 دقيقة" else minutes(n)) + " هذا الأسبوع"

    fun missed(n: Int): String = "فاتتك $n"

    fun perMinute(n: Int): String = "$n كلمة في الدقيقة"

    /** The two letters under a day's bar. */
    fun dayInitial(d: LocalDate): String = listOf("إث", "ثل", "أر", "خم", "جم", "سب", "أح")[d.dayOfWeek.value - 1]

    /** «3 / 12» */
    fun position(n: Int, of: Int): String = "\u2066$n / $of\u2069"

    fun shadowCount(n: Int, of: Int): String = g("ردّدتَ", "ردّدتِ") + " $n من $of"

    fun dueChip(n: Int): String = "للمراجعة اليوم · $n"

    fun startReview(n: Int): String = g("ابدأ", "ابدئي") + " المراجعة · $n"

    /** «86 قالباً», with the Arabic number agreement. */
    fun patterns(n: Int): String = when (n) {
        1 -> "قالب واحد"
        2 -> "قالبان"
        in 3..10 -> "$n قوالب"
        else -> "$n قالباً"
    }

    fun reviewDone(n: Int): String = "انتهت المراجعة: " + patterns(n)

    /** For the screen reader: how well a phrase is known, 0 when it is not in the review yet. */
    fun strength(bars: Int): String = when (bars) {
        1 -> "حفظ ضعيف"
        2 -> "حفظ متوسط"
        3 -> "حفظ قوي"
        else -> "لم تدخل المراجعة بعد"
    }

    /** «الضغط: متوسط» */
    fun pressure(level: Int): String = PRESSURE + when {
        level <= 1 -> PRESSURE_LOW
        level == 2 -> PRESSURE_MID
        else -> PRESSURE_HIGH
    }

    /** «6 د»: the minutes of the review. */
    fun minutesShort(n: Int): String = "$n د"

    /** «3 نقاط تتذكّرها», with the Arabic number agreement. */
    fun pointsTitle(n: Int): String = if (female) when (n) {
        1 -> "نقطة واحدة تتذكّرينها"
        2 -> "نقطتان تتذكّرينهما"
        in 3..10 -> "$n نقاط تتذكّرينها"
        else -> "$n نقطة تتذكّرينها"
    } else when (n) {
        1 -> "نقطة واحدة تتذكّرها"
        2 -> "نقطتان تتذكّرهما"
        in 3..10 -> "$n نقاط تتذكّرها"
        else -> "$n نقطة تتذكّرها"
    }

    /** «4 قوالب أُضيفت إلى المفردات», with the Arabic number agreement. */
    fun chunksAdded(n: Int): String = when (n) {
        1 -> "قالب واحد أُضيف إلى المفردات"
        2 -> "قالبان أُضيفا إلى المفردات"
        in 3..10 -> "$n قوالب أُضيفت إلى المفردات"
        else -> "$n قالباً أُضيف إلى المفردات"
    }

    /** «عدد الكلمات: 312» */
    fun wordsCount(n: Int): String = "عدد الكلمات بالفرنسية: $n"

    /** «أخذتَ 3 دروس من 30» */
    fun lessonsTaken(n: Int, of: Int): String = if (female) when (n) {
        0 -> "لم تأخذي درساً بعد"
        1 -> "أخذتِ درساً واحداً من $of"
        2 -> "أخذتِ درسين من $of"
        in 3..10 -> "أخذتِ $n دروس من $of"
        else -> "أخذتِ $n درساً من $of"
    } else when (n) {
        0 -> "لم تأخذ درساً بعد"
        1 -> "أخذتَ درساً واحداً من $of"
        2 -> "أخذتَ درسين من $of"
        in 3..10 -> "أخذتَ $n دروس من $of"
        else -> "أخذتَ $n درساً من $of"
    }

    /** «الدرس 1 من 20» */
    fun lessonOf(n: Int, of: Int): String = "الدرس $n من $of"

    /** How far Mon jour is: phrases heard and repeated, out of the three needed. */
    fun monJourCount(heard: Int, repeated: Int): String =
        g("سمعتَ $heard من 3 · ردّدتَ $repeated من 3", "سمعتِ $heard من 3 · ردّدتِ $repeated من 3")

    // Gemini errors
    val GEMINI_BAD_KEY: String get() = "مفتاح Gemini غير صالح. " + g("غيّره", "غيّريه") + " من الإعدادات."
    val GEMINI_NO_PERMISSION: String get() = "مفتاح Gemini مرفوض أو لا يملك الصلاحية. " + g("تحقّق", "تحقّقي") + " منه في الإعدادات."
    val GEMINI_QUOTA: String get() = "انتهت حصّة Gemini أو رصيدها. " + g("أعد", "أعيدي") + " المحاولة لاحقاً."
    val GEMINI_BUSY: String get() = "خدمة Gemini مشغولة الآن. " + g("أعد", "أعيدي") + " المحاولة لاحقاً."
    /** Followed by the HTTP status code. */
    const val GEMINI_ERROR = "تعذّر الطلب من Gemini، رمز الخطأ"
    const val GEMINI_NO_MODEL = "لم يُعثر على نموذج Gemini مناسب لهذا المفتاح."
    val GEMINI_NO_AUDIO: String get() = "لم يُرسل Gemini أي صوت. " + g("أعد المحاولة.", "أعيدي المحاولة.")

    // Claude errors
    val CLAUDE_NO_KEY: String get() = "لا يوجد مفتاح Claude. " + g("أضِفه", "أضيفيه") + " من الإعدادات."
    val CLAUDE_BAD_KEY: String get() = "مفتاح Claude غير صالح أو منتهي، " + g("غيّره", "غيّريه") + " من الإعدادات"
    /** 429: too many requests or no credit left; the API does not always tell which. */
    val CLAUDE_LIMIT: String get() = g(
        "طلبات كثيرة على مفتاح Claude أو نفد الرصيد. حاول بعد قليل، وإن تكرّر الخطأ فتحقّق من رصيد المفتاح.",
        "طلبات كثيرة على مفتاح Claude أو نفد الرصيد. حاولي بعد قليل، وإن تكرّر الخطأ فتحقّقي من رصيد المفتاح.",
    )
    val CLAUDE_NO_CREDIT: String get() = g(
        "نفد رصيد Claude. اشحن الرصيد في Claude Console ثم أعد المحاولة.",
        "نفد رصيد Claude. اشحني الرصيد في Claude Console ثم أعيدي المحاولة.",
    )
    val CLAUDE_BUSY: String get() = "خدمة Claude مشغولة الآن، " + g("حاول", "حاولي") + " بعد قليل"
    /** Followed by the HTTP status code. */
    const val CLAUDE_ERROR = "تعذّر الطلب من Claude، رمز الخطأ"
    val CLAUDE_BAD_ANSWER: String get() = "ردّ Claude غير مفهوم. " + g("أعد المحاولة.", "أعيدي المحاولة.")
    val CLAUDE_SLOW: String get() = "تأخّر جواب Claude كثيراً. " + g("أعد", "أعيدي") + " المحاولة بعد قليل."
    val CLAUDE_CUT: String get() = "انقطع ردّ Claude قبل أن يكتمل. " + g("أعد المحاولة.", "أعيدي المحاولة.")
    const val CLAUDE_REFUSED = "امتنع Claude عن الإجابة على هذا النص."

    // Reminders (artboard 7)
    const val CHANNEL = "تذكيرات Cap"
    val START_NOW: String get() = g("ابدأ الآن", "ابدئي الآن")
    const val MISSED_DAY = "يوم فائت"
    const val REMIND_MAKEUP = "التعويض إلزامي: لا درس جديد قبل تعويض جلسة الأمس."
    val REMIND_MORNING: String get() = w("درس اليوم وجُمل يومك في انتظارك.", "درس اليوم في انتظارك.")
    const val REMIND_NOON_TITLE = "وقت الاستماع"
    /** The learner's own listening minutes (R66): 7 for the owner. */
    val REMIND_NOON: String get() = "الاستماع والترديد: " + minutes(Learner.profile.minutesOf(StepKind.LISTEN)) + "."
    const val REMIND_EVENING_TITLE = "جلسة المساء لم تكتمل"
    /** The evening reminders also cover the listening missed at noon. */
    const val REMIND_LISTEN_TITLE = "الاستماع ما زال مفتوحاً"
    const val REMIND_LISTEN_TOO = "والاستماع والترديد ما زال مفتوحاً أيضاً."
    /** «تنهي» is written the same said to a man or to a woman. */
    const val REMIND_EVENING_STAYS = "يبقى هذا التذكير ظاهراً حتى تنهي الجلسة."
    const val REMIND_LAST_TITLE = "آخر تذكير اليوم"
    const val REMIND_LAST = "جلسة المساء ما زالت مفتوحة."
    /** R59: the morning after days away. */
    const val REMIND_WELCOME_TITLE = "أهلاً بعودتك"
    val REMIND_WELCOME: String get() = "لا تعويض ولا حساب لما فات. محادثة " + inWords(talkMin) + " تكفي " + g("لتعود.", "لتعودي.")
    /** R60: the evening of a light day whose conversation is not done. */
    val REMIND_LIGHT_TITLE: String get() = LIGHT_DAY + ": " + g("لم تتحدّث بعد", "لم تتحدّثي بعد")
    val REMIND_LIGHT: String get() = "محادثة " + inWords(talkMin) + " وينتهي يومك."

    // The widget (artboard 7)
    val NOT_TALKED: String get() = g("لم تتحدّث اليوم بعد", "لم تتحدّثي اليوم بعد")
    val STREAK_START: String get() = g("ابدأ سلسلتك اليوم", "ابدئي سلسلتك اليوم")
    /** Under the minutes of the ring, for the day's goal: «/ 30 د», «/ 10 د» on a light day (R60). */
    fun ringOf(target: Int): String = "/ $target د"

    fun streak(n: Int): String = "السلسلة: " + days(n)

    fun streakAtRisk(n: Int): String = "سلسلة " + days(n) + " في خطر"

    /** «30 / 30 دقيقة · أحسنت»; the isolate keeps the two numbers in order. */
    fun goalMet(n: Int, of: Int): String = position(n, of) + " دقيقة · " + g("أحسنت", "أحسنتِ")

    fun tomorrowAt(time: String): String = "موعدك غداً \u2066$time\u2069 مع درس اليوم."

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
