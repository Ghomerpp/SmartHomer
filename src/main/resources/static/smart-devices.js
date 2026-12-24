(function () {
    'use strict';

    const TOKEN_KEY = 'staffToken';
    const STAFF_KEY = 'staffInfo';
    const POLL_MS = 15000;

    const el = {
        loginView: document.getElementById('loginView'),
        dashboard: document.getElementById('dashboard'),
        username: document.getElementById('username'),
        password: document.getElementById('password'),
        loginBtn: document.getElementById('loginBtn'),
        loginError: document.getElementById('loginError'),
        staffName: document.getElementById('staffName'),
        logoutBtn: document.getElementById('logoutBtn'),

        addDeviceBtn: document.getElementById('addDeviceBtn'),
        syncBtn: document.getElementById('syncBtn'),
        syncStatus: document.getElementById('syncStatus'),
        deviceRows: document.getElementById('deviceRows'),
        emptyHint: document.getElementById('emptyHint'),

        bindModal: document.getElementById('bindModal'),
        bindTarget: document.getElementById('bindTarget'),
        bindRoomSelect: document.getElementById('bindRoomSelect'),
        bindStatus: document.getElementById('bindStatus'),
        bindCancel: document.getElementById('bindCancel'),
        bindConfirm: document.getElementById('bindConfirm'),
    };

    let token = localStorage.getItem(TOKEN_KEY) || '';
    let staff = null;
    let pollTimer = null;
    let autoSyncing = false;
    let roomsLoaded = false;
    let currentBindDevice = null;

    function showLogin(message) {
        el.loginView.hidden = false;
        el.dashboard.hidden = true;
        el.loginError.textContent = message || '';
    }

    function showDashboard() {
        el.loginView.hidden = true;
        el.dashboard.hidden = false;
        el.staffName.textContent = staff ? staff.displayName : '';
        const superAdmin = staff && staff.role === 'SUPER_ADMIN';
        el.addDeviceBtn.hidden = !superAdmin;
        if (!roomsLoaded) {
            roomsLoaded = true;
            loadRoomOptions();
        }
        checkAndRefresh();
        startPolling();
    }

    async function loadRoomOptions() {
        try {
            const hotelId = staff && staff.hotelId ? staff.hotelId : 1;
            const rooms = await api('/api/v1/rooms?hotelId=' + encodeURIComponent(hotelId));
            const sorted = (rooms || []).slice().sort(function (a, b) {
                const fa = Number(a.floor) || 0;
                const fb = Number(b.floor) || 0;
                if (fa !== fb) {
                    return fa - fb;
                }
                return Number(a.roomNo) - Number(b.roomNo);
            });
            sorted.forEach(function (room) {
                const option = document.createElement('option');
                option.value = room.id;
                option.textContent = room.roomNo + (room.floor ? ' · ' + room.floor + 'F' : '');
                el.bindRoomSelect.appendChild(option);
            });
        } catch (e) {
            // 房间列表失败时仍可查看和同步设备
        }
    }

    function startPolling() {
        if (pollTimer) {
            return;
        }
        pollTimer = setInterval(function () {
            if (!document.hidden && !el.dashboard.hidden) {
                checkAndRefresh();
            }
        }, POLL_MS);
    }

    function stopPolling() {
        if (pollTimer) {
            clearInterval(pollTimer);
            pollTimer = null;
        }
    }

    function logout() {
        stopPolling();
        const current = localStorage.getItem(TOKEN_KEY);
        if (current) {
            fetch('/api/v1/auth/sessions/current', {
                method: 'DELETE',
                headers: { 'Authorization': 'Bearer ' + current },
                keepalive: true
            }).catch(function () {});
        }
        token = '';
        staff = null;
        localStorage.removeItem(TOKEN_KEY);
        localStorage.removeItem(STAFF_KEY);
        showLogin('');
    }

    async function api(path, options) {
        const opts = options || {};
        const headers = Object.assign({}, opts.headers || {});
        if (token) {
            headers['Authorization'] = 'Bearer ' + token;
        }
        if (opts.body && !headers['Content-Type']) {
            headers['Content-Type'] = 'application/json';
        }
        const res = await fetch(path, Object.assign({}, opts, { headers: headers }));
        let result = null;
        try {
            result = await res.json();
        } catch (e) {
            // ignore
        }
        if (res.status === 401 || (result && result.code === 401)) {
            logout();
            throw new Error('登录已失效，请重新登录');
        }
        if (!res.ok || !result || result.code !== 200) {
            throw new Error((result && result.message) || ('HTTP ' + res.status));
        }
        return result.data;
    }

    async function login() {
        const username = el.username.value.trim();
        const password = el.password.value;
        if (!username || !password) {
            el.loginError.textContent = '请输入用户名和密码';
            return;
        }
        el.loginBtn.disabled = true;
        el.loginError.textContent = '';
        try {
            const data = await api('/api/v1/auth/sessions', {
                method: 'POST',
                body: JSON.stringify({ username: username, password: password }),
            });
            token = data.token;
            staff = data.staff;
            localStorage.setItem(TOKEN_KEY, token);
            localStorage.setItem(STAFF_KEY, JSON.stringify(staff));
            el.password.value = '';
            showDashboard();
        } catch (e) {
            el.loginError.textContent = e.message;
        } finally {
            el.loginBtn.disabled = false;
        }
    }

    async function verifySession() {
        if (!token) {
            showLogin('');
            return;
        }
        try {
            staff = await api('/api/v1/auth/sessions/current');
            showDashboard();
        } catch (e) {
            showLogin(e.message);
        }
    }

    async function checkAndRefresh() {
        if (autoSyncing) {
            return;
        }
        try {
            const check = await api('/api/v1/admin/devices/sync-status');
            if (check && check.needsSync) {
                await syncDevices(true, check);
                return;
            }
            if (check) {
                el.syncStatus.textContent = '已与 Home Assistant 一致（'
                    + check.haCount + ' 台）';
            }
        } catch (e) {
            // 比对失败时仍然刷新列表
        }
        await loadDevices();
    }

    async function loadDevices() {
        try {
            const devices = await api('/api/v1/admin/devices');
            renderRows(devices || []);
        } catch (e) {
            el.deviceRows.innerHTML = '';
            el.emptyHint.hidden = false;
            el.emptyHint.textContent = '加载失败：' + e.message;
        }
    }

    async function syncDevices(auto, check) {
        if (autoSyncing || el.syncBtn.disabled) {
            return;
        }
        autoSyncing = true;
        el.syncBtn.disabled = true;
        if (auto && check) {
            el.syncStatus.textContent = '检测到设备变化（数据库 ' + check.dbCount
                + ' 台 / HA ' + check.haCount + ' 台），正在同步…';
        } else {
            el.syncStatus.textContent = auto ? '正在自动同步…' : '正在同步设备…';
        }
        try {
            const data = await api('/api/v1/device-sync-jobs', { method: 'POST' });
            if (data && data.skipped) {
                el.syncStatus.textContent = '已有同步任务正在运行，请稍后再试';
            } else if (data) {
                el.syncStatus.textContent = '同步完成：新增 ' + data.added
                    + '，更新 ' + data.updated + '，删除 ' + data.unavailable
                    + '，共 ' + data.total;
            }
            await loadDevices();
        } catch (e) {
            el.syncStatus.textContent = '同步失败：' + e.message;
        } finally {
            autoSyncing = false;
            el.syncBtn.disabled = false;
        }
    }

    function openHomeAssistant() {
        const win = window.open('about:blank', '_blank');
        api('/api/v1/admin/home-assistant-url').then(function (url) {
            if (win && !win.closed) {
                win.location.href = url;
            } else {
                window.open(url, '_blank', 'noopener');
            }
        }).catch(function (e) {
            if (win && !win.closed) {
                win.close();
            }
            el.syncStatus.textContent = '无法打开 Home Assistant：' + e.message;
        });
    }

    function typeLabel(domain) {
        const map = {
            light: '灯光',
            switch: '开关',
            cover: '窗帘',
            climate: '空调'
        };
        return map[domain] || domain || '-';
    }

    function renderRows(devices) {
        el.deviceRows.innerHTML = '';
        el.emptyHint.hidden = devices.length > 0;
        el.emptyHint.textContent = 'Home Assistant 中暂无可控设备。';

        devices.forEach(function (device) {
            const synced = device.synced !== false;
            const tr = document.createElement('tr');

            const roomTd = document.createElement('td');
            const room = document.createElement('div');
            room.className = 'rv-room';
            room.textContent = synced ? (device.roomNo || '未绑定') : '新发现';
            const roomSub = document.createElement('div');
            roomSub.className = 'rv-sub';
            roomSub.textContent = synced
                ? (device.floor ? device.floor + 'F' : '未绑定房间')
                : 'HA 自动发现';
            roomTd.append(room, roomSub);

            const nameTd = document.createElement('td');
            nameTd.textContent = device.friendlyName || '-';

            const entityTd = document.createElement('td');
            const entity = document.createElement('div');
            entity.className = 'rv-sub';
            entity.style.fontFamily = 'Consolas, Monaco, monospace';
            entity.textContent = device.entityId;
            entityTd.appendChild(entity);

            const typeTd = document.createElement('td');
            typeTd.textContent = typeLabel(device.domain);

            const aliasTd = document.createElement('td');
            aliasTd.textContent = device.aliases || '-';

            const statusTd = document.createElement('td');
            const badge = document.createElement('span');
            let css = 'offline';
            let label = '离线';
            if (!synced) {
                css = 'unpaired';
                label = '待同步';
            } else if (device.enabled !== 1) {
                css = 'disabled';
                label = '已停用';
            } else if (device.online) {
                css = 'normal';
                label = '在线';
            }
            badge.className = 'rv-status ' + css;
            const dot = document.createElement('i');
            badge.append(dot, document.createTextNode(label));
            statusTd.appendChild(badge);
            if (device.state) {
                const stateSub = document.createElement('div');
                stateSub.className = 'rv-sub';
                stateSub.textContent = '状态：' + device.state;
                statusTd.appendChild(stateSub);
            }

            const actionTd = document.createElement('td');
            const actions = document.createElement('div');
            actions.className = 'rv-actions';
            if (synced) {
                const bindBtn = document.createElement('button');
                bindBtn.type = 'button';
                bindBtn.className = 'kp-action';
                bindBtn.textContent = device.roomNo ? '更换房间' : '绑定房间';
                bindBtn.addEventListener('click', function () {
                    openBindModal(device);
                });
                actions.appendChild(bindBtn);
            } else {
                const wait = document.createElement('span');
                wait.className = 'rv-sub';
                wait.textContent = '等待同步';
                actions.appendChild(wait);
            }
            actionTd.appendChild(actions);

            tr.append(roomTd, nameTd, entityTd, typeTd, aliasTd, statusTd, actionTd);
            el.deviceRows.appendChild(tr);
        });
    }

    function openBindModal(device) {
        currentBindDevice = device;
        el.bindTarget.textContent = (device.friendlyName || device.entityId)
            + ' · ' + device.entityId;
        el.bindRoomSelect.value = device.roomId ? String(device.roomId) : '';
        el.bindStatus.textContent = '';
        el.bindModal.hidden = false;
    }

    function closeBindModal() {
        el.bindModal.hidden = true;
        currentBindDevice = null;
    }

    async function saveBinding() {
        if (!currentBindDevice || !currentBindDevice.id) {
            return;
        }
        el.bindConfirm.disabled = true;
        el.bindStatus.textContent = '正在保存…';
        try {
            await api('/api/v1/admin/devices/' + currentBindDevice.id, {
                method: 'PATCH',
                body: JSON.stringify({
                    roomId: el.bindRoomSelect.value ? Number(el.bindRoomSelect.value) : null
                })
            });
            closeBindModal();
            await loadDevices();
        } catch (e) {
            el.bindStatus.textContent = e.message;
        } finally {
            el.bindConfirm.disabled = false;
        }
    }

    el.loginBtn.addEventListener('click', login);
    el.password.addEventListener('keydown', function (e) {
        if (e.key === 'Enter' && !e.isComposing) {
            login();
        }
    });
    el.logoutBtn.addEventListener('click', logout);
    el.syncBtn.addEventListener('click', function () { syncDevices(false); });
    el.addDeviceBtn.addEventListener('click', openHomeAssistant);
    el.bindCancel.addEventListener('click', closeBindModal);
    el.bindConfirm.addEventListener('click', saveBinding);
    el.bindModal.addEventListener('click', function (e) {
        if (e.target === el.bindModal) {
            closeBindModal();
        }
    });

    document.addEventListener('visibilitychange', function () {
        if (!document.hidden && !el.dashboard.hidden) {
            checkAndRefresh();
        }
    });

    try {
        const saved = localStorage.getItem(STAFF_KEY);
        staff = saved ? JSON.parse(saved) : null;
    } catch (e) {
        staff = null;
    }
    verifySession();
})();
