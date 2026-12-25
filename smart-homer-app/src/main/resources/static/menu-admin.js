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

        menuSelect: document.getElementById('menuSelect'),
        newMenuBtn: document.getElementById('newMenuBtn'),
        editMenuBtn: document.getElementById('editMenuBtn'),
        deleteMenuBtn: document.getElementById('deleteMenuBtn'),
        menuHint: document.getElementById('menuHint'),

        workspaceSub: document.getElementById('workspaceSub'),
        newItemBtn: document.getElementById('newItemBtn'),
        aiBatchImageBtn: document.getElementById('aiBatchImageBtn'),
        categoryTabs: document.getElementById('categoryTabs'),
        itemKeyword: document.getElementById('itemKeyword'),
        itemStatusFilter: document.getElementById('itemStatusFilter'),
        searchItemsBtn: document.getElementById('searchItemsBtn'),
        refreshBtn: document.getElementById('refreshBtn'),
        itemRows: document.getElementById('itemRows'),
        itemEmpty: document.getElementById('itemEmpty'),

        menuModal: document.getElementById('menuModal'),
        menuModalTitle: document.getElementById('menuModalTitle'),
        menuName: document.getElementById('menuName'),
        menuWeekday: document.getElementById('menuWeekday'),
        menuType: document.getElementById('menuType'),
        menuStatus: document.getElementById('menuStatus'),
        menuSort: document.getElementById('menuSort'),
        menuDescription: document.getElementById('menuDescription'),
        menuSaveBtn: document.getElementById('menuSaveBtn'),

        itemModal: document.getElementById('itemModal'),
        itemModalTitle: document.getElementById('itemModalTitle'),
        itemCategory: document.getElementById('itemCategory'),
        itemCategoryName: document.getElementById('itemCategoryName'),
        itemName: document.getElementById('itemName'),
        itemPrice: document.getElementById('itemPrice'),
        itemUnit: document.getElementById('itemUnit'),
        itemStatus: document.getElementById('itemStatus'),
        itemSort: document.getElementById('itemSort'),
        itemTags: document.getElementById('itemTags'),
        itemMealPeriods: document.getElementById('itemMealPeriods'),
        itemImageFile: document.getElementById('itemImageFile'),
        itemImagePreview: document.getElementById('itemImagePreview'),
        itemImageStatus: document.getElementById('itemImageStatus'),
        clearItemImageBtn: document.getElementById('clearItemImageBtn'),
        itemSaveBtn: document.getElementById('itemSaveBtn'),
    };

    let token = localStorage.getItem(TOKEN_KEY) || '';
    let staff = null;
    let hotelId = 1;
    let menus = [];
    let currentMenuId = null;
    let categories = [];
    let currentCategoryId = null;
    let items = [];
    let editingMenuId = null;
    let editingItemId = null;
    let itemImageUrl = '';
    let imageUploading = false;
    let jobPollTimer = null;
    let batchMonitorRunning = false;
    let lastResumeDone = -1;
    let activeJobItemIds = {};

    const STATUS_LABELS = {
        1: { text: '在售', cls: 'on' },
        0: { text: '下架', cls: 'off' },
        2: { text: '售罄', cls: 'soldout' },
    };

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
        if (opts.body && !(opts.body instanceof FormData) && !headers['Content-Type']) {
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
            hotelId = (staff && staff.hotelId) || 1;
            localStorage.setItem(TOKEN_KEY, token);
            localStorage.setItem(STAFF_KEY, JSON.stringify(staff));
            el.password.value = '';
            showDashboard();
            await loadMenus();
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
            hotelId = (staff && staff.hotelId) || 1;
            localStorage.setItem(STAFF_KEY, JSON.stringify(staff));
            showDashboard();
            await loadMenus();
        } catch (e) {
            showLogin(e.message);
        }
    }

    async function loadMenus() {
        try {
            menus = await api('/api/v1/admin/menus?hotelId=' + encodeURIComponent(hotelId)) || [];
            if (!menus.some(function (m) { return m.id === currentMenuId; })) {
                currentMenuId = menus.length ? menus[0].id : null;
                currentCategoryId = null;
            }
            renderMenuSelect();
            renderMenuHint();
            await loadWorkspace();
        } catch (e) {
            menus = [];
            currentMenuId = null;
            renderMenuSelect();
            renderMenuHint();
            el.menuHint.textContent = '加载失败：' + e.message;
            clearWorkspace();
        }
    }

    function renderMenuSelect() {
        el.menuSelect.innerHTML = '';
        if (!menus.length) {
            const opt = document.createElement('option');
            opt.value = '';
            opt.textContent = '暂无菜单';
            el.menuSelect.appendChild(opt);
        } else {
            menus.forEach(function (menu) {
                const opt = document.createElement('option');
                opt.value = String(menu.id);
                opt.textContent = menu.name + (menu.status === 1 ? '' : '（已下架）');
                opt.selected = menu.id === currentMenuId;
                el.menuSelect.appendChild(opt);
            });
        }
        el.menuSelect.disabled = menus.length === 0;
        const hasMenu = currentMenuId != null;
        el.editMenuBtn.disabled = !hasMenu;
        el.deleteMenuBtn.disabled = !hasMenu;
        el.newItemBtn.disabled = !hasMenu;
    }

    function renderMenuHint() {
        el.menuHint.innerHTML = '';
        const menu = menus.find(function (m) { return m.id === currentMenuId; });
        if (!menu) {
            el.menuHint.textContent = '当前酒店还没有电子菜单，点击「新建菜单」开始添加。';
            return;
        }
        const info = document.createElement('span');
        info.textContent = '当前菜单：' + menu.name + ' · ' + (menu.description || '暂无说明');
        el.menuHint.appendChild(info);
        const link = document.createElement('a');
        link.href = '/menu.html?menuId=' + encodeURIComponent(menu.id);
        link.target = '_blank';
        link.rel = 'noopener';
        link.className = 'kp-action';
        link.style.marginLeft = '10px';
        link.textContent = '打开顾客端菜单';
        el.menuHint.appendChild(link);
    }

    async function loadWorkspace() {
        activeJobItemIds = {};
        const menu = menus.find(function (m) { return m.id === currentMenuId; });
        if (!menu) {
            el.workspaceSub.textContent = '请先新建一个菜单。';
            clearWorkspace();
            return;
        }
        el.workspaceSub.textContent = '正在编辑：' + menu.name + ' · 分类 ' + (menu.categoryCount || 0)
            + ' 个 · 菜品 ' + (menu.itemCount || 0) + ' 个';
        await loadCategories();
        await loadItems();
        resumeJobPolling(currentMenuId);
    }

    function clearWorkspace() {
        stopResumePoll();
        categories = [];
        currentCategoryId = null;
        items = [];
        renderCategoryTabs();
        renderItems();
        updateCategoryButtons();
    }

    async function loadCategories() {
        if (currentMenuId == null) {
            categories = [];
            currentCategoryId = null;
            renderCategoryTabs();
            updateCategoryButtons();
            return;
        }
        try {
            categories = await api('/api/v1/admin/menu-categories?menuId='
                + encodeURIComponent(currentMenuId)) || [];
            if (!categories.some(function (c) { return c.id === currentCategoryId; })) {
                currentCategoryId = null;
            }
            renderCategoryTabs();
            updateCategoryButtons();
        } catch (e) {
            categories = [];
            currentCategoryId = null;
            renderCategoryTabs();
            updateCategoryButtons();
            el.workspaceSub.textContent = '分类加载失败：' + e.message;
        }
    }

    function renderCategoryTabs() {
        el.categoryTabs.innerHTML = '';
        if (currentMenuId == null) {
            return;
        }
        const all = document.createElement('button');
        all.type = 'button';
        all.className = 'menu-cat-tab' + (currentCategoryId === null ? ' active' : '');
        all.textContent = '全部';
        const allCount = document.createElement('span');
        allCount.className = 'menu-cat-count';
        allCount.textContent = String(categories.reduce(function (sum, c) {
            return sum + (c.itemCount || 0);
        }, 0));
        all.appendChild(allCount);
        all.addEventListener('click', function () {
            currentCategoryId = null;
            renderCategoryTabs();
            updateCategoryButtons();
            loadItems();
        });
        el.categoryTabs.appendChild(all);

        categories.forEach(function (cat) {
            const btn = document.createElement('button');
            btn.type = 'button';
            btn.className = 'menu-cat-tab' + (currentCategoryId === cat.id ? ' active' : '');
            if (cat.status !== 1) {
                btn.style.opacity = '0.62';
            }
            const name = document.createElement('span');
            name.textContent = cat.name + (cat.status === 1 ? '' : '（停用）');
            const count = document.createElement('span');
            count.className = 'menu-cat-count';
            count.textContent = String(cat.itemCount || 0);
            btn.append(name, count);
            btn.addEventListener('click', function () {
                currentCategoryId = cat.id;
                renderCategoryTabs();
                updateCategoryButtons();
                loadItems();
            });
            el.categoryTabs.appendChild(btn);
        });
    }

    function currentCategory() {
        return categories.find(function (c) { return c.id === currentCategoryId; });
    }

    function updateCategoryButtons() {
        // 分类现在随菜品表单一起维护，不再有独立分类操作按钮
    }

    async function loadItems() {
        if (currentMenuId == null) {
            items = [];
            renderItems();
            return;
        }
        try {
            const params = new URLSearchParams();
            params.set('menuId', String(currentMenuId));
            if (currentCategoryId != null) {
                params.set('categoryId', String(currentCategoryId));
            }
            const keyword = el.itemKeyword.value.trim();
            if (keyword) {
                params.set('keyword', keyword);
            }
            items = await api('/api/v1/admin/menu-items?' + params.toString()) || [];
            renderItems();
            updateMenuStats();
        } catch (e) {
            items = [];
            renderItems('菜品加载失败：' + e.message);
        }
    }

    async function updateMenuStats() {
        try {
            const latest = await api('/api/v1/admin/menus?hotelId=' + encodeURIComponent(hotelId)) || [];
            menus = latest;
            const menu = menus.find(function (m) { return m.id === currentMenuId; });
            if (menu) {
                el.workspaceSub.textContent = '正在编辑：' + menu.name + ' · 分类 ' + (menu.categoryCount || 0)
                    + ' 个 · 菜品 ' + (menu.itemCount || 0) + ' 个';
            }
            renderMenuSelect();
        } catch (e) {
            // ignore stats refresh failure
        }
    }

    function renderItems(errorMessage) {
        el.itemRows.innerHTML = '';
        const statusFilter = el.itemStatusFilter.value;
        const visible = items.filter(function (item) {
            return !statusFilter || String(item.status) === statusFilter;
        });
        if (!visible.length) {
            el.itemEmpty.hidden = false;
            if (errorMessage) {
                el.itemEmpty.textContent = errorMessage;
            } else if (currentMenuId == null) {
                el.itemEmpty.textContent = '请先新建一个菜单。';
            } else if (categories.length === 0) {
                el.itemEmpty.textContent = '先新增一个分类，再添加菜品。';
            } else {
                el.itemEmpty.textContent = '暂无菜品，点击右上角「添加菜品」。';
            }
            return;
        }
        el.itemEmpty.hidden = true;

        visible.forEach(function (item) {
            const tr = document.createElement('tr');

            const imageTd = document.createElement('td');
            const thumbWrap = document.createElement('div');
            thumbWrap.className = 'menu-thumb-wrap';
            if (item.imageUrl) {
                const img = document.createElement('img');
                img.className = 'menu-thumb';
                img.src = item.imageUrl;
                img.alt = item.name || '';
                img.loading = 'lazy';
                thumbWrap.appendChild(img);
            } else {
                const empty = document.createElement('div');
                empty.className = 'menu-thumb-empty';
                empty.textContent = '🍽';
                thumbWrap.appendChild(empty);
            }
            const jobStatus = activeJobItemIds[item.id];
            if (jobStatus) {
                const overlay = document.createElement('div');
                overlay.className = 'menu-gen-overlay ' + (jobStatus === 'RUNNING' ? 'running' : 'waiting');
                overlay.textContent = jobStatus === 'RUNNING' ? '生成中' : '等待';
                thumbWrap.appendChild(overlay);
            }
            imageTd.appendChild(thumbWrap);

            const nameTd = document.createElement('td');
            const name = document.createElement('div');
            name.className = 'menu-item-name';
            name.textContent = item.name || '-';
            nameTd.appendChild(name);
            if (item.tags) {
                const tags = document.createElement('div');
                tags.className = 'menu-tags';
                tags.style.marginTop = '5px';
                item.tags.split(/[,，]/).filter(function (t) { return t.trim(); })
                    .forEach(function (tag) {
                        const span = document.createElement('span');
                        span.className = 'menu-tag';
                        const cleanTag = tag.trim();
                        span.textContent = cleanTag;
                        applyTagColor(span, cleanTag);
                        tags.appendChild(span);
                    });
                nameTd.appendChild(tags);
            }

            const catTd = document.createElement('td');
            catTd.textContent = item.categoryName || '未分类';

            const priceTd = document.createElement('td');
            const price = document.createElement('span');
            price.className = 'menu-price';
            price.textContent = '¥' + Number(item.price || 0).toFixed(2)
                + (item.unit ? ' / ' + item.unit : '');
            priceTd.appendChild(price);

            const statusTd = document.createElement('td');
            const statusInfo = STATUS_LABELS[item.status] || { text: String(item.status), cls: 'off' };
            const badge = document.createElement('span');
            badge.className = 'menu-status-badge ' + statusInfo.cls;
            badge.textContent = statusInfo.text;
            statusTd.appendChild(badge);

            const sortTd = document.createElement('td');
            sortTd.textContent = String(item.sortOrder == null ? 0 : item.sortOrder);

            const actionTd = document.createElement('td');
            const actions = document.createElement('div');
            actions.className = 'menu-row-actions';

            const editBtn = document.createElement('button');
            editBtn.type = 'button';
            editBtn.className = 'kp-action';
            editBtn.textContent = '编辑';
            editBtn.addEventListener('click', function () {
                openItemModal(item);
            });

            const aiBtn = document.createElement('button');
            aiBtn.type = 'button';
            aiBtn.className = 'kp-action';
            if (activeJobItemIds[item.id]) {
                aiBtn.textContent = activeJobItemIds[item.id] === 'RUNNING' ? '生成中…' : '等待…';
                aiBtn.disabled = true;
            } else {
                aiBtn.textContent = item.imageUrl ? '重新生图' : 'AI 生图';
                aiBtn.addEventListener('click', function () {
                    submitItemImageJob(item, aiBtn);
                });
            }

            const toggleBtn = document.createElement('button');
            toggleBtn.type = 'button';
            toggleBtn.className = 'kp-action';
            if (item.status === 1) {
                toggleBtn.textContent = '下架';
                toggleBtn.addEventListener('click', function () {
                    updateItemStatus(item, 0, toggleBtn);
                });
            } else {
                toggleBtn.textContent = '上架';
                toggleBtn.addEventListener('click', function () {
                    updateItemStatus(item, 1, toggleBtn);
                });
            }

            const delBtn = document.createElement('button');
            delBtn.type = 'button';
            delBtn.className = 'kp-action danger';
            delBtn.textContent = '删除';
            delBtn.addEventListener('click', function () {
                deleteItem(item, delBtn);
            });

            actions.append(editBtn, aiBtn, toggleBtn, delBtn);
            actionTd.appendChild(actions);

            tr.append(imageTd, nameTd, catTd, priceTd, statusTd, sortTd, actionTd);
            el.itemRows.appendChild(tr);
        });
    }

    async function updateItemStatus(item, status, button) {
        if (button.disabled) return;
        button.disabled = true;
        try {
            await api('/api/v1/admin/menu-items/' + item.id, {
                method: 'PATCH',
                body: JSON.stringify({ status: status }),
            });
            await loadItems();
        } catch (e) {
            button.disabled = false;
            window.alert('操作失败：' + e.message);
        }
    }

    async function deleteItem(item, button) {
        if (button.disabled) return;
        if (!window.confirm('确定删除菜品「' + item.name + '」吗？')) {
            return;
        }
        button.disabled = true;
        try {
            await api('/api/v1/admin/menu-items/' + item.id, { method: 'DELETE' });
            await loadItems();
            await loadCategories();
        } catch (e) {
            button.disabled = false;
            window.alert('删除失败：' + e.message);
        }
    }

    /* ---------------- 菜单弹窗 ---------------- */
    function openMenuModal(menu) {
        editingMenuId = menu ? menu.id : null;
        el.menuModalTitle.textContent = menu ? '编辑菜单' : '新建菜单';
        el.menuName.value = menu ? (menu.name || '') : '';
        el.menuWeekday.value = menu && menu.weekday != null ? String(menu.weekday) : '';
        el.menuType.value = menu ? (menu.menuType || 'GENERAL') : 'GENERAL';
        el.menuStatus.value = String(menu ? menu.status : 1);
        el.menuSort.value = String(menu && menu.sortOrder != null ? menu.sortOrder : 0);
        el.menuDescription.value = menu ? (menu.description || '') : '';
        el.menuModal.hidden = false;
        el.menuName.focus();
    }

    async function saveMenu() {
        const name = el.menuName.value.trim();
        if (!name) {
            window.alert('请填写菜单名称');
            el.menuName.focus();
            return;
        }
        const payload = {
            name: name,
            weekday: el.menuWeekday.value ? Number(el.menuWeekday.value) : null,
            menuType: el.menuType.value,
            status: Number(el.menuStatus.value),
            sortOrder: Number(el.menuSort.value) || 0,
            description: el.menuDescription.value.trim(),
        };
        el.menuSaveBtn.disabled = true;
        try {
            let data;
            if (editingMenuId != null) {
                data = await api('/api/v1/admin/menus/' + editingMenuId, {
                    method: 'PATCH',
                    body: JSON.stringify(payload),
                });
            } else {
                payload.hotelId = hotelId;
                data = await api('/api/v1/admin/menus', {
                    method: 'POST',
                    body: JSON.stringify(payload),
                });
            }
            currentMenuId = data.id;
            el.menuModal.hidden = true;
            await loadMenus();
        } catch (e) {
            window.alert('保存失败：' + e.message);
        } finally {
            el.menuSaveBtn.disabled = false;
        }
    }

    async function deleteCurrentMenu() {
        const menu = menus.find(function (m) { return m.id === currentMenuId; });
        if (!menu) return;
        if (!window.confirm('确定删除菜单「' + menu.name + '」吗？\n菜单下的分类和菜品会一并删除。')) {
            return;
        }
        try {
            await api('/api/v1/admin/menus/' + menu.id, { method: 'DELETE' });
            currentMenuId = null;
            currentCategoryId = null;
            await loadMenus();
        } catch (e) {
            window.alert('删除失败：' + e.message);
        }
    }

    /* ---------------- 菜品弹窗 ---------------- */
    const CUSTOM_CATEGORY_VALUE = '__new__';

    function renderItemCategoryOptions(selectedId, editingItem) {
        el.itemCategory.innerHTML = '';
        categories.forEach(function (cat) {
            const opt = document.createElement('option');
            opt.value = String(cat.id);
            opt.textContent = cat.name + (cat.status === 1 ? '' : '（停用）');
            el.itemCategory.appendChild(opt);
        });
        const custom = document.createElement('option');
        custom.value = CUSTOM_CATEGORY_VALUE;
        custom.textContent = '＋ 自定义分类名称';
        el.itemCategory.appendChild(custom);

        let target = CUSTOM_CATEGORY_VALUE;
        if (selectedId != null && categories.some(function (cat) { return cat.id === selectedId; })) {
            target = String(selectedId);
        } else if (!editingItem && categories.length) {
            target = currentCategoryId != null ? String(currentCategoryId) : String(categories[0].id);
        }
        el.itemCategory.value = target;
        toggleCustomCategory();
    }

    function toggleCustomCategory() {
        const isCustom = el.itemCategory.value === CUSTOM_CATEGORY_VALUE;
        el.itemCategory.hidden = isCustom;
        el.itemCategoryName.hidden = !isCustom;
        if (isCustom) {
            if (!el.itemCategoryName.value) {
                el.itemCategoryName.value = '';
            }
            if (editingItemId == null) {
                el.itemSort.value = '';
            }
            setTimeout(function () {
                el.itemCategoryName.focus();
            }, 0);
        } else {
            el.itemCategoryName.value = '';
            if (editingItemId == null && !el.itemSort.value.trim()) {
                const categoryId = Number(el.itemCategory.value);
                el.itemSort.value = String(nextSortOrder(categoryId));
            }
        }
    }

    function nextSortOrder(categoryId) {
        let max = 0;
        items.forEach(function (item) {
            const same = categoryId == null
                ? item.categoryId == null
                : item.categoryId === categoryId;
            if (same && item.sortOrder != null && item.sortOrder > max) {
                max = item.sortOrder;
            }
        });
        return max + 1;
    }

    const TAG_COLORS = [
        { bg: '#e8f0ff', fg: '#2647c7' },
        { bg: '#e7f7ee', fg: '#1f8a4c' },
        { bg: '#fff4e5', fg: '#b4690e' },
        { bg: '#f3e8ff', fg: '#7c3aed' },
        { bg: '#e0f2fe', fg: '#0369a1' },
        { bg: '#fce7f3', fg: '#be185d' },
        { bg: '#eef2ff', fg: '#4338ca' },
        { bg: '#ecfdf5', fg: '#047857' }
    ];

    function tagColor(tag) {
        const text = (tag || '').trim();
        if (text === '招牌') {
            return { bg: '#fdeceb', fg: '#c9362f' };
        }
        let hash = 0;
        for (let i = 0; i < text.length; i++) {
            hash = (hash * 31 + text.charCodeAt(i)) >>> 0;
        }
        return TAG_COLORS[hash % TAG_COLORS.length];
    }

    function applyTagColor(span, tag) {
        const color = tagColor(tag);
        span.style.background = color.bg;
        span.style.color = color.fg;
    }

    function renderItemImagePreview() {
        el.itemImagePreview.innerHTML = '';
        if (itemImageUrl) {
            const img = document.createElement('img');
            img.src = itemImageUrl;
            img.alt = '菜品图片';
            el.itemImagePreview.appendChild(img);
        } else {
            const span = document.createElement('span');
            span.textContent = '暂无图片';
            el.itemImagePreview.appendChild(span);
        }
    }

    function openItemModal(item) {
        if (currentMenuId == null) return;
        editingItemId = item ? item.id : null;
        el.itemModalTitle.textContent = item ? '编辑菜品' : '添加菜品';
        el.itemCategoryName.value = '';
        renderItemCategoryOptions(item ? item.categoryId : currentCategoryId, !!item);
        el.itemName.value = item ? (item.name || '') : '';
        el.itemPrice.value = item ? String(item.price == null ? 0 : item.price) : '0';
        el.itemUnit.value = item ? (item.unit || '份') : '份';
        el.itemStatus.value = String(item ? item.status : 1);
        if (item) {
            el.itemSort.value = item.sortOrder == null ? '' : String(item.sortOrder);
        } else {
            const rawCategory = el.itemCategory.value;
            el.itemSort.value = rawCategory === CUSTOM_CATEGORY_VALUE
                ? ''
                : String(nextSortOrder(Number(rawCategory)));
        }
        el.itemTags.value = item ? (item.tags || '') : '';
        el.itemMealPeriods.value = item ? (item.mealPeriods || '') : '';
        itemImageUrl = item ? (item.imageUrl || '') : '';
        el.itemImageStatus.textContent = '支持 jpg / png / webp，最大 5MB';
        el.itemImageFile.value = '';
        renderItemImagePreview();
        el.itemModal.hidden = false;
        el.itemName.focus();
    }

    async function uploadItemImage(file) {
        if (!file || imageUploading) return;
        imageUploading = true;
        el.itemImageStatus.textContent = '正在上传…';
        try {
            const form = new FormData();
            form.append('file', file);
            const data = await api('/api/v1/admin/menu-item-images?hotelId='
                + encodeURIComponent(hotelId), {
                method: 'POST',
                body: form,
            });
            itemImageUrl = data.url || '';
            renderItemImagePreview();
            el.itemImageStatus.textContent = '图片上传成功';
        } catch (e) {
            el.itemImageStatus.textContent = '上传失败：' + e.message;
        } finally {
            imageUploading = false;
            el.itemImageFile.value = '';
        }
    }

    async function saveItem() {
        if (currentMenuId == null) return;
        const name = el.itemName.value.trim();
        if (!name) {
            window.alert('请填写菜品名称');
            el.itemName.focus();
            return;
        }
        if (imageUploading) {
            window.alert('图片还在上传，请稍候');
            return;
        }
        const isCustomCategory = el.itemCategory.value === CUSTOM_CATEGORY_VALUE;
        let categoryId = null;
        let categoryName = null;
        if (isCustomCategory) {
            categoryName = el.itemCategoryName.value.trim();
            if (!categoryName) {
                window.alert('请输入新分类名称');
                el.itemCategoryName.focus();
                return;
            }
        } else {
            categoryId = Number(el.itemCategory.value);
            if (!categoryId) {
                window.alert('请选择所属分类');
                return;
            }
        }
        const payload = {
            categoryId: categoryId,
            categoryName: categoryName,
            name: name,
            price: Number(el.itemPrice.value) || 0,
            unit: el.itemUnit.value.trim() || '份',
            imageUrl: itemImageUrl || '',
            tags: el.itemTags.value.trim(),
            status: Number(el.itemStatus.value),
            sortOrder: el.itemSort.value.trim() === '' ? null : Number(el.itemSort.value),
            mealPeriods: el.itemMealPeriods.value.trim(),
        };
        el.itemSaveBtn.disabled = true;
        try {
            if (editingItemId != null) {
                await api('/api/v1/admin/menu-items/' + editingItemId, {
                    method: 'PATCH',
                    body: JSON.stringify(payload),
                });
            } else {
                payload.menuId = currentMenuId;
                await api('/api/v1/admin/menu-items', {
                    method: 'POST',
                    body: JSON.stringify(payload),
                });
            }
            el.itemModal.hidden = true;
            await loadCategories();
            await loadItems();
            await updateMenuStats();
        } catch (e) {
            window.alert('保存失败：' + e.message);
        } finally {
            el.itemSaveBtn.disabled = false;
        }
    }

    function wait(ms) {
        return new Promise(function (resolve) {
            setTimeout(resolve, ms);
        });
    }

    async function waitForItemJob(itemId, jobId, maxAttempts, onStatus) {
        let lastStatus = null;
        for (let i = 0; i < maxAttempts; i++) {
            const jobs = await api('/api/v1/admin/menu-items/' + itemId + '/image-generation-jobs') || [];
            const current = jobs.find(function (job) { return job.id === jobId; });
            if (current && current.status !== lastStatus) {
                lastStatus = current.status;
                if (onStatus) onStatus(current.status);
            }
            if (current && (current.status === 'DONE' || current.status === 'FAILED')) {
                return current;
            }
            await wait(1500);
        }
        return null;
    }

    async function submitItemImageJob(item, button) {
        if (!button || button.disabled) return;
        const originalText = button.textContent;
        button.disabled = true;
        button.textContent = '生成中…';
        activeJobItemIds[item.id] = 'PENDING';
        renderItems();
        try {
            const job = await api('/api/v1/admin/menu-items/' + item.id + '/image-generation-jobs', {
                method: 'POST'
            });
            activeJobItemIds[item.id] = job.status === 'RUNNING' ? 'RUNNING' : 'PENDING';
            renderItems();
            const finished = await waitForItemJob(item.id, job.id, 100, function (status) {
                if (status === 'PENDING' || status === 'RUNNING') {
                    activeJobItemIds[item.id] = status;
                    renderItems();
                }
            });
            if (!finished) {
                throw new Error('生成超时，请稍后刷新查看结果');
            }
            delete activeJobItemIds[item.id];
            if (finished.status === 'DONE') {
                await loadCategories();
                await loadItems();
                await updateMenuStats();
            } else {
                window.alert('AI 生图失败：' + (finished.errorMessage || '未知错误'));
                await loadItems();
            }
        } catch (e) {
            delete activeJobItemIds[item.id];
            await loadItems();
            window.alert('AI 生图失败：' + e.message);
        }
    }

    function stopResumePoll() {
        if (jobPollTimer) {
            clearTimeout(jobPollTimer);
            jobPollTimer = null;
        }
    }

    async function monitorMenuJobs(menuId, trackedIds, options) {
        const opts = options || {};
        const tracked = {};
        (trackedIds || []).forEach(function (id) { tracked[id] = true; });
        const seenDone = {};
        const seenFailed = {};
        const maxAttempts = opts.maxAttempts || 1800;
        for (let i = 0; i < maxAttempts; i++) {
            const all = await api('/api/v1/admin/menus/' + menuId
                + '/image-generation-jobs?limit=500') || [];
            const related = trackedIds
                ? all.filter(function (job) { return tracked[job.id]; })
                : all;
            let newlyComplete = 0;
            related.forEach(function (job) {
                if (job.status === 'DONE' && !seenDone[job.id]) {
                    seenDone[job.id] = true;
                    newlyComplete++;
                } else if (job.status === 'FAILED' && !seenFailed[job.id]) {
                    seenFailed[job.id] = true;
                    newlyComplete++;
                }
            });
            if (newlyComplete > 0 && menuId === currentMenuId) {
                await loadItems();
            }
            const active = related.filter(function (job) {
                return job.status === 'PENDING' || job.status === 'RUNNING';
            });
            const newActiveMap = {};
            active.forEach(function (job) {
                if (newActiveMap[job.menuItemId] !== 'RUNNING') {
                    newActiveMap[job.menuItemId] = job.status;
                }
            });
            if (Object.keys(newActiveMap).join(',') !== Object.keys(activeJobItemIds).join(',')
                    && menuId === currentMenuId) {
                activeJobItemIds = newActiveMap;
                renderItems();
            }
            if (opts.onProgress) {
                opts.onProgress(related.length - active.length, related.length, active);
            }
            if (!active.length) {
                return {
                    finished: true,
                    done: Object.keys(seenDone).length,
                    failed: Object.keys(seenFailed).length
                };
            }
            await wait(1500);
        }
        return {
            finished: false,
            done: Object.keys(seenDone).length,
            failed: Object.keys(seenFailed).length
        };
    }

    function resumeJobPolling(menuId) {
        stopResumePoll();
        if (menuId == null || batchMonitorRunning) return;
        lastResumeDone = -1;
        async function tick() {
            if (batchMonitorRunning || currentMenuId !== menuId) {
                stopResumePoll();
                return;
            }
            try {
                const all = await api('/api/v1/admin/menus/' + menuId
                    + '/image-generation-jobs?limit=500') || [];
                const active = all.filter(function (job) {
                    return job.status === 'PENDING' || job.status === 'RUNNING';
                });
                const newActiveMap = {};
                active.forEach(function (job) {
                    if (newActiveMap[job.menuItemId] !== 'RUNNING') {
                        newActiveMap[job.menuItemId] = job.status;
                    }
                });
                if (menuId === currentMenuId
                        && Object.keys(newActiveMap).join(',') !== Object.keys(activeJobItemIds).join(',')) {
                    activeJobItemIds = newActiveMap;
                    renderItems();
                }
                const doneCount = all.filter(function (job) {
                    return job.status === 'DONE';
                }).length;
                if (lastResumeDone >= 0 && doneCount > lastResumeDone && menuId === currentMenuId) {
                    await loadItems();
                }
                lastResumeDone = doneCount;
                if (!batchMonitorRunning) {
                    const runningCount = active.filter(function (job) {
                        return job.status === 'RUNNING';
                    }).length;
                    const pendingCount = active.length - runningCount;
                    el.aiBatchImageBtn.textContent = active.length
                        ? ('生成中 ' + runningCount + ' · 等待 ' + pendingCount) : 'AI 批量补图';
                }
                if (!active.length) {
                    stopResumePoll();
                    return;
                }
            } catch (e) {
                // 轮询失败不打扰用户，下一轮继续
            }
            if (currentMenuId === menuId && !batchMonitorRunning) {
                jobPollTimer = setTimeout(tick, 2000);
            }
        }
        tick();
    }

    async function generateMissingImages() {
        if (currentMenuId == null || el.aiBatchImageBtn.disabled) return;
        const menuId = currentMenuId;
        batchMonitorRunning = true;
        stopResumePoll();
        el.aiBatchImageBtn.disabled = true;
        el.aiBatchImageBtn.textContent = '生成中…';
        try {
            const result = await api('/api/v1/admin/menus/' + menuId + '/image-generation-jobs', {
                method: 'POST',
                body: JSON.stringify({ onlyMissing: true })
            });
            const jobs = (result && result.jobs) || [];
            if (!jobs.length) {
                const all = await api('/api/v1/admin/menus/' + menuId
                    + '/image-generation-jobs?limit=500') || [];
                const active = all.filter(function (job) {
                    return job.status === 'PENDING' || job.status === 'RUNNING';
                });
                if (active.length) {
                    activeJobItemIds = {};
                    active.forEach(function (job) {
                        if (activeJobItemIds[job.menuItemId] !== 'RUNNING') {
                            activeJobItemIds[job.menuItemId] = job.status;
                        }
                    });
                    renderItems();
                    window.alert('当前有 ' + active.length + ' 个图片任务正在生成/排队中，页面会自动刷新');
                    resumeJobPolling(menuId);
                } else {
                    window.alert('当前菜单没有缺图菜品，所有菜品都已有图片');
                }
                return;
            }
            const jobIds = jobs.map(function (job) { return job.id; });
            const outcome = await monitorMenuJobs(menuId, jobIds, {
                onProgress: function (completed, total, active) {
                    const runningCount = active.filter(function (job) {
                        return job.status === 'RUNNING';
                    }).length;
                    const pendingCount = active.length - runningCount;
                    el.aiBatchImageBtn.textContent = active.length
                        ? ('生成中 ' + runningCount + ' · 等待 ' + pendingCount)
                        : ('生成中 ' + completed + '/' + total);
                }
            });
            if (menuId === currentMenuId) {
                await loadCategories();
                await loadItems();
                await updateMenuStats();
            }
            if (outcome.finished) {
                window.alert('AI 批量补图完成：成功 ' + outcome.done + '，失败 ' + outcome.failed);
            } else {
                window.alert('任务仍在后台生成中，页面会继续自动刷新');
                if (menuId === currentMenuId) {
                    resumeJobPolling(menuId);
                }
            }
        } catch (e) {
            window.alert('AI 批量补图失败：' + e.message);
        } finally {
            batchMonitorRunning = false;
            el.aiBatchImageBtn.disabled = false;
            el.aiBatchImageBtn.textContent = 'AI 批量补图';
        }
    }

    function closeModals() {
        el.menuModal.hidden = true;
        el.itemModal.hidden = true;
    }

    /* ---------------- 事件绑定 ---------------- */
    el.loginBtn.addEventListener('click', login);
    el.password.addEventListener('keydown', function (e) {
        if (e.key === 'Enter' && !e.isComposing) login();
    });
    el.logoutBtn.addEventListener('click', logout);

    el.menuSelect.addEventListener('change', function () {
        currentMenuId = el.menuSelect.value ? Number(el.menuSelect.value) : null;
        currentCategoryId = null;
        renderMenuHint();
        loadWorkspace();
    });
    el.newMenuBtn.addEventListener('click', function () { openMenuModal(null); });
    el.editMenuBtn.addEventListener('click', function () {
        const menu = menus.find(function (m) { return m.id === currentMenuId; });
        if (menu) openMenuModal(menu);
    });
    el.deleteMenuBtn.addEventListener('click', deleteCurrentMenu);
    el.menuSaveBtn.addEventListener('click', saveMenu);

    el.newItemBtn.addEventListener('click', function () { openItemModal(null); });
    el.aiBatchImageBtn.addEventListener('click', generateMissingImages);
    el.itemSaveBtn.addEventListener('click', saveItem);
    el.itemCategory.addEventListener('change', toggleCustomCategory);
    el.clearItemImageBtn.addEventListener('click', function () {
        itemImageUrl = '';
        el.itemImageFile.value = '';
        renderItemImagePreview();
        el.itemImageStatus.textContent = '已清除图片，保存后生效';
    });
    el.itemImageFile.addEventListener('change', function () {
        const file = el.itemImageFile.files && el.itemImageFile.files[0];
        if (file) uploadItemImage(file);
    });

    el.searchItemsBtn.addEventListener('click', loadItems);
    el.itemKeyword.addEventListener('keydown', function (e) {
        if (e.key === 'Enter' && !e.isComposing) loadItems();
    });
    el.itemStatusFilter.addEventListener('change', renderItems);
    el.refreshBtn.addEventListener('click', async function () {
        await loadMenus();
    });

    document.querySelectorAll('[data-close]').forEach(function (btn) {
        btn.addEventListener('click', function () {
            const id = btn.getAttribute('data-close');
            const modal = document.getElementById(id);
            if (modal) modal.hidden = true;
        });
    });
    [el.menuModal, el.itemModal].forEach(function (modal) {
        modal.addEventListener('click', function (e) {
            if (e.target === modal) modal.hidden = true;
        });
    });
    document.addEventListener('keydown', function (e) {
        if (e.key === 'Escape') closeModals();
    });

    renderItemImagePreview();
    verifySession();
})();
