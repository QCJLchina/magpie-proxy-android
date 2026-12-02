package com.magpie.proxy.service;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * A small, notification-sized view of Magpie's own usage and call records.
 * Parsing stays here so it can be covered by JVM tests without Android.
 */
public final class UsageSnapshot {

    public final int calls;
    public final int errors;
    public final long tokens;
    public final int modelCount;
    public final String lastAgent;
    public final String lastModel;
    public final String lastModelLabel;
    public final String lastProvider;
    public final int lastStatus;
    public final long lastMillis;
    public final long lastTtftMillis;
    public final long lastTokens;
    public final String lastTime;
    public final String lastError;

    private UsageSnapshot(
            int calls,
            int errors,
            long tokens,
            int modelCount,
            String lastAgent,
            String lastModel,
            String lastModelLabel,
            String lastProvider,
            int lastStatus,
            long lastMillis,
            long lastTtftMillis,
            long lastTokens,
            String lastTime,
            String lastError) {
        this.calls = calls;
        this.errors = errors;
        this.tokens = tokens;
        this.modelCount = modelCount;
        this.lastAgent = lastAgent;
        this.lastModel = lastModel;
        this.lastModelLabel = lastModelLabel;
        this.lastProvider = lastProvider;
        this.lastStatus = lastStatus;
        this.lastMillis = lastMillis;
        this.lastTtftMillis = lastTtftMillis;
        this.lastTokens = lastTokens;
        this.lastTime = lastTime;
        this.lastError = lastError;
    }

    public static UsageSnapshot empty() {
        return new UsageSnapshot(0, 0, 0, 0, "", "", "", "", 0, 0, 0, 0, "", "");
    }

    /**
     * @param usageBody the body of /api/usage?period=today
     * @param providersBody the body of /api/providers, or null when unavailable
     */
    public static UsageSnapshot parse(String usageBody, String providersBody) throws Exception {
        JSONObject usage = new JSONObject(usageBody);
        int calls = usage.optInt("calls", 0);
        int errors = usage.optInt("errors", 0);
        long tokens = (long) usage.optDouble("input", 0)
                + (long) usage.optDouble("output", 0)
                + (long) usage.optDouble("cache_read", 0)
                + (long) usage.optDouble("cache_write", 0);

        int modelCount = 0;
        String agent = "";
        String model = "";
        String modelLabel = "";
        String provider = "";
        int status = 0;
        long millis = 0;
        long ttft = 0;
        long callTokens = 0;
        String time = "";
        String error = "";

        if (providersBody != null && !providersBody.isEmpty()) {
            JSONObject providers = new JSONObject(providersBody);
            JSONObject gateway = providers.optJSONObject("gateway");
            if (gateway != null) {
                modelCount = gateway.optInt("models", 0);
            }
            JSONArray recent = gateway != null ? gateway.optJSONArray("calls") : null;
            if (recent != null && recent.length() > 0) {
                JSONObject call = recent.getJSONObject(0);
                agent = call.optString("agent", "");
                model = call.optString("model", "");
                JSONArray groups = gateway != null ? gateway.optJSONArray("groups") : null;
                modelLabel = readableModel(model, groups);
                provider = call.optString("provider", "");
                status = call.optInt("status", 0);
                millis = call.optLong("ms", 0);
                ttft = call.optLong("ttft", call.optLong("ttft_ms", 0));
                JSONObject callUsage = call.optJSONObject("usage");
                if (callUsage != null) {
                    callTokens = (long) callUsage.optDouble("input", 0)
                            + (long) callUsage.optDouble("output", 0)
                            + (long) callUsage.optDouble("cache_read", 0)
                            + (long) callUsage.optDouble("cache_write", 0);
                }
                time = call.optString("time", "");
                error = call.optString("error", call.optString("err", ""));
            }
        }

        return new UsageSnapshot(
                calls, errors, tokens, modelCount,
                agent, model, modelLabel, provider,
                status, millis, ttft, callTokens, time, error);
    }

    public boolean hasRecentCall() {
        return !lastModel.isEmpty() || !lastAgent.isEmpty();
    }

    public boolean lastFailed() {
        return (lastStatus >= 400 && lastStatus != 0) || !lastError.isEmpty();
    }

    public String compactTokens() {
        return compactTokens(tokens);
    }

    public String compactCallTokens() {
        return compactTokens(lastTokens);
    }

    private static String compactTokens(long value) {
        if (value >= 1_000_000) {
            return String.format(java.util.Locale.US, "%.1fM", value / 1_000_000.0);
        }
        if (value >= 1_000) {
            return String.format(java.util.Locale.US, "%.1fK", value / 1_000.0);
        }
        return Long.toString(value);
    }

    public String compactMillis() {
        if (lastMillis <= 0) return "";
        if (lastMillis >= 1000) {
            return String.format(java.util.Locale.US, "%.1fs", lastMillis / 1000.0);
        }
        return lastMillis + "ms";
    }

    public String compactTtft() {
        if (lastTtftMillis <= 0) return "";
        if (lastTtftMillis >= 1000) {
            return String.format(
                    java.util.Locale.US,
                    "%.1fs",
                    lastTtftMillis / 1000.0);
        }
        return lastTtftMillis + "ms";
    }

    public String compactTime(java.util.TimeZone timeZone) {
        int marker = lastTime.indexOf('T');
        if (marker < 0 || lastTime.length() < marker + 9) return "";
        try {
            java.time.OffsetDateTime parsed =
                    java.time.OffsetDateTime.parse(lastTime);
            java.time.format.DateTimeFormatter formatter =
                    java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")
                            .withZone(timeZone.toZoneId());
            return formatter.format(parsed);
        } catch (Exception ignored) {
            return lastTime.substring(marker + 1, marker + 9);
        }
    }

    private static String readableModel(String model, JSONArray groups) {
        if (model == null || model.isEmpty() || groups == null) return model;
        String wanted = modelKey(model);
        for (int index = 0; index < groups.length(); index++) {
            JSONObject group = groups.optJSONObject(index);
            if (group == null) continue;
            String id = group.optString("id", "");
            if (!wanted.isEmpty() && wanted.equals(modelKey(id))) {
                String name = group.optString("name", "");
                return name.isEmpty() ? model : name;
            }
        }
        return model;
    }

    /**
     * Call records say group/auto-deepseek-v4-1-flash while the group list
     * says auto/deepseek-v4.1-flash. Both are one routing group once the
     * presentation prefixes and punctuation are removed.
     */
    private static String modelKey(String value) {
        String lower = value == null ? "" : value.toLowerCase(java.util.Locale.US);
        if (lower.startsWith("magpie/")) lower = lower.substring(7);
        if (lower.startsWith("group/")) lower = lower.substring(6);
        if (lower.startsWith("auto/")) lower = lower.substring(5);
        if (lower.startsWith("auto-")) lower = lower.substring(5);
        StringBuilder key = new StringBuilder(lower.length());
        for (int index = 0; index < lower.length(); index++) {
            char ch = lower.charAt(index);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) {
                key.append(ch);
            }
        }
        return key.toString();
    }
}
