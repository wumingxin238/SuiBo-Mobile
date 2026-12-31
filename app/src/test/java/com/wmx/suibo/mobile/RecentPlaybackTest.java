package com.wmx.suibo.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Test;

public class RecentPlaybackTest {
    @Test
    public void newestStartsFirstAndStartingAgainMovesItToFrontWithoutDuplicate() {
        RecentPlayback history = RecentPlayback.empty()
                .record(11L, 1_000L)
                .record(22L, 2_000L)
                .record(11L, 3_000L);

        assertEquals(2, history.size());
        assertEquals(11L, history.entries().get(0).videoId);
        assertEquals(3_000L, history.lastPlayedAt(11L));
        assertEquals(22L, history.entries().get(1).videoId);
        assertEquals(0L, history.lastPlayedAt(99L));
    }

    @Test
    public void historyKeepsOnlyTheNewestHundredEntries() {
        RecentPlayback history = RecentPlayback.empty();
        for (long id = 1; id <= 105; id++) history = history.record(id, id * 100L);

        assertEquals(RecentPlayback.MAX_ENTRIES, history.size());
        assertEquals(105L, history.entries().get(0).videoId);
        assertEquals(6L, history.entries().get(history.size() - 1).videoId);
    }

    @Test
    public void removeDeletesOnlyTheRequestedRecord() {
        RecentPlayback history = RecentPlayback.empty()
                .record(11L, 1_000L).record(22L, 2_000L).record(33L, 3_000L);

        RecentPlayback after = history.remove(22L);
        assertEquals(2, after.size());
        assertEquals(33L, after.entries().get(0).videoId);
        assertEquals(11L, after.entries().get(1).videoId);
        assertEquals(0L, after.lastPlayedAt(22L));
        assertSame(after, after.remove(22L));
    }

    @Test
    public void serializationRoundTripPreservesOrderAndTimestamps() {
        RecentPlayback history = RecentPlayback.empty()
                .record(11L, 1_000L).record(22L, 2_000L).record(33L, 3_000L);
        RecentPlayback restored = RecentPlayback.parse(history.serialize());

        assertEquals(history.serialize(), restored.serialize());
        assertEquals(33L, restored.entries().get(0).videoId);
        assertEquals(3_000L, restored.lastPlayedAt(33L));
        assertEquals(RecentPlayback.empty().serialize(), RecentPlayback.parse(null).serialize());
    }

    @Test
    public void damagedRowsAreIgnoredAndDuplicateIdsUseNewestTimestamp() {
        RecentPlayback history = RecentPlayback.parse(
                "bad row\n22|500\n11|1000\n22|2000\n-1|3000\n33|-5\n11|abc\n44|1500");

        assertEquals(3, history.size());
        assertEquals(22L, history.entries().get(0).videoId);
        assertEquals(2_000L, history.lastPlayedAt(22L));
        assertEquals(44L, history.entries().get(1).videoId);
        assertEquals(11L, history.entries().get(2).videoId);
    }

    @Test
    public void playedAtLabelsAreReadableAndNonNegativeClockSkewIsSafe() {
        long now = 2_000_000_000_000L;
        assertEquals("刚刚", RecentPlayback.formatPlayedAt(now + 5_000L, now));
        assertEquals("刚刚", RecentPlayback.formatPlayedAt(now - 59_999L, now));
        assertEquals("3 分钟前", RecentPlayback.formatPlayedAt(now - 180_000L, now));
        assertEquals("2 小时前", RecentPlayback.formatPlayedAt(now - 7_200_000L, now));
        assertEquals("昨天", RecentPlayback.formatPlayedAt(now - 86_400_000L, now));
        assertEquals("3 天前", RecentPlayback.formatPlayedAt(now - 3 * 86_400_000L, now));
        assertEquals("", RecentPlayback.formatPlayedAt(0L, now));
    }
}
