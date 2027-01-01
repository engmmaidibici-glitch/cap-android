package ci.aidibi.cap

/**
 * The strings of the family (R69–R71): setting up a phone by QR code or pasted code, and the family board. Formal
 * Arabic, worded so that it suits a man or a woman where it can.
 */
object TxtFamily {
    // Settings (R69)
    const val SEC_FAMILY = "العائلة"
    const val ADD_MEMBER = "إضافة فرد من العائلة"
    const val PICK_MEMBER = "لمن الهاتف الآخر؟"
    const val NEEDS_KEYS = "يلزم على هذا الهاتف أولاً مفتاح Claude ومفتاح Gemini ورمز GitHub: الرمز ينقلها إلى الهاتف الآخر."
    const val PASTE_TITLE = "لصق رمز الإعداد"
    const val PASTE_HINT = "إذا لم تفتح الكاميرا التطبيق: يُنسخ الرابط الذي قرأته ويُلصق هنا."
    const val PASTE_GO = "إعداد هذا الهاتف بالرمز"

    // The QR code on the owner's phone (R69)
    fun qrFor(label: String): String = "رمز إعداد هاتف «$label»"
    const val QR_HOW = "على الهاتف الآخر: تُفتح الكاميرا وتُوجَّه إلى الرمز، ثم يُفتح الرابط الذي يظهر."
    const val QR_WARNING = "هذا الرمز يحمل المفاتيح ورمز GitHub: لا لقطة شاشة له، ولا إرسال لأحد. يُمسح بكاميرا الهاتف الآخر فقط."
    /** «يُغلق تلقائياً بعد 1:59»; the isolate keeps the time in its order. */
    fun closesIn(sec: Int): String = "يُغلق تلقائياً بعد \u2066${sec / 60}:" + (sec % 60).toString().padStart(2, '0') + "\u2069"
    const val CLOSE = "إغلاق"

    // Setting up this phone (R69)
    const val SETUP_TITLE = "إعداد Cap على هذا الهاتف"
    const val SETUP_FOR = "لمن"
    const val NOT_IN_CODE = "غير موجود في الرمز"
    const val SETUP_NOTE = "ما في الرمز يحلّ محلّ ما على هذا الهاتف من مفاتيح."
    fun sameLearner(who: String): String = "هذا الهاتف مضبوط لـ«$who» أصلاً: تُحدَّث المفاتيح ورمز GitHub والمستودع، ويبقى التدريب كما هو."
    /** The owner's own phone, with his practice on it, is never turned into someone else's. */
    const val OWNER_PHONE = "هذا هاتف صاحب التطبيق وفيه تدريبه، فلا يُضبط لشخص آخر. لإعداد هاتف آخر امسح الرمز بكاميرا ذلك الهاتف."
    /** A code for the same learner that changes where the reports go, or the token. */
    const val REPO_CHANGES = "هذا الرمز يغيّر رمز GitHub أو المستودع الذي تذهب إليه التقارير. تأكّد أنه من هاتف صاحب التطبيق."
    const val CONFIRM = "تأكيد الإعداد"
    const val CODE_EXPIRED = "انتهت صلاحية هذا الرمز، فهو يصلح عشر دقائق فقط. يلزم رمز جديد من الهاتف الذي أنشأه."
    const val CODE_BROKEN = "هذا الرمز غير صالح أو ناقص. يلزم رمز جديد من الهاتف الذي أنشأه."
    const val HISTORY_TITLE = "في هذا الهاتف أيام تدريب محفوظة"
    fun historyNote(who: String): String = "يبقى سجلّ هذه الأيام على الهاتف، لكنّ التطبيق يصبح من الآن لـ«$who»، بمساره وتقاريره."
    const val CONTINUE = "متابعة"
    const val SETUP_DONE = "تمّ إعداد الهاتف"

    // The family board on the home screen (R71)
    const val BOARD = "العائلة"
    const val NOTHING_YET = "لم يصل شيء بعد"
    const val TALK_DONE = "محادثة اليوم: تمّت"
    const val TALK_NOT_YET = "محادثة اليوم: لم تتمّ بعد"
    fun streak(days: Int): String = "أيام متتالية: $days"
    fun weekMinutes(n: Int): String = "هذا الأسبوع: " + Txt.minutes(n)
}
