package com.magpie.proxy.api;

import com.magpie.proxy.service.ConfigManager;

import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Local loopback HTTP client for Magpie's management API.
 */
public final class MagpieApiClient {

    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");

    private final ConfigManager configManager;
    private final OkHttpClient client;

    public MagpieApiClient(ConfigManager configManager) {
        this.configManager = configManager;
        this.client = new OkHttpClient.Builder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .build();
    }

    public MagpieModels.ProvidersPayload fetchProviders() throws Exception {
        String body = get("/api/providers");
        return MagpieApiParser.parseProviders(body);
    }

    public MagpieModels.UsageReport fetchUsage(String period) throws Exception {
        String safePeriod = (period == null || period.isEmpty()) ? "today" : period;
        String body = get("/api/usage?period=" + safePeriod);
        return MagpieApiParser.parseUsage(safePeriod, body);
    }

    public MagpieModels.ProvidersPayload setProviderEnabled(String providerId, boolean enabled) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("id", providerId);
        String body = post("/api/provider/" + (enabled ? "on" : "off"), payload.toString());
        return MagpieApiParser.parseProviders(body);
    }

    public MagpieModels.ProviderTestResult testProvider(String providerId) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("id", providerId);
        String body = post("/api/provider/test", payload.toString());
        return MagpieApiParser.parseProviderTest(body);
    }

    public int refreshProviderModels(String providerId) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("id", providerId);
        String body = post("/api/provider/models", payload.toString());
        return new JSONObject(body).optInt("count", 0);
    }

    public MagpieModels.ProvidersPayload deleteProvider(String providerId) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("id", providerId);
        String body = post("/api/provider/delete", payload.toString());
        return MagpieApiParser.parseProviders(body);
    }

    public MagpieModels.ProvidersPayload saveNewProvider(
            String name,
            String host,
            String apiKey,
            String protocol) throws Exception {
        String baseSlug = name.toLowerCase(Locale.US)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (baseSlug.isEmpty()) {
            baseSlug = "custom";
        }
        String slug = baseSlug;
        Set<String> existing = new HashSet<>();
        try {
            for (MagpieModels.ProviderItem item : fetchProviders().providers) {
                existing.add(item.id);
            }
        } catch (Exception ignored) {
        }
        if (existing.contains(slug)) {
            int suffix = 2;
            while (existing.contains(slug + "-" + suffix)) {
                suffix++;
            }
            slug = slug + "-" + suffix;
        }
        String normalizedHost = host.trim();
        while (normalizedHost.endsWith("/")) {
            normalizedHost = normalizedHost.substring(0, normalizedHost.length() - 1);
        }
        String root = normalizedHost;
        if (root.endsWith("/v1")) {
            root = root.substring(0, root.length() - 3);
        }
        JSONObject payload = new JSONObject();
        payload.put("id", slug);
        payload.put("name", name.trim());
        payload.put("host", normalizedHost);
        payload.put("key", apiKey.trim());
        payload.put("new", true);
        if ("anthropic".equalsIgnoreCase(protocol)) {
            payload.put("anthropic", root);
        } else if ("responses".equalsIgnoreCase(protocol)) {
            payload.put("responses", normalizedHost);
        } else {
            payload.put("chat", normalizedHost);
        }
        String body = post("/api/provider/save", payload.toString());
        return MagpieApiParser.parseProviders(body);
    }

    public MagpieModels.KeyActionResult fetchCallerKeys() throws Exception {
        String body = get("/api/caller-keys");
        return MagpieApiParser.parseCallerKeys(body);
    }

    public MagpieModels.KeyActionResult createCallerKey(String name) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("name", name.trim());
        String body = post("/api/caller-keys/add-key", payload.toString());
        return MagpieApiParser.parseCallerKeys(body);
    }

    public String copyCallerKey(String keyId) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("key", keyId);
        String body = post("/api/caller-keys/copy-key", payload.toString());
        return MagpieApiParser.parseCallerKeys(body).secret;
    }

    public MagpieModels.KeyActionResult toggleCallerKey(String keyId, boolean enabled) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("key", keyId);
        String body = post("/api/caller-keys/" + (enabled ? "on-key" : "off-key"), payload.toString());
        return MagpieApiParser.parseCallerKeys(body);
    }

    public MagpieModels.KeyActionResult rotateCallerKey(String keyId) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("key", keyId);
        String body = post("/api/caller-keys/rotate-key", payload.toString());
        return MagpieApiParser.parseCallerKeys(body);
    }

    public MagpieModels.KeyActionResult renameCallerKey(String keyId, String newName) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("key", keyId);
        payload.put("name", newName.trim());
        String body = post("/api/caller-keys/rename-key", payload.toString());
        return MagpieApiParser.parseCallerKeys(body);
    }

    public MagpieModels.KeyActionResult deleteCallerKey(String keyId) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("key", keyId);
        String body = post("/api/caller-keys/remove-key", payload.toString());
        return MagpieApiParser.parseCallerKeys(body);
    }

    public void setLanSharing(boolean enabled) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("on", enabled);
        payload.put("newKey", false);
        post("/api/settings/lan", payload.toString());
    }

    public MagpieModels.PluginsState fetchPlugins() throws Exception {
        return MagpieApiParser.parsePluginsState(get("/api/plugins"));
    }

    public boolean setPluginMirror(boolean on) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("on", on);
        String body = post("/api/plugins/mirror", payload.toString());
        return new JSONObject(body).optBoolean("mirror", on);
    }

    public MagpieModels.PluginsState addPlugin(String spec) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("spec", spec.trim());
        return MagpieApiParser.parsePluginsState(post("/api/plugins/add", payload.toString()));
    }

    public MagpieModels.PluginsState removePlugin(String spec) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("spec", spec);
        return MagpieApiParser.parsePluginsState(post("/api/plugins/remove", payload.toString()));
    }

    public MagpieModels.PluginsState togglePlugin(String spec, boolean off) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("spec", spec);
        payload.put("off", off);
        return MagpieApiParser.parsePluginsState(post("/api/plugins/off", payload.toString()));
    }

    public MagpieModels.PluginsState upgradePlugin(String spec) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("spec", spec);
        return MagpieApiParser.parsePluginsState(post("/api/plugins/upgrade", payload.toString()));
    }

    public MagpieModels.PluginsState updateAllPlugins() throws Exception {
        return MagpieApiParser.parsePluginsState(post("/api/plugins/update", "{}"));
    }

    public List<MagpieModels.MarketPluginItem> fetchPluginMarket() throws Exception {
        return MagpieApiParser.parseMarketOrSearch(get("/api/plugins/market"));
    }

    public List<MagpieModels.UsageLedgerRow> fetchUsageLedger(String period, int limit) throws Exception {
        String safePeriod = (period == null || period.isEmpty()) ? "today" : period;
        return MagpieApiParser.parseUsageLedger(
                get("/api/usage/requests?period=" + safePeriod + "&limit=" + limit + "&offset=0"));
    }

    public List<MagpieModels.MarketPluginItem> searchPlugins(String query) throws Exception {
        String encoded = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name());
        return MagpieApiParser.parseMarketOrSearch(get("/api/plugins/search?q=" + encoded));
    }

    public List<MagpieModels.BuiltinModuleItem> fetchBuiltins() throws Exception {
        return MagpieApiParser.parseBuiltins(get("/api/plugins/builtin"));
    }

    public List<MagpieModels.BuiltinModuleItem> toggleBuiltin(String id, boolean on) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("id", id);
        payload.put("on", on);
        return MagpieApiParser.parseBuiltins(post("/api/plugins/builtin", payload.toString()));
    }

    public void setPluginOption(String providerPid, String optionKey, boolean on) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("provider", providerPid);
        payload.put("key", optionKey);
        payload.put("on", on);
        post("/api/settings/plugin-option", payload.toString());
    }

    public void triggerPluginCheckin(String providerId) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("provider", providerId);
        post("/api/usage/plugin-checkin", payload.toString());
    }

    public MagpieModels.KeyActionResult setCallerKeyLimit(
            String keyId, String period, long tokens, double cost) throws Exception {
        JSONObject limit = new JSONObject();
        limit.put("period", period);
        if (tokens > 0) limit.put("tokens", tokens);
        if (cost > 0) limit.put("cost", cost);
        JSONObject payload = new JSONObject();
        payload.put("key", keyId);
        payload.put("limit", limit);
        String body = post("/api/caller-keys/limit-key", payload.toString());
        return MagpieApiParser.parseCallerKeys(body);
    }

    public MagpieModels.PluginPromptResult nextPluginSignInPrompt(
            String providerPid,
            int methodIndex,
            JSONObject inputs,
            String key,
            String value) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("provider", providerPid);
        payload.put("method", methodIndex);
        payload.put("inputs", inputs != null ? inputs : new JSONObject());
        if (key != null && !key.isEmpty()) {
            payload.put("key", key);
            payload.put("value", value == null ? "" : value);
        }
        return MagpieApiParser.parsePluginPrompt(post("/api/plugin-signin/prompt", payload.toString()));
    }

    public MagpieModels.PluginSignInResult startPluginSignIn(
            String providerPid,
            int methodIndex,
            JSONObject inputs,
            String apiKey) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("provider", providerPid);
        payload.put("method", methodIndex);
        payload.put("inputs", inputs != null ? inputs : new JSONObject());
        if (apiKey != null && !apiKey.isEmpty()) {
            payload.put("key", apiKey);
        }
        return MagpieApiParser.parsePluginSignIn(post("/api/plugin-signin", payload.toString()));
    }

    private String get(String path) throws IOException {
        Request request = new Request.Builder()
                .url(baseUrl() + path)
                .header("Cookie", authCookie())
                .get()
                .build();
        return execute(request);
    }

    private String post(String path, String jsonBody) throws IOException {
        Request request = new Request.Builder()
                .url(baseUrl() + path)
                .header("Cookie", authCookie())
                .post(RequestBody.create(jsonBody, JSON))
                .build();
        return execute(request);
    }

    private String execute(Request request) throws IOException {
        try (Response response = client.newCall(request).execute()) {
            ResponseBody responseBody = response.body();
            String text = responseBody != null ? responseBody.string() : "";
            if (!response.isSuccessful()) {
                String detail = extractError(text);
                throw new IOException(detail.isEmpty() ? ("HTTP " + response.code()) : detail);
            }
            return text;
        }
    }

    private String extractError(String text) {
        if (text == null || text.trim().isEmpty()) return "";
        try {
            JSONObject json = new JSONObject(text);
            return json.optString("error", text.trim());
        } catch (Exception ignored) {
            return text.trim();
        }
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + configManager.getWebPort();
    }

    private String authCookie() {
        return "magpie_web_" + configManager.getWebPort() + "=" + configManager.getWebKey();
    }
}
