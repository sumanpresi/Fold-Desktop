package com.folddesk.os

import com.folddesk.os.support.BugReportChat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BugReportChatTest {
    @Test fun acceptsClaudeChatLinks() {
        assertEquals("https://claude.ai/chat/abc-123", BugReportChat.normalize("https://claude.ai/chat/abc-123"))
        assertEquals("https://claude.ai/chat/abc", BugReportChat.normalize("  claude.ai/chat/abc  "))
        assertEquals("https://claude.ai/chat/abc", BugReportChat.normalize("http://Claude.AI/chat/abc#end"))
        assertEquals("https://claude.ai/project/p1?x=1", BugReportChat.normalize("https://claude.ai/project/p1?x=1"))
        assertEquals("https://claude.com/chat/abc", BugReportChat.normalize("https://claude.com/chat/abc"))
    }

    @Test fun rejectsAnythingElse() {
        assertNull(BugReportChat.normalize(null))
        assertNull(BugReportChat.normalize(""))
        assertNull(BugReportChat.normalize("https://claude.ai"))
        assertNull(BugReportChat.normalize("https://claude.ai/"))
        assertNull(BugReportChat.normalize("https://evil.com/claude.ai/chat/abc"))
        assertNull(BugReportChat.normalize("https://claude.ai.evil.com/chat/abc"))
        assertNull(BugReportChat.normalize("https://user@claude.ai/chat/abc"))
        assertNull(BugReportChat.normalize("https://claude.ai:8443/chat/abc"))
        assertNull(BugReportChat.normalize("javascript://claude.ai/chat/abc"))
        assertNull(BugReportChat.normalize("intent://claude.ai/chat#Intent;end"))
        assertNull(BugReportChat.normalize("https://claude.ai/chat/a b"))
        assertNull(BugReportChat.normalize("https://claude.ai/" + "a".repeat(2100)))
    }

    @Test fun afterSendMessageCountsPictures() {
        assertTrue(BugReportChat.afterSendMessage(0, 0).startsWith("Report copied."))
        assertTrue("the picture" in BugReportChat.afterSendMessage(1, 1))
        assertTrue("3 pictures" in BugReportChat.afterSendMessage(3, 3))
        assertTrue("couldn't be saved" in BugReportChat.afterSendMessage(1, 2))
    }
}
