package com.magpie.proxy.service;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.Map;

public class ConfigManager {

    private static final String PREF_NAME = "magpie_daemon_config";
    private static final String KEY_WEB_KEY = "web_key";
    private static final String KEY_LAN_ENABLED = "lan_enabled";
    private static final String KEY_PAUSED = "daemon_paused";
    private static final String KEY_GATEWAY_PORT = "gateway_port";
    private static final String KEY_WEB_PORT = "web_port";
    private static final String KEY_THEME_MODE = "theme_mode";

    public static final String THEME_SYSTEM = "system";
    public static final String THEME_LIGHT = "light";
    public static final String THEME_DARK = "dark";

    private final SharedPreferences prefs;
    private final Context context;

    public ConfigManager(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        initKeysIfNeeded();
    }

    private void initKeysIfNeeded() {
        if (!prefs.contains(KEY_WEB_KEY)) {
            prefs.edit().putString(KEY_WEB_KEY, ConfigCommand.generateWebKey()).apply();
        }
    }

    public String getWebKey() {
        return prefs.getString(KEY_WEB_KEY, "");
    }

    public boolean isLanEnabled() {
        return prefs.getBoolean(KEY_LAN_ENABLED, false);
    }

    public void setLanEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_LAN_ENABLED, enabled).apply();
    }

    public boolean isPaused() {
        return prefs.getBoolean(KEY_PAUSED, false);
    }

    public void setPaused(boolean paused) {
        prefs.edit().putBoolean(KEY_PAUSED, paused).apply();
    }

    public int getGatewayPort() {
        return prefs.getInt(KEY_GATEWAY_PORT, 3425);
    }

    public int getWebPort() {
        return prefs.getInt(KEY_WEB_PORT, 3430);
    }

    public String getThemeMode() {
        return prefs.getString(KEY_THEME_MODE, THEME_SYSTEM);
    }

    public void setThemeMode(String mode) {
        String normalized = THEME_SYSTEM;
        if (THEME_LIGHT.equals(mode)) normalized = THEME_LIGHT;
        else if (THEME_DARK.equals(mode)) normalized = THEME_DARK;
        prefs.edit().putString(KEY_THEME_MODE, normalized).apply();
    }

    public File getMagpieBinary() {
        String nativeLibDir = context.getApplicationInfo().nativeLibraryDir;
        return new File(nativeLibDir, "libmagpie.so");
    }

    public File getBunBinary() {
        String nativeLibDir = context.getApplicationInfo().nativeLibraryDir;
        return new File(nativeLibDir, "libmagpie_bun.so");
    }

    public File getHomeDir() {
        File home = new File(context.getFilesDir(), "magpie_home");
        if (!home.exists()) home.mkdirs();
        return home;
    }

    public File getConfigDir() {
        File cfg = new File(getHomeDir(), ".config");
        if (!cfg.exists()) cfg.mkdirs();
        return cfg;
    }

    public File getTmpDir() {
        File tmp = new File(context.getCacheDir(), "magpie_tmp");
        if (!tmp.exists()) tmp.mkdirs();
        return tmp;
    }

    public Map<String, String> buildEnvironment() {
        return buildEnvironment("");
    }

    public Map<String, String> buildEnvironment(String proxyAddress) {
        File bun = getBunBinary();
        String bunPath = bun.isFile() ? bun.getAbsolutePath() : null;
        return ConfigCommand.buildEnvironment(
                getHomeDir().getAbsolutePath(),
                getConfigDir().getAbsolutePath(),
                getTmpDir().getAbsolutePath(),
                getWebKey(),
                isLanEnabled(),
                getGatewayPort(),
                proxyAddress,
                bunPath);
    }

    public java.util.List<String> buildCommandLine() {
        return ConfigCommand.buildCommandLine(
                getMagpieBinary().getAbsolutePath(),
                isLanEnabled(),
                getWebPort());
    }
}
