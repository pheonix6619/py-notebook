package com.pynb.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OtaVersionComparatorTest {

    @Test
    fun detectsHigherSemanticVersionsIncludingMultiDigitSegments() {
        assertTrue(OtaVersionComparator.isNewer("v1.1.0", "1.0.0"))
        assertTrue(OtaVersionComparator.isNewer("V1.2.0", "1.1.9"))
        assertTrue(OtaVersionComparator.isNewer("1.0.10", "1.0.2"))
        assertTrue(OtaVersionComparator.isNewer("2.0.0", "1.9.9"))
        assertTrue(OtaVersionComparator.isNewer("1.0.0", "1.0.0-beta"))
        assertFalse(OtaVersionComparator.isNewer("1.0.0-alpha", "1.0.0"))
        assertFalse(OtaVersionComparator.isNewer("v1.0.0", "1.0.0"))
        assertFalse(OtaVersionComparator.isNewer("0.9.9", "1.0.0"))
    }
}
