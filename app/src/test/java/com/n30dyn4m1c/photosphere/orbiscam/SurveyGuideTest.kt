package com.n30dyn4m1c.photosphere.orbiscam

import org.junit.Assert.*
import org.junit.Test

class SurveyGuideTest {
    @Test fun warningDependsOnBothExposureAndRotation() {
        assertNull(motionHint(0.0, 33000000))
        assertNull(motionHint(0.2, 2000000))
        assertNotNull(motionHint(0.2, 33000000))
        assertNotNull(motionHint(1.0, 0))
    }
}
