package com.magpie.proxy.ui;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.textfield.TextInputEditText;
import com.magpie.proxy.R;
import com.magpie.proxy.service.ConfigManager;
import com.magpie.proxy.service.MagpieDaemonService;

public class SettingsFragment extends Fragment implements AppHost.Refreshable {

    private AppHost host;
    private TextInputEditText etPassword;
    private TextView tvMigrationStatus;
    private TextView tvRuntimeDetails;
    private TextView tvAboutVersion;
    private MaterialButtonToggleGroup themeToggleGroup;

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        host = (AppHost) context;
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        etPassword = view.findViewById(R.id.etMigrationPassword);
        tvMigrationStatus = view.findViewById(R.id.tvMigrationStatus);
        tvRuntimeDetails = view.findViewById(R.id.tvRuntimeDetails);
        tvAboutVersion = view.findViewById(R.id.tvAboutVersion);
        themeToggleGroup = view.findViewById(R.id.themeModeToggleGroup);

        syncThemeSelection();
        themeToggleGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            if (checkedId == R.id.btnThemeLight) {
                host.setThemeMode(ConfigManager.THEME_LIGHT);
            } else if (checkedId == R.id.btnThemeDark) {
                host.setThemeMode(ConfigManager.THEME_DARK);
            } else {
                host.setThemeMode(ConfigManager.THEME_SYSTEM);
            }
        });

        view.findViewById(R.id.btnExportConfig).setOnClickListener(v -> {
            String password = etPassword.getText() == null ? "" : etPassword.getText().toString().trim();
            if (password.isEmpty()) {
                host.showMessage("导出加密配置请先输入密码");
                return;
            }
            host.requestExportConfig(password);
        });

        view.findViewById(R.id.btnImportConfig).setOnClickListener(v -> {
            String password = etPassword.getText() == null ? "" : etPassword.getText().toString().trim();
            host.requestImportConfig(password);
        });

        view.findViewById(R.id.btnBatteryOptimize).setOnClickListener(
                v -> host.requestIgnoreBatteryOptimization());

        refreshData();
    }

    public void updateMigrationMessage(String message) {
        if (isAdded() && tvMigrationStatus != null) {
            tvMigrationStatus.setText(message);
        }
    }

    @Override
    public void refreshData() {
        if (!isAdded() || host == null) return;
        syncThemeSelection();
        MagpieDaemonService service = host.getDaemonService();
        if (service != null) {
            ConfigManager cfg = service.getConfigManager();
            tvRuntimeDetails.setText(
                    "本地网关端口：" + cfg.getGatewayPort()
                            + "\n管理 API 端口：" + cfg.getWebPort()
                            + "\n局域网共享：" + (cfg.isLanEnabled() ? "已开启" : "仅本机")
                            + "\nVPN/DNS 转发层：LocalForwardProxy 已就绪");
        }
        tvAboutVersion.setText("版本 " + host.getAppVersionLabel()
                + "\n纯原生 Android Material 3 架构 · 无需跳转浏览器或 WebUI");
    }

    private void syncThemeSelection() {
        if (themeToggleGroup == null || host == null) return;
        String mode = host.getThemeMode();
        int targetId = R.id.btnThemeSystem;
        if (ConfigManager.THEME_LIGHT.equals(mode)) targetId = R.id.btnThemeLight;
        else if (ConfigManager.THEME_DARK.equals(mode)) targetId = R.id.btnThemeDark;
        if (themeToggleGroup.getCheckedButtonId() != targetId) {
            themeToggleGroup.check(targetId);
        }
    }
}
