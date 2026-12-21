package ci.aidibi.cap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TxtTest {
    private val arabic = Regex("[\\u0600-\\u06FF]")
    @Test fun everyUiStringIsArabic() {
        Txt::class.java.declaredFields.filter { it.type == String::class.java }.forEach {
            it.isAccessible = true
            assertTrue("${it.name} must be Arabic", arabic.containsMatchIn(it.get(null) as String))
        }
    }
    @Test fun minutesLeftReadsNaturally() {
        assertEquals("تبقّى 22 دقيقة", Txt.minutesLeft(22))
        assertEquals("تبقّى دقيقتان", Txt.minutesLeft(2))
        assertEquals("أنجزتَ هدف اليوم", Txt.minutesLeft(0))
    }
}
