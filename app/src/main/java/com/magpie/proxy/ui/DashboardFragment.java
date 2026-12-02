package com.magpie.proxy.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.magpie.proxy.R;
import com.magpie.proxy.api.MagpieApiClient;
import com.magpie.proxy.api.MagpieApiParser;
import com.magpie.proxy.api.MagpieModels;
import com.magpie.proxy.network.NetworkHelper;
import com.magpie.proxy.service.ConfigManager;
import com.magpie.proxy.service.DaemonPhase;
import com.magpie.proxy.service.MagpieDaemonService;
import com.magpie.proxy.service.UsageSnapshot;

import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

public class DashboardFragment extends Fragment implements AppHost.Refreshable {

    private AppHost host;
    private TextView tvDaemonPhase;
    private TextView tvDaemonMeta;
    private TextView tvPortBadge;
    private TextView tvPauseHint;
    private MaterialButton btnTogglePause;
    private MaterialButton btnRestartDaemon;
    private TextView tvStatCalls;
    private TextView tvStatTokens;
    private TextView tvStatModels;
    private TextView tvStatErrors;
    private TextView tvEpOpenAi;
    private TextView tvEpBase;
    private TextView tvEpLan;
    private View rowEndpointLan;
    private LinearLayout recentCallsContainer;

    private final Handler uptimeHandler = new Handler(Looper.getMainLooper());
    private final Runnable uptimeTicker = new Runnable() {
        @Override
        public void run() {
            updatePhaseViews();
            uptimeHandler.postDelayed(this, 1000L);
        }
    };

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
        return inflater.inflate(R.layout.fragment_dashboard, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        tvDaemonPhase = view.findViewById(R.id.tvDaemonPhase);
        tvDaemonMeta = view.findViewById(R.id.tvDaemonMeta);
        tvPortBadge = view.findViewById(R.id.tvPortBadge);
        tvPauseHint = view.findViewById(R.id.tvPauseHint);
        btnTogglePause = view.findViewById(R.id.btnTogglePause);
        btnRestartDaemon = view.findViewById(R.id.btnRestartDaemon);
        tvStatCalls = view.findViewById(R.id.tvStatCalls);
        tvStatTokens = view.findViewById(R.id.tvStatTokens);
        tvStatModels = view.findViewById(R.id.tvStatModels);
        tvStatErrors = view.findViewById(R.id.tvStatErrors);
        tvEpOpenAi = view.findViewById(R.id.tvEpOpenAi);
        tvEpBase = view.findViewById(R.id.tvEpBase);
        tvEpLan = view.findViewById(R.id.tvEpLan);
        rowEndpointLan = view.findViewById(R.id.rowEndpointLan);
        recentCallsContainer = view.findViewById(R.id.recentCallsContainer);

        btnTogglePause.setOnClickListener(v -> {
            MagpieDaemonService service = host.getDaemonService();
            if (service == null) return;
            boolean shouldPause = !service.isPaused();
            host.setServicePaused(shouldPause);
        });
        btnRestartDaemon.setOnClickListener(v -> host.restartDaemon());

        view.findViewById(R.id.rowEndpointOpenAi).setOnClickListener(
                v -> host.copyText("OpenAI 端点", tvEpOpenAi.getText().toString()));
        view.findViewById(R.id.rowEndpointAnthropic).setOnClickListener(
                v -> host.copyText("基础端点", tvEpBase.getText().toString()));
        rowEndpointLan.setOnClickListener(
                v -> host.copyText("局域网端点", tvEpLan.getText().toString()));
        view.findViewById(R.id.tvViewAllCalls).setOnClickListener(
                v -> host.navigateToTab(R.id.nav_monitor));

        updatePhaseViews();
        refreshData();
    }

    @Override
    public void onResume() {
        super.onResume();
        uptimeHandler.post(uptimeTicker);
    }

    @Override
    public void onPause() {
        super.onPause();
        uptimeHandler.removeCallbacks(uptimeTicker);
    }

    @Override
    public void onDaemonPhaseChanged(DaemonPhase phase) {
        if (!isAdded()) return;
        updatePhaseViews();
        if (phase == DaemonPhase.RUNNING) {
            refreshData();
        }
    }

    @Override
    public void refreshData() {
        if (!isAdded() || host == null) return;
        updatePhaseViews();
        MagpieDaemonService service = host.getDaemonService();
        if (service != null) {
            UsageSnapshot snapshot = service.getUsageSnapshot();
            tvStatCalls.setText(String.valueOf(snapshot.calls));
            tvStatTokens.setText(snapshot.compactTokens());
            tvStatModels.setText(String.valueOf(snapshot.modelCount));
            tvStatErrors.setText(String.valueOf(snapshot.errors));
            tvStatErrors.setTextColor(ContextCompat.getColor(
                    requireContext(),
                    snapshot.errors > 0 ? R.color.status_red : R.color.text_primary));
        }

        MagpieApiClient client = host.getApiClient();
        if (client == null || (service != null && service.isPaused())) {
            renderRecentCalls(null);
            return;
        }

        host.getIoExecutor().execute(() -> {
            try {
                MagpieModels.ProvidersPayload providers = client.fetchProviders();
                MagpieModels.UsageReport usage = client.fetchUsage("today");
                if (!isAdded()) return;
                android.app.Activity activity = getActivity();
                if (activity == null || !isAdded()) return;
                activity.runOnUiThread(() -> {
                    if (!isAdded()) return;
                    tvStatCalls.setText(String.valueOf(usage.calls));
                    tvStatTokens.setText(MagpieModels.formatTokens(usage.totalTokens()));
                    tvStatModels.setText(String.valueOf(providers.totalExposedModels));
                    tvStatErrors.setText(String.valueOf(usage.errors));
                    tvStatErrors.setTextColor(ContextCompat.getColor(
                            requireContext(),
                            usage.errors > 0 ? R.color.status_red : R.color.text_primary));
                    renderRecentCalls(providers.recentCalls);
                });
            } catch (Exception ignored) {
                // Daemon may still be warming up; keep last visible metrics.
            }
        });
    }

    private void updatePhaseViews() {
        if (!isAdded() || host == null) return;
        MagpieDaemonService service = host.getDaemonService();
        if (service == null) return;

        ConfigManager cfg = service.getConfigManager();
        int port = cfg.getGatewayPort();
        tvPortBadge.setText(":" + port);
        tvEpOpenAi.setText("http://127.0.0.1:" + port + "/v1");
        tvEpBase.setText("http://127.0.0.1:" + port);

        if (cfg.isLanEnabled()) {
            String ip = NetworkHelper.getLocalIpAddress(requireContext());
            tvEpLan.setText("http://" + ip + ":" + port + "/v1");
            rowEndpointLan.setVisibility(View.VISIBLE);
        } else {
            rowEndpointLan.setVisibility(View.GONE);
        }

        DaemonPhase phase = service.getPhase();
        if (phase == DaemonPhase.PAUSED) {
            tvDaemonPhase.setText("网关已暂停");
            tvDaemonMeta.setText("端口已释放 · 配置与密钥完整保留");
            btnTogglePause.setText("恢复服务");
            btnTogglePause.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(), R.color.status_green));
            tvPauseHint.setText("当前不会监听 3425/3430 端口，也不会持有系统唤醒锁。");
        } else if (phase == DaemonPhase.STARTING) {
            tvDaemonPhase.setText("网关启动中...");
            tvDaemonMeta.setText("正在初始化本地代理与核心进程");
            btnTogglePause.setText("临时暂停");
            btnTogglePause.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(), R.color.primary));
        } else if (phase == DaemonPhase.RUNNING) {
            tvDaemonPhase.setText("网关运行中");
            long startedAt = service.getStartedAtMillis();
            String uptime = formatUptime(startedAt > 0 ? System.currentTimeMillis() - startedAt : 0);
            tvDaemonMeta.setText("端口 " + port + " · 已运行 " + uptime);
            btnTogglePause.setText("临时暂停");
            btnTogglePause.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(), R.color.primary));
            tvPauseHint.setText("暂停会立即释放 3425/3430 端口与唤醒锁，已配置的模型和密钥完整保留。");
        } else {
            tvDaemonPhase.setText("网关已停止");
            tvDaemonMeta.setText("点击恢复或重启以重新拉起服务");
            btnTogglePause.setText("启动服务");
            btnTogglePause.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(), R.color.status_green));
        }
    }

    private void renderRecentCalls(@Nullable List<MagpieModels.CallRecord> calls) {
        if (!isAdded()) return;
        recentCallsContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        if (calls == null || calls.isEmpty()) {
            TextView empty = new TextView(requireContext());
            empty.setText("暂无请求记录。将客户端指向 http://127.0.0.1:3425/v1 即可在此看到实时转发。");
            empty.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_muted));
            empty.setTextSize(13f);
            empty.setPadding(4, 12, 4, 12);
            recentCallsContainer.addView(empty);
            return;
        }
        int limit = Math.min(calls.size(), 5);
        TimeZone tz = TimeZone.getDefault();
        for (int index = 0; index < limit; index++) {
            MagpieModels.CallRecord call = calls.get(index);
            View row = inflater.inflate(R.layout.item_call_record, recentCallsContainer, false);
            TextView title = row.findViewById(R.id.tvCallTitle);
            TextView status = row.findViewById(R.id.tvCallStatus);
            TextView subtitle = row.findViewById(R.id.tvCallSubtitle);

            String agent = call.agent.isEmpty() ? "客户端" : call.agent;
            String model = call.modelLabel.isEmpty() ? call.model : call.modelLabel;
            title.setText(agent + " → " + model);
            status.setText(call.status > 0 ? String.valueOf(call.status) : "-");
            status.setTextColor(ContextCompat.getColor(
                    requireContext(),
                    call.isFailed() ? R.color.status_red : R.color.status_green));

            String clock = MagpieApiParser.formatCallClock(call.time, tz);
            StringBuilder meta = new StringBuilder();
            if (!clock.isEmpty()) meta.append(clock).append(" · ");
            if (!call.provider.isEmpty()) meta.append(call.provider).append(" · ");
            meta.append(MagpieModels.formatDuration(call.millis));
            if (call.tokens > 0) {
                meta.append(" · ").append(MagpieModels.formatTokens(call.tokens)).append(" tok");
            }
            subtitle.setText(meta.toString());
            row.setOnClickListener(v -> showCallDialog(call));
            recentCallsContainer.addView(row);
        }
    }

    private void showCallDialog(MagpieModels.CallRecord call) {
        String clock = MagpieApiParser.formatCallClock(call.time, TimeZone.getDefault());
        StringBuilder detail = new StringBuilder();
        detail.append("时间：").append(clock.isEmpty() ? call.time : clock).append("\n");
        detail.append("客户端：").append(call.agent.isEmpty() ? "-" : call.agent).append("\n");
        detail.append("模型：").append(call.modelLabel.isEmpty() ? call.model : call.modelLabel).append("\n");
        detail.append("原始 ID：").append(call.model).append("\n");
        detail.append("服务商：").append(call.provider.isEmpty() ? "-" : call.provider).append("\n");
        detail.append("状态码：HTTP ").append(call.status).append("\n");
        detail.append("总耗时：").append(MagpieModels.formatDuration(call.millis)).append("\n");
        if (call.ttftMillis > 0) {
            detail.append("首字延迟：").append(MagpieModels.formatDuration(call.ttftMillis)).append("\n");
        }
        detail.append("Tokens：").append(MagpieModels.formatTokens(call.tokens));
        if (!call.error.isEmpty()) {
            detail.append("\n\n错误详情：\n").append(call.error);
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("请求详情")
                .setMessage(detail.toString())
                .setPositiveButton("复制模型 ID", (d, w) -> host.copyText("模型 ID", call.model))
                .setNegativeButton("关闭", null)
                .show();
    }

    private static String formatUptime(long elapsedMillis) {
        long totalSeconds = Math.max(0L, elapsedMillis / 1000L);
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds);
    }
}
