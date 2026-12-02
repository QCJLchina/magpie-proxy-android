package com.magpie.proxy.service;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.crypto.Cipher;
import javax.crypto.CipherOutputStream;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ConfigBackupManagerTest {
    private File root;
    private File config;
    private File work;

    @Before
    public void setUp() throws Exception {
        root = Files.createTempDirectory("magpie-backup-test").toFile();
        config = new File(root, "config/magpie");
        work = new File(root, "work");
        assertTrue(config.mkdirs());
        assertTrue(work.mkdirs());
        write("providers.json", "{\"providers\":[{\"id\":\"deepseek\"}]}");
        write("settings.json", "{\"theme\":\"dark\"}");
        write("usage.jsonl", "must not migrate");
        write("routing/2026.jsonl", "must not migrate");
        assertTrue(new File(config, "plugins/node_modules/pkg").mkdirs());
        write("plugins/node_modules/pkg/index.mjs", "export const ok = true");
        write("icons/icon.svg", "<svg/>");
    }

    @After
    public void tearDown() {
        delete(root);
    }

    @Test
    public void exportsOnlyConfigAndEncryptsIt() throws Exception {
        File backup = new File(root, "portable.magpie");
        ConfigBackupManager manager = new ConfigBackupManager(config, work);
        manager.exportTo(backup, "strong-pass");

        assertTrue(backup.isFile());
        byte[] bytes = Files.readAllBytes(backup.toPath());
        String head = new String(bytes, 0, 7, StandardCharsets.US_ASCII);
        assertEquals("MGPBK1\n", head);
        String whole = new String(bytes, StandardCharsets.ISO_8859_1);
        assertFalse(whole.contains("deepseek"));
        assertFalse(whole.contains("usage.jsonl"));
    }

    @Test
    public void roundTripsConfigWithoutHistory() throws Exception {
        File backup = new File(root, "portable.magpie");
        ConfigBackupManager manager = new ConfigBackupManager(config, work);
        manager.exportTo(backup, "strong-pass");

        File target = new File(root, "target/magpie");
        assertTrue(target.mkdirs());
        new ConfigBackupManager(target, work).importFrom(backup, "strong-pass");

        assertTrue(new File(target, "providers.json").isFile());
        assertTrue(new File(target, "settings.json").isFile());
        assertTrue(new File(target, "plugins/node_modules/pkg/index.mjs").isFile());
        assertTrue(new File(target, "icons/icon.svg").isFile());
        assertFalse(new File(target, "usage.jsonl").exists());
        assertFalse(new File(target, "routing").exists());
    }

    @Test
    public void rejectsWrongPasswordAndUnsafeZipEntries() throws Exception {
        File backup = new File(root, "portable.magpie");
        ConfigBackupManager manager = new ConfigBackupManager(config, work);
        manager.exportTo(backup, "strong-pass");

        boolean wrongPassword = false;
        try {
            manager.importFrom(backup, "wrong-pass");
        } catch (Exception expected) {
            wrongPassword = true;
        }
        assertTrue(wrongPassword);

        File malicious = new File(root, "malicious.magpie");
        makeEncryptedZip(malicious, "../outside.json", "{}", "strong-pass");
        boolean unsafe = false;
        try {
            manager.importFrom(malicious, "strong-pass");
        } catch (Exception expected) {
            unsafe = true;
        }
        assertTrue(unsafe);
    }

    private void makeEncryptedZip(File destination, String name, String body, String password)
            throws Exception {
        File zip = new File(root, "malicious.zip");
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip))) {
            out.putNextEntry(new ZipEntry("manifest.json"));
            out.write("{\"format\":1}".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
            out.putNextEntry(new ZipEntry(name));
            out.write(body.getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        byte[] salt = new byte[16];
        byte[] iv = new byte[12];
        byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(new PBEKeySpec(password.toCharArray(), salt, 120_000, 256))
                .getEncoded();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"),
                new GCMParameterSpec(128, iv));
        try (FileOutputStream raw = new FileOutputStream(destination)) {
            raw.write("MGPBK1\n".getBytes(StandardCharsets.US_ASCII));
            raw.write(salt);
            raw.write(iv);
            try (CipherOutputStream encrypted = new CipherOutputStream(raw, cipher);
                 java.io.FileInputStream input = new java.io.FileInputStream(zip)) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    encrypted.write(buffer, 0, count);
                }
            }
        }
    }

    private void write(String path, String body) throws Exception {
        File file = new File(config, path);
        File parent = file.getParentFile();
        if (parent != null) assertTrue(parent.exists() || parent.mkdirs());
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(body.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void delete(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) delete(child);
        }
        file.delete();
    }
}
