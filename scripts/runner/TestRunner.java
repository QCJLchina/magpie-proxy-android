import java.util.*;

public class TestRunner {
    public static void main(String[] args) {
        System.out.println("=== 运行 Magpie Proxy Android 核心逻辑代码级测试 ===");

        // 1. 本机环境命令参数测试
        List<String> cmd1 = buildCmd("/data/app/libmagpie.so", false, 3430);
        assertEq("cmd1 length", 5, cmd1.size());
        assertEq("cmd1 addr", "127.0.0.1:3430", cmd1.get(4));

        // 2. 局域网反代命令参数测试
        List<String> cmd2 = buildCmd("/data/app/libmagpie.so", true, 3430);
        assertEq("cmd2 length", 6, cmd2.size());
        assertEq("cmd2 lan addr", "0.0.0.0:3430", cmd2.get(4));
        assertEq("cmd2 lan flag", "--lan", cmd2.get(5));

        // 3. 环境变量测试
        Map<String, String> env1 = buildEnv("/data/user/files", "webkey_xyz", false, 3425);
        assertEq("env HOME", "/data/user/files", env1.get("HOME"));
        assertEq("env ADDR", "127.0.0.1:3425", env1.get("MAGPIE_ADDR"));

        Map<String, String> env2 = buildEnv("/data/user/files", "webkey_xyz", true, 3425);
        assertEq("env LAN ADDR", "0.0.0.0:3425", env2.get("MAGPIE_ADDR"));

        System.out.println(">>> 所有核心逻辑代码级测试全部通过！<<<");
    }

    private static List<String> buildCmd(String bin, boolean lan, int port) {
        List<String> cmd = new ArrayList<>();
        cmd.add(bin);
        cmd.add("web");
        cmd.add("--no-open");
        if (lan) {
            cmd.add("--addr");
            cmd.add("0.0.0.0:" + port);
            cmd.add("--lan");
        } else {
            cmd.add("--addr");
            cmd.add("127.0.0.1:" + port);
        }
        return cmd;
    }

    private static Map<String, String> buildEnv(String home, String key, boolean lan, int port) {
        Map<String, String> env = new HashMap<>();
        env.put("HOME", home);
        env.put("MAGPIE_WEB_KEY", key);
        env.put("MAGPIE_ADDR", (lan ? "0.0.0.0:" : "127.0.0.1:") + port);
        return env;
    }

    private static void assertEq(String name, Object expected, Object actual) {
        if (!expected.equals(actual)) {
            System.err.println("FAIL: " + name + " expected [" + expected + "] but got [" + actual + "]");
            System.exit(1);
        } else {
            System.out.println("PASS: " + name + " -> " + actual);
        }
    }
}
