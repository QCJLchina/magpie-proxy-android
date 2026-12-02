package com.magpie.proxy.api;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Immutable native UI models backed directly by Magpie's local HTTP API.
 */
public final class MagpieModels {

    private MagpieModels() {
    }

    public static final class ProvidersPayload {
        public final List<ProviderItem> providers;
        public final List<GroupItem> groups;
        public final List<CallRecord> recentCalls;
        public final List<PluginSubItem> pluginSubs;
        public final int totalExposedModels;
        public final boolean gatewayRunning;
        public final boolean lanEnabled;
        public final List<String> lanUrls;

        public ProvidersPayload(
                List<ProviderItem> providers,
                List<GroupItem> groups,
                List<CallRecord> recentCalls,
                List<PluginSubItem> pluginSubs,
                int totalExposedModels,
                boolean gatewayRunning,
                boolean lanEnabled,
                List<String> lanUrls) {
            this.providers = Collections.unmodifiableList(providers);
            this.groups = Collections.unmodifiableList(groups);
            this.recentCalls = Collections.unmodifiableList(recentCalls);
            this.pluginSubs = Collections.unmodifiableList(pluginSubs);
            this.totalExposedModels = totalExposedModels;
            this.gatewayRunning = gatewayRunning;
            this.lanEnabled = lanEnabled;
            this.lanUrls = Collections.unmodifiableList(lanUrls);
        }
    }

    public static final class ProviderItem {
        public final String id;
        public final String name;
        public final String host;
        public final boolean off;
        public final boolean ready;
        public final int activeModels;
        public final int totalModels;
        public final List<ModelItem> models;
        public final String protocols;

        public ProviderItem(
                String id,
                String name,
                String host,
                boolean off,
                boolean ready,
                int activeModels,
                int totalModels,
                List<ModelItem> models,
                String protocols) {
            this.id = id;
            this.name = name;
            this.host = host;
            this.off = off;
            this.ready = ready;
            this.activeModels = activeModels;
            this.totalModels = totalModels;
            this.models = Collections.unmodifiableList(models);
            this.protocols = protocols;
        }
    }

    public static final class ModelItem {
        public final String id;
        public final String name;
        public final boolean on;
        public final int contextLength;
        public final int maxOutput;
        public final boolean supportsImages;

        public ModelItem(
                String id,
                String name,
                boolean on,
                int contextLength,
                int maxOutput,
                boolean supportsImages) {
            this.id = id;
            this.name = name;
            this.on = on;
            this.contextLength = contextLength;
            this.maxOutput = maxOutput;
            this.supportsImages = supportsImages;
        }
    }

    public static final class GroupItem {
        public final String id;
        public final String name;
        public final List<String> providers;
        public final List<String> members;

        public GroupItem(
                String id,
                String name,
                List<String> providers,
                List<String> members) {
            this.id = id;
            this.name = name;
            this.providers = Collections.unmodifiableList(providers);
            this.members = Collections.unmodifiableList(members);
        }
    }

    public static final class CallRecord {
        public final long id;
        public final String time;
        public final String agent;
        public final String model;
        public final String modelLabel;
        public final String provider;
        public final int status;
        public final long millis;
        public final long ttftMillis;
        public final long tokens;
        public final String error;

        public CallRecord(
                long id,
                String time,
                String agent,
                String model,
                String modelLabel,
                String provider,
                int status,
                long millis,
                long ttftMillis,
                long tokens,
                String error) {
            this.id = id;
            this.time = time;
            this.agent = agent;
            this.model = model;
            this.modelLabel = modelLabel;
            this.provider = provider;
            this.status = status;
            this.millis = millis;
            this.ttftMillis = ttftMillis;
            this.tokens = tokens;
            this.error = error;
        }

        public boolean isFailed() {
            return (status >= 400 && status != 0) || (error != null && !error.isEmpty());
        }
    }

    public static final class UsageReport {
        public final String period;
        public final int calls;
        public final int errors;
        public final long inputTokens;
        public final long outputTokens;
        public final long cacheReadTokens;
        public final long cacheWriteTokens;
        public final List<UsageBucket> byModel;
        public final List<UsageBucket> byProvider;

        public UsageReport(
                String period,
                int calls,
                int errors,
                long inputTokens,
                long outputTokens,
                long cacheReadTokens,
                long cacheWriteTokens,
                List<UsageBucket> byModel,
                List<UsageBucket> byProvider) {
            this.period = period;
            this.calls = calls;
            this.errors = errors;
            this.inputTokens = inputTokens;
            this.outputTokens = outputTokens;
            this.cacheReadTokens = cacheReadTokens;
            this.cacheWriteTokens = cacheWriteTokens;
            this.byModel = Collections.unmodifiableList(byModel);
            this.byProvider = Collections.unmodifiableList(byProvider);
        }

        public long totalTokens() {
            return inputTokens + outputTokens + cacheReadTokens + cacheWriteTokens;
        }
    }

    public static final class UsageBucket {
        public final String id;
        public final int calls;
        public final int errors;
        public final long tokens;

        public UsageBucket(String id, int calls, int errors, long tokens) {
            this.id = id;
            this.calls = calls;
            this.errors = errors;
            this.tokens = tokens;
        }
    }

    public static final class CallerKeyItem {
        public final String id;
        public final String name;
        public final String masked;
        public final boolean off;
        public final boolean lan;
        public final int calls;
        public final long tokens;

        public CallerKeyItem(
                String id,
                String name,
                String masked,
                boolean off,
                boolean lan,
                int calls,
                long tokens) {
            this.id = id;
            this.name = name;
            this.masked = masked;
            this.off = off;
            this.lan = lan;
            this.calls = calls;
            this.tokens = tokens;
        }
    }

    public static final class KeyActionResult {
        public final List<CallerKeyItem> keys;
        public final String secret;

        public KeyActionResult(List<CallerKeyItem> keys, String secret) {
            this.keys = Collections.unmodifiableList(keys);
            this.secret = secret == null ? "" : secret;
        }
    }

    public static final class ProviderTestResult {
        public final boolean ok;
        public final String summary;

        public ProviderTestResult(boolean ok, String summary) {
            this.ok = ok;
            this.summary = summary;
        }
    }

    public static final class PluginsState {
        public final List<PluginItem> plugins;
        public final boolean bunReady;
        public final String bunVersion;
        public final boolean mirrorEnabled;
        public final String error;

        public PluginsState(
                List<PluginItem> plugins,
                boolean bunReady,
                String bunVersion,
                boolean mirrorEnabled,
                String error) {
            this.plugins = Collections.unmodifiableList(plugins);
            this.bunReady = bunReady;
            this.bunVersion = bunVersion;
            this.mirrorEnabled = mirrorEnabled;
            this.error = error;
        }
    }

    public static final class PluginItem {
        public final String spec;
        public final String version;
        public final String latest;
        public final boolean off;
        public final String error;
        public final List<String> providers;
        public final List<String> tools;
        public final boolean isMiddleware;

        public PluginItem(
                String spec,
                String version,
                String latest,
                boolean off,
                String error,
                List<String> providers,
                List<String> tools,
                boolean isMiddleware) {
            this.spec = spec;
            this.version = version;
            this.latest = latest;
            this.off = off;
            this.error = error;
            this.providers = Collections.unmodifiableList(providers);
            this.tools = Collections.unmodifiableList(tools);
            this.isMiddleware = isMiddleware;
        }

        public boolean hasUpdate() {
            return !latest.isEmpty() && !latest.equals(version);
        }
    }

    public static final class PluginSubItem {
        public final String id;
        public final String pid;
        public final String name;
        public final String spec;
        public final boolean signedIn;
        public final int models;
        public final List<PluginAuthMethod> methods;
        public final List<PluginOption> options;

        public PluginSubItem(
                String id,
                String pid,
                String name,
                String spec,
                boolean signedIn,
                int models,
                List<PluginAuthMethod> methods,
                List<PluginOption> options) {
            this.id = id;
            this.pid = pid;
            this.name = name;
            this.spec = spec;
            this.signedIn = signedIn;
            this.models = models;
            this.methods = Collections.unmodifiableList(methods);
            this.options = Collections.unmodifiableList(options);
        }
    }

    public static final class PluginAuthMethod {
        public final int index;
        public final String type;
        public final String label;

        public PluginAuthMethod(int index, String type, String label) {
            this.index = index;
            this.type = type;
            this.label = label;
        }
    }

    public static final class PluginOption {
        public final String key;
        public final String label;
        public final boolean on;

        public PluginOption(String key, String label, boolean on) {
            this.key = key;
            this.label = label;
            this.on = on;
        }
    }

    public static final class MarketPluginItem {
        public final String pkg;
        public final String title;
        public final String description;
        public final String version;
        public final boolean installed;

        public MarketPluginItem(
                String pkg,
                String title,
                String description,
                String version,
                boolean installed) {
            this.pkg = pkg;
            this.title = title;
            this.description = description;
            this.version = version;
            this.installed = installed;
        }
    }

    public static final class BuiltinModuleItem {
        public final String id;
        public final String name;
        public final String sub;
        public final boolean on;
        public final int inUse;
        public final String why;

        public BuiltinModuleItem(
                String id,
                String name,
                String sub,
                boolean on,
                int inUse,
                String why) {
            this.id = id;
            this.name = name;
            this.sub = sub;
            this.on = on;
            this.inUse = inUse;
            this.why = why;
        }
    }

    public static final class PluginPromptResult {
        public final boolean hasPrompt;
        public final String type;
        public final String key;
        public final String message;
        public final String placeholder;
        public final String error;
        public final String inputsJson;
        public final List<PromptOption> options;

        public PluginPromptResult(
                boolean hasPrompt,
                String type,
                String key,
                String message,
                String placeholder,
                String error,
                String inputsJson,
                List<PromptOption> options) {
            this.hasPrompt = hasPrompt;
            this.type = type;
            this.key = key;
            this.message = message;
            this.placeholder = placeholder;
            this.error = error;
            this.inputsJson = inputsJson;
            this.options = Collections.unmodifiableList(options);
        }
    }

    public static final class PromptOption {
        public final String label;
        public final String value;
        public final String hint;

        public PromptOption(String label, String value, String hint) {
            this.label = label;
            this.value = value;
            this.hint = hint;
        }
    }

    public static final class UsageLedgerRow {
        public final String time;
        public final String agent;
        public final String model;
        public final String provider;
        public final int status;
        public final long millis;
        public final long ttftMillis;
        public final long tokens;
        public final String error;

        public UsageLedgerRow(
                String time,
                String agent,
                String model,
                String provider,
                int status,
                long millis,
                long ttftMillis,
                long tokens,
                String error) {
            this.time = time;
            this.agent = agent;
            this.model = model;
            this.provider = provider;
            this.status = status;
            this.millis = millis;
            this.ttftMillis = ttftMillis;
            this.tokens = tokens;
            this.error = error;
        }

        public boolean isFailed() {
            return (status >= 400 && status != 0) || (error != null && !error.isEmpty());
        }
    }

    public static final class PluginSignInResult {
        public final String state;
        public final String url;
        public final String code;
        public final String instructions;
        public final String error;

        public PluginSignInResult(
                String state,
                String url,
                String code,
                String instructions,
                String error) {
            this.state = state;
            this.url = url;
            this.code = code;
            this.instructions = instructions;
            this.error = error;
        }
    }

    public static String formatTokens(long value) {
        if (value >= 1_000_000L) {
            return String.format(Locale.US, "%.1fM", value / 1_000_000.0);
        }
        if (value >= 1_000L) {
            return String.format(Locale.US, "%.1fK", value / 1_000.0);
        }
        return Long.toString(value);
    }

    public static String formatDuration(long millis) {
        if (millis <= 0L) {
            return "-";
        }
        if (millis >= 1_000L) {
            return String.format(Locale.US, "%.1fs", millis / 1_000.0);
        }
        return millis + "ms";
    }
}
