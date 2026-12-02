package com.magpie.proxy.service;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure command construction shared by the Android wrapper and its JVM tests.
 */
public final class ConfigCommand {

    private static final String TOKEN_ALPHABET =
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int WEB_KEY_LENGTH = 24;

    private ConfigCommand() {
    }

    public static List<String> buildCommandLine(String binaryPath, boolean lanEnabled, int webPort) {
        List<String> command = new ArrayList<>();
        command.add(binaryPath);
        command.add("web");
        command.add("--no-open");
        command.add("--addr");
        command.add((lanEnabled ? "0.0.0.0:" : "127.0.0.1:") + webPort);
        if (lanEnabled) {
            command.add("--lan");
        }
        return Collections.unmodifiableList(command);
    }

    public static Map<String, String> buildEnvironment(
            String homeDir,
            String configDir,
            String tmpDir,
            String webKey,
            boolean lanEnabled,
            int gatewayPort) {
        return buildEnvironment(homeDir, configDir, tmpDir, webKey, lanEnabled,
                gatewayPort, null);
    }

    public static Map<String, String> buildEnvironment(
            String homeDir,
            String configDir,
            String tmpDir,
            String webKey,
            boolean lanEnabled,
            int gatewayPort,
            String proxyAddress) {
        return buildEnvironment(
                homeDir, configDir, tmpDir, webKey, lanEnabled, gatewayPort, proxyAddress, null);
    }

    public static Map<String, String> buildEnvironment(
            String homeDir,
            String configDir,
            String tmpDir,
            String webKey,
            boolean lanEnabled,
            int gatewayPort,
            String proxyAddress,
            String bunBinaryPath) {
        Map<String, String> environment = new LinkedHashMap<>();
        environment.put("HOME", homeDir);
        environment.put("USERPROFILE", homeDir);
        environment.put("XDG_CONFIG_HOME", configDir);
        environment.put("TMPDIR", tmpDir);
        environment.put("MAGPIE_WEB_KEY", webKey);
        environment.put(
                "MAGPIE_ADDR",
                (lanEnabled ? "0.0.0.0:" : "127.0.0.1:") + gatewayPort);
        if (proxyAddress != null && !proxyAddress.trim().isEmpty()) {
            // Android resolves the hostname from its Java runtime; the native
            // process only connects to this loopback forward proxy.
            environment.put("HTTP_PROXY", proxyAddress);
            environment.put("HTTPS_PROXY", proxyAddress);
            environment.put("ALL_PROXY", proxyAddress);
            environment.put("NO_PROXY", "127.0.0.1,localhost,::1");
            environment.put("NODE_USE_ENV_PROXY", "1");
        }
        if (bunBinaryPath != null && !bunBinaryPath.trim().isEmpty()) {
            // Android 10+ W^X blocks execve in app writable cache dirs; point Magpie
            // to the bundled jniLibs Bun binary so JS/TS plugins run natively.
            environment.put("MAGPIE_BUN", bunBinaryPath.trim());
        }
        return Collections.unmodifiableMap(environment);
    }

    public static String generateWebKey() {
        SecureRandom random = new SecureRandom();
        StringBuilder key = new StringBuilder(WEB_KEY_LENGTH);
        for (int index = 0; index < WEB_KEY_LENGTH; index++) {
            key.append(TOKEN_ALPHABET.charAt(random.nextInt(TOKEN_ALPHABET.length())));
        }
        return key.toString();
    }
}
