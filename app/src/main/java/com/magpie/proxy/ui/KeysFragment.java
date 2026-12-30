package com.magpie.proxy.ui;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.magpie.proxy.R;
import com.magpie.proxy.api.MagpieApiClient;
import com.magpie.proxy.api.MagpieModels;
import com.magpie.proxy.network.NetworkHelper;
import com.magpie.proxy.service.ConfigManager;
import com.magpie.proxy.service.DaemonPhase;
import com.magpie.proxy.service.MagpieDaemonService;

import java.util.ArrayList;
import java.util.List;

public class KeysFragment extends Fragment implements AppHost.Refreshable {

    private AppHost host;
    private MaterialSwitch switchLan;
    private View lanAddressRow;
    private TextView tvLanAddress;
    private RecyclerView rvKeys;
    private TextView tvEmpty;
    private KeyAdapter adapter;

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
        return inflater.inflate(R.layout.fragment_keys, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        switchLan = view.findViewById(R.id.switchLan);
        lanAddressRow = view.findViewById(R.id.lanAddressRow);
        tvLanAddress = view.findViewById(R.id.tvLanAddress);
        rvKeys = view.findViewById(R.id.rvCallerKeys);
        tvEmpty = view.findViewById(R.id.tvKeysEmpty);

        adapter = new KeyAdapter();
        rvKeys.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvKeys.setAdapter(adapter);

        lanAddressRow.setOnClickListener(
                v -> host.copyText("局域网地址", tvLanAddress.getText().toString()));
        view.findViewById(R.id.btnCreateKey).setOnClickListener(v -> showCreateKeyDialog());

        syncLanState();
        refreshData();
    }

    @Override
    public void onDaemonPhaseChanged(DaemonPhase phase) {
        if (!isAdded()) return;
        syncLanState();
        if (phase == DaemonPhase.RUNNING) {
            refreshData();
        }
    }

    @Override
    public void refreshData() {
        if (!isAdded() || host == null) return;
        syncLanState();
        MagpieApiClient client = host.getApiClient();
        if (client == null) return;
        host.getIoExecutor().execute(() -> {
            try {
                MagpieModels.KeyActionResult result = client.fetchCallerKeys();
                runOnUi(() -> renderKeys(result.keys));
            } catch (Exception e) {
                runOnUi(() -> tvEmpty.setVisibility(View.VISIBLE));
            }
        });
    }

    private void syncLanState() {
        MagpieDaemonService service = host.getDaemonService();
        if (service == null) return;
        ConfigManager cfg = service.getConfigManager();
        boolean lanEnabled = cfg.isLanEnabled();
        String ip = NetworkHelper.getLocalIpAddress(requireContext());
        tvLanAddress.setText("http://" + ip + ":" + cfg.getGatewayPort() + "/v1");
        lanAddressRow.setVisibility(lanEnabled ? View.VISIBLE : View.GONE);

        switchLan.setOnCheckedChangeListener(null);
        switchLan.setChecked(lanEnabled);
        switchLan.setOnCheckedChangeListener((buttonView, isChecked) -> {
            switchLan.setEnabled(false);
            host.setLanEnabled(isChecked, () -> {
                runOnUi(() -> {
                    switchLan.setEnabled(true);
                    syncLanState();
                });
            });
        });
    }

    private void renderKeys(List<MagpieModels.CallerKeyItem> keys) {
        if (!isAdded()) return;
        adapter.submit(keys);
        tvEmpty.setVisibility(keys.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void showCreateKeyDialog() {
        EditText input = new EditText(requireContext());
        input.setHint("例如：iPad / 笔记本客户端");
        LinearLayout wrapper = new LinearLayout(requireContext());
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        wrapper.setPadding(pad, pad / 2, pad, 0);
        wrapper.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("新建访问密钥")
                .setView(DialogContent.scroll(wrapper))
                .setPositiveButton("创建", (dialog, which) -> {
                    String name = input.getText() == null ? "" : input.getText().toString().trim();
                    if (name.isEmpty()) {
                        host.showMessage("请输入密钥名称");
                        return;
                    }
                    runKeyAction(() -> {
                        MagpieModels.KeyActionResult result = host.getApiClient().createCallerKey(name);
                        runOnUi(() -> {
                            renderKeys(result.keys);
                            if (!result.secret.isEmpty()) {
                                showSecretDialog("密钥已创建", result.secret);
                            } else {
                                host.showMessage("已创建密钥 " + name);
                            }
                        });
                    });
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showSecretDialog(String title, String secret) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(title)
                .setMessage(secret)
                .setPositiveButton("复制密钥", (d, w) -> host.copyText("访问密钥", secret))
                .setNegativeButton("关闭", null)
                .show();
    }

    private void showRenameKeyDialog(MagpieModels.CallerKeyItem item) {
        EditText input = new EditText(requireContext());
        input.setText(item.name);
        if (input.getText() != null) input.setSelection(input.getText().length());
        LinearLayout wrapper = new LinearLayout(requireContext());
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        wrapper.setPadding(pad, pad / 2, pad, 0);
        wrapper.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("重命名密钥")
                .setView(DialogContent.scroll(wrapper))
                .setPositiveButton("保存", (d, w) -> {
                    String name = input.getText() == null ? "" : input.getText().toString().trim();
                    if (name.isEmpty()) {
                        host.showMessage("名称不能为空");
                        return;
                    }
                    runKeyAction(() -> {
                        MagpieModels.KeyActionResult result =
                                host.getApiClient().renameCallerKey(item.id, name);
                        runOnUi(() -> {
                            renderKeys(result.keys);
                            host.showMessage("已重命名为 " + name);
                        });
                    });
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showLimitKeyDialog(MagpieModels.CallerKeyItem item) {
        EditText input = new EditText(requireContext());
        input.setHint("每月 Token 上限，留空表示不限额");
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        LinearLayout wrapper = new LinearLayout(requireContext());
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        wrapper.setPadding(pad, pad / 2, pad, 0);
        wrapper.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("设置用量限额 · " + item.name)
                .setMessage("按自然月统计 Token，超出后该密钥的请求会被拒绝。")
                .setView(DialogContent.scroll(wrapper))
                .setPositiveButton("保存", (d, w) -> {
                    String text = input.getText() == null ? "" : input.getText().toString().trim();
                    long tokens;
                    try {
                        tokens = text.isEmpty() ? 0L : Long.parseLong(text);
                    } catch (NumberFormatException e) {
                        host.showMessage("请输入整数 Token 上限");
                        return;
                    }
                    runKeyAction(() -> {
                        MagpieModels.KeyActionResult result = host.getApiClient()
                                .setCallerKeyLimit(item.id, "month", tokens, 0);
                        runOnUi(() -> {
                            renderKeys(result.keys);
                            host.showMessage(tokens > 0
                                    ? "已设置月限额 " + MagpieModels.formatTokens(tokens) + " tokens"
                                    : "已取消该密钥限额");
                        });
                    });
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void runKeyAction(ThrowingTask task) {
        host.getIoExecutor().execute(() -> {
            try {
                task.run();
            } catch (Exception e) {
                runOnUi(() -> host.showMessage("操作失败：" + e.getMessage()));
            }
        });
    }

    private void runOnUi(Runnable action) {
        android.app.Activity activity = getActivity();
        if (activity == null || !isAdded()) return;
        activity.runOnUiThread(() -> {
            if (!isAdded()) return;
            action.run();
        });
    }

    private interface ThrowingTask {
        void run() throws Exception;
    }

    private final class KeyAdapter extends RecyclerView.Adapter<KeyAdapter.Holder> {
        private final List<MagpieModels.CallerKeyItem> items = new ArrayList<>();

        void submit(List<MagpieModels.CallerKeyItem> next) {
            items.clear();
            items.addAll(next);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_caller_key_card, parent, false);
            return new Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            MagpieModels.CallerKeyItem item = items.get(position);
            holder.tvName.setText(item.lan ? item.name + " · LAN" : item.name);
            holder.tvMasked.setText(item.masked);
            holder.tvStats.setText((item.off ? "已禁用" : "已启用")
                    + " · 调用 " + item.calls + " 次 · " + MagpieModels.formatTokens(item.tokens) + " tokens");

            holder.switchKey.setOnCheckedChangeListener(null);
            holder.switchKey.setChecked(!item.off);
            holder.switchKey.setOnCheckedChangeListener((buttonView, isChecked) -> runKeyAction(() -> {
                MagpieModels.KeyActionResult result =
                        host.getApiClient().toggleCallerKey(item.id, isChecked);
                runOnUi(() -> {
                    renderKeys(result.keys);
                    host.showMessage(item.name + (isChecked ? " 已启用" : " 已禁用"));
                });
            }));

            holder.btnCopy.setOnClickListener(v -> runKeyAction(() -> {
                String secret = host.getApiClient().copyCallerKey(item.id);
                runOnUi(() -> {
                    if (secret.isEmpty()) {
                        host.showMessage("未能读取密钥内容");
                    } else {
                        host.copyText(item.name, secret);
                    }
                });
            }));

            holder.btnRotate.setOnClickListener(v -> new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("轮换密钥")
                    .setMessage("轮换后旧密钥会立即失效，是否继续？")
                    .setPositiveButton("轮换", (d, w) -> runKeyAction(() -> {
                        MagpieModels.KeyActionResult result =
                                host.getApiClient().rotateCallerKey(item.id);
                        runOnUi(() -> {
                            renderKeys(result.keys);
                            if (!result.secret.isEmpty()) {
                                showSecretDialog("新密钥已生成", result.secret);
                            }
                        });
                    }))
                    .setNegativeButton("取消", null)
                    .show());

            holder.btnDelete.setOnClickListener(v -> new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("删除密钥")
                    .setMessage("确认删除访问密钥 " + item.name + "？")
                    .setPositiveButton("删除", (d, w) -> runKeyAction(() -> {
                        MagpieModels.KeyActionResult result =
                                host.getApiClient().deleteCallerKey(item.id);
                        runOnUi(() -> {
                            renderKeys(result.keys);
                            host.showMessage("已删除 " + item.name);
                        });
                    }))
                    .setNegativeButton("取消", null)
                    .show());

            holder.tvName.setOnClickListener(v -> showRenameKeyDialog(item));
            holder.tvStats.setOnClickListener(v -> showLimitKeyDialog(item));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final TextView tvName;
            final TextView tvMasked;
            final TextView tvStats;
            final MaterialSwitch switchKey;
            final MaterialButton btnCopy;
            final MaterialButton btnRotate;
            final MaterialButton btnDelete;

            Holder(@NonNull View itemView) {
                super(itemView);
                tvName = itemView.findViewById(R.id.tvKeyName);
                tvMasked = itemView.findViewById(R.id.tvKeyMasked);
                tvStats = itemView.findViewById(R.id.tvKeyStats);
                switchKey = itemView.findViewById(R.id.switchKey);
                btnCopy = itemView.findViewById(R.id.btnCopyKey);
                btnRotate = itemView.findViewById(R.id.btnRotateKey);
                btnDelete = itemView.findViewById(R.id.btnDeleteKey);
            }
        }
    }
}
