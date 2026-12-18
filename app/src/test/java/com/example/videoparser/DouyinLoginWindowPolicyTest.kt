package com.example.videoparser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DouyinLoginWindowPolicyTest {
    @Test
    fun loginPopupRequiresARealGestureFromAnOfficialHost() {
        assertTrue(shouldCreateDouyinLoginPopup(true, "www.douyin.com"))
        assertTrue(shouldCreateDouyinLoginPopup(true, "passport.douyin.com"))
        assertTrue(shouldCreateDouyinLoginPopup(true, "www.iesdouyin.com"))

        assertFalse(shouldCreateDouyinLoginPopup(false, "www.douyin.com"))
        assertFalse(shouldCreateDouyinLoginPopup(true, "douyin.com.attacker.example"))
        assertFalse(shouldCreateDouyinLoginPopup(true, "attacker.example"))
        assertFalse(shouldCreateDouyinLoginPopup(true, null))
    }
}
