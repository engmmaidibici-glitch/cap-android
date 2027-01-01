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
    /** R59: back after days away; followed by the next step when there is one. */
    const val WELCOME_BACK = "أهلاً بعودتك. لا تعويض اليوم: تابِع من حيث توقّفت."
    // R60: «يوم ورشة»
    const val LIGHT_DAY = "يوم ورشة"
    const val LIGHT_OFFER = "يوم مزدحم بالعمل؟ اجعله «يوم ورشة»: تكفي المحادثة وحدها اليوم (10 دقائق)."
    const val LIGHT_TAKE = "اجعله يوم ورشة"
    /** Followed by the next step when there is one. */
    const val LIGHT_ON = "يوم ورشة: تكفي المحادثة وحدها اليوم."
    const val LIGHT_DONE = "أنجزتَ المطلوب في يوم الورشة. ما بقي اختياري."
    const val LIGHT_CANCEL = "إلغاء يوم الورشة"
    const val LIGHT_USED_UP = "استعملتَ أيام الورشة المتاحة لهذا الأسبوع."
    /** The widget's title once the light day's conversation is done. */
    const val LIGHT_MET = "يوم ورشة · أحسنت"

    /** How many light days are left this week (1 or more). */
    fun lightLeft(n: Int): String = when (n) {
        1 -> "يبقى لك يوم ورشة واحد هذا الأسبوع."
        2 -> "يبقى لك يوما ورشة هذا الأسبوع."
        else -> "يبقى لك $n أيام ورشة هذا الأسبوع."
    }

    // R61: the teacher cannot see him
    const val SYNC_NO_TOKEN_HOME = "لا يصل تقريرك إلى الأستاذ: رمز GitHub غير مضبوط. اضغط هنا لضبطه."

    /** [n]: days since the last sync that worked (7 or more); null when none ever did. */
    fun syncStale(n: Int?): String =
        if (n == null) "لم تنجح أي مزامنة بعد، فلا يرى الأستاذ أسبوعك. اضغط هنا ثم «مزامنة الآن»."
        else "آخر مزامنة ناجحة قبل " + days(n) + "، فلا يرى الأستاذ أسبوعك. اضغط هنا ثم «مزامنة الآن»."
    const val SLOT_MORNING = "الصباح"
    const val SLOT_NOON = "الظهر"
    const val SLOT_EVENING = "المساء"
    const val SLOT_WORK = "خلال العمل"
    const val STEP_DONE = "تمّ"
    const val STEP_NOW = "الآن"
    /** A network step he moved past today (R51). */
    const val STEP_PASSED = "فاتت"
    const val PASS_STEP = "تابع بالخطوة التالية"
    const val START = "ابدأ"
    /** R63: a speaker that is speaking; a second touch stops it. */
    const val STOP = "إيقاف"
    /** R65: above what he said, his mistakes in red, and above the right form, what was missing in green. */
    const val DIFF_SAID = "قلتَ:"
    const val DIFF_RIGHT = "الصحيح:"
    const val MISSION_USED = "استعملتُها"
    const val LISTEN_PHRASE = "استمع إلى الجملة"
    const val SETTINGS = "الإعدادات"
    const val SOON = "قريباً"

    // Settings
    const val SEC_YOU = "عنك"
    const val SEC_KEYS = "المفاتيح"
    const val SEC_REMINDERS = "أوقات التذكير"
    const val SEC_LOOK = "المظهر"
    const val SEC_SYNC = "المزامنة"
    const val NAME = "الاسم"
    const val NAME_HINT = "اسمك كما تريده في الترحيب"
    const val CLAUDE_KEY = "مفتاح Claude"
    const val GEMINI_KEY = "مفتاح Gemini"
    const val GITHUB_TOKEN = "رمز GitHub"
    const val DATA_REPO = "مستودع البيانات"
    const val DATA_REPO_HINT = "بصيغة owner/name. اتركه فارغاً للمستودع الافتراضي."
    const val KEY_EXPIRY = "تاريخ انتهاء المفتاح"
    const val KEY_EXPIRY_PICK = "تاريخ الانتهاء الظاهر في Claude Console"
    const val NOT_SET = "غير مضبوط"
    const val PASTE_HINT = "الصق المفتاح هنا."
    const val REMOVE = "إزالة"
    const val REMOVE_NOTE = "ما يحتاج إليه يتوقّف حتى تضيفه من جديد."
    const val SAVE = "حفظ"
    const val CANCEL = "إلغاء"
    const val NO_DATE = "بلا تاريخ"
    const val REMIND_AT_MORNING = "تذكير الصباح"
    const val REMIND_AT_NOON = "تذكير الظهر"
    const val REMIND_AT_EVENING = "تذكير المساء"
    const val REMIND_AT_LAST = "التذكير الأخير"
    /** Shown only when the phone keeps exact alarms from the app (Android 12). */
    const val EXACT_ALARMS = "التنبيه في الدقيقة نفسها"
    const val EXACT_OFF = "غير مسموح، اضغط للسماح"
    const val LAST_ONLY_IF_OPEN = "التذكير الأخير لا يظهر إلا إذا لم تكتمل جلسة المساء أو الاستماع."
    const val DARK_MODE = "الوضع الداكن"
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
    const val GITHUB_NO_TOKEN = "أضِف رمز GitHub أولاً."
    const val GITHUB_BAD_TOKEN = "رمز GitHub غير صالح أو لا يملك صلاحية الكتابة في المستودع."
    const val GITHUB_ERROR = "تعذّر الطلب من GitHub، رمز الخطأ"
    const val GITHUB_BAD_ANSWER = "ردّ GitHub غير مفهوم."
    const val REPO_MISSING = "المستودع غير موجود"
    const val REPO_PUBLIC = "المستودع عام، والتقارير لا تُرفع إلا إلى مستودع خاص"
    const val TEACHER_BAD = "ملف الأستاذ teacher.json غير صالح."

    /** «إزالة مفتاح Claude؟» */
    fun removeAsk(name: String): String = "إزالة $name؟"

    /** The warning on «اليوم»: [days] left on the Claude key, below 0 once it has expired. */
    fun keyExpiry(days: Int): String = when {
        days < 0 -> "انتهت صلاحية مفتاح Claude. أنشئ مفتاحاً جديداً في Claude Console والصقه في الإعدادات."
        days == 0 -> "تنتهي صلاحية مفتاح Claude اليوم. أنشئ مفتاحاً جديداً في Claude Console."
        else -> "تنتهي صلاحية مفتاح Claude بعد " + days(days) + ". أنشئ مفتاحاً جديداً في Claude Console."
    }

    // What each step is, under its name on the card of the step to do now
    const val HINT_MAKEUP = "لا درس جديد قبل تعويض جلسة الأمس"
    const val HINT_LESSON = "قاعدة واحدة ومثالان من عملك"
    const val HINT_SENTENCES = "قل ما ينتظرك اليوم، وخذ جملاً بالفرنسية"
    const val HINT_LISTEN = "جمل من عملك على القواعد التي أخذتها"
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

    /** Under what was heard of a lesson try, until Claude's verdict. */
    const val TRY_KEPT = "حُسبت محاولتك."
    const val VERDICT_WAIT = "Claude يقيّم ما قلتَه…"
    const val VERDICT_OK = "صحيحة"
    const val VERDICT_OTHER = "صحيحة، لكنها مختلفة عن المطلوب"
    const val VERDICT_ERROR = "فيها خطأ"
    const val VERDICT_CHECK = "للتحقّق"
    const val VERDICT_CHECK_NOTE = "ربما سمعتُها خطأ. أحسمها في مراجعة الأحد."
    const val VERDICT_LATER = "لا تقييم الآن. محاولتك محفوظة، وسيراها الأستاذ في مراجعة الأحد."
    const val SHOULD_SAY = "قل:"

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
    const val TAP_A_WORD = "اضغط أي كلمة لتسمعها."
    const val TOUCH_A_WORD = "المس أي كلمة لترى معناها، واضغط عليها مطوّلاً لتضيفها إلى المفردات."
    const val THE_RULE = "القاعدة"
    const val OPEN_LESSON = "افتح الدرس"
    const val EXPLAINING = "Claude يفكّك الجملة…"
    const val CLOSE = "إغلاق"
    const val WORD_ADDED = "أُضيفت إلى المفردات"
    const val WORD_KNOWN = "موجودة في المفردات"
    const val WORD_WITH_SENTENCE = "احفظها مع جملتها"
    const val MY_LESSONS = "دروسي"
    const val MY_LESSONS_HINT = "افتح أي درس أخذتَه لتراجعه. المراجعة لا تغيّر مسار اليوم."
    const val SECTION_BASE = "الأساسيات"
    const val SECTION_WORK = "قوالب العمل"
    const val LESSON_TAKEN = "أخذتَه"
    const val LESSON_TODAY = "درس اليوم"
    const val LESSON_LATER = "لاحقاً"
    const val REVIEWING = "مراجعة، لا تُغيّر مسار اليوم"

    // A past day looked at again, and what it still misses
    const val DAY_NOTHING = "لا شيء محفوظ لهذا اليوم."
    const val BILAN_MISSING = "محادثتك محفوظة، ولم تصل حصيلتها."
    const val ASK_BILAN = "اطلب الحصيلة"
    const val BETTER_MISSING = "قصتك محفوظة، ولم تصل نسختها الأفضل."
    const val ASK_BETTER = "اطلب النسخة الأفضل"
    const val SHOW_LINES = "اعرض المحادثة"
    const val HIDE_LINES = "أخفِ المحادثة"
    const val YOUR_TRIES = "محاولاتك كما سمعتُها"
    const val NOT_JUDGED = "بلا تقييم بعد"
    const val PAST_DAYS = "أيامك السابقة"
    const val PAST_DAYS_HINT = "افتح أي يوم لتراجع محادثته وقصته ومحاولاتك."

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

    const val OPEN_AND_ASK = "افتح اليوم واطلبها"

    // «قبل النوم»
    const val NIGHT = "قبل النوم"
    const val NIGHT_HINT = "صوت هادئ يعيد عليك ما أخذتَه، مرّة بعد مرّة، والشاشة مطفأة. مراجعة فقط، ولا تُحسب من دقائق اليوم."
    const val NIGHT_CARD = "صوت هادئ يعيد عليك درس اليوم"
    const val NIGHT_WHAT = "ماذا تسمع؟"
    const val NIGHT_TODAY = "درس اليوم وجُمل يومك"
    const val NIGHT_ALL = "آخر خمسة دروس"
    const val NIGHT_HOW_LONG = "كم دقيقة؟"
    const val NIGHT_START = "ابدأ وأطفئ الشاشة"
    const val NIGHT_PREPARING = "أسجّل الصوت مرّة واحدة، ثم يبقى محفوظاً…"
    const val NIGHT_OLD = "تسمع الآن آخر مقطع محفوظ."
    const val NIGHT_NOTHING = "خذ درساً أولاً، ثم اسمعه هنا قبل النوم."
    const val NIGHT_NEED_GEMINI = "الصوت يحتاج مفتاح Gemini. أضِفه من الإعدادات."
    const val NIGHT_BUSY = "تطبيق آخر يستعمل الصوت الآن."
    const val NIGHT_FADES = "يخفت الصوت في الدقيقة الأخيرة، ثم يتوقّف وحده."
    const val TALK_OPEN = "لم تنتهِ هذه المحادثة بعد. أكملها من الشاشة الرئيسية."
    const val NO_WORD_MEANING = "لا معنى محفوظ لهذه الكلمة وحدها."
    const val CHIPS_HINT = "المس الجملة لتسمعها، واضغط عليها مطوّلاً لتعرف: لماذا هكذا؟"
    const val NIGHT_PHONES = "إذا نزعتَ السمّاعة يتوقّف الصوت."

    fun nightFor(minutes: Int): String = "يتوقّف وحده بعد " + minutes(minutes)

    fun nightLeft(minutes: Int): String = if (minutes <= 1) "يتوقّف خلال دقيقة" else "يتوقّف بعد " + minutes(minutes)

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
    /** R51: when Claude cannot prepare the phrases, today's lesson gives them. */
    const val USE_LESSON_PHRASES = "استعمل جمل درس اليوم"
    const val LESSON_PHRASES = "جمل من درس اليوم"

    // Conversation (artboard 3)
    const val PRESSURE = "الضغط: "
    const val PRESSURE_LOW = "هادئ"
    const val PRESSURE_MID = "متوسط"
    const val PRESSURE_HIGH = "مرتفع"
    const val TRANSLATION = "الترجمة"
    const val UNCLEAR_WORD = "كلمة تحتاج انتباهاً:"
    const val SAY_IN_ARABIC = "قُلها بالعربية"
    const val END = "إنهاء"
    const val SOS_HINT = "اضغط مطوّلاً وقل بالعربية ما تريد قوله."
    const val SAY_THIS = "قل:"
    const val SOS_REPEAT = "ردّدها الآن بالفرنسية: اضغط مطوّلاً وتحدّث."
    const val REPLYING = "لحظة، يحضّر الطرف الآخر ردّه…"
    const val SOS_WORKING = "لحظة، أحضّر لك الجملة بالفرنسية…"
    const val BILAN_WORKING = "Claude يكتب حصيلة الجلسة…"
    const val WAIT_TURN = "لحظة، انتظر انتهاء الردّ ثم تحدّث."
    const val RETRY = "إعادة المحاولة"
    const val OFFLINE_KEPT = "لا يوجد اتصال. ما قلتَه محفوظ، أعد المحاولة حين يعود الاتصال."
    const val TALK_DONE = "أنجزتَ محادثة اليوم. تابِع إن شئت."
    const val MAKEUP_DONE = "أنجزتَ التعويض. تابِع إن شئت."
    const val NEED_GEMINI = "المحادثة تحتاج مفتاح Gemini ليسمعك التطبيق. أضِفه من الإعدادات."
    const val LAST_TIME = "تذكّر تصحيحات المرة الماضية"
    /** R54: «إنهاء» or «رجوع» before the day's conversation is done. */
    const val END_TALK_ASK = "إنهاء المحادثة؟ لم تكتمل بعد"
    const val KEEP_TALKING = "تابِع المحادثة"

    // Review after the conversation (artboard 4)
    const val BILAN_TITLE = "حصيلة الجلسة"
    const val SPOKE = "تحدّثت"
    const val SENTENCES = "جملة"
    const val NO_ERROR = "بلا خطأ"
    const val YOU_SAID = "قلتَ:"
    const val LISTEN_BETTER = "استمع إلى الجملة الصحيحة"
    const val NO_POINTS = "لا تصحيح مؤكَّد في هذه الجلسة."
    const val REDO_TOMORROW = "أعِدها غداً مع التصحيحات"

    // The evening story and Sunday's test
    const val RACONTE_PROMPT = "احكِ يومك بالفرنسية: ماذا فعلتَ اليوم في العمل؟"
    const val RACONTE_HINT = "تكلّم دقيقتين تقريباً، ولا تتوقّف لتصحّح نفسك. اضغط «ابدأ التسجيل»، ثم «إنهاء التسجيل» حين تنتهي."
    const val START_REC = "ابدأ التسجيل"
    const val TAP_TO_START = "اضغط «ابدأ التسجيل» وتحدّث."
    const val STOP_REC = "إنهاء التسجيل"
    const val RECORDING_LONG = "أسمعك… اضغط «إنهاء التسجيل» حين تنتهي."
    const val RACONTE_SHORT = "سُجّلت قصتك. احكِ دقيقة على الأقل ليُحسب التمرين."
    const val RACONTE_DONE = "أنجزتَ «احكِ يومك»."
    const val RACONTE_GOAL = "سجّل دقيقة على الأقل من قصة يومك أولاً."
    const val RACONTE_NEED_GEMINI = "حُسب تسجيلك. أضف مفتاح Gemini من الإعدادات لتحصل على النسخة الأفضل."
    const val BETTER_WORKING = "Claude يكتب النسخة الأفضل…"
    const val BETTER_VERSION = "النسخة الأفضل"
    const val BETTER_TOMORROW = "ستسمعها صباح الغد في «جُمل يومك»."
    /** R58: the story was heard, but Claude's better version never came. */
    const val BETTER_PENDING = "قصتك محفوظة، ولم تصل نسختها الأفضل بعد. أعد المحاولة."
    const val TEST_TITLE = "اختبار الأحد"
    const val TEST_HINT = "تكلّم بحرّية ثلاث دقائق تقريباً. اضغط «ابدأ التسجيل»، ثم «إنهاء التسجيل» حين تنتهي."
    const val TEST_SHORT = "حُفظ التسجيل. تكلّم دقيقتين على الأقل ليُحسب الاختبار."
    const val TEST_DONE = "أنجزتَ اختبار الأحد."
    const val TEST_GOAL = "سجّل دقيقتين على الأقل من الكلام أولاً."
    const val TEST_KEPT = "عندك اليوم تسجيل أطول، وهو المحفوظ."
    const val TEST_NOT_SAVED = "تعذّر حفظ التسجيل على الهاتف. أعد المحاولة."
    const val TEST_COUNTING = "لحظة، أعدّ كلماتك…"
    const val TEST_OFFLINE = "لا يوجد اتصال. التسجيل محفوظ، أعد الإرسال لعدّ الكلمات."
    const val TEST_NEED_GEMINI = "حُفظ التسجيل. أضف مفتاح Gemini من الإعدادات لعدّ الكلمات."
    const val EXAMINER_HINT = "ما المطلوب:"
    const val WAIT_WORK = "لحظة، انتظر حتى ينتهي العمل على تسجيلك."
    const val WAIT_LEAVE = "لحظة، انتظر وصول الردّ كي لا يضيع، ثم اخرج."
    const val TEST_UNCOUNTED = "لم تُعدّ كلمات اختبار اليوم بعد. أعد الإرسال لعدّها."
    const val TEST_NOT_READ = "تعذّرت قراءة تسجيل الاختبار من الهاتف."

    // The «تحدّث» tab
    const val TALK_TAB_HINT = "اختر موقفاً من عملك وتحدّث. تُحسب الدقائق في محادثة اليوم."
    const val TEST_CARD_HINT = "تسجيل واحد عن أسبوعك في العمل"
    const val TALK_TAB_SUNDAY = "محادثة الأحد هي اختبار الأحد؛ المحادثات هنا تُحسب دقائق تدريب فقط."

    // Listening, review and the lexicon (artboard 5)
    const val LISTEN_HINT = "استمع، ثم اضغط مطوّلاً وردّد الجملة."
    const val SKIP = "تخطّ"
    const val NEXT = "التالي"
    const val SHADOW_COUNTED = "حُسب ترديدك."
    const val SHADOW_GOOD = "ترديد جيّد."
    const val SHADOW_MISS = "لم أسمع أغلب كلمات الجملة، أعد المحاولة."
    const val SAY_IN_FRENCH = "قلها بالفرنسية:"
    const val REVIEW_HINT = "اضغط مطوّلاً وقلها، ثم أظهر الجواب."
    const val SHOW_ANSWER = "أظهر الجواب"
    const val KNEW = "عرفتُها"
    const val DID_NOT_KNOW = "لم أعرفها"
    const val NOTHING_DUE = "لا شيء للمراجعة اليوم"
    const val NOTHING_HERE = "لا قوالب هنا بعد."
    const val NO_RESULTS = "لا نتيجة لهذا البحث."
    const val SEARCH = "بحث"
    const val SEARCH_HINT = "ابحث بالعربية أو بالفرنسية"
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
    const val DAILY_GOAL = "الهدف: 30 دقيقة يومياً"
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
    const val PLAY = "استمع"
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

    fun shadowCount(n: Int, of: Int): String = "ردّدتَ $n من $of"

    fun dueChip(n: Int): String = "للمراجعة اليوم · $n"

    fun startReview(n: Int): String = "ابدأ المراجعة · $n"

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
    fun pointsTitle(n: Int): String = when (n) {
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
    fun lessonsTaken(n: Int, of: Int): String = when (n) {
        0 -> "لم تأخذ درساً بعد"
        1 -> "أخذتَ درساً واحداً من $of"
        2 -> "أخذتَ درسين من $of"
        in 3..10 -> "أخذتَ $n دروس من $of"
        else -> "أخذتَ $n درساً من $of"
    }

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
    const val CLAUDE_SLOW = "تأخّر جواب Claude كثيراً. أعد المحاولة بعد قليل."
    const val CLAUDE_CUT = "انقطع ردّ Claude قبل أن يكتمل. أعد المحاولة."
    const val CLAUDE_REFUSED = "امتنع Claude عن الإجابة على هذا النص."

    // Reminders (artboard 7)
    const val CHANNEL = "تذكيرات Cap"
    const val START_NOW = "ابدأ الآن"
    const val MISSED_DAY = "يوم فائت"
    const val REMIND_MAKEUP = "التعويض إلزامي: لا درس جديد قبل تعويض جلسة الأمس."
    const val REMIND_MORNING = "درس اليوم وجُمل يومك في انتظارك."
    const val REMIND_NOON_TITLE = "وقت الاستماع"
    const val REMIND_NOON = "الاستماع والترديد: 7 دقائق."
    const val REMIND_EVENING_TITLE = "جلسة المساء لم تكتمل"
    /** The evening reminders also cover the listening missed at noon. */
    const val REMIND_LISTEN_TITLE = "الاستماع ما زال مفتوحاً"
    const val REMIND_LISTEN_TOO = "والاستماع والترديد ما زال مفتوحاً أيضاً."
    const val REMIND_EVENING_STAYS = "يبقى هذا التذكير ظاهراً حتى تنهي الجلسة."
    const val REMIND_LAST_TITLE = "آخر تذكير اليوم"
    const val REMIND_LAST = "جلسة المساء ما زالت مفتوحة."
    /** R59: the morning after days away. */
    const val REMIND_WELCOME_TITLE = "أهلاً بعودتك"
    const val REMIND_WELCOME = "لا تعويض ولا حساب لما فات. محادثة عشر دقائق تكفي لتعود."
    /** R60: the evening of a light day whose conversation is not done. */
    const val REMIND_LIGHT_TITLE = "يوم ورشة: لم تتحدّث بعد"
    const val REMIND_LIGHT = "محادثة عشر دقائق وينتهي يومك."

    // The widget (artboard 7)
    const val NOT_TALKED = "لم تتحدّث اليوم بعد"
    const val STREAK_START = "ابدأ سلسلتك اليوم"
    /** Under the minutes of the ring, for the day's goal: «/ 30 د», «/ 10 د» on a light day (R60). */
    fun ringOf(target: Int): String = "/ $target د"

    fun streak(n: Int): String = "السلسلة: " + days(n)

    fun streakAtRisk(n: Int): String = "سلسلة " + days(n) + " في خطر"

    /** «30 / 30 دقيقة · أحسنت»; the isolate keeps the two numbers in order. */
    fun goalMet(n: Int, of: Int): String = position(n, of) + " دقيقة · أحسنت"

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
