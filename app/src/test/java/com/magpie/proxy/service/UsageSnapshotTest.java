package com.magpie.proxy.service;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class UsageSnapshotTest {

    @Test
    public void parsesTodayAndMostRecentCall() throws Exception {
        String usage = "{\"calls\":650,\"errors\":4,\"input\":2800000,\"output\":700000,"
                + "\"cache_read\":100000,\"cache_write\":20000}";
        String providers = "{\"gateway\":{\"calls\":[{"
                + "\"agent\":\"Codex\",\"model\":\"group/auto-deepseek-v4-1-flash\","
                + "\"provider\":\"workbuddy-ai\",\"status\":200,"
                + "\"ms\":3820,\"ttft\":740,\"time\":\"2026-10-22T10:04:37+08:00\","
                + "\"usage\":{\"input\":120000,\"output\":21800,"
                + "\"cache_read\":100,\"cache_write\":0}}],"
                + "\"groups\":[{\"id\":\"auto/deepseek-v4.1-flash\","
                + "\"name\":\"Deepseek-V4.1-Flash\"}],\"models\":32}}";

        UsageSnapshot snapshot = UsageSnapshot.parse(usage, providers);

        assertEquals(650, snapshot.calls);
        assertEquals(4, snapshot.errors);
        assertEquals(3_620_000L, snapshot.tokens);
        assertEquals("3.6M", snapshot.compactTokens());
        assertEquals(32, snapshot.modelCount);
        assertEquals("Codex", snapshot.lastAgent);
        assertEquals("group/auto-deepseek-v4-1-flash", snapshot.lastModel);
        assertEquals("Deepseek-V4.1-Flash", snapshot.lastModelLabel);
        assertEquals("workbuddy-ai", snapshot.lastProvider);
        assertEquals(740L, snapshot.lastTtftMillis);
        assertEquals(141_900L, snapshot.lastTokens);
        assertEquals("141.9K", snapshot.compactCallTokens());
        assertEquals(
                "10:04:37",
                snapshot.compactTime(java.util.TimeZone.getTimeZone("Asia/Shanghai")));
        assertEquals("3.8s", snapshot.compactMillis());
        assertTrue(snapshot.hasRecentCall());
        assertFalse(snapshot.lastFailed());
    }

    @Test
    public void handlesEmptyOrFailedRecord() throws Exception {
        UsageSnapshot empty = UsageSnapshot.parse(
                "{\"calls\":0,\"errors\":0,\"input\":0,\"output\":0}",
                "{\"gateway\":{\"calls\":[]}}");
        assertFalse(empty.hasRecentCall());
        assertEquals("0", empty.compactTokens());
        assertEquals(0, empty.modelCount);

        UsageSnapshot failed = UsageSnapshot.parse(
                "{\"calls\":1,\"errors\":1,\"input\":10,\"output\":0}",
                "{\"gateway\":{\"calls\":[{\"agent\":\"Claude\","
                        + "\"model\":\"m\",\"status\":429,\"ms\":950,\"error\":\"rate limit\"}]}}");
        assertTrue(failed.lastFailed());
        assertEquals("950ms", failed.compactMillis());
        assertEquals("m", failed.lastModelLabel);
        assertEquals("0", failed.compactCallTokens());
    }

    @Test
    public void acceptsLegacyTtftFieldAndCountsPerCallUsage() throws Exception {
        UsageSnapshot snapshot = UsageSnapshot.parse(
                "{\"calls\":1,\"errors\":0,\"input\":2,\"output\":3}",
                "{\"gateway\":{\"models\":1,\"calls\":[{\"agent\":\"Codex\","
                        + "\"model\":\"provider/model\",\"status\":200,\"ms\":1200,"
                        + "\"ttft_ms\":250,\"usage\":{\"input\":20,\"output\":5}}]}}");

        assertEquals(250L, snapshot.lastTtftMillis);
        assertEquals(25L, snapshot.lastTokens);
        assertEquals("25", snapshot.compactCallTokens());
        assertEquals("provider/model", snapshot.lastModelLabel);
    }
}
