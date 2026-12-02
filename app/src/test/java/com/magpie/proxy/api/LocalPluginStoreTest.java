package com.magpie.proxy.api;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LocalPluginStoreTest {

    @Test
    public void parse_readsInstalledPluginsBeforeGatewayStarts() throws Exception {
        String json = "{"
                + "\"plugins\":["
                + "  {\"spec\":\"@magpie-community/opencode-workbuddy-auth@1.0.2\",\"off\":false},"
                + "  {\"spec\":\"@magpie-community/middleware-model-map\",\"off\":true},"
                + "  {\"spec\":\"@magpie-community/middleware-model-map\",\"off\":true}"
                + "],"
                + "\"config\":{\"provider\":{}}"
                + "}";

        List<MagpieModels.PluginItem> items = LocalPluginStore.parse(json);

        assertEquals("duplicates should collapse", 2, items.size());
        assertEquals("@magpie-community/opencode-workbuddy-auth@1.0.2", items.get(0).spec);
        assertFalse("first plugin enabled", items.get(0).off);
        assertTrue("second plugin disabled", items.get(1).off);
    }

    @Test
    public void parse_handlesEmptyOrMissingList() throws Exception {
        assertTrue(LocalPluginStore.parse("{}").isEmpty());
        assertTrue(LocalPluginStore.parse("{\"plugins\":[]}").isEmpty());
        assertTrue(LocalPluginStore.parse("").isEmpty());
    }
}
