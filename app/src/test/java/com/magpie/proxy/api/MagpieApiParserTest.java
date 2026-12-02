package com.magpie.proxy.api;

import org.junit.Test;

import java.util.TimeZone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MagpieApiParserTest {

    @Test
    public void parseProviders_extractsProvidersGroupsAndCalls() throws Exception {
        String json = "{"
                + "\"providers\":[{"
                + "  \"id\":\"workbuddy-ai\",\"name\":\"WorkBuddy AI\",\"host\":\"https://api.example.com\","
                + "  \"off\":false,\"ready\":true,\"speaks\":[\"chat\",\"responses\"],"
                + "  \"models\":["
                + "    {\"id\":\"deepseek-v4.1-flash\",\"name\":\"DeepSeek V4.1\",\"on\":true,\"context\":128000,\"output\":8192,\"images\":false},"
                + "    {\"id\":\"hidden-model\",\"name\":\"Hidden\",\"on\":false}"
                + "  ]"
                + "}],"
                + "\"gateway\":{"
                + "  \"running\":true,\"lan\":true,\"models\":32,\"lanURLs\":[\"http://192.168.1.10:3425\"],"
                + "  \"groups\":[{\"id\":\"auto/deepseek-v4.1-flash\",\"name\":\"Deepseek-V4.1-Flash\",\"providers\":[\"WorkBuddy AI\"],\"members\":[\"workbuddy-ai/deepseek-v4.1-flash\"]}],"
                + "  \"calls\":[{\"id\":9,\"time\":\"2026-10-22T05:19:17Z\",\"agent\":\"Codex\",\"model\":\"group/auto-deepseek-v4-1-flash\",\"provider\":\"workbuddy-ai\",\"status\":200,\"ms\":1520,\"ttft\":420,\"usage\":{\"input\":30,\"output\":11}}]"
                + "}}";

        MagpieModels.ProvidersPayload payload = MagpieApiParser.parseProviders(json);

        assertTrue("gateway should be running", payload.gatewayRunning);
        assertTrue("lan should be enabled", payload.lanEnabled);
        assertEquals("exposed models count", 32, payload.totalExposedModels);
        assertEquals("provider count", 1, payload.providers.size());
        assertEquals("active models on provider", 1, payload.providers.get(0).activeModels);
        assertEquals("total models on provider", 2, payload.providers.get(0).totalModels);
        assertEquals("group count", 1, payload.groups.size());
        assertEquals("readable group label on call", "Deepseek-V4.1-Flash", payload.recentCalls.get(0).modelLabel);
        assertEquals("call tokens total", 41L, payload.recentCalls.get(0).tokens);
        assertEquals("local clock time", "13:19:17",
                MagpieApiParser.formatCallClock(payload.recentCalls.get(0).time, TimeZone.getTimeZone("Asia/Shanghai")));
    }

    @Test
    public void parseUsage_parsesTotalsAndSortsBucketsByTokens() throws Exception {
        String json = "{"
                + "\"calls\":12,\"errors\":1,\"input\":1000,\"output\":500,\"cache_read\":200,\"cache_write\":0,"
                + "\"by\":{"
                + "  \"model\":["
                + "    {\"id\":\"small\",\"calls\":2,\"errors\":0,\"input\":100,\"output\":50},"
                + "    {\"id\":\"large\",\"calls\":10,\"errors\":1,\"input\":900,\"output\":450}"
                + "  ],"
                + "  \"provider\":[{\"id\":\"workbuddy\",\"calls\":12,\"errors\":1,\"input\":1000,\"output\":500}]"
                + "}}";

        MagpieModels.UsageReport report = MagpieApiParser.parseUsage("today", json);

        assertEquals("calls", 12, report.calls);
        assertEquals("errors", 1, report.errors);
        assertEquals("total tokens", 1700L, report.totalTokens());
        assertEquals("top model sorted first", "large", report.byModel.get(0).id);
        assertEquals("provider count", 1, report.byProvider.size());
    }

    @Test
    public void parseCallerKeys_parsesKeysAndSecret() throws Exception {
        String json = "{"
                + "\"secret\":\"sk-magpie-secret123\","
                + "\"keys\":[{\"id\":\"k1\",\"name\":\"LAN Default\",\"masked\":\"sk-magpie-ab...cd\",\"off\":false,\"lan\":true,\"calls\":7,\"tokens\":4200}]"
                + "}";

        MagpieModels.KeyActionResult result = MagpieApiParser.parseCallerKeys(json);

        assertEquals("secret returned", "sk-magpie-secret123", result.secret);
        assertEquals("keys count", 1, result.keys.size());
        assertTrue("lan flag", result.keys.get(0).lan);
        assertFalse("enabled key", result.keys.get(0).off);
    }

    @Test
    public void parseProviderTest_reportsSuccessAndFailure() throws Exception {
        MagpieModels.ProviderTestResult ok = MagpieApiParser.parseProviderTest(
                "{\"results\":[{\"ok\":true,\"ms\":320}]}");
        assertTrue("test should pass", ok.ok);
        assertTrue("summary includes latency", ok.summary.contains("320ms"));

        MagpieModels.ProviderTestResult fail = MagpieApiParser.parseProviderTest(
                "{\"results\":[{\"ok\":false,\"error\":\"401 unauthorized\"}]}");
        assertFalse("test should fail", fail.ok);
        assertTrue("summary includes error", fail.summary.contains("401"));
    }

    @Test
    public void parsePluginsState_andMarketAndBuiltins() throws Exception {
        String stateJson = "{"
                + "\"bun\":true,\"bunVersion\":\"1.4.2\",\"mirror\":true,"
                + "\"plugins\":[{\"spec\":\"opencode-demo\",\"version\":\"1.0.0\",\"latest\":\"1.1.0\",\"off\":false,\"providers\":[\"DemoAI\"],\"tools\":[{\"name\":\"search\"}]}]"
                + "}";
        MagpieModels.PluginsState state = MagpieApiParser.parsePluginsState(stateJson);
        assertTrue("bun should be ready", state.bunReady);
        assertEquals("bun version", "1.4.2", state.bunVersion);
        assertTrue("mirror enabled", state.mirrorEnabled);
        assertEquals("plugin count", 1, state.plugins.size());
        assertTrue("update available", state.plugins.get(0).hasUpdate());

        String searchJson = "{\"hits\":[{\"name\":\"magpie-plugin-x\",\"description\":\"Demo plugin\",\"version\":\"0.2.0\"}]}";
        assertEquals("search hit count", 1, MagpieApiParser.parseMarketOrSearch(searchJson).size());

        String marketJson = "{"
                + "\"listings\":[{"
                + "  \"package\":\"@magpie-community/opencode-workbuddy-auth\","
                + "  \"name\":\"WorkBuddy\","
                + "  \"summary\":{\"en\":\"EN desc\",\"zh\":\"WorkBuddy 国内版与国际版\"},"
                + "  \"npm\":{\"version\":\"1.2.3\",\"description\":\"npm desc\"}"
                + "}],"
                + "\"state\":{\"plugins\":[{\"spec\":\"@magpie-community/opencode-workbuddy-auth@1.2.3\"}]}"
                + "}";
        java.util.List<MagpieModels.MarketPluginItem> market = MagpieApiParser.parseMarketOrSearch(marketJson);
        assertEquals("market count", 1, market.size());
        assertEquals("zh summary preferred", "WorkBuddy 国内版与国际版", market.get(0).description);
        assertEquals("npm version extracted", "1.2.3", market.get(0).version);
        assertTrue("installed detected from state", market.get(0).installed);

        String builtinsJson = "[{\"id\":\"usage\",\"name\":\"Usage\",\"sub\":\"Track tokens\",\"on\":true,\"inUse\":1}]";
        assertEquals("builtin count", 1, MagpieApiParser.parseBuiltins(builtinsJson).size());
    }

    @Test
    public void parsePluginSignIn_handlesPromptAndOAuthUrl() throws Exception {
        MagpieModels.PluginPromptResult prompt = MagpieApiParser.parsePluginPrompt(
                "{\"prompt\":{\"key\":\"region\",\"message\":\"Select region\",\"placeholder\":\"cn\"},\"inputs\":{}}");
        assertTrue("has prompt", prompt.hasPrompt);
        assertEquals("prompt key", "region", prompt.key);

        MagpieModels.PluginSignInResult oauth = MagpieApiParser.parsePluginSignIn(
                "{\"state\":\"waiting\",\"url\":\"https://example.com/oauth\",\"code\":\"ABCD-1234\"}");
        assertEquals("oauth url", "https://example.com/oauth", oauth.url);
        assertEquals("device code", "ABCD-1234", oauth.code);
    }

    @Test
    public void parsePluginPrompt_readsSelectOptions() throws Exception {
        MagpieModels.PluginPromptResult prompt = MagpieApiParser.parsePluginPrompt(
                "{\"prompt\":{\"type\":\"select\",\"key\":\"site\",\"message\":\"Choose site\","
                        + "\"options\":[{\"label\":\"国内\",\"value\":\"cn\",\"hint\":\"更快\"},"
                        + "{\"label\":\"国际\",\"value\":\"global\"}]},\"inputs\":{}}");

        assertTrue("has prompt", prompt.hasPrompt);
        assertEquals("prompt type", "select", prompt.type);
        assertEquals("option count", 2, prompt.options.size());
        assertEquals("option value", "cn", prompt.options.get(0).value);
        assertEquals("option hint", "更快", prompt.options.get(0).hint);
    }

    @Test
    public void parseCallerKeys_readsUsageFromUsedStatus() throws Exception {
        String json = "{\"keys\":[{"
                + "\"id\":\"k1\",\"name\":\"Laptop\",\"lan\":true,"
                + "\"used\":{\"period\":\"month\",\"calls\":12,\"tokens\":34567}"
                + "}]}";

        MagpieModels.CallerKeyItem key = MagpieApiParser.parseCallerKeys(json).keys.get(0);

        assertEquals("calls from used", 12, key.calls);
        assertEquals("tokens from used", 34567L, key.tokens);
        assertTrue("masked fallback is not empty", !key.masked.isEmpty());
    }

    @Test
    public void parseUsageLedger_readsRowsAndTotals() throws Exception {
        String json = "{\"rows\":[{"
                + "\"at\":\"2026-10-22T05:19:17Z\",\"agent\":\"Codex\",\"model\":\"group/auto-x\","
                + "\"provider\":\"workbuddy\",\"status\":200,\"ms\":1500,\"ttft_ms\":300,"
                + "\"in\":120,\"out\":30,\"cache_read\":10"
                + "}]}";

        java.util.List<MagpieModels.UsageLedgerRow> rows = MagpieApiParser.parseUsageLedger(json);

        assertEquals("row count", 1, rows.size());
        assertEquals("agent", "Codex", rows.get(0).agent);
        assertEquals("tokens", 160L, rows.get(0).tokens);
        assertFalse("not failed", rows.get(0).isFailed());
    }

    @Test
    public void isFailed_treatsUnknownStatusAsNotFailed() {
        MagpieModels.CallRecord unknown = new MagpieModels.CallRecord(
                1L, "", "Codex", "m", "m", "p", 0, 10L, 5L, 1L, "");
        assertFalse("status 0 is not a failure", unknown.isFailed());

        MagpieModels.CallRecord failed = new MagpieModels.CallRecord(
                2L, "", "Codex", "m", "m", "p", 429, 10L, 5L, 1L, "rate limited");
        assertTrue("429 is a failure", failed.isFailed());
    }
}
