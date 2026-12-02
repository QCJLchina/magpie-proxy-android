package com.magpie.proxy.ui;

import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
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

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.magpie.proxy.R;
import com.magpie.proxy.api.MagpieApiClient;
import com.magpie.proxy.api.MagpieModels;
import com.magpie.proxy.service.DaemonPhase;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ModelsFragment extends Fragment implements AppHost.Refreshable {

    private AppHost host;
    private TextInputEditText etSearch;
    private TextView tvSummary;
    private TextView tvGroupsHeader;
    private LinearLayout groupsContainer;
    private RecyclerView rvProviders;
    private TextView tvEmpty;
    private View providersSectionRoot;
    private View pluginsContainer;
    private ProviderAdapter adapter;

    private MagpieModels.ProvidersPayload latestPayload;
    private String currentQuery = "";
    private boolean showingPlugins = false;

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
        return inflater.inflate(R.layout.fragment_models, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        etSearch = view.findViewById(R.id.etSearchModels);
        tvSummary = view.findViewById(R.id.tvModelsSummary);
        tvGroupsHeader = view.findViewById(R.id.tvGroupsHeader);
        groupsContainer = view.findViewById(R.id.groupsContainer);
        rvProviders = view.findViewById(R.id.rvProviders);
        tvEmpty = view.findViewById(R.id.tvModelsEmpty);
        providersSectionRoot = view.findViewById(R.id.providersSectionRoot);
        pluginsContainer = view.findViewById(R.id.pluginsContainer);

        adapter = new ProviderAdapter();
        rvProviders.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvProviders.setAdapter(adapter);

        MaterialButtonToggleGroup modeToggle = view.findViewById(R.id.modelsModeToggle);
        modeToggle.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            showingPlugins = checkedId == R.id.btnModePlugins;
            providersSectionRoot.setVisibility(showingPlugins ? View.GONE : View.VISIBLE);
            pluginsContainer.setVisibility(showingPlugins ? View.VISIBLE : View.GONE);
            if (showingPlugins) {
                ensurePluginsFragmentAttached();
            } else {
                refreshData();
            }
        });

        view.findViewById(R.id.btnAddProvider).setOnClickListener(v -> showAddProviderDialog());
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                currentQuery = s == null ? "" : s.toString().trim().toLowerCase(Locale.US);
                renderFiltered();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        refreshData();
    }

    @Override
    public void refreshData() {
        if (!isAdded() || host == null) return;
        if (showingPlugins) {
            Fragment plugins = getChildFragmentManager().findFragmentByTag("child_plugins");
            if (plugins instanceof AppHost.Refreshable) {
                ((AppHost.Refreshable) plugins).refreshData();
            }
            return;
        }
        MagpieApiClient client = host.getApiClient();
        if (client == null) return;
        com.magpie.proxy.service.MagpieDaemonService service = host.getDaemonService();
        if (service == null || service.getPhase() != DaemonPhase.RUNNING) {
            if (latestPayload == null) {
                tvSummary.setText("网关暂停中 · 服务商与模型需恢复服务后在线读取");
                tvEmpty.setText("网关暂停中。已安装插件仍可在「插件系统」中离线查看。");
                tvEmpty.setVisibility(View.VISIBLE);
            } else {
                tvSummary.setText("网关暂停中 · 显示上次读取的服务商与模型");
            }
            return;
        }
        tvSummary.setText("正在同步服务商与模型目录...");
        host.getIoExecutor().execute(() -> {
            try {
                MagpieModels.ProvidersPayload payload = client.fetchProviders();
                if (!isAdded()) return;
                runOnUi(() -> {
                    if (!isAdded()) return;
                    latestPayload = payload;
                    renderFiltered();
                });
            } catch (Exception e) {
                if (!isAdded()) return;
                runOnUi(() -> {
                    if (!isAdded()) return;
                    tvSummary.setText("加载失败：" + e.getMessage());
                });
            }
        });
    }

    private void ensurePluginsFragmentAttached() {
        Fragment existing = getChildFragmentManager().findFragmentByTag("child_plugins");
        if (existing == null) {
            getChildFragmentManager()
                    .beginTransaction()
                    .replace(R.id.pluginsContainer, new PluginsFragment(), "child_plugins")
                    .commit();
        } else if (existing instanceof AppHost.Refreshable) {
            ((AppHost.Refreshable) existing).refreshData();
        }
    }

    @Override
    public void onDaemonPhaseChanged(DaemonPhase phase) {
        if (!isAdded()) return;
        Fragment plugins = getChildFragmentManager().findFragmentByTag("child_plugins");
        if (plugins instanceof AppHost.Refreshable) {
            ((AppHost.Refreshable) plugins).refreshData();
        }
        if (!showingPlugins && phase == DaemonPhase.RUNNING) {
            refreshData();
        }
    }

    private void renderFiltered() {
        if (!isAdded() || latestPayload == null) return;

        List<MagpieModels.GroupItem> groups = new ArrayList<>();
        for (MagpieModels.GroupItem group : latestPayload.groups) {
            if (currentQuery.isEmpty()
                    || group.name.toLowerCase(Locale.US).contains(currentQuery)
                    || group.id.toLowerCase(Locale.US).contains(currentQuery)) {
                groups.add(group);
            }
        }
        renderGroups(groups);

        List<MagpieModels.ProviderItem> filtered = new ArrayList<>();
        for (MagpieModels.ProviderItem provider : latestPayload.providers) {
            if (matchesProvider(provider, currentQuery)) {
                filtered.add(provider);
            }
        }
        adapter.submit(filtered);

        tvSummary.setText(String.format(
                Locale.US,
                "%d 个服务商 · %d 个路由组 · 共暴露 %d 个可用模型",
                latestPayload.providers.size(),
                latestPayload.groups.size(),
                latestPayload.totalExposedModels));
        tvEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private boolean matchesProvider(MagpieModels.ProviderItem provider, String query) {
        if (query.isEmpty()) return true;
        if (provider.name.toLowerCase(Locale.US).contains(query)
                || provider.id.toLowerCase(Locale.US).contains(query)
                || provider.host.toLowerCase(Locale.US).contains(query)) {
            return true;
        }
        for (MagpieModels.ModelItem model : provider.models) {
            if (model.id.toLowerCase(Locale.US).contains(query)
                    || model.name.toLowerCase(Locale.US).contains(query)) {
                return true;
            }
        }
        return false;
    }

    private void renderGroups(List<MagpieModels.GroupItem> groups) {
        groupsContainer.removeAllViews();
        if (groups.isEmpty()) {
            tvGroupsHeader.setVisibility(View.GONE);
            return;
        }
        tvGroupsHeader.setVisibility(View.VISIBLE);
        int marginBottom = dp(8);
        for (MagpieModels.GroupItem group : groups) {
            LinearLayout card = new LinearLayout(requireContext());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = marginBottom;
            card.setLayoutParams(lp);
            card.setBackgroundResource(R.drawable.bg_glass_card_compact);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(15), dp(13), dp(15), dp(13));

            TextView title = new TextView(requireContext());
            title.setText(group.name);
            title.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_primary));
            title.setTextSize(14f);
            title.setTypeface(null, android.graphics.Typeface.BOLD);

            TextView sub = new TextView(requireContext());
            String providersText = group.providers.isEmpty()
                    ? (group.members.size() + " 个成员")
                    : String.join(" · ", group.providers);
            sub.setText(group.id + "  |  " + providersText);
            sub.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary));
            sub.setTextSize(12f);
            sub.setPadding(0, dp(3), 0, 0);

            card.addView(title);
            card.addView(sub);
            card.setOnClickListener(v -> host.copyText("路由组模型 ID", group.id));
            groupsContainer.addView(card);
        }
    }

    private void showModelsDialog(MagpieModels.ProviderItem provider) {
        if (provider.models.isEmpty()) {
            host.showMessage("该服务商暂未拉取到模型，可点击“拉取模型”刷新");
            return;
        }
        String[] labels = new String[provider.models.size()];
        String[] fullIds = new String[provider.models.size()];
        for (int index = 0; index < provider.models.size(); index++) {
            MagpieModels.ModelItem model = provider.models.get(index);
            String fullId = provider.id + "/" + model.id;
            fullIds[index] = fullId;
            labels[index] = (model.on ? "● " : "○ ") + model.name + "\n" + fullId;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(provider.name + " (" + provider.activeModels + "/" + provider.totalModels + ")")
                .setItems(labels, (dialog, which) -> host.copyText("模型 ID", fullIds[which]))
                .setNeutralButton("删除服务商", (d, w) -> confirmDeleteProvider(provider))
                .setNegativeButton("关闭", null)
                .show();
    }

    private void confirmDeleteProvider(MagpieModels.ProviderItem provider) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("删除服务商")
                .setMessage("确认删除 " + provider.name + "？此操作会移除该服务商及其密钥配置。")
                .setPositiveButton("删除", (d, w) -> runProviderMutation(() -> {
                    MagpieModels.ProvidersPayload updated = host.getApiClient().deleteProvider(provider.id);
                    applyPayloadOnUi(updated, "已删除 " + provider.name);
                }))
                .setNegativeButton("取消", null)
                .show();
    }

    private void showAddProviderDialog() {
        View dialogView = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_add_provider, null);
        TextInputEditText etName = dialogView.findViewById(R.id.etProviderName);
        TextInputEditText etHost = dialogView.findViewById(R.id.etProviderHost);
        TextInputEditText etKey = dialogView.findViewById(R.id.etProviderKey);
        MaterialButtonToggleGroup protoGroup = dialogView.findViewById(R.id.protocolToggleGroup);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("新增上游服务商")
                .setView(dialogView)
                .setPositiveButton("保存", (dialog, which) -> {
                    String name = textOf(etName);
                    String url = textOf(etHost);
                    String key = textOf(etKey);
                    if (name.isEmpty() || url.isEmpty() || key.isEmpty()) {
                        host.showMessage("请完整填写名称、Base URL 和 API Key");
                        return;
                    }
                    int checked = protoGroup.getCheckedButtonId();
                    String protocol = "chat";
                    if (checked == R.id.btnProtoAnthropic) protocol = "anthropic";
                    else if (checked == R.id.btnProtoResponses) protocol = "responses";
                    final String chosenProtocol = protocol;
                    runProviderMutation(() -> {
                        MagpieModels.ProvidersPayload updated = host.getApiClient()
                                .saveNewProvider(name, url, key, chosenProtocol);
                        applyPayloadOnUi(updated, "已添加服务商 " + name);
                    });
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void runProviderMutation(ThrowingTask task) {
        host.getIoExecutor().execute(() -> {
            try {
                task.run();
            } catch (Exception e) {
                if (!isAdded()) return;
                runOnUi(() -> host.showMessage("操作失败：" + e.getMessage()));
            }
        });
    }

    private void applyPayloadOnUi(MagpieModels.ProvidersPayload payload, String message) {
        if (!isAdded()) return;
        runOnUi(() -> {
            if (!isAdded()) return;
            latestPayload = payload;
            renderFiltered();
            host.showMessage(message);
        });
    }

    private static String textOf(TextInputEditText editText) {
        return editText.getText() == null ? "" : editText.getText().toString().trim();
    }

    private void runOnUi(Runnable action) {
        android.app.Activity activity = getActivity();
        if (activity == null || !isAdded()) return;
        activity.runOnUiThread(() -> {
            if (!isAdded()) return;
            action.run();
        });
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private interface ThrowingTask {
        void run() throws Exception;
    }

    private final class ProviderAdapter extends RecyclerView.Adapter<ProviderAdapter.Holder> {
        private final List<MagpieModels.ProviderItem> items = new ArrayList<>();

        void submit(List<MagpieModels.ProviderItem> next) {
            items.clear();
            items.addAll(next);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_provider_card, parent, false);
            return new Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            MagpieModels.ProviderItem item = items.get(position);
            holder.tvName.setText(item.name);
            holder.tvHost.setText(item.host.isEmpty() ? item.id : item.host);
            String state = item.off ? "已停用" : (item.ready ? "就绪" : "待配置");
            holder.tvMeta.setText(state + " · 启用模型 " + item.activeModels + "/" + item.totalModels
                    + " · 协议 " + item.protocols);

            holder.switchProvider.setOnCheckedChangeListener(null);
            holder.switchProvider.setChecked(!item.off);
            holder.switchProvider.setOnCheckedChangeListener((buttonView, isChecked) ->
                    runProviderMutation(() -> {
                        MagpieModels.ProvidersPayload updated =
                                host.getApiClient().setProviderEnabled(item.id, isChecked);
                        applyPayloadOnUi(updated, item.name + (isChecked ? " 已启用" : " 已停用"));
                    }));

            holder.btnModels.setOnClickListener(v -> showModelsDialog(item));
            holder.btnTest.setOnClickListener(v -> {
                host.showMessage("正在测试 " + item.name + "...");
                runProviderMutation(() -> {
                    MagpieModels.ProviderTestResult result = host.getApiClient().testProvider(item.id);
                    if (!isAdded()) return;
                    runOnUi(() ->
                            host.showMessage(item.name + "：" + result.summary));
                });
            });
            holder.btnRefresh.setOnClickListener(v -> {
                host.showMessage("正在拉取 " + item.name + " 模型列表...");
                runProviderMutation(() -> {
                    int count = host.getApiClient().refreshProviderModels(item.id);
                    MagpieModels.ProvidersPayload updated = host.getApiClient().fetchProviders();
                    applyPayloadOnUi(updated, item.name + " 已刷新，共 " + count + " 个模型");
                });
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final TextView tvName;
            final TextView tvHost;
            final TextView tvMeta;
            final MaterialSwitch switchProvider;
            final MaterialButton btnModels;
            final MaterialButton btnTest;
            final MaterialButton btnRefresh;

            Holder(@NonNull View itemView) {
                super(itemView);
                tvName = itemView.findViewById(R.id.tvProviderName);
                tvHost = itemView.findViewById(R.id.tvProviderHost);
                tvMeta = itemView.findViewById(R.id.tvProviderMeta);
                switchProvider = itemView.findViewById(R.id.switchProvider);
                btnModels = itemView.findViewById(R.id.btnProviderModels);
                btnTest = itemView.findViewById(R.id.btnProviderTest);
                btnRefresh = itemView.findViewById(R.id.btnProviderRefresh);
            }
        }
    }
}
