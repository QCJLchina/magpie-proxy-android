package com.magpie.proxy.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.content.res.Configuration;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.IBinder;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.snackbar.Snackbar;
import com.magpie.proxy.MagpieApp;
import com.magpie.proxy.R;
import com.magpie.proxy.api.MagpieApiClient;
import com.magpie.proxy.service.ConfigBackupManager;
import com.magpie.proxy.service.ConfigManager;
import com.magpie.proxy.service.DaemonPhase;
import com.magpie.proxy.service.MagpieDaemonService;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity
        implements MagpieDaemonService.OnLogListener, AppHost {

    private static final int REQUEST_IMPORT_CONFIG = 3102;

    private View rootContainer;
    private View topAppBar;
    private View bottomDockContainer;
    private TextView topBarTitle;
    private TextView topBarSubtitle;
    private TextView topStatusChip;
    private BottomNavigationView bottomNav;

    private MagpieDaemonService daemonService;
    private MagpieApiClient apiClient;
    private final ExecutorService ioExecutor = Executors.newCachedThreadPool();
    private boolean isBound = false;
    private long lastBackPressAt = 0L;
    private String pendingMigrationPassword;
    private int activeTabId = R.id.nav_dashboard;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName className, IBinder service) {
            MagpieDaemonService.LocalBinder binder = (MagpieDaemonService.LocalBinder) service;
            daemonService = binder.getService();
            apiClient = new MagpieApiClient(daemonService.getConfigManager());
            isBound = true;
            daemonService.addLogListener(MainActivity.this);
            updateTopStatusChip(daemonService.getPhase());
            refreshCurrentFragment();
        }

        @Override
        public void onServiceDisconnected(ComponentName arg0) {
            isBound = false;
            daemonService = null;
            apiClient = null;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        rootContainer = findViewById(R.id.rootContainer);
        topAppBar = findViewById(R.id.topAppBar);
        bottomDockContainer = findViewById(R.id.bottomDockContainer);
        topBarTitle = findViewById(R.id.topBarTitle);
        topBarSubtitle = findViewById(R.id.topBarSubtitle);
        topStatusChip = findViewById(R.id.topStatusChip);
        bottomNav = findViewById(R.id.bottomNav);

        applySystemBarInsets();
        configureSystemBars();
        initNavigation();
        startAndBindService();
        requestNotificationPermission();

        if (savedInstanceState == null) {
            showTab(R.id.nav_dashboard);
        }
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{android.Manifest.permission.POST_NOTIFICATIONS},
                    2001);
        }
    }

    private void configureSystemBars() {
        int nightFlags = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean isNight = nightFlags == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat insetsController =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        insetsController.setAppearanceLightStatusBars(!isNight);
        insetsController.setAppearanceLightNavigationBars(!isNight);
        getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);
        getWindow().setNavigationBarColor(android.graphics.Color.TRANSPARENT);
    }

    private Insets safeArea = Insets.NONE;
    private boolean keyboardOpen;

    private void applySystemBarInsets() {
        View shell = findViewById(R.id.contentShell);
        // Only the shell applies insets. The backdrop remains edge to edge.
        ViewCompat.setOnApplyWindowInsetsListener(bottomNav, (v, i) -> i);
        ViewCompat.setOnApplyWindowInsetsListener(rootContainer, (view, insets) -> {
            safeArea = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout()
                    | WindowInsetsCompat.Type.mandatorySystemGestures());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            safeArea = Insets.max(safeArea, ime);
            keyboardOpen = insets.isVisible(WindowInsetsCompat.Type.ime()) && ime.bottom > 0;
            updateWindowLayout(shell);
            return insets;
        });
        // Rotation and split-screen resizing can change bounds without changing insets.
        rootContainer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                updateWindowLayout(shell));
        ViewCompat.requestApplyInsets(rootContainer);
    }

    private void updateWindowLayout(View shell) {
        if (rootContainer.getWidth() == 0) return;
        float density = getResources().getDisplayMetrics().density;
        WindowLayout layout = new WindowLayout(rootContainer.getWidth(), rootContainer.getHeight(),
                density, getResources().getConfiguration().fontScale,
                safeArea.left, safeArea.top, safeArea.right, safeArea.bottom);
        shell.setPadding(layout.left, layout.top, layout.right, layout.bottom);
        topAppBar.setVisibility(keyboardOpen ? View.GONE : View.VISIBLE);
        bottomDockContainer.setVisibility(keyboardOpen ? View.GONE : View.VISIBLE);
        topBarSubtitle.setVisibility(layout.subtitle ? View.VISIBLE : View.GONE);
        int lines = layout.shortWindow ? 1 : 2;
        if (topBarTitle.getMaxLines() != lines) topBarTitle.setMaxLines(lines);
        int side = Math.round((layout.compact ? 4 : 14) * density);
        int gap = Math.round((layout.compact ? 4 : 10) * density);
        setBarMargins(topAppBar, side, gap, 0);
        setBarMargins(bottomDockContainer, side, 0, gap);
        bottomNav.setLabelVisibilityMode(layout.labels
                ? BottomNavigationView.LABEL_VISIBILITY_LABELED
                : BottomNavigationView.LABEL_VISIBILITY_UNLABELED);
        int minHeight = Math.round((layout.labels ? 72 : 52) * density);
        if (bottomNav.getMinimumHeight() != minHeight) bottomNav.setMinimumHeight(minHeight);
    }

    private static void setBarMargins(View bar, int side, int top, int bottom) {
        android.view.ViewGroup.MarginLayoutParams lp =
                (android.view.ViewGroup.MarginLayoutParams) bar.getLayoutParams();
        if (lp.getMarginStart() == side && lp.getMarginEnd() == side
                && lp.topMargin == top && lp.bottomMargin == bottom) return;
        lp.setMarginStart(side);
        lp.setMarginEnd(side);
        lp.topMargin = top;
        lp.bottomMargin = bottom;
        bar.setLayoutParams(lp);
    }

    private void initNavigation() {
        findViewById(R.id.btnTopRefresh).setOnClickListener(v -> {
            if (daemonService != null) {
                daemonService.refreshUsageNow();
            }
            refreshCurrentFragment();
            showMessage("正在同步网关数据");
        });
        bottomNav.setOnItemSelectedListener(item -> {
            showTab(item.getItemId());
            return true;
        });
    }

    private void showTab(int menuItemId) {
        activeTabId = menuItemId;
        String tag = "tab_" + menuItemId;
        Fragment target = getSupportFragmentManager().findFragmentByTag(tag);
        if (target == null) {
            target = createFragmentForTab(menuItemId);
        }
        getSupportFragmentManager()
                .beginTransaction()
                .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out)
                .replace(R.id.fragmentContainer, target, tag)
                .commit();
        updateTopBarTitle(menuItemId);
    }

    private Fragment createFragmentForTab(int menuItemId) {
        if (menuItemId == R.id.nav_models) return new ModelsFragment();
        if (menuItemId == R.id.nav_keys) return new KeysFragment();
        if (menuItemId == R.id.nav_monitor) return new MonitorFragment();
        if (menuItemId == R.id.nav_settings) return new SettingsFragment();
        return new DashboardFragment();
    }

    private void updateTopBarTitle(int menuItemId) {
        if (menuItemId == R.id.nav_models) {
            topBarTitle.setText("模型与服务商");
            topBarSubtitle.setText("路由分组、上游配置与连通测试");
        } else if (menuItemId == R.id.nav_keys) {
            topBarTitle.setText("网关与密钥");
            topBarSubtitle.setText("局域网共享与客户端访问凭证");
        } else if (menuItemId == R.id.nav_monitor) {
            topBarTitle.setText("用量与日志");
            topBarSubtitle.setText("Token 统计、转发记录与核心日志");
        } else if (menuItemId == R.id.nav_settings) {
            topBarTitle.setText("系统设置");
            topBarSubtitle.setText("配置迁移、保活与 VPN 兼容");
        } else {
            topBarTitle.setText("Magpie 网关");
            topBarSubtitle.setText("原生反代控制台");
        }
    }

    private void startAndBindService() {
        Intent intent = new Intent(this, MagpieDaemonService.class);
        intent.setAction(MagpieDaemonService.ACTION_START);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
        bindService(intent, connection, Context.BIND_AUTO_CREATE);
    }

    private void updateTopStatusChip(DaemonPhase phase) {
        if (phase == DaemonPhase.RUNNING) {
            topStatusChip.setText("运行中");
            topStatusChip.setTextColor(ContextCompat.getColor(this, R.color.status_green));
        } else if (phase == DaemonPhase.PAUSED) {
            topStatusChip.setText("已暂停");
            topStatusChip.setTextColor(ContextCompat.getColor(this, R.color.status_amber));
        } else if (phase == DaemonPhase.STARTING) {
            topStatusChip.setText("启动中");
            topStatusChip.setTextColor(ContextCompat.getColor(this, R.color.primary));
        } else {
            topStatusChip.setText("已停止");
            topStatusChip.setTextColor(ContextCompat.getColor(this, R.color.status_red));
        }
    }

    private void refreshCurrentFragment() {
        Fragment current = getSupportFragmentManager().findFragmentById(R.id.fragmentContainer);
        if (current instanceof AppHost.Refreshable) {
            ((AppHost.Refreshable) current).refreshData();
        }
    }

    @Override
    public void onLog(String level, String message) {
        runOnUiThread(() -> {
            Fragment current = getSupportFragmentManager().findFragmentById(R.id.fragmentContainer);
            if (current instanceof AppHost.Refreshable) {
                ((AppHost.Refreshable) current).onDaemonLog(level, message);
            }
        });
    }

    @Override
    public void onStateChanged(DaemonPhase phase) {
        runOnUiThread(() -> {
            updateTopStatusChip(phase);
            Fragment current = getSupportFragmentManager().findFragmentById(R.id.fragmentContainer);
            if (current instanceof AppHost.Refreshable) {
                ((AppHost.Refreshable) current).onDaemonPhaseChanged(phase);
            }
        });
    }

    @Override
    public void onUsageChanged() {
        runOnUiThread(() -> {
            Fragment current = getSupportFragmentManager().findFragmentById(R.id.fragmentContainer);
            if (current instanceof DashboardFragment || current instanceof MonitorFragment) {
                ((AppHost.Refreshable) current).refreshData();
            }
        });
    }

    private void startServiceAction(String action) {
        Intent intent = new Intent(this, MagpieDaemonService.class);
        intent.setAction(action);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
    }

    @Override
    public MagpieDaemonService getDaemonService() {
        return daemonService;
    }

    @Override
    public MagpieApiClient getApiClient() {
        return apiClient;
    }

    @Override
    public ExecutorService getIoExecutor() {
        return ioExecutor;
    }

    @Override
    public void setServicePaused(boolean paused) {
        startServiceAction(paused
                ? MagpieDaemonService.ACTION_PAUSE
                : MagpieDaemonService.ACTION_RESUME);
    }

    @Override
    public void restartDaemon() {
        startServiceAction(MagpieDaemonService.ACTION_RESTART);
        showMessage("正在重启 Magpie 核心...");
    }

    @Override
    public void setLanEnabled(boolean enabled, Runnable onComplete) {
        if (daemonService == null) {
            if (onComplete != null) onComplete.run();
            return;
        }
        final boolean wasLan = daemonService.getConfigManager().isLanEnabled();
        ioExecutor.execute(() -> {
            try {
                if (apiClient != null && !daemonService.isPaused()) {
                    apiClient.setLanSharing(enabled);
                }
            } catch (Exception ignored) {}
            daemonService.getConfigManager().setLanEnabled(enabled);
            if (enabled != wasLan) {
                startServiceAction(MagpieDaemonService.ACTION_RESTART);
            }
            runOnUiThread(() -> {
                showMessage(enabled ? "已开启局域网共享" : "已关闭局域网共享");
                if (onComplete != null) onComplete.run();
            });
        });
    }

    @Override
    public void copyText(String label, String text) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(label, text));
            showMessage("已复制 " + label);
        }
    }

    @Override
    public void showMessage(String message) {
        runOnUiThread(() -> Snackbar.make(rootContainer, message, Snackbar.LENGTH_SHORT)
                .setAnchorView(bottomDockContainer)
                .show());
    }

    @Override
    public void navigateToTab(int menuItemId) {
        bottomNav.setSelectedItemId(menuItemId);
    }

    @Override
    public void requestExportConfig(String password) {
        ioExecutor.execute(() -> exportConfigToDownloads(password));
    }

    @Override
    public void requestImportConfig(String password) {
        pendingMigrationPassword = password == null ? "" : password.trim();
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(intent, REQUEST_IMPORT_CONFIG);
        } catch (Throwable e) {
            notifyMigration("无法打开文件选择器：" + safeMessage(e));
        }
    }

    @Override
    public void requestIgnoreBatteryOptimization() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
            showMessage("已获得忽略电池优化权限");
            return;
        }
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            showMessage("请前往系统设置手动允许后台高耗电");
        }
    }

    @Override
    public String getThemeMode() {
        if (daemonService != null) {
            return daemonService.getConfigManager().getThemeMode();
        }
        return new ConfigManager(this).getThemeMode();
    }

    @Override
    public void setThemeMode(String mode) {
        ConfigManager cfg = daemonService != null
                ? daemonService.getConfigManager()
                : new ConfigManager(this);
        if (mode.equals(cfg.getThemeMode())) return;
        cfg.setThemeMode(mode);
        MagpieApp.applyThemeMode(mode);
    }

    @Override
    public String getAppVersionLabel() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
            return "1.2.0";
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_IMPORT_CONFIG) return;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            pendingMigrationPassword = null;
            notifyMigration("已取消配置导入");
            return;
        }
        if (daemonService == null) {
            pendingMigrationPassword = null;
            notifyMigration("网关服务尚未连接，请稍后重试");
            return;
        }
        Uri uri = data.getData();
        String password = pendingMigrationPassword;
        pendingMigrationPassword = null;
        ioExecutor.execute(() -> {
            File temporary = null;
            try {
                ConfigBackupManager manager = daemonService.getConfigBackupManager();
                temporary = exportUriToCache(uri, "import");
                if (password == null || password.trim().isEmpty()) {
                    manager.importPortablePlainArchive(temporary);
                } else {
                    manager.importFrom(temporary, password);
                }
                startServiceAction(MagpieDaemonService.ACTION_RESTART);
                notifyMigration("配置已导入并重启网关");
            } catch (Exception e) {
                notifyMigration("配置导入失败：" + safeMessage(e));
            } finally {
                if (temporary != null) temporary.delete();
            }
        });
    }

    private File exportUriToCache(Uri uri, String prefix) throws Exception {
        File file = File.createTempFile(prefix + "-", ".tmp", getCacheDir());
        try (InputStream input = getContentResolver().openInputStream(uri);
             OutputStream output = new FileOutputStream(file)) {
            if (input == null) throw new IllegalStateException("无法读取所选文件");
            copyStream(input, output);
        }
        return file;
    }

    private void copyUri(File source, Uri target) throws Exception {
        try (InputStream input = new FileInputStream(source);
             OutputStream output = getContentResolver().openOutputStream(target, "wt")) {
            if (output == null) throw new IllegalStateException("无法写入所选文件");
            copyStream(input, output);
        }
    }

    private void exportConfigToDownloads(String password) {
        String fileName = "magpie-config-" + System.currentTimeMillis()
                + ConfigBackupManager.EXTENSION;
        File temporary = null;
        try {
            if (daemonService == null) {
                throw new IllegalStateException("网关服务尚未连接");
            }
            temporary = File.createTempFile("config-export-", ".tmp", getCacheDir());
            daemonService.getConfigBackupManager().exportTo(temporary, password);

            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            values.put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream");
            values.put(MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/Magpie");
            values.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri target = getContentResolver().insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (target == null) {
                throw new IllegalStateException("无法创建下载文件");
            }
            copyUri(temporary, target);
            values.clear();
            values.put(MediaStore.Downloads.IS_PENDING, 0);
            getContentResolver().update(target, values, null, null);
            notifyMigration("配置已导出到 Download/Magpie/" + fileName);
        } catch (Throwable e) {
            notifyMigration("配置导出失败：" + safeMessage(e));
        } finally {
            if (temporary != null) temporary.delete();
        }
    }

    private void copyStream(InputStream input, OutputStream output) throws Exception {
        byte[] buffer = new byte[16 * 1024];
        int count;
        while ((count = input.read(buffer)) != -1) {
            output.write(buffer, 0, count);
        }
    }

    private void notifyMigration(String message) {
        runOnUiThread(() -> {
            Fragment current = getSupportFragmentManager().findFragmentById(R.id.fragmentContainer);
            if (current instanceof SettingsFragment) {
                ((SettingsFragment) current).updateMigrationMessage(message);
            }
            showMessage(message);
        });
    }

    private String safeMessage(Throwable exception) {
        String text = exception.getMessage();
        return text == null || text.isEmpty() ? exception.getClass().getSimpleName() : text;
    }

    @Override
    public void onBackPressed() {
        if (activeTabId != R.id.nav_dashboard) {
            bottomNav.setSelectedItemId(R.id.nav_dashboard);
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastBackPressAt <= 2000) {
            moveTaskToBack(true);
            return;
        }
        lastBackPressAt = now;
        Toast.makeText(this, "再次返回以退出界面，后台服务继续运行", Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (isBound) {
            if (daemonService != null) {
                daemonService.removeLogListener(this);
            }
            unbindService(connection);
            isBound = false;
        }
        ioExecutor.shutdownNow();
    }
}
