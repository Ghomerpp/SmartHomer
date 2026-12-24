(function () {
    'use strict';

    const TOKEN_KEY = 'staffToken';
    const STAFF_KEY = 'staffInfo';

    const el = {
        loginView: document.getElementById('loginView'),
        dashboard: document.getElementById('dashboard'),
        username: document.getElementById('username'),
        password: document.getElementById('password'),
        loginBtn: document.getElementById('loginBtn'),
        loginError: document.getElementById('loginError'),
        staffName: document.getElementById('staffName'),
        logoutBtn: document.getElementById('logoutBtn'),

        statTotal: document.getElementById('statTotal'),
        statPaired: document.getElementById('statPaired'),
        statOnline: document.getElementById('statOnline'),
        statUnpaired: document.getElementById('statUnpaired'),

        batchBtn: document.getElementById('batchBtn'),
        floorFilter: document.getElementById('floorFilter'),
        statusFilter: document.getElementById('statusFilter'),
        keyword: document.getElementById('keyword'),
        refreshBtn: document.getElementById('refreshBtn'),
        deviceRows: document.getElementById('deviceRows'),
        emptyHint: document.getElementById('emptyHint'),

        batchModal: document.getElementById('batchModal'),
        batchHotel: document.getElementById('batchHotel'),
        batchFloorFrom: document.getElementById('batchFloorFrom'),
        batchFloorTo: document.getElementById('batchFloorTo'),
        batchType: document.getElementById('batchType'),
        batchSuffix: document.getElementById('batchSuffix'),
        batchStatus: document.getElementById('batchStatus'),
        batchCancel: document.getElementById('batchCancel'),
        batchConfirm: document.getElementById('batchConfirm'),

        pairModal: document.getElementById('pairModal'),
        pairTarget: document.getElementById('pairTarget'),
        pairCode: document.getElementById('pairCode'),
        pairExpires: document.getElementById('pairExpires'),
        pairStatus: document.getElementById('pairStatus'),
        copyPairCode: document.getElementById('copyPairCode'),
        closePairModal: document.getElementById('closePairModal'),
    };

    let token = localStorage.getItem(TOKEN_KEY) || '';
    let staff = null;
    let devices = [];
    let currentPairCode = '';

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
        el.batchBtn.hidden = !superAdmin;
        if (superAdmin) {
            el.batchHotel.value = staff.hotelId || 1;
        }
    }

    function logout() {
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
            await loadDevices();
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
            await loadDevices();
        } catch (e) {
            showLogin(e.message);
        }
    }

    async function loadDevices() {
        try {
            devices = await api('/api/v1/admin/room-devices');
            if (!Array.isArray(devices)) {
                devices = [];
            }
            renderStats();
            renderFloorOptions();
            renderRows();
        } catch (e) {
            el.emptyHint.hidden = false;
            el.emptyHint.textContent = '加载失败：' + e.message;
            el.deviceRows.innerHTML = '';
        }
    }

    function renderStats() {
        let paired = 0;
        let online = 0;
        let unpaired = 0;
        devices.forEach(function (device) {
            if (device.status === 0) {
                unpaired++;
            }
            if (device.status === 1) {
                paired++;
            }
            if (device.online) {
                online++;
            }
        });
        el.statTotal.textContent = devices.length;
        el.statPaired.textContent = paired;
        el.statOnline.textContent = online;
        el.statUnpaired.textContent = unpaired;
    }

    function renderFloorOptions() {
        const current = el.floorFilter.value;
        const floors = Array.from(new Set(devices.map(function (d) {
            return d.floor;
        }).filter(Boolean))).sort(function (a, b) {
            return Number(a) - Number(b);
        });
        el.floorFilter.innerHTML = '<option value="">全部楼层</option>';
        floors.forEach(function (floor) {
            const option = document.createElement('option');
            option.value = floor;
            option.textContent = floor + 'F';
            el.floorFilter.appendChild(option);
        });
        el.floorFilter.value = floors.indexOf(current) >= 0 ? current : '';
    }

    function filteredDevices() {
        const floor = el.floorFilter.value;
        const status = el.statusFilter.value;
        const keyword = el.keyword.value.trim().toLowerCase();
        return devices.filter(function (device) {
            if (floor && device.floor !== floor) {
                return false;
            }
            if (status !== '' && String(device.status) !== status) {
                return false;
            }
            if (keyword) {
                const haystack = ((device.roomNo || '') + ' ' + device.deviceNo
                    + ' ' + (device.name || '')).toLowerCase();
                if (haystack.indexOf(keyword) < 0) {
                    return false;
                }
            }
            return true;
        });
    }

    function statusInfo(device) {
        if (device.status === 0) {
            return { css: 'unpaired', label: '未配对' };
        }
        if (device.status === 2) {
            return { css: 'disabled', label: '停用' };
        }
        if (device.online) {
            return { css: 'normal', label: '在线' };
        }
        return { css: 'offline', label: '离线' };
    }

    function typeLabel(type) {
        if (type === 'VOICE') {
            return '语音盒';
        }
        if (type === 'TERMINAL') {
            return '终端';
        }
        return '平板';
    }

    function formatTime(value) {
        if (!value) {
            return '-';
        }
        return String(value).replace('T', ' ').slice(0, 16);
    }

    function renderRows() {
        const rows = filteredDevices();
        el.deviceRows.innerHTML = '';
        el.emptyHint.hidden = rows.length > 0;
        if (rows.length === 0 && devices.length > 0) {
            el.emptyHint.textContent = '没有符合筛选条件的设备。';
        } else if (rows.length === 0) {
            el.emptyHint.textContent = '暂无设备记录，先点击右上角「批量创建设备」。';
        }

        const superAdmin = staff && staff.role === 'SUPER_ADMIN';
        rows.forEach(function (device) {
            const tr = document.createElement('tr');

            const roomTd = document.createElement('td');
            const room = document.createElement('div');
            room.className = 'rv-room';
            room.textContent = device.roomNo || '-';
            const roomSub = document.createElement('div');
            roomSub.className = 'rv-sub';
            roomSub.textContent = (device.floor ? device.floor + 'F' : '') + ' · 房间';
            roomTd.append(room, roomSub);

            const noTd = document.createElement('td');
            const no = document.createElement('div');
            no.textContent = device.deviceNo;
            const noSub = document.createElement('div');
            noSub.className = 'rv-sub';
            noSub.textContent = device.name || device.deviceNo;
            noTd.append(no, noSub);

            const typeTd = document.createElement('td');
            typeTd.textContent = typeLabel(device.deviceType);

            const statusTd = document.createElement('td');
            const info = statusInfo(device);
            const badge = document.createElement('span');
            badge.className = 'rv-status ' + info.css;
            const dot = document.createElement('i');
            badge.append(dot, document.createTextNode(info.label));
            statusTd.appendChild(badge);

            const seenTd = document.createElement('td');
            seenTd.textContent = formatTime(device.lastSeenAt);

            const actionTd = document.createElement('td');
            const actions = document.createElement('div');
            actions.className = 'rv-actions';

            if (superAdmin) {
                if (device.status !== 2) {
                    actions.appendChild(actionButton('配对码', function () {
                        openPairModal(device);
                    }));
                }
                if (device.status === 1) {
                    actions.appendChild(actionButton('停用', function () {
                        updateStatus(device, 2);
                    }));
                } else if (device.status === 2 && device.pairedAt) {
                    actions.appendChild(actionButton('启用', function () {
                        updateStatus(device, 1);
                    }));
                }
                if (device.status !== 0) {
                    const revoke = actionButton('解绑', function () {
                        revokeDevice(device);
                    });
                    revoke.classList.add('danger');
                    actions.appendChild(revoke);
                }
            } else {
                const hint = document.createElement('span');
                hint.className = 'rv-sub';
                hint.textContent = '仅管理员可操作';
                actions.appendChild(hint);
            }
            actionTd.appendChild(actions);

            tr.append(roomTd, noTd, typeTd, statusTd, seenTd, actionTd);
            el.deviceRows.appendChild(tr);
        });
    }

    function actionButton(text, handler) {
        const button = document.createElement('button');
        button.type = 'button';
        button.className = 'kp-action';
        button.textContent = text;
        button.addEventListener('click', handler);
        return button;
    }

    async function updateStatus(device, status) {
        try {
            await api('/api/v1/admin/room-devices/' + device.id, {
                method: 'PATCH',
                body: JSON.stringify({ status: status }),
            });
            await loadDevices();
        } catch (e) {
            window.alert('操作失败：' + e.message);
        }
    }

    async function revokeDevice(device) {
        if (!window.confirm('确定解绑 ' + device.roomNo + ' 房的 ' + device.deviceNo
            + ' 吗？解绑后该设备需要重新配对。')) {
            return;
        }
        try {
            await api('/api/v1/admin/room-devices/' + device.id + '/pairing', { method: 'DELETE' });
            await loadDevices();
        } catch (e) {
            window.alert('解绑失败：' + e.message);
        }
    }

    async function openPairModal(device) {
        currentPairCode = '';
        el.pairCode.textContent = '------';
        el.pairExpires.textContent = '';
        el.pairStatus.textContent = '正在生成…';
        el.pairTarget.textContent = device.roomNo + ' 房 · ' + device.deviceNo;
        el.pairModal.hidden = false;
        try {
            const data = await api('/api/v1/admin/room-devices/' + device.id + '/pair-codes', {
                method: 'POST',
            });
            currentPairCode = data.code;
            el.pairCode.textContent = data.code;
            el.pairExpires.textContent = '有效期至 ' + formatTime(data.expiresAt);
            el.pairStatus.textContent = '';
            el.copyPairCode.textContent = '复制配对码';
            await loadDevices();
        } catch (e) {
            el.pairStatus.textContent = '生成失败：' + e.message;
        }
    }

    function copyPairCode() {
        if (!currentPairCode) {
            return;
        }
        const done = function () {
            el.copyPairCode.textContent = '已复制';
            setTimeout(function () { el.copyPairCode.textContent = '复制配对码'; }, 1500);
        };
        if (navigator.clipboard && navigator.clipboard.writeText) {
            navigator.clipboard.writeText(currentPairCode).then(done).catch(function () {
                el.pairStatus.textContent = '复制失败，请手动输入配对码';
            });
        } else {
            el.pairStatus.textContent = '当前浏览器不支持自动复制，请手动输入';
        }
    }

    async function batchCreate() {
        el.batchStatus.textContent = '';
        el.batchConfirm.disabled = true;
        try {
            const body = {
                hotelId: Number(el.batchHotel.value) || null,
                floorFrom: Number(el.batchFloorFrom.value),
                floorTo: Number(el.batchFloorTo.value),
                deviceType: el.batchType.value,
                suffix: el.batchSuffix.value.trim(),
            };
            const data = await api('/api/v1/admin/room-devices', {
                method: 'POST',
                body: JSON.stringify(body),
            });
            el.batchStatus.textContent = '';
            el.batchModal.hidden = true;
            window.alert('创建完成：新增 ' + data.created + ' 台，跳过 ' + data.skipped + ' 台。');
            await loadDevices();
        } catch (e) {
            el.batchStatus.textContent = e.message;
        } finally {
            el.batchConfirm.disabled = false;
        }
    }

    el.loginBtn.addEventListener('click', login);
    el.password.addEventListener('keydown', function (e) {
        if (e.key === 'Enter' && !e.isComposing) {
            login();
        }
    });
    el.logoutBtn.addEventListener('click', logout);
    el.refreshBtn.addEventListener('click', loadDevices);
    el.floorFilter.addEventListener('change', renderRows);
    el.statusFilter.addEventListener('change', renderRows);
    el.keyword.addEventListener('input', renderRows);

    el.batchBtn.addEventListener('click', function () {
        el.batchStatus.textContent = '';
        el.batchModal.hidden = false;
    });
    el.batchCancel.addEventListener('click', function () {
        el.batchModal.hidden = true;
    });
    el.batchConfirm.addEventListener('click', batchCreate);

    el.copyPairCode.addEventListener('click', copyPairCode);
    el.closePairModal.addEventListener('click', function () {
        el.pairModal.hidden = true;
        loadDevices();
    });
    el.pairModal.addEventListener('click', function (e) {
        if (e.target === el.pairModal) {
            el.pairModal.hidden = true;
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
