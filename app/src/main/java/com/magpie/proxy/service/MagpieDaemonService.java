package com.magpie.proxy.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import com.magpie.proxy.MagpieApp;
import com.magpie.proxy.R;
import com.magpie.proxy.network.LocalForwardProxy;
import com.magpie.proxy.network.NetworkHelper;
import com.magpie.proxy.ui.MainActivity;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Set;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MagpieDaemonService extends Service {

    private static final String TAG = "MagpieDaemonService";
    private static final int NOTIFICATION_ID = 1001;
    private static final String LIVE_CHANNEL_ID = "magpie_live_monitor";
    private static final long USAGE_POLL_MS = 30_000L;
    private static final int MAX_LOG_HISTORY = 250;

    public static final String ACTION_START = "com.magpie.proxy.ACTION_START";
    public static final String ACTION_STOP = "com.magpie.proxy.ACTION_STOP";
    public static final String ACTION_RESTART = "com.magpie.proxy.ACTION_RESTART";
    public static final String ACTION_PAUSE = "com.magpie.proxy.ACTION_PAUSE";
    public static final String ACTION_RESUME = "com.magpie.proxy.ACTION_RESUME";
    public static final String ACTION_TOGGLE_PAUSE = "com.magpie.proxy.ACTION_TOGGLE_PAUSE";

    public interface OnLogListener {
        void onLog(String level, String message);
        void onStateChanged(DaemonPhase phase);
        default void onUsageChanged() {
        }
    }

    private final IBinder binder = new LocalBinder();
    private ConfigManager configManager;
    private Process magpieProcess;
    private PowerManager.WakeLock wakeLock;
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<OnLogListener> logListeners = new ArrayList<>();
    private final Deque<LogEntry> logHistory = new ArrayDeque<>();
    private volatile boolean isRunning = false;
    private volatile boolean paused = false;
    private volatile DaemonPhase phase = DaemonPhase.STOPPED;
    private volatile long startedAtMillis = 0L;
    private boolean hasStartedForeground = false;
    private int startGeneration = 0;
    private volatile UsageSnapshot usageSnapshot = UsageSnapshot.empty();
    private LocalForwardProxy localProxy;

    public static final class LogEntry {
        public final long timestampMillis;
        public final String level;
        public final String message;

        public LogEntry(long timestampMillis, String level, String message) {
            this.timestampMillis = timestampMillis;
            this.level = level;
            this.message = message;
        }
    }

    public class LocalBinder extends Binder {
        public MagpieDaemonService getService() {
            return MagpieDaemonService.this;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createLiveNotificationChannel();
        configManager = new ConfigManager(this);
        localProxy = new LocalForwardProxy();
        paused = configManager.isPaused();
        phase = paused ? DaemonPhase.PAUSED : DaemonPhase.STOPPED;
        if (!paused) {
            acquireWakeLock();
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;

        // Android 14+ / 17 严格前台服务要求：必须声明对应的 foregroundServiceType
        startForegroundWithNotification();

        if (ACTION_STOP.equals(action)) {
            stopMagpieProcess();
            stopForeground(STOP_FOREGROUND_REMOVE);
            hasStartedForeground = false;
            stopSelf();
            return START_NOT_STICKY;
        } else if (ACTION_PAUSE.equals(action)) {
            pauseDaemon();
        } else if (ACTION_RESUME.equals(action)) {
            resumeDaemon();
        } else if (ACTION_TOGGLE_PAUSE.equals(action)) {
            if (paused) {
                resumeDaemon();
            } else {
                pauseDaemon();
            }
        } else if (ACTION_RESTART.equals(action)) {
            restartDaemon();
        } else if (paused) {
            // START_STICKY must not silently undo an explicit pause.
            notifyPhaseChanged();
        } else if (!isRunning) {
            startMagpieProcess();
        }

        return START_STICKY;
    }

    private void startForegroundWithNotification() {
        Intent notificationIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this, 0, notificationIntent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
        );

        Intent stopIntent = new Intent(this, MagpieDaemonService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPendingIntent = PendingIntent.getForegroundService(
                this, 1, stopIntent,
                PendingIntent.FLAG_IMMUTABLE
        );

        Intent toggleIntent = new Intent(this, MagpieDaemonService.class);
        toggleIntent.setAction(ACTION_TOGGLE_PAUSE);
        PendingIntent togglePendingIntent = PendingIntent.getForegroundService(
                this, 2, toggleIntent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
        );

        String localIp = NetworkHelper.getLocalIpAddress(this);
        UsageSnapshot snapshot = usageSnapshot;
        String title = paused
                ? "Magpie · 已暂停 · " + snapshot.compactTokens() + " tokens"
                : "Magpie · " + summaryLine();
        String compact = paused
                ? "端口已释放，配置与密钥保留"
                : recentCallLine();
        String expanded = paused
                ? "转发已暂停，点击继续运行。\n今日 " + snapshot.calls + " 次调用 · "
                        + snapshot.compactTokens() + " tokens"
                : summaryLine() + "\n" + recentCallDetails();

        NotificationCompat.Builder builder = new NotificationCompat.Builder(
                this, paused ? MagpieApp.CHANNEL_ID : LIVE_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle(title)
                .setContentText(compact)
                .setStyle(new NotificationCompat.BigTextStyle()
                        .bigText(expanded)
                        .setSummaryText("端口 " + configManager.getGatewayPort()
                                + " · " + localIp))
                .setContentIntent(pendingIntent)
                .addAction(
                        paused ? android.R.drawable.ic_media_play : android.R.drawable.ic_media_pause,
                        paused ? "恢复" : "暂停",
                        togglePendingIntent)
                .addAction(android.R.drawable.ic_delete, getString(R.string.action_stop), stopPendingIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC);
        if (!paused) {
            builder.setSilent(true);
        }
        Notification notification = builder.build();

        if (hasStartedForeground && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            // Before Android 12, startForeground() may keep the previous
            // notification. Updating by ID keeps pause/resume in sync.
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.notify(NOTIFICATION_ID, notification);
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Android 14+ / 17 需要指定 FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        hasStartedForeground = true;
    }

    private void createLiveNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) return;
        NotificationChannel channel = new NotificationChannel(
                LIVE_CHANNEL_ID,
                "Magpie 运行状态",
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("今日调用量、Token 与最近一次请求");
        channel.setShowBadge(false);
        channel.setSound(null, null);
        channel.enableVibration(false);
        manager.createNotificationChannel(channel);
    }

    private String summaryLine() {
        UsageSnapshot s = usageSnapshot;
        String status = phase == DaemonPhase.RUNNING ? "运行中" : "启动中";
        String line = status + " · 今日 " + s.calls + " 次 · "
                + s.compactTokens() + " tokens";
        return s.errors > 0 ? line + " · " + s.errors + " 失败" : line;
    }

    private String recentCallLine() {
        UsageSnapshot s = usageSnapshot;
        if (!s.hasRecentCall()) {
            return "等待第一次请求 · 端口 " + configManager.getGatewayPort();
        }
        StringBuilder out = new StringBuilder();
        out.append(s.lastAgent.isEmpty() ? "未知客户端" : s.lastAgent)
                .append(" → ")
                .append(s.lastModelLabel.isEmpty() ? s.lastModel : s.lastModelLabel);
        if (s.lastFailed()) {
            out.append(" · ").append(s.lastStatus).append(" 失败");
        } else if (!s.compactMillis().isEmpty()) {
            out.append(" · ").append(s.compactMillis());
        }
        if (s.lastTokens > 0) {
            out.append(" · ").append(s.compactCallTokens()).append(" tok");
        }
        return out.toString();
    }

    private String recentCallDetails() {
        UsageSnapshot s = usageSnapshot;
        if (!s.hasRecentCall()) {
            return "等待第一次请求。今日调用、Token 和最近模型会显示在这里。";
        }
        StringBuilder out = new StringBuilder();
        String callTime = s.compactTime(java.util.TimeZone.getDefault());
        if (!callTime.isEmpty()) {
            out.append(callTime).append("  ");
        }
        out.append(recentCallLine());
        if (!s.lastProvider.isEmpty()) {
            out.append("\n服务商 ").append(s.lastProvider);
        }
        if (!s.compactTtft().isEmpty()) {
            out.append(" · 首字 ").append(s.compactTtft());
        }
        if (s.lastStatus > 0) {
            out.append(" · HTTP ").append(s.lastStatus);
        }
        if (!s.lastError.isEmpty()) {
            out.append("\n错误 ").append(s.lastError);
        }
        return out.toString();
    }

    private synchronized void startMagpieProcess() {
        if (isRunning || paused) return;

        repairExecutablePermissions();
        File binary = configManager.getMagpieBinary();
        if (!binary.exists()) {
            phase = DaemonPhase.STOPPED;
            notifyLog("error", "Native 二进制文件未找到: " + binary.getAbsolutePath());
            updateNotification();
            return;
        }

        final int generation = ++startGeneration;
        acquireWakeLock();
        phase = DaemonPhase.STARTING;
        notifyPhaseChanged();
        executor.execute(() -> {
            Process started = null;
            try {
                notifyLog("info", "启动底层 Magpie 进程: " + binary.getAbsolutePath());
                String proxyUrl = localProxy.start();
                ProcessBuilder pb = new ProcessBuilder(configManager.buildCommandLine());
                Map<String, String> env = pb.environment();
                env.putAll(configManager.buildEnvironment(proxyUrl));
                pb.directory(configManager.getHomeDir());
                pb.redirectErrorStream(true);

                started = pb.start();
                synchronized (MagpieDaemonService.this) {
                    if (generation != startGeneration || paused) {
                        destroyProcessTree(started);
                        return;
                    }
                    magpieProcess = started;
                    isRunning = true;
                    phase = DaemonPhase.RUNNING;
                    startedAtMillis = System.currentTimeMillis();
                }
                notifyPhaseChanged();
                updateNotification();
                startUsagePolling(generation);

                // 读取输出日志
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(started.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        Log.d(TAG, line);
                        notifyLog("info", line);
                    }
                }

                int exitCode = started.waitFor();
                if (generation == startGeneration && !paused) {
                    notifyLog("warn", "Magpie 进程退出，退出码: " + exitCode);
                }
            } catch (Exception e) {
                if (generation == startGeneration && !paused) {
                    notifyLog("error", "Magpie 启动异常: " + e.getMessage());
                }
            } finally {
                synchronized (MagpieDaemonService.this) {
                    if (generation == startGeneration) {
                        magpieProcess = null;
                        isRunning = false;
                        startedAtMillis = 0L;
                        if (!paused) {
                            phase = DaemonPhase.STOPPED;
                        }
                    }
                }
                if (generation == startGeneration) {
                    notifyPhaseChanged();
                    updateNotification();
                }
            }
        });

        // 异步等待就绪并检测健康状态
        pollGatewayHealth(generation, configManager.getGatewayPort());
    }

    private void repairExecutablePermissions() {
        File bunDir = new File(configManager.getHomeDir(),
                ".cache/magpie/bun");
        File[] versions = bunDir.listFiles();
        if (versions == null) return;
        for (File version : versions) {
            File executable = new File(version, "magpie-bun");
            if (!executable.isFile()) continue;
            try {
                Set<PosixFilePermission> permissions =
                        Files.getPosixFilePermissions(executable.toPath());
                permissions.add(PosixFilePermission.OWNER_READ);
                permissions.add(PosixFilePermission.OWNER_WRITE);
                permissions.add(PosixFilePermission.OWNER_EXECUTE);
                permissions.add(PosixFilePermission.GROUP_READ);
                permissions.add(PosixFilePermission.GROUP_EXECUTE);
                Files.setPosixFilePermissions(executable.toPath(), permissions);
                notifyLog("info", "已修复插件运行时执行权限");
            } catch (Exception e) {
                notifyLog("warn", "插件运行时权限修复失败: " + e.getMessage());
            }
        }
    }

    private void pollGatewayHealth(int generation, int port) {
        executor.execute(() -> {
            int retries = 15;
            while (retries-- > 0 && generation == startGeneration && !paused) {
                try {
                    Thread.sleep(800);
                    if (generation != startGeneration || paused) {
                        return;
                    }
                    URL url = new URL("http://127.0.0.1:" + port + "/v1/models");
                    HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                    try {
                        conn.setConnectTimeout(1000);
                        conn.setReadTimeout(1000);
                        conn.setRequestProperty("Authorization", "Bearer magpie");
                        int code = conn.getResponseCode();
                        if (code == 200 || code == 401 || code == 403) {
                            if (generation == startGeneration && !paused) {
                                notifyLog("info", "网关端口就绪，HTTP 响应码: " + code);
                            }
                            return;
                        }
                    } finally {
                        conn.disconnect();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (Exception ignored) {
                }
            }
        });
    }

    private void startUsagePolling(int generation) {
        executor.execute(() -> {
            while (generation == startGeneration && !paused) {
                refreshUsageSnapshot();
                try {
                    Thread.sleep(USAGE_POLL_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        });
    }

    private void refreshUsageSnapshot() {
        try {
            String cookie = "magpie_web_" + configManager.getWebPort()
                    + "=" + configManager.getWebKey();
            String usageBody = httpGet(
                    "http://127.0.0.1:" + configManager.getWebPort()
                            + "/api/usage?period=today", cookie);
            String providersBody = null;
            try {
                providersBody = httpGet(
                        "http://127.0.0.1:" + configManager.getWebPort()
                                + "/api/providers", cookie);
            } catch (Exception ignored) {
            }
            usageSnapshot = UsageSnapshot.parse(usageBody, providersBody);
            notifyUsageChanged();
            updateNotification();
        } catch (Exception ignored) {
            // Keep the last good snapshot during startup/restart.
        }
    }

    private String httpGet(String address, String cookie) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        try {
            connection.setConnectTimeout(1500);
            connection.setReadTimeout(2500);
            connection.setRequestProperty("Cookie", cookie);
            int status = connection.getResponseCode();
            if (status != 200) {
                throw new IllegalStateException("HTTP " + status);
            }
            try (InputStream input = connection.getInputStream();
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    output.write(buffer, 0, read);
                }
                return output.toString(StandardCharsets.UTF_8.name());
            }
        } finally {
            connection.disconnect();
        }
    }

    private synchronized void stopMagpieProcess() {
        startGeneration++;
        Process process = magpieProcess;
        magpieProcess = null;
        isRunning = false;
        startedAtMillis = 0L;
        destroyProcessTree(process);
        releaseWakeLock();
    }

    private void destroyProcessTree(Process process) {
        if (process == null) return;
        try {
            notifyLog("info", "正在停止 Magpie 网关进程...");
            process.destroyForcibly();
            process.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.e(TAG, "等待进程停止时被中断", e);
        } catch (Exception e) {
            Log.e(TAG, "停止进程异常", e);
        }
    }

    public void pauseDaemon() {
        synchronized (this) {
            paused = true;
            configManager.setPaused(true);
            stopMagpieProcess();
            phase = DaemonPhase.PAUSED;
        }
        notifyLog("warn", "网关已暂停：3425 与 3430 端口已释放，配置与密钥保留。");
        notifyPhaseChanged();
        updateNotification();
    }

    public void resumeDaemon() {
        synchronized (this) {
            if (!paused && isRunning) {
                return;
            }
            paused = false;
            configManager.setPaused(false);
        }
        notifyLog("info", "正在恢复网关...");
        startMagpieProcess();
        notifyPhaseChanged();
        updateNotification();
    }

    public void restartDaemon() {
        synchronized (this) {
            paused = false;
            configManager.setPaused(false);
            stopMagpieProcess();
        }
        startMagpieProcess();
        notifyPhaseChanged();
        updateNotification();
    }

    private void updateNotification() {
        mainHandler.post(this::startForegroundWithNotification);
    }

    private void acquireWakeLock() {
        if (wakeLock == null) {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MagpieProxy:DaemonWakeLock");
            }
        }
        if (wakeLock != null && !wakeLock.isHeld()) {
            wakeLock.acquire();
        }
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
            wakeLock = null;
        }
    }

    public boolean isDaemonRunning() {
        return isRunning;
    }

    public boolean isPaused() {
        return paused;
    }

    public DaemonPhase getPhase() {
        return phase;
    }

    public UsageSnapshot getUsageSnapshot() {
        return usageSnapshot;
    }

    public boolean getBunBinaryReady() {
        File bun = configManager.getBunBinary();
        return bun.isFile() && bun.canExecute();
    }

    public long getStartedAtMillis() {
        return startedAtMillis;
    }

    public List<LogEntry> getLogHistory() {
        synchronized (logHistory) {
            return Collections.unmodifiableList(new ArrayList<>(logHistory));
        }
    }

    public void clearLogHistory() {
        synchronized (logHistory) {
            logHistory.clear();
        }
    }

    public void refreshUsageNow() {
        executor.execute(this::refreshUsageSnapshot);
    }

    public ConfigManager getConfigManager() {
        return configManager;
    }

    public ConfigBackupManager getConfigBackupManager() {
        return new ConfigBackupManager(
                new File(configManager.getConfigDir(), "magpie"),
                new File(getCacheDir(), "config-migration"));
    }

    public void addLogListener(OnLogListener listener) {
        synchronized (logListeners) {
            if (!logListeners.contains(listener)) {
                logListeners.add(listener);
            }
        }
    }

    public void removeLogListener(OnLogListener listener) {
        synchronized (logListeners) {
            logListeners.remove(listener);
        }
    }

    private void notifyLog(String level, String msg) {
        LogEntry entry = new LogEntry(System.currentTimeMillis(), level, msg);
        synchronized (logHistory) {
            while (logHistory.size() >= MAX_LOG_HISTORY) {
                logHistory.removeFirst();
            }
            logHistory.addLast(entry);
        }
        mainHandler.post(() -> {
            synchronized (logListeners) {
                for (OnLogListener l : logListeners) {
                    l.onLog(level, msg);
                }
            }
        });
    }

    private void notifyPhaseChanged() {
        final DaemonPhase current = getPhase();
        mainHandler.post(() -> {
            synchronized (logListeners) {
                for (OnLogListener l : new ArrayList<>(logListeners)) {
                    l.onStateChanged(current);
                }
            }
        });
    }

    private void notifyUsageChanged() {
        mainHandler.post(() -> {
            synchronized (logListeners) {
                for (OnLogListener l : new ArrayList<>(logListeners)) {
                    l.onUsageChanged();
                }
            }
        });
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        stopMagpieProcess();
        phase = DaemonPhase.STOPPED;
        releaseWakeLock();
        if (localProxy != null) {
            localProxy.close();
            localProxy = new LocalForwardProxy();
        }
        hasStartedForeground = false;
        executor.shutdownNow();
        super.onDestroy();
    }
}
