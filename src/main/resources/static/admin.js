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
        refreshPending: document.getElementById('refreshPending'),
        pendingList: document.getElementById('pendingList'),

        gpPhone: document.getElementById('gpPhone'),
        gpIdCard: document.getElementById('gpIdCard'),
        gpPassword: document.getElementById('gpPassword'),
        gpSearchBtn: document.getElementById('gpSearchBtn'),
        gpStatus: document.getElementById('gpStatus'),
        gpResult: document.getElementById('gpResult'),
        gpGuest: document.getElementById('gpGuest'),
        gpList: document.getElementById('gpList'),
        gpNewCategory: document.getElementById('gpNewCategory'),
        gpNewContent: document.getElementById('gpNewContent'),
        gpNewSensitivity: document.getElementById('gpNewSensitivity'),
        gpAddBtn: document.getElementById('gpAddBtn'),
    };

    let token = localStorage.getItem(TOKEN_KEY) || '';
    let staff = null;
    let gpGuestId = null;

    function showLogin(message) {
        el.loginView.hidden = false;
        el.dashboard.hidden = true;
        el.loginError.textContent = message || '';
    }

    function showDashboard() {
        el.loginView.hidden = true;
        el.dashboard.hidden = false;
        el.staffName.textContent = staff ? staff.displayName : '';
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
            await loadPending();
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
            await loadPending();
        } catch (e) {
            showLogin(e.message);
        }
    }

    async function loadPending() {
        el.pendingList.innerHTML = '';
        try {
            const items = await api('/api/v1/admin/preference-candidates?status=PENDING');
            renderPending(items || []);
        } catch (e) {
            const empty = document.createElement('div');
            empty.className = 'pending-empty';
            empty.textContent = '加载失败：' + e.message;
            el.pendingList.appendChild(empty);
        }
    }

    function sensitivityBadge(sensitivity) {
        const span = document.createElement('span');
        const value = sensitivity || 'NORMAL';
        span.className = 'badge ' + (value === 'HIGH' ? 'badge-high'
            : value === 'SENSITIVE' ? 'badge-sensitive' : 'badge-normal');
        span.textContent = value === 'HIGH' ? '高敏感'
            : value === 'SENSITIVE' ? '敏感' : '普通';
        return span;
    }

    function evidenceText(json) {
        if (!json) {
            return '';
        }
        try {
            const parsed = JSON.parse(json);
            if (Array.isArray(parsed)) {
                return parsed.join(' / ');
            }
            return String(parsed);
        } catch (e) {
            return json;
        }
    }

    function duplicateInfo(item) {
        if (!item.duplicateStatus || item.duplicateStatus === 'NONE') {
            return null;
        }
        const box = document.createElement('div');
        box.className = 'pending-duplicate';
        const conflict = item.duplicateStatus === 'CONFLICT';
        let text = conflict ? '语义冲突' : '疑似重复';
        if (item.duplicateOf) {
            text += '：与偏好 #' + item.duplicateOf;
        }
        if (item.duplicateContent) {
            text += '「' + item.duplicateContent + '」';
        }
        if (item.duplicateScore != null) {
            text += ' 相似度 ' + Number(item.duplicateScore).toFixed(2);
        }
        const reasons = {
            CANONICAL: '标准键相同',
            CANONICAL_HIGH: '高风险标准键相同',
            MODEL_DUPLICATE: '模型判定重复',
            MODEL_SAME: '模型确认同义',
            MODEL_CONFLICT: '模型确认冲突',
            VECTOR_SIMILAR: '向量相似',
            CONFIRM_UNAVAILABLE: '二次确认不可用',
            SPECIALIZATION: '上下位关系：新偏好更具体',
            GENERALIZATION: '上下位关系：新偏好更宽泛'
        };
        if (item.duplicateRelation) {
            text += ' · ' + (reasons[item.duplicateRelation] || item.duplicateRelation);
        } else if (item.duplicateReason) {
            text += ' · ' + (reasons[item.duplicateReason] || item.duplicateReason);
        }
        box.textContent = text;
        return box;
    }

    function renderPending(items) {
        el.pendingList.innerHTML = '';
        if (!items.length) {
            const empty = document.createElement('div');
            empty.className = 'pending-empty';
            empty.textContent = '暂无待复核的偏好。';
            el.pendingList.appendChild(empty);
            return;
        }

        items.forEach(function (item) {
            const row = document.createElement('div');
            row.className = 'pending-item';

            const main = document.createElement('div');
            main.className = 'pending-main';

            const content = document.createElement('div');
            content.className = 'pending-content';
            content.textContent = item.content;

            const meta = document.createElement('div');
            meta.className = 'pending-meta';
            const parts = [
                '入住 #' + item.stayId,
                '住客 #' + item.guestId,
                item.category || '未分类',
                '置信度 ' + Number(item.confidence || 0).toFixed(2),
            ];
            parts.forEach(function (part) {
                const span = document.createElement('span');
                span.textContent = part;
                meta.appendChild(span);
            });
            meta.appendChild(sensitivityBadge(item.sensitivity));

            main.append(content, meta);

            const evidence = evidenceText(item.evidenceJson);
            if (evidence) {
                const quote = document.createElement('div');
                quote.className = 'pending-evidence';
                quote.textContent = '原文：' + evidence;
                main.appendChild(quote);
            }

            const duplicate = duplicateInfo(item);
            if (duplicate) {
                main.appendChild(duplicate);
            }

            const actions = document.createElement('div');
            actions.className = 'pending-actions';

            const approve = document.createElement('button');
            approve.className = 'kp-action';
            approve.textContent = '通过';
            approve.addEventListener('click', function () {
                review(item.id, 'APPROVE', null);
            });

            const rename = document.createElement('button');
            rename.className = 'kp-action';
            rename.textContent = '修改';
            rename.addEventListener('click', function () {
                const value = window.prompt('修改后的偏好内容', item.content);
                if (value !== null && value.trim()) {
                    review(item.id, 'UPDATE', value.trim());
                }
            });

            const reject = document.createElement('button');
            reject.className = 'kp-action danger';
            reject.textContent = '拒绝';
            reject.addEventListener('click', function () {
                review(item.id, 'REJECT', null);
            });

            actions.append(approve, rename);

            if (item.duplicateOf && item.duplicateStatus
                    && item.duplicateStatus !== 'NONE') {
                const merge = document.createElement('button');
                merge.type = 'button';
                merge.className = 'kp-action';
                merge.textContent = '合并';
                merge.addEventListener('click', function () {
                    if (window.confirm('将这条偏好合并到 #' + item.duplicateOf + '？')) {
                        review(item.id, 'MERGE', null, item.duplicateOf);
                    }
                });
                actions.appendChild(merge);
            }

            actions.appendChild(reject);
            row.append(main, actions);
            el.pendingList.appendChild(row);
        });
    }

    async function review(candidateId, action, content, mergeIntoPreferenceId) {
        try {
            const body = { action: action };
            if (content) {
                body.content = content;
            }
            if (mergeIntoPreferenceId) {
                body.mergeIntoPreferenceId = mergeIntoPreferenceId;
            }
            await api('/api/v1/admin/preference-candidates/' + candidateId, {
                method: 'PATCH',
                body: JSON.stringify(body),
            });
            await loadPending();
        } catch (e) {
            window.alert('复核失败：' + e.message);
        }
    }

    function gpHeaders() {
        return { 'X-Secondary-Password': el.gpPassword.value };
    }

    function sensitivityLabel(value) {
        if (value === 'HIGH') {
            return { css: 'badge-high', text: '高敏感' };
        }
        if (value === 'SENSITIVE') {
            return { css: 'badge-sensitive', text: '敏感' };
        }
        return { css: 'badge-normal', text: '普通' };
    }

    async function searchGuestPreferences() {
        el.gpStatus.textContent = '';
        const phone = el.gpPhone.value.trim();
        const idCard = el.gpIdCard.value.trim();
        const password = el.gpPassword.value;
        if (!/^1\d{10}$/.test(phone)) {
            el.gpStatus.textContent = '请输入 11 位手机号';
            return;
        }
        if (!idCard) {
            el.gpStatus.textContent = '请输入身份证号或后四位';
            return;
        }
        if (!password) {
            el.gpStatus.textContent = '请输入二级密码';
            return;
        }

        el.gpSearchBtn.disabled = true;
        try {
            const profile = await api('/api/v1/admin/guest-preferences?phone='
                + encodeURIComponent(phone) + '&idCard=' + encodeURIComponent(idCard), {
                headers: gpHeaders()
            });
            gpGuestId = profile.guestId;
            renderGuestPreferences(profile);
            el.gpResult.hidden = false;
        } catch (e) {
            gpGuestId = null;
            el.gpResult.hidden = true;
            el.gpStatus.textContent = e.message;
        } finally {
            el.gpSearchBtn.disabled = false;
        }
    }

    function renderGuestPreferences(profile) {
        el.gpGuest.innerHTML = '';
        const name = document.createElement('span');
        name.textContent = '住客：';
        const strong = document.createElement('strong');
        strong.textContent = profile.displayName || '未登记姓名';
        name.appendChild(strong);
        const meta = document.createElement('span');
        meta.textContent = ' · 会员号 ' + (profile.memberNo || '-')
            + ' · 身份证后四位 ' + (profile.idCardLast4 || '----');
        el.gpGuest.append(name, meta);

        el.gpList.innerHTML = '';
        const preferences = profile.preferences || [];
        if (preferences.length === 0) {
            const empty = document.createElement('div');
            empty.className = 'gp-empty';
            empty.textContent = '该住客暂无生效中的偏好。';
            el.gpList.appendChild(empty);
            return;
        }

        preferences.forEach(function (item) {
            const row = document.createElement('div');
            row.className = 'gp-item';

            const main = document.createElement('div');
            main.className = 'gp-main';
            const content = document.createElement('div');
            content.className = 'gp-content';
            content.textContent = item.content;
            const metaRow = document.createElement('div');
            metaRow.className = 'gp-meta';
            const category = document.createElement('span');
            category.textContent = item.category || '未分类';
            const badgeInfo = sensitivityLabel(item.sensitivity);
            const badge = document.createElement('span');
            badge.className = 'badge ' + badgeInfo.css;
            badge.textContent = badgeInfo.text;
            metaRow.append(category, badge);
            main.append(content, metaRow);

            const actions = document.createElement('div');
            actions.className = 'gp-actions';
            const edit = document.createElement('button');
            edit.type = 'button';
            edit.className = 'kp-action';
            edit.textContent = '修改';
            edit.addEventListener('click', function () {
                editPreference(item);
            });
            const remove = document.createElement('button');
            remove.type = 'button';
            remove.className = 'kp-action danger';
            remove.textContent = '删除';
            remove.addEventListener('click', function () {
                deletePreference(item);
            });
            actions.append(edit, remove);

            row.append(main, actions);
            el.gpList.appendChild(row);
        });
    }

    async function editPreference(item) {
        const value = window.prompt('修改偏好内容', item.content);
        if (value === null) {
            return;
        }
        const content = value.trim();
        if (!content) {
            el.gpStatus.textContent = '偏好内容不能为空';
            return;
        }
        try {
            await api('/api/v1/admin/guest-preferences/' + item.id, {
                method: 'PATCH',
                headers: gpHeaders(),
                body: JSON.stringify({
                    content: content,
                    category: item.category,
                    sensitivity: item.sensitivity
                })
            });
            await searchGuestPreferences();
        } catch (e) {
            el.gpStatus.textContent = e.message;
        }
    }

    async function deletePreference(item) {
        if (!window.confirm('确定删除这条偏好吗？\n\n' + item.content)) {
            return;
        }
        try {
            await api('/api/v1/admin/guest-preferences/' + item.id, {
                method: 'DELETE',
                headers: gpHeaders()
            });
            await searchGuestPreferences();
        } catch (e) {
            el.gpStatus.textContent = e.message;
        }
    }

    async function addGuestPreference() {
        if (!gpGuestId) {
            el.gpStatus.textContent = '请先查询住客';
            return;
        }
        const content = el.gpNewContent.value.trim();
        if (!content) {
            el.gpStatus.textContent = '请填写偏好内容';
            return;
        }
        try {
            await api('/api/v1/admin/guests/' + gpGuestId + '/preferences', {
                method: 'POST',
                headers: gpHeaders(),
                body: JSON.stringify({
                    category: el.gpNewCategory.value.trim() || null,
                    content: content,
                    sensitivity: el.gpNewSensitivity.value
                })
            });
            el.gpNewCategory.value = '';
            el.gpNewContent.value = '';
            await searchGuestPreferences();
        } catch (e) {
            el.gpStatus.textContent = e.message;
        }
    }

    el.gpSearchBtn.addEventListener('click', searchGuestPreferences);
    el.gpPassword.addEventListener('keydown', function (e) {
        if (e.key === 'Enter' && !e.isComposing) {
            searchGuestPreferences();
        }
    });
    el.gpAddBtn.addEventListener('click', addGuestPreference);

    el.loginBtn.addEventListener('click', login);
    el.password.addEventListener('keydown', function (e) {
        if (e.key === 'Enter' && !e.isComposing) {
            login();
        }
    });
    el.logoutBtn.addEventListener('click', logout);
    el.refreshPending.addEventListener('click', loadPending);

    try {
        const saved = localStorage.getItem(STAFF_KEY);
        staff = saved ? JSON.parse(saved) : null;
    } catch (e) {
        staff = null;
    }
    verifySession();
})();
