package com.magpie.proxy.service;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.CipherOutputStream;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Encrypted, portable configuration migration. Usage logs, session history,
 * runtime caches and desktop-only state are deliberately excluded.
 */
public final class ConfigBackupManager {
    public static final String EXTENSION = ".magpie";
    private static final byte[] MAGIC = "MGPBK1\n".getBytes(StandardCharsets.US_ASCII);
    private static final int SALT_BYTES = 16;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int ITERATIONS = 120_000;
    private static final int MAX_ENTRIES = 4_000;
    private static final long MAX_EXTRACTED_BYTES = 64L * 1024L * 1024L;

    private static final Set<String> CONFIG_FILES = new HashSet<>(Arrays.asList(
            "providers.json",
            "logins.json",
            "plugin-auth.json",
            "plugin-providers.json",
            "plugin-checkin.json",
            "plugin-icons.json",
            "plugin-tools.json",
            "plugins.json",
            "plugins.yml",
            "settings.json",
            "stash.json",
            "migrations.json",
            "affinity.json",
            "served.json",
            "quotas.json",
            "quota-history.json",
            "credits-daily.json",
            "workbuddy-checkin.json",
            "client-shapes.json",
            "codex-portable.json",
            "codex-agent-versions.json",
            "library.json"
    ));
    private static final String[] CONFIG_DIRS = {
            "plugins/",
            "icons/",
            "library/",
            "masking/"
    };

    private final File configDir;
    private final File workingDir;

    public ConfigBackupManager(File configDir, File workingDir) {
        this.configDir = configDir;
        this.workingDir = workingDir;
    }

    public File exportTo(File destination, String password) throws Exception {
        validatePassword(password);
        if (!workingDir.exists() && !workingDir.mkdirs()) {
            throw new IOException("cannot create temporary directory");
        }
        File zip = File.createTempFile("magpie-config-", ".zip", workingDir);
        File encrypted = File.createTempFile("magpie-config-", ".tmp", workingDir);
        try {
            writePlainArchive(zip);
            encrypt(zip, encrypted, password);
            if (destination.exists() && !destination.delete()) {
                throw new IOException("cannot replace destination");
            }
            if (!encrypted.renameTo(destination) && !copyFile(encrypted, destination)) {
                throw new IOException("cannot write destination");
            }
            return destination;
        } finally {
            zip.delete();
            encrypted.delete();
        }
    }

    public void importFrom(File source, String password) throws Exception {
        validatePassword(password);
        if (!workingDir.exists() && !workingDir.mkdirs()) {
            throw new IOException("cannot create temporary directory");
        }
        File decrypted = File.createTempFile("magpie-import-", ".zip", workingDir);
        File staging = new File(workingDir, "staging-" + System.nanoTime());
        try {
            decrypt(source, decrypted, password);
            extractSafely(decrypted, staging);
            File manifest = new File(staging, "manifest.json");
            if (!manifest.isFile()) {
                throw new IOException("migration manifest is missing");
            }
            JSONObject json = new JSONObject(readText(manifest, 64 * 1024));
            if (json.optInt("format", 0) != 1) {
                throw new IOException("unsupported migration format");
            }

            backupCurrent("before-import");
            copyTree(staging, configDir);
        } finally {
            decrypted.delete();
            deleteTree(staging);
        }
    }

    public File exportPortablePlainArchive(File destination) throws Exception {
        writePlainArchive(destination);
        return destination;
    }

    public void importPortablePlainArchive(File source) throws Exception {
        File staging = new File(workingDir, "plain-" + System.nanoTime());
        try {
            extractSafely(source, staging);
            File manifest = new File(staging, "manifest.json");
            if (!manifest.isFile()) throw new IOException("migration manifest is missing");
            JSONObject json = new JSONObject(readText(manifest, 64 * 1024));
            if (json.optInt("format", 0) != 1) {
                throw new IOException("unsupported migration format");
            }
            backupCurrent("before-import");
            copyTree(staging, configDir);
        } finally {
            deleteTree(staging);
        }
    }

    public File latestExport(File directory) {
        if (directory == null || !directory.isDirectory()) return null;
        File[] files = directory.listFiles((dir, name) ->
                name.endsWith(EXTENSION) && !name.startsWith("."));
        if (files == null || files.length == 0) return null;
        List<File> sorted = new ArrayList<>();
        Collections.addAll(sorted, files);
        sorted.sort(Comparator.comparingLong(File::lastModified).reversed());
        return sorted.get(0);
    }

    public File backupCurrent(String reason) throws IOException {
        File dir = new File(configDir.getParentFile(),
                "config-backups");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("cannot create backup directory");
        }
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                .format(new java.util.Date());
        File backup = new File(dir, reason + "-" + stamp + ".zip");
        writePlainArchive(backup);
        return backup;
    }

    private void writePlainArchive(File destination) throws IOException {
        List<File> files = collectConfigFiles();
        try (ZipOutputStream zip = new ZipOutputStream(
                new BufferedOutputStream(new FileOutputStream(destination)))) {
            zip.setLevel(6);
            JSONObject manifest = new JSONObject();
            try {
                manifest.put("format", 1);
                manifest.put("createdAt", System.currentTimeMillis());
                manifest.put("fileCount", files.size());
            } catch (Exception e) {
                throw new IOException(e);
            }
            putBytes(zip, "manifest.json",
                    manifest.toString().getBytes(StandardCharsets.UTF_8));
            for (File file : files) {
                String path = relativePath(configDir, file);
                ZipEntry entry = new ZipEntry(path);
                entry.setTime(file.lastModified());
                zip.putNextEntry(entry);
                try (InputStream input = new BufferedInputStream(new FileInputStream(file))) {
                    copy(input, zip);
                }
                zip.closeEntry();
            }
        }
    }

    private List<File> collectConfigFiles() {
        List<File> result = new ArrayList<>();
        for (String name : CONFIG_FILES) {
            File file = new File(configDir, name);
            if (file.isFile()) result.add(file);
        }
        for (String dir : CONFIG_DIRS) {
            collectTree(new File(configDir, dir), result);
        }
        result.sort(Comparator.comparing(f -> relativePath(configDir, f)));
        return result;
    }

    private void collectTree(File file, List<File> result) {
        if (file == null || !file.exists()) return;
        if (file.isFile()) {
            String path = relativePath(configDir, file);
            if (isAllowedPath(path)) result.add(file);
            return;
        }
        File[] children = file.listFiles();
        if (children == null) return;
        for (File child : children) collectTree(child, result);
    }

    private void encrypt(File source, File destination, String password) throws Exception {
        byte[] salt = randomBytes(SALT_BYTES);
        byte[] iv = randomBytes(IV_BYTES);
        Cipher cipher = cipher(Cipher.ENCRYPT_MODE, password, salt, iv);
        try (OutputStream raw = new BufferedOutputStream(new FileOutputStream(destination))) {
            raw.write(MAGIC);
            raw.write(salt);
            raw.write(iv);
            try (CipherOutputStream encrypted = new CipherOutputStream(raw, cipher);
                 InputStream input = new BufferedInputStream(new FileInputStream(source))) {
                copy(input, encrypted);
            }
        }
    }

    private void decrypt(File source, File destination, String password) throws Exception {
        try (InputStream raw = new BufferedInputStream(new FileInputStream(source))) {
            byte[] magic = new byte[MAGIC.length];
            readFully(raw, magic);
            if (!Arrays.equals(MAGIC, magic)) {
                throw new IOException("not a Magpie migration file");
            }
            byte[] salt = new byte[SALT_BYTES];
            byte[] iv = new byte[IV_BYTES];
            readFully(raw, salt);
            readFully(raw, iv);
            Cipher cipher = cipher(Cipher.DECRYPT_MODE, password, salt, iv);
            long total = 0;
            try (CipherInputStream clear = new CipherInputStream(raw, cipher);
                 OutputStream output = new BufferedOutputStream(new FileOutputStream(destination))) {
                byte[] buffer = new byte[16 * 1024];
                int count;
                while ((count = clear.read(buffer)) != -1) {
                    total += count;
                    if (total > MAX_EXTRACTED_BYTES) {
                        throw new IOException("migration archive is too large");
                    }
                    output.write(buffer, 0, count);
                }
            }
        }
    }

    private Cipher cipher(int mode, String password, byte[] salt, byte[] iv) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256);
        byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).getEncoded();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
        return cipher;
    }

    private void extractSafely(File archive, File staging) throws IOException {
        if (!staging.mkdirs() && !staging.isDirectory()) {
            throw new IOException("cannot create staging directory");
        }
        int entries = 0;
        long total = 0;
        try (ZipInputStream zip = new ZipInputStream(
                new BufferedInputStream(new FileInputStream(archive)))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > MAX_ENTRIES) {
                    throw new IOException("too many migration entries");
                }
                String name = entry.getName();
                if (entry.isDirectory()) {
                    File dir = new File(staging, name);
                    String root = staging.getCanonicalPath() + File.separator;
                    if (!dir.getCanonicalPath().startsWith(root)) {
                        throw new IOException("migration directory escapes destination");
                    }
                    if (!dir.exists() && !dir.mkdirs()) {
                        throw new IOException("cannot create migration directory");
                    }
                    continue;
                }
                if (!isAllowedPath(name)) {
                    throw new IOException("unsafe migration entry: " + name);
                }
                File target = new File(staging, name);
                String root = staging.getCanonicalPath() + File.separator;
                if (!target.getCanonicalPath().startsWith(root)) {
                    throw new IOException("migration entry escapes destination");
                }
                File parent = target.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                    throw new IOException("cannot create migration directory");
                }
                try (OutputStream output = new BufferedOutputStream(new FileOutputStream(target))) {
                    byte[] buffer = new byte[16 * 1024];
                    int count;
                    while ((count = zip.read(buffer)) != -1) {
                        total += count;
                        if (total > MAX_EXTRACTED_BYTES) {
                            throw new IOException("migration contents are too large");
                        }
                        output.write(buffer, 0, count);
                    }
                }
            }
        }
    }

    private boolean isAllowedPath(String path) {
        if (path == null || path.isEmpty() || path.startsWith("/")
                || path.contains("\\") || path.contains("..")) {
            return false;
        }
        if ("manifest.json".equals(path) || CONFIG_FILES.contains(path)) {
            return true;
        }
        for (String dir : CONFIG_DIRS) {
            if (path.startsWith(dir) && path.length() > dir.length()) return true;
        }
        return false;
    }

    private void copyTree(File source, File destination) throws IOException {
        File[] children = source.listFiles();
        if (children == null) return;
        for (File child : children) {
            File target = new File(destination, child.getName());
            if (child.isDirectory()) {
                if (!target.exists() && !target.mkdirs()) {
                    throw new IOException("cannot create config directory");
                }
                copyTree(child, target);
            } else if (child.isFile()) {
                File parent = target.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                    throw new IOException("cannot create config directory");
                }
                if (!copyFile(child, target)) {
                    throw new IOException("cannot write config file");
                }
            }
        }
    }

    private boolean copyFile(File source, File destination) throws IOException {
        try (InputStream input = new BufferedInputStream(new FileInputStream(source));
             OutputStream output = new BufferedOutputStream(new FileOutputStream(destination))) {
            copy(input, output);
            return true;
        }
    }

    private void copy(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[16 * 1024];
        int count;
        while ((count = input.read(buffer)) != -1) {
            output.write(buffer, 0, count);
        }
    }

    private String relativePath(File root, File file) {
        String rootPath = root.getAbsolutePath();
        String path = file.getAbsolutePath();
        if (!path.startsWith(rootPath + File.separator)) {
            throw new IllegalArgumentException("file outside config directory");
        }
        return path.substring(rootPath.length() + 1).replace(File.separatorChar, '/');
    }

    private String readText(File file, long limit) throws IOException {
        if (file.length() > limit) throw new IOException("manifest is too large");
        try (InputStream input = new FileInputStream(file);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            copy(input, output);
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static byte[] randomBytes(int length) {
        byte[] bytes = new byte[length];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }

    private static void readFully(InputStream input, byte[] target) throws IOException {
        int offset = 0;
        while (offset < target.length) {
            int count = input.read(target, offset, target.length - offset);
            if (count < 0) throw new IOException("migration file is truncated");
            offset += count;
        }
    }

    private static void putBytes(ZipOutputStream zip, String name, byte[] bytes)
            throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }

    private static void validatePassword(String password) {
        if (password == null || password.length() < 8) {
            throw new IllegalArgumentException("迁移密码至少需要 8 位");
        }
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteTree(child);
        }
        file.delete();
    }
}
