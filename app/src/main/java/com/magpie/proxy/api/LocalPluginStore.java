package com.magpie.proxy.api;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Reads Magpie's persisted plugins.json without requiring the gateway to run.
 */
public final class LocalPluginStore {

    private LocalPluginStore() {
    }

    public static File resolvePluginsFile(File configDir) {
        return new File(new File(configDir, "magpie"), "plugins.json");
    }

    public static List<MagpieModels.PluginItem> read(File configDir) {
        File file = resolvePluginsFile(configDir);
        if (!file.isFile()) return new ArrayList<>();
        try (InputStream input = new FileInputStream(file);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return parse(output.toString(StandardCharsets.UTF_8.name()));
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
    }

    public static List<MagpieModels.PluginItem> parse(String json) throws Exception {
        List<MagpieModels.PluginItem> items = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) return items;
        JSONObject root = new JSONObject(json);
        JSONArray plugins = root.optJSONArray("plugins");
        if (plugins == null) return items;
        Set<String> seen = new HashSet<>();
        for (int index = 0; index < plugins.length(); index++) {
            JSONObject item = plugins.optJSONObject(index);
            if (item == null) continue;
            String spec = item.optString("spec", "").trim();
            if (spec.isEmpty() || !seen.add(spec)) continue;
            items.add(new MagpieModels.PluginItem(
                    spec,
                    "",
                    "",
                    item.optBoolean("off", false),
                    "",
                    new ArrayList<>(),
                    new ArrayList<>(),
                    false));
        }
        return items;
    }
}
