package com.tgspamshield.domain.messaging

import org.junit.Assert.assertEquals
import org.junit.Test

class MessagingModelsTest {

    @Test
    fun resolveTelegramDeliveryStatusReturnsSendingWhenPendingEvenIfOutboxAdvanced() {
        assertEquals(
            MessageDeliveryStatus.SENDING,
            resolveTelegramDeliveryStatus(
                isPending = true,
                messageId = 10L,
                lastReadOutboxMessageId = 0L,
            ),
        )
        assertEquals(
            MessageDeliveryStatus.SENDING,
            resolveTelegramDeliveryStatus(
                isPending = true,
                messageId = 10L,
                lastReadOutboxMessageId = 20L,
            ),
        )
    }

    @Test
    fun resolveTelegramDeliveryStatusReturnsReadWhenMessageIdUpToLastReadOutbox() {
        assertEquals(
            MessageDeliveryStatus.READ,
            resolveTelegramDeliveryStatus(
                isPending = false,
                messageId = 10L,
                lastReadOutboxMessageId = 10L,
            ),
        )
        assertEquals(
            MessageDeliveryStatus.READ,
            resolveTelegramDeliveryStatus(
                isPending = false,
                messageId = 9L,
                lastReadOutboxMessageId = 10L,
            ),
        )
    }

    @Test
    fun resolveTelegramDeliveryStatusReturnsSentWhenUnreadOrZeroOutbox() {
        assertEquals(
            MessageDeliveryStatus.SENT,
            resolveTelegramDeliveryStatus(
                isPending = false,
                messageId = 11L,
                lastReadOutboxMessageId = 10L,
            ),
        )
        assertEquals(
            MessageDeliveryStatus.SENT,
            resolveTelegramDeliveryStatus(
                isPending = false,
                messageId = 10L,
                lastReadOutboxMessageId = 0L,
            ),
        )
    }
}
