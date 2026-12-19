package com.callthread.app

import com.callthread.app.sync.LibPhoneNormalizer
import com.callthread.core.NumberKind
import com.callthread.core.Presentation
import org.junit.Assert.assertEquals
import org.junit.Test

/** JVM test of the libphonenumber-backed normaliser used on the phone. Fictional numbers only. */
class LibPhoneNormalizerTest {
    private val n = LibPhoneNormalizer(null)

    @Test fun indianMobileVariantsAgree() {
        val keys = listOf("+91 98200 00001", "09820000001", "9820000001", "919820000001", "0091 98200 00001").map { n.normalize(it).key }.toSet()
        assertEquals(setOf("+919820000001"), keys)
    }

    @Test fun landlineWithStdCode() = assertEquals("+912225801234", n.normalize("022-2580 1234").key)

    @Test fun localWithoutStdStaysAmbiguous() = assertEquals(NumberKind.LOCAL_AMBIGUOUS, n.normalize("25801234").kind)

    @Test fun areaCodeSettingApplies() = assertEquals("+912225801234", LibPhoneNormalizer("22").normalize("25801234").key)

    @Test fun privateIsNeverAPerson() = assertEquals(NumberKind.PRIVATE, n.normalize("9820000001", Presentation.RESTRICTED).kind)

    @Test fun international() = assertEquals("+14165550100", n.normalize("+1 416-555-0100").key)
}
