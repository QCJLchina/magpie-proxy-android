package com.magpie.proxy.ui;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.magpie.proxy.R;
import com.magpie.proxy.api.MagpieApiClient;
import com.magpie.proxy.api.MagpieApiParser;
import com.magpie.proxy.api.MagpieModels;
import com.magpie.proxy.service.MagpieDaemonService;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicInteger;

public class MonitorFragment extends Fragment implements AppHost.Refreshable {

    private AppHost host;
    private TextView tvUsageHeadline;
    private TextView tvUsageSplit;
    private LinearLayout usageModelsContainer;
    private TextView tvClearLogs;
    private RecyclerView rvFeed;
    private TextView tvEmpty;

    private String selectedPeriod = "today";
    private boolean showingLogs = false;
    private final AtomicInteger requestSeq = new AtomicInteger(0);
    private final CallAdapter callAdapter = new CallAdapter();
    private final LogAdapter logAdapter = new LogAdapter();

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
        return inflater.inflate(R.layout.fragment_monitor, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        tvUsageHeadline = view.findViewById(R.id.tvUsageHeadline);
        tvUsageSplit = view.findViewById(R.id.tvUsageSplit);
        usageModelsContainer = view.findViewById(R.id.usageModelsContainer);
        tvClearLogs = view.findViewById(R.id.tvClearLogs);
        rvFeed = view.findViewById(R.id.rvMonitorFeed);
        tvEmpty = view.findViewById(R.id.tvMonitorEmpty);

        rvFeed.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvFeed.setAdapter(callAdapter);

        MaterialButtonToggleGroup periodGroup = view.findViewById(R.id.periodToggleGroup);
        periodGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            if (checkedId == R.id.btnPeriod7d) selectedPeriod = "7d";
            else if (checkedId == R.id.btnPeriod30d) selectedPeriod = "30d";
            else selectedPeriod = "today";
            refreshData();
        });

        MaterialButtonToggleGroup feedGroup = view.findViewById(R.id.feedToggleGroup);
        feedGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            showingLogs = checkedId == R.id.btnFeedLogs;
            tvClearLogs.setVisibility(showingLogs ? View.VISIBLE : View.GONE);
            if (showingLogs) {
                rvFeed.setAdapter(logAdapter);
                loadLogHistory();
            } else {
                rvFeed.setAdapter(callAdapter);
                refreshData();
            }
        });

        tvClearLogs.setOnClickListener(v -> {
            MagpieDaemonService service = host.getDaemonService();
            if (service != null) {
                service.clearLogHistory();
                loadLogHistory();
            }
        });

        refreshData();
    }

    @Override
    public void onDaemonLog(String level, String message) {
        if (!isAdded() || !showingLogs) return;
        loadLogHistory();
    }

    @Override
    public void refreshData() {
        if (!isAdded() || host == null) return;
        if (showingLogs) {
            loadLogHistory();
        }
        MagpieApiClient client = host.getApiClient();
        if (client == null) return;
        final String period = selectedPeriod;
        final int seq = requestSeq.incrementAndGet();
        host.getIoExecutor().execute(() -> {
            try {
                MagpieModels.UsageReport report = client.fetchUsage(period);
                List<MagpieModels.CallRecord> calls = new ArrayList<>();
                for (MagpieModels.UsageLedgerRow row : client.fetchUsageLedger(period, 40)) {
                    calls.add(new MagpieModels.CallRecord(
                            0L, row.time, row.agent, row.model, row.model, row.provider,
                            row.status, row.millis, row.ttftMillis, row.tokens, row.error));
                }
                android.app.Activity activity = getActivity();
                if (activity == null || !isAdded()) return;
                activity.runOnUiThread(() -> {
                    if (!isAdded() || seq != requestSeq.get() || !period.equals(selectedPeriod)) return;
                    renderUsage(report);
                    callAdapter.submit(calls);
                    if (!showingLogs) {
                        tvEmpty.setText("该时间段暂无请求记录");
                        tvEmpty.setVisibility(calls.isEmpty() ? View.VISIBLE : View.GONE);
                    }
                });
            } catch (Exception ignored) {
            }
        });
    }

    private void renderUsage(MagpieModels.UsageReport report) {
        tvUsageHeadline.setText(report.calls + " 次调用 · "
                + MagpieModels.formatTokens(report.totalTokens()) + " tokens");
        tvUsageSplit.setText(String.format(
                Locale.US,
                "输入 %s · 输出 %s · 缓存命中 %s · 失败 %d",
                MagpieModels.formatTokens(report.inputTokens),
                MagpieModels.formatTokens(report.outputTokens),
                MagpieModels.formatTokens(report.cacheReadTokens),
                report.errors));

        usageModelsContainer.removeAllViews();
        List<MagpieModels.UsageBucket> buckets = report.byModel.isEmpty()
                ? report.byProvider : report.byModel;
        if (buckets.isEmpty()) return;
        long maxTokens = Math.max(1L, buckets.get(0).tokens);
        int limit = Math.min(buckets.size(), 5);
        int dp6 = Math.round(6 * getResources().getDisplayMetrics().density);
        for (int index = 0; index < limit; index++) {
            MagpieModels.UsageBucket bucket = buckets.get(index);
            TextView label = new TextView(requireContext());
            label.setText(bucket.id + "  (" + bucket.calls + " 次 · "
                    + MagpieModels.formatTokens(bucket.tokens) + ")");
            label.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary));
            label.setTextSize(12f);
            label.setPadding(0, dp6, 0, dp6 / 2);
            usageModelsContainer.addView(label);

            LinearProgressIndicator bar = new LinearProgressIndicator(requireContext());
            bar.setMax(100);
            bar.setProgress((int) Math.max(4, (bucket.tokens * 100L) / maxTokens));
            bar.setIndicatorColor(ContextCompat.getColor(requireContext(), R.color.primary));
            bar.setTrackColor(ContextCompat.getColor(requireContext(), R.color.surface_elevated));
            bar.setTrackCornerRadius(dp6);
            usageModelsContainer.addView(bar);
        }
    }

    private void loadLogHistory() {
        MagpieDaemonService service = host.getDaemonService();
        List<MagpieDaemonService.LogEntry> entries = service == null
                ? new ArrayList<>() : service.getLogHistory();
        logAdapter.submit(entries);
        tvEmpty.setText("暂无守护进程日志");
        tvEmpty.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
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
        detail.append("耗时：").append(MagpieModels.formatDuration(call.millis));
        if (call.ttftMillis > 0) {
            detail.append(" · 首字 ").append(MagpieModels.formatDuration(call.ttftMillis));
        }
        detail.append("\nTokens：").append(MagpieModels.formatTokens(call.tokens));
        if (!call.error.isEmpty()) {
            detail.append("\n\n错误：\n").append(call.error);
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("调用记录")
                .setMessage(detail.toString())
                .setPositiveButton("复制模型 ID", (d, w) -> host.copyText("模型 ID", call.model))
                .setNegativeButton("关闭", null)
                .show();
    }

    private final class CallAdapter extends RecyclerView.Adapter<CallAdapter.Holder> {
        private final List<MagpieModels.CallRecord> items = new ArrayList<>();

        void submit(List<MagpieModels.CallRecord> next) {
            items.clear();
            items.addAll(next);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_call_record, parent, false);
            return new Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            MagpieModels.CallRecord call = items.get(position);
            String agent = call.agent.isEmpty() ? "客户端" : call.agent;
            String model = call.modelLabel.isEmpty() ? call.model : call.modelLabel;
            holder.tvTitle.setText(agent + " → " + model);
            holder.tvStatus.setText(call.status > 0 ? String.valueOf(call.status) : "-");
            holder.tvStatus.setTextColor(ContextCompat.getColor(
                    holder.itemView.getContext(),
                    call.isFailed() ? R.color.status_red : R.color.status_green));

            String clock = MagpieApiParser.formatCallClock(call.time, TimeZone.getDefault());
            StringBuilder sub = new StringBuilder();
            if (!clock.isEmpty()) sub.append(clock).append(" · ");
            if (!call.provider.isEmpty()) sub.append(call.provider).append(" · ");
            sub.append(MagpieModels.formatDuration(call.millis));
            if (call.tokens > 0) {
                sub.append(" · ").append(MagpieModels.formatTokens(call.tokens)).append(" tok");
            }
            holder.tvSubtitle.setText(sub.toString());
            holder.itemView.setOnClickListener(v -> showCallDialog(call));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final TextView tvTitle;
            final TextView tvStatus;
            final TextView tvSubtitle;

            Holder(@NonNull View itemView) {
                super(itemView);
                tvTitle = itemView.findViewById(R.id.tvCallTitle);
                tvStatus = itemView.findViewById(R.id.tvCallStatus);
                tvSubtitle = itemView.findViewById(R.id.tvCallSubtitle);
            }
        }
    }

    private static final class LogAdapter extends RecyclerView.Adapter<LogAdapter.Holder> {
        private final List<MagpieDaemonService.LogEntry> items = new ArrayList<>();
        private final SimpleDateFormat fmt = new SimpleDateFormat("HH:mm:ss", Locale.US);

        void submit(List<MagpieDaemonService.LogEntry> next) {
            items.clear();
            for (int index = next.size() - 1; index >= 0; index--) {
                items.add(next.get(index));
            }
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_log_entry, parent, false);
            return new Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            MagpieDaemonService.LogEntry entry = items.get(position);
            holder.tvLine.setText("[" + fmt.format(new Date(entry.timestampMillis)) + "] " + entry.message);
            int colorRes = R.color.text_secondary;
            if ("error".equals(entry.level)) colorRes = R.color.status_red;
            else if ("warn".equals(entry.level)) colorRes = R.color.status_amber;
            holder.tvLine.setTextColor(ContextCompat.getColor(holder.itemView.getContext(), colorRes));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final TextView tvLine;

            Holder(@NonNull View itemView) {
                super(itemView);
                tvLine = itemView.findViewById(R.id.tvLogLine);
            }
        }
    }
}
