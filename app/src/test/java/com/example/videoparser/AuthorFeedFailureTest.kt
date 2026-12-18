package com.example.videoparser

import org.junit.Assert.*
import org.junit.Test

class AuthorFeedFailureTest {
    @Test fun distinguishesGatewayEmptyChallengeAndPaginationErrorsWithoutEchoingResponse() {
        assertTrue(authorFeedFailure(403, "secret").contains("HTTP 403"))
        assertTrue(authorFeedFailure(200, "").contains("空响应"))
        assertTrue(authorFeedFailure(200, "{\"status_code\":8,\"token\":\"secret\"}").contains("状态 8"))
        assertTrue(authorFeedFailure(200, "{\"status_code\":0}").contains("翻页信息"))
        assertFalse(authorFeedFailure(200, "secret").contains("secret"))
    }
}
