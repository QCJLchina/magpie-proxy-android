package com.magpie.proxy.ui;

import com.magpie.proxy.api.MagpieApiClient;
import com.magpie.proxy.service.DaemonPhase;
import com.magpie.proxy.service.MagpieDaemonService;

import java.util.concurrent.ExecutorService;

/**
 * Narrow host contract shared by the native fragments.
 */
public interface AppHost {
    MagpieDaemonService getDaemonService();
    MagpieApiClient getApiClient();
    ExecutorService getIoExecutor();
    void setServicePaused(boolean paused);
    void restartDaemon();
    void setLanEnabled(boolean enabled, Runnable onComplete);
    void copyText(String label, String text);
    void showMessage(String message);
    void navigateToTab(int menuItemId);
    void requestExportConfig(String password);
    void requestImportConfig(String password);
    void requestIgnoreBatteryOptimization();
    String getThemeMode();
    void setThemeMode(String mode);
    String getAppVersionLabel();

    interface Refreshable {
        void refreshData();
        default void onDaemonPhaseChanged(DaemonPhase phase) {
        }
        default void onDaemonLog(String level, String message) {
        }
    }
}
