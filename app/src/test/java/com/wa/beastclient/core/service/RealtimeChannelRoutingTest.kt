package com.wa.beastclient.core.service

import org.junit.Assert.assertEquals
import org.junit.Test

class RealtimeChannelRoutingTest {

    @Test
    fun heavySyncEventsRouteToBoundedBulkLane() {
        assertEquals(RealtimeEventRoute.BULK, resolveEventChannelRoute("LID_PN_MAPPINGS"))
        assertEquals(RealtimeEventRoute.BULK, resolveEventChannelRoute("HISTORY_SYNC_BATCH"))
        assertEquals(RealtimeEventRoute.BULK, resolveEventChannelRoute("CONTACTS_SYNC_BATCH"))
        assertEquals(RealtimeEventRoute.BULK, resolveEventChannelRoute("GROUPS_SYNC_BATCH"))
        assertEquals(RealtimeEventRoute.BULK, resolveEventChannelRoute("NEWSLETTERS_SYNC_BATCH"))
        assertEquals(RealtimeEventRoute.BULK, resolveEventChannelRoute("MEMBER_LABELS_SYNC"))
        assertEquals(RealtimeEventRoute.BULK, resolveEventChannelRoute("USERNAMES_UPDATE"))
    }

    @Test
    fun liveMessagesReceiptsAndLifecycleRouteToCriticalLane() {
        assertEquals(RealtimeEventRoute.CRITICAL, resolveEventChannelRoute("CONNECTION_STATE"))
        assertEquals(RealtimeEventRoute.CRITICAL, resolveEventChannelRoute("ENGINE_READY"))
        assertEquals(RealtimeEventRoute.CRITICAL, resolveEventChannelRoute("QR"))
        assertEquals(RealtimeEventRoute.CRITICAL, resolveEventChannelRoute("PAIR_CODE"))
        assertEquals(RealtimeEventRoute.CRITICAL, resolveEventChannelRoute("MESSAGE_UPSERT"))
        assertEquals(RealtimeEventRoute.CRITICAL, resolveEventChannelRoute("STATUS_UPSERT"))
        assertEquals(RealtimeEventRoute.CRITICAL, resolveEventChannelRoute("RECEIPT"))
        assertEquals(RealtimeEventRoute.CRITICAL, resolveEventChannelRoute("MESSAGE_EDIT"))
        assertEquals(RealtimeEventRoute.CRITICAL, resolveEventChannelRoute("MESSAGE_REVOKE"))
        assertEquals(RealtimeEventRoute.CRITICAL, resolveEventChannelRoute("MESSAGE_REACTION"))
        assertEquals(RealtimeEventRoute.CRITICAL, resolveEventChannelRoute("POLL_VOTE"))
    }

    @Test
    fun callEventsStayOnDedicatedCallLaneAndUpdatesRouteToNormalLane() {
        assertEquals(RealtimeEventRoute.CALL, resolveEventChannelRoute("CALL_INCOMING"))
        assertEquals(RealtimeEventRoute.CALL, resolveEventChannelRoute("CALL_STATE_UPDATE"))
        assertEquals(RealtimeEventRoute.CALL, resolveEventChannelRoute("CALL_VIDEO_STATE"))
        assertEquals(RealtimeEventRoute.CALL, resolveEventChannelRoute("CALL_TERMINATED"))
        assertEquals(RealtimeEventRoute.CALL, resolveEventChannelRoute("CALL_NETWORK"))

        assertEquals(RealtimeEventRoute.NORMAL, resolveEventChannelRoute("MEDIA_DOWNLOADED"))
        assertEquals(RealtimeEventRoute.NORMAL, resolveEventChannelRoute("MEDIA_DOWNLOAD_STATUS"))
        assertEquals(RealtimeEventRoute.NORMAL, resolveEventChannelRoute("CHAT_META_UPDATE"))
        assertEquals(RealtimeEventRoute.NORMAL, resolveEventChannelRoute("PROFILE_UPDATE"))
        assertEquals(RealtimeEventRoute.NORMAL, resolveEventChannelRoute("CHAT_PRESENCE"))
        assertEquals(RealtimeEventRoute.NORMAL, resolveEventChannelRoute("PRESENCE"))
        assertEquals(RealtimeEventRoute.NORMAL, resolveEventChannelRoute("MEMBER_LABEL_UPDATE"))
        assertEquals(RealtimeEventRoute.NORMAL, resolveEventChannelRoute("FUTURE_UNKNOWN_EVENT"))
    }
}
