package com.magpie.proxy.ui;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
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

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.magpie.proxy.R;
import com.magpie.proxy.api.LocalPluginStore;
import com.magpie.proxy.api.MagpieApiClient;
import com.magpie.proxy.api.MagpieApiParser;
import com.magpie.proxy.api.MagpieModels;
import com.magpie.proxy.service.ConfigManager;
import com.magpie.proxy.service.DaemonPhase;
import com.magpie.proxy.service.MagpieDaemonService;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

public class PluginsFragment extends Fragment implements AppHost.Refreshable {

    private static final int MODE_INSTALLED = 0;
    private static final int MODE_MARKET = 1;
    private static final int MODE_BUILTINS = 2;

    private AppHost host;
    private TextView tvBunStatus;
    private MaterialSwitch switchMirror;
    private View marketSearchRow;
    private TextInputEditText etSearchPlugins;
    private TextView tvPluginSubsHeader;
    private LinearLayout pluginSubsContainer;
    private LinearLayout pluginsListContainer;
    private TextView tvEmpty;

    private int currentMode = MODE_INSTALLED;
    private volatile boolean onlineMode = false;
    private final AtomicInteger requestSeq = new AtomicInteger(0);
    private MagpieModels.PluginsState latestState;
    private List<MagpieModels.PluginSubItem> latestSubs = new ArrayList<>();
    private List<MagpieModels.MarketPluginItem> latestMarket = new ArrayList<>();
    private List<MagpieModels.BuiltinModuleItem> latestBuiltins = new ArrayList<>();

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
        return inflater.inflate(R.layout.fragment_plugins, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        tvBunStatus = view.findViewById(R.id.tvBunStatus);
        switchMirror = view.findViewById(R.id.switchPluginMirror);
        marketSearchRow = view.findViewById(R.id.marketSearchRow);
        etSearchPlugins = view.findViewById(R.id.etSearchPlugins);
        tvPluginSubsHeader = view.findViewById(R.id.tvPluginSubsHeader);
        pluginSubsContainer = view.findViewById(R.id.pluginSubsContainer);
        pluginsListContainer = view.findViewById(R.id.pluginsListContainer);
        tvEmpty = view.findViewById(R.id.tvPluginsEmpty);

        view.findViewById(R.id.btnInstallPluginSpec).setOnClickListener(v -> showInstallSpecDialog());
        view.findViewById(R.id.btnUpdateAllPlugins).setOnClickListener(v -> runUpdateAll());
        view.findViewById(R.id.btnSearchPlugins).setOnClickListener(v -> runMarketSearch());

        MaterialButtonToggleGroup group = view.findViewById(R.id.pluginSubTabGroup);
        group.addOnButtonCheckedListener((toggleGroup, checkedId, isChecked) -> {
            if (!isChecked) return;
            if (checkedId == R.id.btnSubMarket) currentMode = MODE_MARKET;
            else if (checkedId == R.id.btnSubBuiltins) currentMode = MODE_BUILTINS;
            else currentMode = MODE_INSTALLED;
            marketSearchRow.setVisibility(currentMode == MODE_MARKET ? View.VISIBLE : View.GONE);
            tvPluginSubsHeader.setVisibility(View.GONE);
            pluginSubsContainer.removeAllViews();
            pluginsListContainer.removeAllViews();
            tvEmpty.setText("正在加载...");
            tvEmpty.setVisibility(View.VISIBLE);
            refreshData();
        });

        refreshData();
    }

    @Override
    public void refreshData() {
        if (!isAdded() || host == null) return;
        final int targetMode = currentMode;
        final int seq = requestSeq.incrementAndGet();
        onlineMode = isGatewayRunning();
        if (targetMode == MODE_INSTALLED) {
            boolean hasLocal = renderLocalInstalledFirst();
            if (!onlineMode) {
                updateOfflineHeader(hasLocal);
                return;
            }
        } else if (targetMode == MODE_MARKET) {
            loadBundledMarketAsync(seq);
            if (!onlineMode) {
                updateOfflineHeader(false);
                return;
            }
        } else if (targetMode == MODE_BUILTINS && !onlineMode) {
            tvBunStatus.setText("网关未运行 · 内置模块需启动核心后加载");
            pluginSubsContainer.removeAllViews();
            pluginsListContainer.removeAllViews();
            tvEmpty.setText("网关暂停中。恢复服务后即可管理 Magpie 内置模块。");
            tvEmpty.setVisibility(View.VISIBLE);
            return;
        }
        MagpieApiClient client = host.getApiClient();
        if (client == null) {
            updateOfflineHeader(latestState != null && !latestState.plugins.isEmpty());
            return;
        }

        host.getIoExecutor().execute(() -> {
            try {
                if (targetMode == MODE_INSTALLED) {
                    MagpieModels.PluginsState state = client.fetchPlugins();
                    MagpieModels.ProvidersPayload providers = client.fetchProviders();
                    if (!isAdded()) return;
                    runOnUi(() -> {
                        if (!isAdded() || seq != requestSeq.get() || currentMode != MODE_INSTALLED) return;
                        latestState = state;
                        latestSubs = providers.pluginSubs;
                        renderHeader(state);
                        renderInstalled();
                    });
                } else if (targetMode == MODE_MARKET) {
                    List<MagpieModels.MarketPluginItem> builtin = loadBundledMarket(latestState);
                    if (!isAdded()) return;
                    runOnUi(() -> {
                        if (!isAdded() || seq != requestSeq.get() || currentMode != MODE_MARKET) return;
                        if (!builtin.isEmpty()) {
                            latestMarket = builtin;
                            renderMarket(builtin);
                        } else {
                            tvEmpty.setText("正在从 Magpie 拉取插件市场，请稍候...");
                            tvEmpty.setVisibility(View.VISIBLE);
                        }
                    });
                    try {
                        List<MagpieModels.MarketPluginItem> liveMarket = client.fetchPluginMarket();
                        if (!isAdded()) return;
                        runOnUi(() -> {
                            if (!isAdded() || seq != requestSeq.get() || currentMode != MODE_MARKET) return;
                            if (!liveMarket.isEmpty()) {
                                latestMarket = liveMarket;
                                renderMarket(liveMarket);
                            }
                        });
                    } catch (Exception marketErr) {
                        if (!isAdded()) return;
                        runOnUi(() -> {
                            if (!isAdded() || seq != requestSeq.get() || currentMode != MODE_MARKET) return;
                            if (latestMarket.isEmpty()) {
                                tvEmpty.setText("在线市场同步失败（" + marketErr.getMessage()
                                        + "），建议开启上方「国内镜像」后点击右上角刷新。");
                                tvEmpty.setVisibility(View.VISIBLE);
                            } else {
                                host.showMessage("已加载内置精选市场；开启「国内镜像」可同步最新版本");
                            }
                        });
                    }
                } else {
                    MagpieModels.PluginsState state = client.fetchPlugins();
                    List<MagpieModels.BuiltinModuleItem> builtins = client.fetchBuiltins();
                    if (!isAdded()) return;
                    runOnUi(() -> {
                        if (!isAdded() || seq != requestSeq.get() || currentMode != MODE_BUILTINS) return;
                        latestState = state;
                        latestBuiltins = builtins;
                        renderHeader(state);
                        renderBuiltins(builtins);
                    });
                }
            } catch (Exception e) {
                if (!isAdded()) return;
                runOnUi(() -> {
                    if (!isAdded() || seq != requestSeq.get() || currentMode != targetMode) return;
                    if (targetMode == MODE_INSTALLED) {
                        boolean hasLocal = latestState != null && !latestState.plugins.isEmpty();
                        updateOfflineHeader(hasLocal);
                    } else if (targetMode == MODE_MARKET) {
                        if (latestMarket.isEmpty()) {
                            updateOfflineHeader(false);
                        }
                    } else {
                        tvBunStatus.setText("网关未运行 · 内置模块需启动核心后加载");
                        tvEmpty.setText("网关暂不可用：" + e.getMessage());
                        tvEmpty.setVisibility(View.VISIBLE);
                    }
                });
            }
        });
    }

    private boolean isGatewayRunning() {
        MagpieDaemonService service = host.getDaemonService();
        return service != null && service.getPhase() == DaemonPhase.RUNNING;
    }

    private void updateOfflineHeader(boolean hasLocalPlugins) {
        MagpieDaemonService service = host.getDaemonService();
        boolean bunReady = service != null && service.getBunBinaryReady();
        tvBunStatus.setText(bunReady
                ? "Bun 运行时已内置 · 网关暂停中"
                : "网关暂停中");
        switchMirror.setEnabled(false);
        if (hasLocalPlugins) {
            tvEmpty.setVisibility(View.GONE);
        }
    }

    private boolean renderLocalInstalledFirst() {
        MagpieDaemonService service = host.getDaemonService();
        if (service == null) return false;
        ConfigManager cfg = service.getConfigManager();
        List<MagpieModels.PluginItem> local = LocalPluginStore.read(cfg.getConfigDir());
        if (local.isEmpty()) {
            latestState = null;
            pluginSubsContainer.removeAllViews();
            pluginsListContainer.removeAllViews();
            tvEmpty.setText("本地暂未记录已安装插件。恢复服务后可在线管理。");
            tvEmpty.setVisibility(View.VISIBLE);
            return false;
        }
        latestState = new MagpieModels.PluginsState(
                local, service.getBunBinaryReady(), "1.4.2", false, "");
        renderHeader(latestState);
        renderInstalled();
        return true;
    }

    private void loadBundledMarketAsync(int seq) {
        host.getIoExecutor().execute(() -> {
            List<MagpieModels.MarketPluginItem> builtin = loadBundledMarket(latestState);
            runOnUi(() -> {
                if (seq != requestSeq.get() || currentMode != MODE_MARKET) return;
                latestMarket = builtin;
                renderMarket(builtin);
            });
        });
    }

    private List<MagpieModels.MarketPluginItem> loadBundledMarket(
            @Nullable MagpieModels.PluginsState state) {
        try (InputStream input = requireContext().getAssets().open("plugin_market_builtin.json");
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            Set<String> installed = new HashSet<>();
            if (state != null) {
                for (MagpieModels.PluginItem item : state.plugins) {
                    installed.add(item.spec);
                }
            }
            return MagpieApiParser.parseMarketOrSearch(
                    output.toString(StandardCharsets.UTF_8.name()),
                    installed);
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
    }

    private void renderHeader(MagpieModels.PluginsState state) {
        if (!isAdded()) return;
        if (!onlineMode) {
            switchMirror.setEnabled(false);
            tvBunStatus.setText(state.bunReady
                    ? "Bun 运行时已内置 · 网关暂停中"
                    : "网关暂停中");
            return;
        }
        String ver = state.bunVersion.isEmpty() ? "1.4.2" : state.bunVersion;
        tvBunStatus.setText(state.bunReady
                ? "Bun 运行时：就绪 (v" + ver + ")"
                : "Bun 运行时：已内置待启动");
        switchMirror.setEnabled(true);
        switchMirror.setOnCheckedChangeListener(null);
        switchMirror.setChecked(state.mirrorEnabled);
        switchMirror.setOnCheckedChangeListener((buttonView, isChecked) ->
                runTask("正在切换国内镜像...", () -> {
                    host.getApiClient().setPluginMirror(isChecked);
                    runOnUi(() ->
                            host.showMessage(isChecked ? "已开启国内镜像加速" : "已关闭国内镜像"));
                }));
    }

    private void renderInstalled() {
        if (!isAdded()) return;
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        pluginSubsContainer.removeAllViews();
        pluginsListContainer.removeAllViews();

        if (!latestSubs.isEmpty()) {
            tvPluginSubsHeader.setVisibility(View.VISIBLE);
            for (MagpieModels.PluginSubItem sub : latestSubs) {
                View card = inflater.inflate(R.layout.item_plugin_card, pluginSubsContainer, false);
                TextView title = card.findViewById(R.id.tvPluginTitle);
                TextView subtitle = card.findViewById(R.id.tvPluginSubtitle);
                MaterialSwitch sw = card.findViewById(R.id.switchPluginItem);
                MaterialButton btnPrimary = card.findViewById(R.id.btnPluginPrimary);
                MaterialButton btnSecondary = card.findViewById(R.id.btnPluginSecondary);

                sw.setVisibility(View.GONE);
                title.setText(sub.name + (sub.signedIn ? " · 已登录" : " · 未登录"));
                subtitle.setText(sub.spec + " · 模型 " + sub.models + " 个");

                btnPrimary.setText(sub.signedIn ? "重新登录" : "账号登录");
                btnPrimary.setOnClickListener(v -> startSignInChooser(sub));

                if (!sub.options.isEmpty()) {
                    btnSecondary.setText("插件选项");
                    btnSecondary.setTextColor(requireContext().getColor(R.color.text_primary));
                    btnSecondary.setOnClickListener(v -> showPluginOptionsDialog(sub));
                } else {
                    btnSecondary.setText("立即签到");
                    btnSecondary.setTextColor(requireContext().getColor(R.color.accent));
                    btnSecondary.setOnClickListener(v -> runTask("正在触发插件签到...", () -> {
                        host.getApiClient().triggerPluginCheckin(sub.pid);
                        runOnUi(() -> host.showMessage(sub.name + " 签到请求已发送"));
                    }));
                }
                pluginSubsContainer.addView(card);
            }
        } else {
            tvPluginSubsHeader.setVisibility(View.GONE);
        }

        List<MagpieModels.PluginItem> list = latestState != null ? latestState.plugins : new ArrayList<>();
        for (MagpieModels.PluginItem item : list) {
            View card = inflater.inflate(R.layout.item_plugin_card, pluginsListContainer, false);
            TextView title = card.findViewById(R.id.tvPluginTitle);
            TextView subtitle = card.findViewById(R.id.tvPluginSubtitle);
            TextView tvError = card.findViewById(R.id.tvPluginError);
            MaterialSwitch sw = card.findViewById(R.id.switchPluginItem);
            MaterialButton btnPrimary = card.findViewById(R.id.btnPluginPrimary);
            MaterialButton btnSecondary = card.findViewById(R.id.btnPluginSecondary);

            String verText = item.version.isEmpty() ? "" : (" v" + item.version);
            title.setText(item.spec + verText);
            StringBuilder meta = new StringBuilder();
            if (!item.providers.isEmpty()) {
                meta.append("提供：").append(String.join(" / ", item.providers));
            } else if (item.isMiddleware) {
                meta.append("网关中间件插件");
            } else {
                meta.append("Magpie 扩展插件");
            }
            if (!item.tools.isEmpty()) {
                meta.append(" · ").append(item.tools.size()).append(" 个工具");
            }
            subtitle.setText(meta.toString());

            if (!item.error.isEmpty()) {
                tvError.setText("加载异常：" + item.error);
                tvError.setVisibility(View.VISIBLE);
            }

            sw.setChecked(!item.off);
            sw.setEnabled(onlineMode);
            btnPrimary.setEnabled(onlineMode);
            btnSecondary.setEnabled(onlineMode);
            sw.setOnCheckedChangeListener((buttonView, isChecked) ->
                    runTask("正在更新插件状态...", () -> {
                        MagpieModels.PluginsState next = host.getApiClient().togglePlugin(item.spec, !isChecked);
                        runOnUi(() -> {
                            latestState = next;
                            renderHeader(next);
                            if (currentMode == MODE_INSTALLED) renderInstalled();
                            host.showMessage(item.spec + (isChecked ? " 已启用" : " 已停用"));
                        });
                    }));

            if (item.hasUpdate()) {
                btnPrimary.setText("升级到 " + item.latest);
                btnPrimary.setOnClickListener(v -> runTask("正在升级 " + item.spec + "...", () -> {
                    MagpieModels.PluginsState next = host.getApiClient().upgradePlugin(item.spec);
                    runOnUi(() -> {
                        latestState = next;
                        if (currentMode == MODE_INSTALLED) renderInstalled();
                        host.showMessage(item.spec + " 已升级");
                    });
                }));
            } else {
                btnPrimary.setText("检查更新");
                btnPrimary.setOnClickListener(v -> runTask("正在更新 " + item.spec + "...", () -> {
                    MagpieModels.PluginsState next = host.getApiClient().upgradePlugin(item.spec);
                    runOnUi(() -> {
                        latestState = next;
                        if (currentMode == MODE_INSTALLED) renderInstalled();
                        host.showMessage(item.spec + " 已是最新");
                    });
                }));
            }

            btnSecondary.setText("卸载");
            btnSecondary.setOnClickListener(v -> new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("卸载插件")
                    .setMessage("确认卸载 " + item.spec + "？")
                    .setPositiveButton("卸载", (d, w) -> runTask("正在卸载 " + item.spec + "...", () -> {
                        MagpieModels.PluginsState next = host.getApiClient().removePlugin(item.spec);
                        runOnUi(() -> {
                            latestState = next;
                            if (currentMode == MODE_INSTALLED) renderInstalled();
                            host.showMessage("已卸载 " + item.spec);
                        });
                    }))
                    .setNegativeButton("取消", null)
                    .show());

            pluginsListContainer.addView(card);
        }

        boolean empty = list.isEmpty() && latestSubs.isEmpty();
        tvEmpty.setText("尚未安装任何外部插件。可切换到「插件市场」一键安装或点击上方输入包名。");
        tvEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    private void renderMarket(List<MagpieModels.MarketPluginItem> items) {
        if (!isAdded()) return;
        tvPluginSubsHeader.setVisibility(View.GONE);
        pluginSubsContainer.removeAllViews();
        pluginsListContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());

        for (MagpieModels.MarketPluginItem item : items) {
            View card = inflater.inflate(R.layout.item_plugin_card, pluginsListContainer, false);
            TextView title = card.findViewById(R.id.tvPluginTitle);
            TextView subtitle = card.findViewById(R.id.tvPluginSubtitle);
            card.findViewById(R.id.switchPluginItem).setVisibility(View.GONE);
            MaterialButton btnPrimary = card.findViewById(R.id.btnPluginPrimary);
            MaterialButton btnSecondary = card.findViewById(R.id.btnPluginSecondary);

            title.setText(item.title + (item.version.isEmpty() ? "" : " · v" + item.version));
            subtitle.setText(item.description.isEmpty() ? item.pkg : (item.pkg + "\n" + item.description));

            btnPrimary.setText(item.installed ? "已安装" : "一键安装");
            btnPrimary.setEnabled(!item.installed && onlineMode);
            btnPrimary.setOnClickListener(v -> installPluginSpec(item.pkg));

            btnSecondary.setText("复制包名");
            btnSecondary.setTextColor(requireContext().getColor(R.color.text_primary));
            btnSecondary.setOnClickListener(v -> host.copyText("插件包名", item.pkg));

            pluginsListContainer.addView(card);
        }

        tvEmpty.setText("暂无匹配插件，可尝试开启国内镜像或直接输入 npm 包名安装。");
        tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void renderBuiltins(List<MagpieModels.BuiltinModuleItem> items) {
        if (!isAdded()) return;
        tvPluginSubsHeader.setVisibility(View.GONE);
        pluginSubsContainer.removeAllViews();
        pluginsListContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());

        for (MagpieModels.BuiltinModuleItem item : items) {
            View card = inflater.inflate(R.layout.item_plugin_card, pluginsListContainer, false);
            TextView title = card.findViewById(R.id.tvPluginTitle);
            TextView subtitle = card.findViewById(R.id.tvPluginSubtitle);
            MaterialSwitch sw = card.findViewById(R.id.switchPluginItem);
            card.findViewById(R.id.pluginActionRow).setVisibility(View.GONE);

            title.setText(item.name);
            String desc = item.sub;
            if (item.inUse > 0) desc += (desc.isEmpty() ? "" : " · ") + "使用中（锁定开启）";
            if (!item.why.isEmpty()) desc += "\n" + item.why;
            subtitle.setText(desc);

            sw.setChecked(item.on);
            sw.setEnabled(onlineMode && (item.inUse == 0 || !item.on));
            sw.setOnCheckedChangeListener((buttonView, isChecked) ->
                    runTask("正在更新内置模块...", () -> {
                        List<MagpieModels.BuiltinModuleItem> updated =
                                host.getApiClient().toggleBuiltin(item.id, isChecked);
                        runOnUi(() -> {
                            latestBuiltins = updated;
                            if (currentMode == MODE_BUILTINS) renderBuiltins(updated);
                            host.showMessage(item.name + (isChecked ? " 已启用" : " 已关闭"));
                        });
                    }));
            pluginsListContainer.addView(card);
        }

        tvEmpty.setText("暂无内置模块数据");
        tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void runMarketSearch() {
        String q = etSearchPlugins.getText() == null ? "" : etSearchPlugins.getText().toString().trim();
        if (q.isEmpty()) {
            refreshData();
            return;
        }
        final int seq = requestSeq.incrementAndGet();
        runTask("正在搜索 npm 插件...", () -> {
            List<MagpieModels.MarketPluginItem> hits = host.getApiClient().searchPlugins(q);
            runOnUi(() -> {
                if (seq != requestSeq.get() || currentMode != MODE_MARKET) return;
                renderMarket(hits);
            });
        });
    }

    private void showInstallSpecDialog() {
        EditText input = new EditText(requireContext());
        input.setHint("npm 包名或 Git 仓库地址");
        LinearLayout box = new LinearLayout(requireContext());
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("安装 Magpie 插件")
                .setView(DialogContent.scroll(box))
                .setPositiveButton("安装", (d, w) -> {
                    String spec = input.getText() == null ? "" : input.getText().toString().trim();
                    if (!spec.isEmpty()) installPluginSpec(spec);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void installPluginSpec(String spec) {
        runTask("正在安装 " + spec + "（首次拉取可能需要 10-30 秒）...", () -> {
            MagpieModels.PluginsState next = host.getApiClient().addPlugin(spec);
            runOnUi(() -> {
                latestState = next;
                host.showMessage("已安装插件 " + spec);
                refreshData();
            });
        });
    }

    private void runUpdateAll() {
        runTask("正在检查并更新全部插件...", () -> {
            MagpieModels.PluginsState next = host.getApiClient().updateAllPlugins();
            runOnUi(() -> {
                latestState = next;
                host.showMessage("全部插件已更新完成");
                refreshData();
            });
        });
    }

    private void showPluginOptionsDialog(MagpieModels.PluginSubItem sub) {
        String[] labels = new String[sub.options.size()];
        boolean[] checked = new boolean[sub.options.size()];
        for (int index = 0; index < sub.options.size(); index++) {
            labels[index] = sub.options.get(index).label;
            checked[index] = sub.options.get(index).on;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(sub.name + " 选项")
                .setMultiChoiceItems(labels, checked, (dialog, which, isChecked) -> {
                    MagpieModels.PluginOption opt = sub.options.get(which);
                    runTask("正在保存选项...", () -> {
                        host.getApiClient().setPluginOption(sub.pid, opt.key, isChecked);
                        runOnUi(() -> host.showMessage("已更新 " + opt.label));
                    });
                })
                .setPositiveButton("完成", (d, w) -> refreshData())
                .show();
    }

    private void startSignInChooser(MagpieModels.PluginSubItem sub) {
        if (sub.methods.isEmpty()) {
            host.showMessage("该插件未声明可用登录方式");
            return;
        }
        if (sub.methods.size() == 1) {
            runSignInPromptStep(sub, sub.methods.get(0), new JSONObject(), null, null);
            return;
        }
        String[] labels = new String[sub.methods.size()];
        for (int index = 0; index < sub.methods.size(); index++) {
            labels[index] = sub.methods.get(index).label;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("选择 " + sub.name + " 登录方式")
                .setItems(labels, (d, which) ->
                        runSignInPromptStep(sub, sub.methods.get(which), new JSONObject(), null, null))
                .setNegativeButton("取消", null)
                .show();
    }

    private void runSignInPromptStep(
            MagpieModels.PluginSubItem sub,
            MagpieModels.PluginAuthMethod method,
            JSONObject inputs,
            @Nullable String answerKey,
            @Nullable String answerValue) {
        runTask("正在准备登录步骤...", () -> {
            MagpieModels.PluginPromptResult res = host.getApiClient()
                    .nextPluginSignInPrompt(sub.pid, method.index, inputs, answerKey, answerValue);
            JSONObject nextInputs = new JSONObject(res.inputsJson);
            runOnUi(() -> {
                if (!res.error.isEmpty()) {
                    host.showMessage(res.error);
                    return;
                }
                if (res.hasPrompt) {
                    if ("select".equalsIgnoreCase(res.type) && !res.options.isEmpty()) {
                        showPromptSelectDialog(sub, method, nextInputs, res);
                    } else {
                        showPromptInputDialog(sub, method, nextInputs, res);
                    }
                } else if ("api".equalsIgnoreCase(method.type)) {
                    showApiKeySignInDialog(sub, method, nextInputs);
                } else {
                    executeOAuthSignIn(sub, method, nextInputs);
                }
            });
        });
    }

    private void showPromptInputDialog(
            MagpieModels.PluginSubItem sub,
            MagpieModels.PluginAuthMethod method,
            JSONObject inputs,
            MagpieModels.PluginPromptResult prompt) {
        EditText input = new EditText(requireContext());
        input.setHint(prompt.placeholder.isEmpty() ? prompt.key : prompt.placeholder);
        LinearLayout box = new LinearLayout(requireContext());
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(sub.name)
                .setMessage(prompt.message.isEmpty() ? ("请输入 " + prompt.key) : prompt.message)
                .setView(DialogContent.scroll(box))
                .setPositiveButton("下一步", (d, w) -> {
                    String val = input.getText() == null ? "" : input.getText().toString().trim();
                    runSignInPromptStep(sub, method, inputs, prompt.key, val);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showPromptSelectDialog(
            MagpieModels.PluginSubItem sub,
            MagpieModels.PluginAuthMethod method,
            JSONObject inputs,
            MagpieModels.PluginPromptResult prompt) {
        String[] labels = new String[prompt.options.size()];
        for (int index = 0; index < prompt.options.size(); index++) {
            MagpieModels.PromptOption option = prompt.options.get(index);
            labels[index] = option.hint.isEmpty()
                    ? option.label
                    : option.label + " · " + option.hint;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(prompt.message.isEmpty() ? sub.name : prompt.message)
                .setItems(labels, (d, which) ->
                        runSignInPromptStep(sub, method, inputs, prompt.key,
                                prompt.options.get(which).value))
                .setNegativeButton("取消", null)
                .show();
    }

    private void showApiKeySignInDialog(
            MagpieModels.PluginSubItem sub,
            MagpieModels.PluginAuthMethod method,
            JSONObject inputs) {
        EditText input = new EditText(requireContext());
        input.setHint("输入 API Key / Token");
        LinearLayout box = new LinearLayout(requireContext());
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(sub.name + " · " + method.label)
                .setView(DialogContent.scroll(box))
                .setPositiveButton("确认登录", (d, w) -> {
                    String key = input.getText() == null ? "" : input.getText().toString().trim();
                    if (key.isEmpty()) {
                        host.showMessage("请输入密钥");
                        return;
                    }
                    runTask("正在验证登录...", () -> {
                        host.getApiClient().startPluginSignIn(sub.pid, method.index, inputs, key);
                        runOnUi(() -> {
                            host.showMessage(sub.name + " 登录成功");
                            refreshData();
                        });
                    });
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void executeOAuthSignIn(
            MagpieModels.PluginSubItem sub,
            MagpieModels.PluginAuthMethod method,
            JSONObject inputs) {
        runTask("正在发起 OAuth 授权...", () -> {
            MagpieModels.PluginSignInResult result =
                    host.getApiClient().startPluginSignIn(sub.pid, method.index, inputs, null);
            runOnUi(() -> {
                if (!result.url.isEmpty()) {
                    StringBuilder msg = new StringBuilder("即将在系统浏览器打开授权页面，完成后返回本应用即可生效。");
                    if (!result.code.isEmpty()) {
                        msg.append("\n\n设备验证码：").append(result.code);
                    }
                    if (!result.instructions.isEmpty()) {
                        msg.append("\n").append(result.instructions);
                    }
                    MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(requireContext())
                            .setTitle(sub.name + " OAuth 授权")
                            .setMessage(msg.toString())
                            .setPositiveButton("打开授权页", (d, w) -> {
                                if (!result.code.isEmpty()) {
                                    host.copyText("验证码", result.code);
                                }
                                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(result.url)));
                            })
                            .setNegativeButton("关闭", null);
                    builder.show();
                } else if ("done".equalsIgnoreCase(result.state)) {
                    host.showMessage(sub.name + " 登录完成");
                    refreshData();
                } else {
                    host.showMessage(result.error.isEmpty() ? "未返回授权链接" : result.error);
                }
            });
        });
    }

    private void runTask(String loadingHint, ThrowingTask task) {
        host.showMessage(loadingHint);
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
}
