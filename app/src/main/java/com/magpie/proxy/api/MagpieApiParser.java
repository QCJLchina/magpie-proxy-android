package com.magpie.proxy.api;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/**
 * Pure-Java JSON parsers for Magpie's local HTTP API responses.
 */
public final class MagpieApiParser {

    private MagpieApiParser() {
    }

    public static MagpieModels.ProvidersPayload parseProviders(String body) throws Exception {
        JSONObject root = new JSONObject(body);
        JSONObject gateway = root.optJSONObject("gateway");

        List<MagpieModels.GroupItem> groups = new ArrayList<>();
        JSONArray rawGroups = gateway != null ? gateway.optJSONArray("groups") : null;
        if (rawGroups != null) {
            for (int index = 0; index < rawGroups.length(); index++) {
                JSONObject item = rawGroups.optJSONObject(index);
                if (item == null) continue;
                String id = item.optString("id", "");
                String name = item.optString("name", id);
                groups.add(new MagpieModels.GroupItem(
                        id,
                        name.isEmpty() ? id : name,
                        toStringList(item.optJSONArray("providers")),
                        toStringList(item.optJSONArray("members"))));
            }
        }

        List<MagpieModels.ProviderItem> providers = new ArrayList<>();
        JSONArray rawProviders = root.optJSONArray("providers");
        if (rawProviders != null) {
            for (int index = 0; index < rawProviders.length(); index++) {
                JSONObject item = rawProviders.optJSONObject(index);
                if (item == null) continue;
                List<MagpieModels.ModelItem> models = new ArrayList<>();
                int activeCount = 0;
                JSONArray rawModels = item.optJSONArray("models");
                if (rawModels != null) {
                    for (int mIndex = 0; mIndex < rawModels.length(); mIndex++) {
                        JSONObject modelObj = rawModels.optJSONObject(mIndex);
                        if (modelObj == null) continue;
                        boolean on = modelObj.optBoolean("on", false);
                        if (on) activeCount++;
                        String modelId = modelObj.optString("id", "");
                        String modelName = modelObj.optString("name", modelId);
                        models.add(new MagpieModels.ModelItem(
                                modelId,
                                modelName.isEmpty() ? modelId : modelName,
                                on,
                                modelObj.optInt("context", 0),
                                modelObj.optInt("output", 0),
                                modelObj.optBoolean("images", false)));
                    }
                }
                String id = item.optString("id", "");
                String name = item.optString("name", id);
                String host = item.optString("host", "");
                if (host.isEmpty()) {
                    host = item.optString("chat", item.optString("responses", item.optString("anthropic", "")));
                }
                List<String> speaks = toStringList(item.optJSONArray("speaks"));
                String protocols = speaks.isEmpty() ? "OpenAI" : String.join(" / ", speaks);
                providers.add(new MagpieModels.ProviderItem(
                        id,
                        name.isEmpty() ? id : name,
                        host,
                        item.optBoolean("off", false),
                        item.optBoolean("ready", false),
                        activeCount,
                        models.size(),
                        models,
                        protocols));
            }
        }

        List<MagpieModels.CallRecord> calls = new ArrayList<>();
        JSONArray rawCalls = gateway != null ? gateway.optJSONArray("calls") : null;
        if (rawCalls != null) {
            for (int index = 0; index < rawCalls.length(); index++) {
                JSONObject call = rawCalls.optJSONObject(index);
                if (call == null) continue;
                String model = call.optString("model", "");
                long tokens = 0L;
                JSONObject callUsage = call.optJSONObject("usage");
                if (callUsage != null) {
                    tokens = (long) callUsage.optDouble("input", 0)
                            + (long) callUsage.optDouble("output", 0)
                            + (long) callUsage.optDouble("cache_read", 0)
                            + (long) callUsage.optDouble("cache_write", 0);
                }
                calls.add(new MagpieModels.CallRecord(
                        call.optLong("id", 0L),
                        call.optString("time", ""),
                        call.optString("agent", ""),
                        model,
                        readableModel(model, groups),
                        call.optString("provider", ""),
                        call.optInt("status", 0),
                        call.optLong("ms", 0L),
                        call.optLong("ttft", call.optLong("ttft_ms", 0L)),
                        tokens,
                        call.optString("error", call.optString("err", ""))));
            }
        }

        int exposedModels = gateway != null ? gateway.optInt("models", 0) : 0;
        boolean running = gateway != null && gateway.optBoolean("running", false);
        boolean lan = gateway != null && gateway.optBoolean("lan", false);
        List<String> lanUrls = gateway != null
                ? toStringList(gateway.optJSONArray("lanURLs"))
                : new ArrayList<>();

        List<MagpieModels.PluginSubItem> pluginSubs = parsePluginSubs(root.optJSONArray("plugins"));

        return new MagpieModels.ProvidersPayload(
                providers, groups, calls, pluginSubs, exposedModels, running, lan, lanUrls);
    }

    public static MagpieModels.UsageReport parseUsage(String period, String body) throws Exception {
        JSONObject root = new JSONObject(body);
        int calls = root.optInt("calls", 0);
        int errors = root.optInt("errors", 0);
        long input = (long) root.optDouble("input", 0);
        long output = (long) root.optDouble("output", 0);
        long cacheRead = (long) root.optDouble("cache_read", 0);
        long cacheWrite = (long) root.optDouble("cache_write", 0);

        JSONObject by = root.optJSONObject("by");
        List<MagpieModels.UsageBucket> byModel = parseBuckets(by != null ? by.optJSONArray("model") : null);
        List<MagpieModels.UsageBucket> byProvider = parseBuckets(by != null ? by.optJSONArray("provider") : null);

        return new MagpieModels.UsageReport(
                period, calls, errors, input, output, cacheRead, cacheWrite, byModel, byProvider);
    }

    public static MagpieModels.KeyActionResult parseCallerKeys(String body) throws Exception {
        JSONObject root = new JSONObject(body);
        JSONArray rawKeys = root.optJSONArray("keys");
        List<MagpieModels.CallerKeyItem> keys = new ArrayList<>();
        if (rawKeys != null) {
            for (int index = 0; index < rawKeys.length(); index++) {
                JSONObject item = rawKeys.optJSONObject(index);
                if (item == null) continue;
                String id = item.optString("id", "");
                String name = item.optString("name", id);
            String masked = item.optString("masked", "");
                boolean off = item.optBoolean("off", false);
                boolean lan = item.optBoolean("lan", false);
            int calls = 0;
            long tokens = 0L;
            JSONObject used = item.optJSONObject("used");
            if (used != null) {
                calls = used.optInt("calls", 0);
                tokens = used.optLong("tokens", 0L);
            } else {
                JSONArray usedAll = item.optJSONArray("usedAll");
                if (usedAll != null && usedAll.length() > 0) {
                    JSONObject first = usedAll.optJSONObject(0);
                    if (first != null) {
                        calls = first.optInt("calls", 0);
                        tokens = first.optLong("tokens", 0L);
                    }
                }
            }
            if (masked.isEmpty()) {
                masked = lan ? "局域网默认密钥" : "sk-magpie-••••";
            }
                keys.add(new MagpieModels.CallerKeyItem(
                        id, name, masked, off, lan, calls, tokens));
            }
        }
        String secret = root.optString("secret", "");
        return new MagpieModels.KeyActionResult(keys, secret);
    }

    public static MagpieModels.ProviderTestResult parseProviderTest(String body) throws Exception {
        JSONObject root = new JSONObject(body);
        JSONArray results = root.optJSONArray("results");
        if (results == null || results.length() == 0) {
            return new MagpieModels.ProviderTestResult(false, "无测试结果返回");
        }
        int okCount = 0;
        long bestMs = Long.MAX_VALUE;
        String firstError = "";
        for (int index = 0; index < results.length(); index++) {
            JSONObject item = results.optJSONObject(index);
            if (item == null) continue;
            boolean ok = item.optBoolean("ok", false);
            long ms = item.optLong("ms", 0L);
            if (ok) {
                okCount++;
                if (ms > 0 && ms < bestMs) bestMs = ms;
            } else if (firstError.isEmpty()) {
                firstError = item.optString("error", item.optString("detail", "连接失败"));
            }
        }
        if (okCount > 0) {
            String latency = bestMs < Long.MAX_VALUE ? " · " + MagpieModels.formatDuration(bestMs) : "";
            return new MagpieModels.ProviderTestResult(
                    true, "连通正常 (" + okCount + "/" + results.length() + ")" + latency);
        }
        return new MagpieModels.ProviderTestResult(
                false, firstError.isEmpty() ? "测试未通过" : firstError);
    }

    public static MagpieModels.PluginsState parsePluginsState(String body) throws Exception {
        JSONObject root = new JSONObject(body);
        List<MagpieModels.PluginItem> list = new ArrayList<>();
        JSONArray raw = root.optJSONArray("plugins");
        if (raw != null) {
            for (int index = 0; index < raw.length(); index++) {
                JSONObject item = raw.optJSONObject(index);
                if (item == null) continue;
                List<String> toolNames = new ArrayList<>();
                JSONArray toolsArr = item.optJSONArray("tools");
                if (toolsArr != null) {
                    for (int tIndex = 0; tIndex < toolsArr.length(); tIndex++) {
                        JSONObject tObj = toolsArr.optJSONObject(tIndex);
                        if (tObj != null) {
                            String tName = tObj.optString("name", "");
                            if (!tName.isEmpty()) toolNames.add(tName);
                        }
                    }
                }
                list.add(new MagpieModels.PluginItem(
                        item.optString("spec", ""),
                        item.optString("version", ""),
                        item.optString("latest", ""),
                        item.optBoolean("off", false),
                        item.optString("error", ""),
                        toStringList(item.optJSONArray("providers")),
                        toolNames,
                        item.optBoolean("isMiddleware", false)));
            }
        }
        return new MagpieModels.PluginsState(
                list,
                root.optBoolean("bun", false),
                root.optString("bunVersion", ""),
                root.optBoolean("mirror", false),
                root.optString("error", ""));
    }

    public static List<MagpieModels.MarketPluginItem> parseMarketOrSearch(String body) throws Exception {
        return parseMarketOrSearch(body, null);
    }

    public static List<MagpieModels.MarketPluginItem> parseMarketOrSearch(
            String body,
            Set<String> installedSpecs) throws Exception {
        JSONObject root = new JSONObject(body);
        Set<String> installed = new HashSet<>();
        if (installedSpecs != null) {
            for (String spec : installedSpecs) {
                installed.add(normalizeSpec(spec));
            }
        }
        JSONObject stateObj = root.optJSONObject("state");
        JSONArray statePlugins = stateObj != null ? stateObj.optJSONArray("plugins") : null;
        if (statePlugins != null) {
            for (int i = 0; i < statePlugins.length(); i++) {
                JSONObject p = statePlugins.optJSONObject(i);
                if (p != null) {
                    installed.add(normalizeSpec(p.optString("spec", "")));
                }
            }
        }

        JSONArray array = root.optJSONArray("listings");
        if (array == null) array = root.optJSONArray("market");
        if (array == null) array = root.optJSONArray("hits");
        if (array == null) array = root.optJSONArray("plugins");
        List<MagpieModels.MarketPluginItem> items = new ArrayList<>();
        if (array == null) return items;
        for (int index = 0; index < array.length(); index++) {
            JSONObject item = array.optJSONObject(index);
            if (item == null) continue;
            String pkg = item.optString("package", item.optString("name", item.optString("spec", "")));
            if (pkg.isEmpty()) continue;
            String title = item.optString("name", item.optString("title", pkg));
            if (title.isEmpty()) title = pkg;
            JSONObject npm = item.optJSONObject("npm");
            String desc = "";
            JSONObject summary = item.optJSONObject("summary");
            if (summary != null) {
                desc = summary.optString("zh", summary.optString("en", ""));
            }
            if (desc.isEmpty()) {
                desc = item.optString("description", item.optString("desc", ""));
            }
            if (desc.isEmpty() && npm != null) {
                desc = npm.optString("description", "");
            }
            String version = item.optString("version", item.optString("latest", ""));
            if (version.isEmpty() && npm != null) {
                version = npm.optString("version", "");
            }
            boolean isInstalled = item.optBoolean("installed", false)
                    || installed.contains(normalizeSpec(pkg));
            items.add(new MagpieModels.MarketPluginItem(pkg, title, desc, version, isInstalled));
        }
        return items;
    }

    private static String normalizeSpec(String spec) {
        if (spec == null) return "";
        String trimmed = spec.trim().toLowerCase(Locale.US);
        int at = trimmed.lastIndexOf('@');
        if (at > 0) {
            return trimmed.substring(0, at);
        }
        return trimmed;
    }

    public static List<MagpieModels.BuiltinModuleItem> parseBuiltins(String body) throws Exception {
        JSONArray array = new JSONArray(body);
        List<MagpieModels.BuiltinModuleItem> items = new ArrayList<>();
        for (int index = 0; index < array.length(); index++) {
            JSONObject item = array.optJSONObject(index);
            if (item == null) continue;
            String id = item.optString("id", "");
            String name = item.optString("name", id);
            items.add(new MagpieModels.BuiltinModuleItem(
                    id,
                    name.isEmpty() ? id : name,
                    item.optString("sub", ""),
                    item.optBoolean("on", true),
                    item.optInt("inUse", 0),
                    item.optString("why", "")));
        }
        return items;
    }

    public static MagpieModels.PluginPromptResult parsePluginPrompt(String body) throws Exception {
        JSONObject root = new JSONObject(body);
        String error = root.optString("error", "");
        JSONObject inputs = root.optJSONObject("inputs");
        String inputsJson = inputs != null ? inputs.toString() : "{}";
        JSONObject prompt = root.optJSONObject("prompt");
        if (prompt == null) {
            return new MagpieModels.PluginPromptResult(
                    false, "", "", "", "", error, inputsJson, new ArrayList<>());
        }
        List<MagpieModels.PromptOption> options = new ArrayList<>();
        JSONArray rawOptions = prompt.optJSONArray("options");
        if (rawOptions != null) {
            for (int index = 0; index < rawOptions.length(); index++) {
                JSONObject option = rawOptions.optJSONObject(index);
                if (option == null) continue;
                options.add(new MagpieModels.PromptOption(
                        option.optString("label", option.optString("value", "")),
                        option.optString("value", ""),
                        option.optString("hint", "")));
            }
        }
        return new MagpieModels.PluginPromptResult(
                true,
                prompt.optString("type", "text"),
                prompt.optString("key", ""),
                prompt.optString("message", prompt.optString("label", "")),
                prompt.optString("placeholder", ""),
                error,
                inputsJson,
                options);
    }

    public static List<MagpieModels.UsageLedgerRow> parseUsageLedger(String body) throws Exception {
        JSONObject root = new JSONObject(body);
        JSONArray rows = root.optJSONArray("rows");
        if (rows == null) rows = root.optJSONArray("requests");
        List<MagpieModels.UsageLedgerRow> list = new ArrayList<>();
        if (rows == null) return list;
        for (int index = 0; index < rows.length(); index++) {
            JSONObject row = rows.optJSONObject(index);
            if (row == null) continue;
            long tokens = (long) row.optDouble("in", 0)
                    + (long) row.optDouble("out", 0)
                    + (long) row.optDouble("cache_read", 0)
                    + (long) row.optDouble("cache_write", 0);
            list.add(new MagpieModels.UsageLedgerRow(
                    row.optString("at", row.optString("time", "")),
                    row.optString("agent", ""),
                    row.optString("model", ""),
                    row.optString("provider", ""),
                    row.optInt("status", 0),
                    row.optLong("ms", 0L),
                    row.optLong("ttft_ms", row.optLong("ttft", 0L)),
                    tokens,
                    row.optString("error", "")));
        }
        return list;
    }

    public static MagpieModels.PluginSignInResult parsePluginSignIn(String body) throws Exception {
        JSONObject root = new JSONObject(body);
        return new MagpieModels.PluginSignInResult(
                root.optString("state", ""),
                root.optString("url", ""),
                root.optString("code", ""),
                root.optString("instructions", ""),
                root.optString("error", root.optString("openError", "")));
    }

    private static List<MagpieModels.PluginSubItem> parsePluginSubs(JSONArray array) {
        List<MagpieModels.PluginSubItem> list = new ArrayList<>();
        if (array == null) return list;
        for (int index = 0; index < array.length(); index++) {
            JSONObject item = array.optJSONObject(index);
            if (item == null) continue;
            List<MagpieModels.PluginAuthMethod> methods = new ArrayList<>();
            JSONArray rawMethods = item.optJSONArray("methods");
            if (rawMethods != null) {
                for (int mIndex = 0; mIndex < rawMethods.length(); mIndex++) {
                    JSONObject mObj = rawMethods.optJSONObject(mIndex);
                    if (mObj == null) continue;
                    String type = mObj.optString("type", "oauth");
                    String label = mObj.optString("label", "api".equals(type) ? "API Key" : "OAuth 登录");
                    methods.add(new MagpieModels.PluginAuthMethod(mIndex, type, label));
                }
            }
            List<MagpieModels.PluginOption> options = new ArrayList<>();
            JSONArray rawOpts = item.optJSONArray("options");
            if (rawOpts != null) {
                for (int oIndex = 0; oIndex < rawOpts.length(); oIndex++) {
                    JSONObject oObj = rawOpts.optJSONObject(oIndex);
                    if (oObj == null) continue;
                    String key = oObj.optString("key", "");
                    if (key.isEmpty()) continue;
                    options.add(new MagpieModels.PluginOption(
                            key,
                            oObj.optString("label", key),
                            oObj.optBoolean("on", false)));
                }
            }
            list.add(new MagpieModels.PluginSubItem(
                    item.optString("id", ""),
                    item.optString("pid", ""),
                    item.optString("name", item.optString("pid", "")),
                    item.optString("spec", ""),
                    item.optBoolean("signedIn", false),
                    item.optInt("models", 0),
                    methods,
                    options));
        }
        return list;
    }

    public static String formatCallClock(String rfc3339, TimeZone timeZone) {
        if (rfc3339 == null || rfc3339.isEmpty()) return "";
        int marker = rfc3339.indexOf('T');
        if (marker < 0 || rfc3339.length() < marker + 9) return "";
        try {
            OffsetDateTime parsed = OffsetDateTime.parse(rfc3339);
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("HH:mm:ss")
                    .withZone(timeZone.toZoneId());
            return formatter.format(parsed);
        } catch (Exception ignored) {
            return rfc3339.substring(marker + 1, marker + 9);
        }
    }

    private static List<MagpieModels.UsageBucket> parseBuckets(JSONArray array) {
        List<MagpieModels.UsageBucket> list = new ArrayList<>();
        if (array == null) return list;
        for (int index = 0; index < array.length(); index++) {
            JSONObject item = array.optJSONObject(index);
            if (item == null) continue;
            String id = item.optString("id", item.optString("name", "unknown"));
            int calls = item.optInt("calls", 0);
            int errors = item.optInt("errors", 0);
            long tokens = (long) item.optDouble("input", 0)
                    + (long) item.optDouble("output", 0)
                    + (long) item.optDouble("cache_read", 0)
                    + (long) item.optDouble("cache_write", 0);
            list.add(new MagpieModels.UsageBucket(id, calls, errors, tokens));
        }
        list.sort(Comparator.comparingLong((MagpieModels.UsageBucket b) -> b.tokens).reversed());
        return list;
    }

    private static String readableModel(String model, List<MagpieModels.GroupItem> groups) {
        if (model == null || model.isEmpty() || groups == null) return model == null ? "" : model;
        String wanted = modelKey(model);
        for (MagpieModels.GroupItem group : groups) {
            if (!wanted.isEmpty() && wanted.equals(modelKey(group.id))) {
                return group.name.isEmpty() ? model : group.name;
            }
        }
        return model;
    }

    private static String modelKey(String value) {
        String lower = value == null ? "" : value.toLowerCase(Locale.US);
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

    private static List<String> toStringList(JSONArray array) {
        List<String> list = new ArrayList<>();
        if (array == null) return list;
        for (int index = 0; index < array.length(); index++) {
            String value = array.optString(index, "");
            if (!value.isEmpty()) list.add(value);
        }
        return list;
    }
}
