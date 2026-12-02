package com.magpie.proxy.service;

import org.junit.Assert;
import org.junit.Test;

import java.util.List;
import java.util.Map;

public class ConfigManagerLogicTest {

    private static final String BINARY = "/data/app/libmagpie.so";

    @Test
    public void buildCommandLine_localMode_bindsWebPageToLoopback() {
        List<String> command = ConfigCommand.buildCommandLine(BINARY, false, 3430);

        Assert.assertEquals(
                "[" + BINARY + ", web, --no-open, --addr, 127.0.0.1:3430]",
                command.toString());
    }

    @Test
    public void buildCommandLine_lanMode_bindsWebPageAndAddsLanFlag() {
        List<String> command = ConfigCommand.buildCommandLine(BINARY, true, 3430);

        Assert.assertEquals(
                "[" + BINARY + ", web, --no-open, --addr, 0.0.0.0:3430, --lan]",
                command.toString());
    }

    @Test
    public void buildEnvironment_localMode_keepsGatewayOnLoopback() {
        Map<String, String> environment = environment(false);

        Assert.assertEquals(
                "127.0.0.1:3425",
                environment.get("MAGPIE_ADDR"));
        Assert.assertEquals(
                "/home/.config",
                environment.get("XDG_CONFIG_HOME"));
    }

    @Test
    public void buildEnvironment_lanMode_exposesOnlyRequestedGatewayPort() {
        Map<String, String> environment = environment(true);

        Assert.assertEquals(
                "0.0.0.0:3425",
                environment.get("MAGPIE_ADDR"));
    }

    @Test
    public void buildEnvironment_localProxy_keepsLoopbackAndUpstreamConnected() {
        Map<String, String> environment = ConfigCommand.buildEnvironment(
                "/home",
                "/home/.config",
                "/tmp",
                "test-web-key-0123456789",
                false,
                3425,
                "http://127.0.0.1:4567");

        Assert.assertEquals("http://127.0.0.1:4567", environment.get("HTTPS_PROXY"));
        Assert.assertEquals("http://127.0.0.1:4567", environment.get("HTTP_PROXY"));
        Assert.assertTrue(environment.get("NO_PROXY").contains("127.0.0.1"));
    }

    @Test
    public void generateWebKey_returnsManagedKeyLengthAndAlphabet() {
        String key = ConfigCommand.generateWebKey();

        Assert.assertEquals(24, key.length());
        Assert.assertTrue(
                "MAGPIE_WEB_KEY must use letters and digits only",
                key.matches("[A-Za-z0-9]+"));
    }

    @Test
    public void buildEnvironment_setsBundledBunBinaryWhenProvided() {
        Map<String, String> env = ConfigCommand.buildEnvironment(
                "/home", "/home/.config", "/tmp", "test-web-key-0123456789", false, 3425,
                "http://127.0.0.1:4567", "/data/app/lib/arm64/libmagpie_bun.so");

        Assert.assertEquals(
                "/data/app/lib/arm64/libmagpie_bun.so",
                env.get("MAGPIE_BUN"));
    }

    private static Map<String, String> environment(boolean lanEnabled) {
        return ConfigCommand.buildEnvironment(
                "/home",
                "/home/.config",
                "/tmp",
                "test-web-key-0123456789",
                lanEnabled,
                3425);
    }
}
