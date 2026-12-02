let startTime = Date.now();
let servicePhase = 'RUNNING';
let pendingPhase = null;

function updateUptime() {
  if (servicePhase === 'PAUSED') return;
  const diff = Math.floor((Date.now() - startTime) / 1000);
  const h = String(Math.floor(diff / 3600)).padStart(2, '0');
  const m = String(Math.floor((diff % 3600) / 60)).padStart(2, '0');
  const s = String(diff % 60).padStart(2, '0');
  const uptimeEl = document.getElementById('uptimeVal');
  if (uptimeEl) uptimeEl.innerText = `${h}:${m}:${s}`;
}

setInterval(updateUptime, 1000);

function renderPhase(phase) {
  const running = phase === 'RUNNING';
  const paused = phase === 'PAUSED';
  const starting = phase === 'STARTING';
  servicePhase = phase;

  document.getElementById('masterServiceToggle').checked = running;
  document.getElementById('masterServiceToggle').disabled = starting;
  document.getElementById('serviceDot').className =
    'status-dot ' + (running ? 'pulse' : paused ? 'paused' : 'stopped');
  document.getElementById('serviceStatusText').innerText =
    running ? '服务正常运行中' : paused ? '服务已暂停 · 端口已关闭' :
    starting ? '服务正在启动…' : '服务已停止';
  document.getElementById('statusBanner').className =
    'status-banner ' + (running ? 'running' : paused ? 'paused' : 'stopped');

  const button = document.getElementById('btnToggleService');
  document.getElementById('serviceActionText').innerText =
    running ? '临时暂停' : paused ? '立即恢复' : '启动服务';
  document.getElementById('serviceActionIcon').innerText =
    running ? 'Ⅱ' : '▶';
  button.className = 'btn btn-primary' + (running ? '' : ' paused');
  button.disabled = starting || pendingPhase !== null;
  document.getElementById('controlNote').innerText = paused
    ? '后台守护仍保留，但 3425 / 3430 不再监听；点击“立即恢复”重新启动。'
    : '暂停会立即关闭 3425 / 3430 端口并释放唤醒锁；配置不会删除。';
}

function requestPhase(target) {
  pendingPhase = target;
  renderPhase(target === 'RUNNING' ? 'STARTING' : 'PAUSED');
  if (window.AndroidBridge && window.AndroidBridge.setServicePaused) {
    window.AndroidBridge.setServicePaused(target === 'PAUSED');
  }
  setTimeout(() => {
    if (pendingPhase === target) {
      pendingPhase = null;
      renderPhase(servicePhase);
    }
  }, 4000);
}

function showToast(msg) {
  const toast = document.getElementById('toast');
  toast.innerText = msg;
  toast.classList.add('show');
  setTimeout(() => toast.classList.remove('show'), 2000);
}

function copyEndpoint(elementId) {
  const el = document.getElementById(elementId);
  if (!el) return;
  const text = el.innerText;
  if (navigator.clipboard) {
    navigator.clipboard.writeText(text).then(() => showToast('已复制: ' + text));
  } else {
    if (window.AndroidBridge && window.AndroidBridge.copyToClipboard) {
      window.AndroidBridge.copyToClipboard(text);
      showToast('已复制: ' + text);
    }
  }
}

document.getElementById('masterServiceToggle').addEventListener('change', function(e) {
  requestPhase(e.target.checked ? 'RUNNING' : 'PAUSED');
});

document.getElementById('btnToggleService').addEventListener('click', function() {
  requestPhase(servicePhase === 'PAUSED' || servicePhase === 'STOPPED'
    ? 'RUNNING' : 'PAUSED');
});

document.getElementById('lanToggle').addEventListener('change', function(e) {
  const box = document.getElementById('lanInfoBox');
  if (e.target.checked) {
    box.classList.remove('hidden');
    if (window.AndroidBridge && window.AndroidBridge.enableLanSharing) {
      window.AndroidBridge.enableLanSharing(true);
    }
  } else {
    box.classList.add('hidden');
    if (window.AndroidBridge && window.AndroidBridge.enableLanSharing) {
      window.AndroidBridge.enableLanSharing(false);
    }
  }
});

document.getElementById('btnRestartDaemon').addEventListener('click', function() {
  if (window.AndroidBridge && window.AndroidBridge.restartDaemon) {
    window.AndroidBridge.restartDaemon();
    showToast('正在重启网关核心...');
  } else {
    showToast('指令已触发');
  }
});

function openView(view) {
  if (window.AndroidBridge && window.AndroidBridge.openDashboardView) {
    window.AndroidBridge.openDashboardView(view);
  } else if (window.AndroidBridge && window.AndroidBridge.openNativeDashboard) {
    window.AndroidBridge.openNativeDashboard();
  }
}

document.getElementById('btnOpenNativeDashboard').addEventListener('click', function() {
  openView('');
});

document.getElementById('btnNavProviders').addEventListener('click', function() {
  openView('providers');
});

document.getElementById('btnNavGateway').addEventListener('click', function() {
  openView('gateway');
});

document.getElementById('btnNavRouting').addEventListener('click', function() {
  openView('routing');
});

document.getElementById('btnNavUsage').addEventListener('click', function() {
  openView('usage');
});

document.getElementById('btnOpenKeys').addEventListener('click', function() {
  openView('gateway');
});

document.getElementById('btnClearLogs').addEventListener('click', function() {
  const container = document.getElementById('logContainer');
  if (container) container.innerHTML = '';
});

function migrationPassword() {
  const input = document.getElementById('migrationPassword');
  const password = input ? input.value : '';
  if (!password || password.length < 8) {
    showToast('请先填写至少 8 位迁移密码');
    return null;
  }
  return password;
}

function showInputNotice() {
  const note = document.getElementById('migrationNote');
  if (note) note.innerText = '请先点击密码框输入至少 8 位迁移密码';
}

document.getElementById('btnExportConfig').addEventListener('click', function() {
  const password = migrationPassword();
  if (!password) return;
  if (window.AndroidBridge && window.AndroidBridge.exportConfig) {
    window.AndroidBridge.exportConfig(password);
    showToast('请选择配置备份保存位置');
  } else {
    showToast('当前环境不支持配置导出');
  }
});

document.getElementById('btnImportConfig').addEventListener('click', function() {
  const input = document.getElementById('migrationPassword');
  const password = input ? input.value : '';
  if (window.AndroidBridge && window.AndroidBridge.importConfig) {
    window.AndroidBridge.importConfig(password);
    showToast('请选择 .magpie 配置文件');
  } else {
    showToast('当前环境不支持配置导入');
  }
});

window.onMigrationResult = function(ok, message) {
  const note = document.getElementById('migrationNote');
  if (note) note.innerText = message;
  showToast(message);
};

window.onNativeStateUpdate = function(jsonStr) {
  try {
    const state = JSON.parse(jsonStr);
    if (state.ip) {
      document.getElementById('lanIpText').innerText = state.ip;
      document.getElementById('lanGatewayUrl').innerText = `http://${state.ip}:3425/v1`;
    }
    document.getElementById('lanKeyText').innerText = state.key || '在内置密钥管理中生成';
    if (state.modelsCount !== undefined) {
      document.getElementById('activeModelsCount').innerText = state.modelsCount;
    }
    if (state.requestsCount !== undefined) {
      document.getElementById('requestsCount').innerText = state.requestsCount;
    }
    if (state.phase) {
      pendingPhase = null;
      renderPhase(state.phase);
    }
    if (state.lanEnabled !== undefined) {
      document.getElementById('lanToggle').checked = state.lanEnabled;
      document.getElementById('lanInfoBox').classList.toggle('hidden', !state.lanEnabled);
    }
  } catch (e) {
    console.error('Failed to parse native state', e);
  }
};

window.onNativeLog = function(level, msg) {
  const container = document.getElementById('logContainer');
  if (!container) return;
  const div = document.createElement('div');
  div.className = `log-line ${level}`;
  div.innerText = `[${new Date().toLocaleTimeString()}] ${msg}`;
  container.appendChild(div);
  container.scrollTop = container.scrollHeight;
};
