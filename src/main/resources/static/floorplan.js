(function () {
    'use strict';

    const TOKEN_KEY = 'staffToken';
    const STAFF_KEY = 'staffInfo';

    const el = {
        authNotice: document.getElementById('authNotice'),
        app: document.getElementById('floorApp'),
        staffName: document.getElementById('staffName'),
        hotelLabel: document.getElementById('hotelLabel'),
        logoutBtn: document.getElementById('logoutBtn'),
        refreshBtn: document.getElementById('refreshBtn'),
        floorTabs: document.getElementById('floorTabs'),
        stats: document.getElementById('stats'),
        plan: document.getElementById('plan'),
        detail: document.getElementById('detail'),
        checkoutBtn: document.getElementById('checkoutBtn'),
        checkoutModal: document.getElementById('checkoutModal'),
        checkoutList: document.getElementById('checkoutList'),
        closeCheckoutModal: document.getElementById('closeCheckoutModal'),
    };

    let staff = null;
    let hotelId = 1;
    let rooms = [];
    let selectedFloor = '1';
    let selectedRoomId = null;

    const FLOORS = ['1', '2', '3', '4', '5', '6', '7', '8', '9', '10', '11'];

    const SUITE_META = {
        '1101': '120㎡ · 董事套房',
        '1102': '董事套房 · 行政楼层',
        '1103': '120㎡ · 董事套房',
        '1108': '260㎡ · 全景朝南\n主卧 + 次卧 + 会客厅 + 餐厅 + 书房 + 私厨 + 观景大露台'
    };

    const STATUS = {
        AVAILABLE: { label: '空房', css: 'available', dot: 'dot-available' },
        OCCUPIED: { label: '在住', css: 'occupied', dot: 'dot-occupied' },
        CLEANING: { label: '清洁中', css: 'cleaning', dot: 'dot-cleaning' },
        DISABLED: { label: '停用', css: 'disabled', dot: 'dot-disabled' },
    };

    const AREA_DETAILS = {
        '精品商店': '西侧精品商店，提供旅行用品、饮品与纪念品。',
        '商务中心': '东侧商务中心，提供打印、复印、会议室预订服务。',
        '安保控制室': '酒店安保监控与消防控制中心，非住客区域。',
        '行李房': '行李寄存与行李员调度区域。',
        '主大堂挑空区': '酒店主大堂，前台接待位于中央。',
        '大堂吧 · 茶歇区': '东侧大堂吧，提供下午茶与轻食。',
        '核心筒': '客梯 3 部、服务梯 1 部、消防梯 2 部与行李通道。',
        '主入口': '酒店南向主入口，落客区与礼宾服务。',
        '厨房后场': '粗加工间、洗碗间、食材冷库与员工休息区，餐饮后场动线。',
        '中餐包厢区': '8 间独立中餐包厢，适合家庭聚餐与商务宴请。',
        '餐饮接待走廊': '连接中餐包厢与全日餐厅的接待走廊。',
        '全日自助餐厅': '220 座全日制自助餐厅。',
        '扶梯/电梯厅': '南向扶梯与电梯厅，连接大堂与餐饮楼层。',
        '贵宾室': '贵宾休息室，用于宴会前接待。',
        '新娘房': '新娘化妆间，紧邻宴会厅。',
        '仓储间': '宴会物资与设备仓储。',
        '音控设备室': '宴会厅灯光、音响与音控设备室。',
        '多功能厅': '3 间可组合多功能厅。',
        '会议序厅': '会议签到与茶歇区。',
        '大宴会厅': '可拆分大宴会厅。',
        '电梯厅': '南向电梯厅。',
        '男女更衣区': '干蒸房、湿蒸房、冰水池与 Locker。',
        '瑜伽室': '团课教室，可做瑜伽与拉伸课程。',
        '健身房': '400㎡ 健身房。',
        '康体接待大厅': '康体中心接待与休息大厅。',
        '恒温泳池': '25 米恒温泳池。',
        'SPA 水疗中心': 'SPA 水疗与理疗区域。',
        '儿童戏水池': '儿童戏水池与家长休息区。',
        '行政酒廊后场': '备餐间与行政酒廊仓储。',
        '行政酒廊主厅': '餐区、会客区与观景吧台。',
        '屋顶花园露台': '行政楼层屋顶花园与观景露台。'
    };

    function showAuthNotice() {
        el.authNotice.hidden = false;
        el.app.hidden = true;
    }

    function showApp() {
        el.authNotice.hidden = true;
        el.app.hidden = false;
        el.staffName.textContent = staff ? staff.displayName : '';
        el.hotelLabel.textContent = staff && staff.hotelId
            ? '酒店 #' + staff.hotelId
            : '酒店 #1 · 超级管理员';
    }

    async function api(path, options) {
        const token = localStorage.getItem(TOKEN_KEY) || '';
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
            localStorage.removeItem(TOKEN_KEY);
            localStorage.removeItem(STAFF_KEY);
            throw new Error('登录已失效');
        }
        if (!res.ok || !result || result.code !== 200) {
            throw new Error((result && result.message) || ('HTTP ' + res.status));
        }
        return result.data;
    }

    async function init() {
        const token = localStorage.getItem(TOKEN_KEY);
        if (!token) {
            showAuthNotice();
            return;
        }
        try {
            staff = await api('/api/auth/me');
            localStorage.setItem(STAFF_KEY, JSON.stringify(staff));
            hotelId = staff.hotelId || 1;
            showApp();
            await loadRooms();
        } catch (e) {
            showAuthNotice();
        }
    }

    async function loadRooms() {
        try {
            rooms = await api('/api/guests/rooms?hotelId=' + encodeURIComponent(hotelId));
            if (!Array.isArray(rooms)) {
                rooms = [];
            }
            const floors = availableFloors();
            if (!floors.includes(selectedFloor)) {
                selectedFloor = floors.includes('1') ? '1' : (floors[0] || '1');
            }
            renderFloors(floors);
            renderCurrentFloor();
        } catch (e) {
            el.plan.textContent = '房态加载失败：' + e.message;
        }
    }

    function availableFloors() {
        return FLOORS.slice();
    }

    function roomsOnFloor(floor) {
        return rooms.filter(function (room) {
            return String(room.floor || '') === String(floor);
        });
    }

    function renderFloors(floors) {
        el.floorTabs.innerHTML = '';
        floors.forEach(function (floor) {
            const btn = document.createElement('button');
            btn.type = 'button';
            btn.className = 'fp-floor' + (String(floor) === String(selectedFloor) ? ' active' : '');
            btn.textContent = floor + 'F';
            btn.addEventListener('click', function () {
                selectedFloor = String(floor);
                selectedRoomId = null;
                renderFloors(floors);
                renderCurrentFloor();
            });
            el.floorTabs.appendChild(btn);
        });
    }

    function renderCurrentFloor() {
        const floor = String(selectedFloor);
        if (floor === '1') {
            renderLobbyStats();
            renderLobbyPlan();
            renderEmptyDetail();
            return;
        }

        if (floor === '2' || floor === '3' || floor === '4') {
            renderFunctionFloor(floor);
            return;
        }

        const floorRooms = roomsOnFloor(floor);
        renderFloorStats(floorRooms);

        if (floor === '11') {
            renderSuiteFloor(floorRooms);
        } else if (floor === '10') {
            renderRingFloor(floorRooms, true);
        } else {
            renderRingFloor(floorRooms, false);
        }
        renderEmptyDetail();
    }

    function statCard(label, value, color, extra) {
        const card = document.createElement('div');
        card.className = 'stat-card';
        card.style.setProperty('--stat-color', color);
        const l = document.createElement('div');
        l.className = 'stat-label';
        l.textContent = label;
        const v = document.createElement('div');
        v.className = 'stat-value';
        v.textContent = value;
        card.append(l, v);
        if (extra) {
            const t = document.createElement('div');
            t.className = 'stat-types';
            t.textContent = extra;
            card.appendChild(t);
        }
        return card;
    }

    function renderLobbyStats() {
        el.stats.innerHTML = '';
        const card = document.createElement('div');
        card.className = 'stat-card stat-wide';
        card.style.setProperty('--stat-color', '#4d6bfe');
        const label = document.createElement('div');
        label.className = 'stat-label';
        label.textContent = '本层功能';
        const value = document.createElement('div');
        value.className = 'stat-value';
        value.textContent = '大堂与公共区域';
        const extra = document.createElement('div');
        extra.className = 'stat-types';
        extra.textContent = '核心筒 · 精品商店 · 商务中心 · 前台接待 · 安保 · 行李 · 大堂吧';
        card.append(label, value, extra);
        el.stats.appendChild(card);
    }

    function renderFloorStats(floorRooms) {
        const counts = { AVAILABLE: 0, OCCUPIED: 0, CLEANING: 0, DISABLED: 0 };
        floorRooms.forEach(function (room) {
            const status = STATUS[room.status] ? room.status : 'DISABLED';
            counts[status]++;
        });
        el.stats.innerHTML = '';
        el.stats.appendChild(statCard('空房', counts.AVAILABLE, '#2fa76f'));
        el.stats.appendChild(statCard('在住', counts.OCCUPIED, '#d9534f'));
        el.stats.appendChild(statCard('清洁中', counts.CLEANING, '#e0a800'));
        el.stats.appendChild(statCard('本层房量', floorRooms.length, '#4d6bfe'));

        const types = {};
        floorRooms.forEach(function (room) {
            const type = room.roomType || '未分类';
            if (!types[type]) {
                types[type] = { total: 0, available: 0 };
            }
            types[type].total++;
            if (room.status === 'AVAILABLE') {
                types[type].available++;
            }
        });
        const summary = Object.keys(types).map(function (type) {
            return type + ' ' + types[type].available + '/' + types[type].total + ' 空';
        }).join(' · ');
        const wide = statCard('房型剩余', '', '#7a8cff', summary);
        wide.classList.add('stat-wide');
        wide.querySelector('.stat-value').textContent = '按房型统计';
        el.stats.appendChild(wide);
    }

    function renderFunctionFloor(floor) {
        const meta = {
            '2': {
                title: '餐饮与后场',
                areas: '厨房后场 · 中餐包厢区 · 餐饮接待走廊 · 全日自助餐厅 · 扶梯/电梯厅'
            },
            '3': {
                title: '宴会与会议',
                areas: '贵宾室 · 新娘房 · 仓储间 · 音控设备室 · 多功能厅 · 会议序厅 · 大宴会厅'
            },
            '4': {
                title: '康体与休闲',
                areas: '男女更衣区 · 瑜伽室 · 健身房 · 康体接待大厅 · 恒温泳池 · SPA · 儿童戏水池'
            }
        }[floor];

        el.stats.innerHTML = '';
        const card = statCard('本层功能', meta.title, '#7a8cff', meta.areas);
        card.classList.add('stat-wide');
        el.stats.appendChild(card);

        if (floor === '2') {
            el.plan.innerHTML = function2Html();
        } else if (floor === '3') {
            el.plan.innerHTML = function3Html();
        } else {
            el.plan.innerHTML = function4Html();
        }
        bindAreaClicks();
        renderEmptyDetail();
    }

    function function2Html() {
        return `
            <div class="function-grid fn2">
                <div class="fn-area area-kitchen" data-area="厨房后场">
                    <div class="fn-title">厨房后场</div>
                    <div class="fn-mini">
                        <span>粗加工间</span><span>洗碗间</span><span>食材冷库</span><span>员工休息区</span>
                    </div>
                </div>
                <div class="fn-area area-chinese" data-area="中餐包厢区">
                    <h3>中餐包厢区</h3>
                    <small>8 间独立包厢</small>
                    <div class="fn-dots">
                        ${'<i></i>'.repeat(8)}
                    </div>
                </div>
                <div class="fn-area area-dining-corridor" data-area="餐饮接待走廊">
                    <h3>餐饮接待走廊</h3>
                    <small>连接中餐包厢与全日餐厅</small>
                </div>
                <div class="fn-area area-buffet" data-area="全日自助餐厅">
                    <h3>全日自助餐厅</h3>
                    <small>220 座</small>
                </div>
                <div class="fn-area area-south-hall" data-area="扶梯/电梯厅">
                    <h3>扶梯 / 电梯厅</h3>
                    <small>南向</small>
                </div>
            </div>
        `;
    }

    function function3Html() {
        return `
            <div class="function-grid fn3">
                <div class="fn-top4">
                    <div class="fn-area area-vip" data-area="贵宾室">
                        <h3>贵宾室</h3><small>贵宾休息室</small>
                    </div>
                    <div class="fn-area area-bride" data-area="新娘房">
                        <h3>新娘房</h3><small>化妆间</small>
                    </div>
                    <div class="fn-area area-storage" data-area="仓储间">
                        <h3>仓储间</h3>
                    </div>
                    <div class="fn-area area-sound" data-area="音控设备室">
                        <h3>音控设备室</h3>
                    </div>
                </div>
                <div class="fn-area area-multifunction" data-area="多功能厅">
                    <h3>多功能厅</h3><small>3 间</small>
                </div>
                <div class="fn-area area-foyer" data-area="会议序厅">
                    <h3>会议序厅</h3><small>签到 / 茶歇区</small>
                </div>
                <div class="fn-area area-banquet" data-area="大宴会厅">
                    <h3>大宴会厅</h3><small>可拆分</small>
                </div>
                <div class="fn-area area-south-hall" data-area="电梯厅">
                    <h3>电梯厅</h3><small>南向</small>
                </div>
            </div>
        `;
    }

    function function4Html() {
        return `
            <div class="function-grid fn4">
                <div class="fn-top2">
                    <div class="fn-area area-changing" data-area="男女更衣区">
                        <h3>男女更衣区</h3>
                        <small>干蒸房 · 湿蒸房 · 冰水池 · Locker</small>
                    </div>
                    <div class="fn-area area-yoga" data-area="瑜伽室">
                        <h3>瑜伽室</h3><small>团课教室</small>
                    </div>
                </div>
                <div class="fn-area area-gym" data-area="健身房">
                    <h3>健身房</h3><small>400㎡</small>
                </div>
                <div class="fn-area area-reception" data-area="康体接待大厅">
                    <h3>康体接待大厅</h3>
                </div>
                <div class="fn-area area-pool" data-area="恒温泳池">
                    <h3>恒温泳池</h3><small>25m</small>
                </div>
                <div class="fn-area area-spa" data-area="SPA 水疗中心">
                    <h3>SPA 水疗中心</h3>
                </div>
                <div class="fn-area area-kids" data-area="儿童戏水池">
                    <h3>儿童戏水池 · 休息区</h3>
                </div>
                <div class="fn-area area-south-hall" data-area="电梯厅">
                    <h3>电梯厅</h3><small>南向</small>
                </div>
            </div>
        `;
    }

    function renderRingFloor(floorRooms, executive) {
        const bySuffix = {};
        floorRooms.forEach(function (room) {
            bySuffix[String(room.roomNo).slice(-2)] = room;
        });

        const leftSuffixes = executive
            ? ['01', '02', '03', '04', '05']
            : ['01', '02', '03', '04', '05', '06'];
        const rightSuffixes = executive
            ? ['10', '09', '08', '07', '06']
            : ['12', '11', '10', '09', '08', '07'];
        const bottomSuffixes = executive
            ? ['11', '12', '13', '14', '15']
            : ['13', '14', '15', '16', '17'];

        const coreLabel = executive ? '行政专属核心筒' : '核心筒';
        const coreItems = executive
            ? ['VIP 客梯', '管家服务台', '行政酒廊直达梯']
            : ['客梯', '服务梯', '消防梯', '布草间', '楼层服务台'];
        const corridorLabel = executive ? 'EXECUTIVE CORRIDOR · 行政专属走廊' : 'RING CORRIDOR · 环形内走廊';

        el.plan.innerHTML = `
            <div class="ring-floor ${executive ? 'executive' : ''}">
                <div class="ring-core">
                    <strong>${coreLabel}</strong>
                    <div class="ring-core-items">
                        ${coreItems.map(function (item) { return '<span>' + item + '</span>'; }).join('')}
                    </div>
                </div>
                <div class="ring-side left" id="ringLeft"></div>
                <div class="ring-corridor"><span>${corridorLabel}</span></div>
                <div class="ring-side right" id="ringRight"></div>
                <div class="ring-bottom" id="ringBottom"></div>
            </div>
        `;

        const left = document.getElementById('ringLeft');
        const right = document.getElementById('ringRight');
        const bottom = document.getElementById('ringBottom');
        leftSuffixes.forEach(function (suffix) {
            if (bySuffix[suffix]) left.appendChild(roomCard(bySuffix[suffix], true));
        });
        rightSuffixes.forEach(function (suffix) {
            if (bySuffix[suffix]) right.appendChild(roomCard(bySuffix[suffix], true));
        });
        bottomSuffixes.forEach(function (suffix) {
            if (bySuffix[suffix]) bottom.appendChild(roomCard(bySuffix[suffix], true));
        });
    }

    function renderSuiteFloor(floorRooms) {
        const map = {};
        floorRooms.forEach(function (room) {
            map[room.roomNo] = room;
        });

        el.plan.innerHTML = `
            <div class="suite-wrap">
                <div class="floor-side-label north">北侧 · 建筑背立面</div>
                <div class="suite-floor">
                    <div class="suite-top">
                        <div class="suite-slot" id="suite1101"></div>
                        <div class="suite-area suite-back" data-area="行政酒廊后场">
                            <h3>行政酒廊后场</h3><small>备餐间 · 仓储</small>
                        </div>
                        <div class="suite-slot" id="suite1103"></div>
                    </div>
                    <div class="suite-middle">
                        <div class="suite-slot" id="suite1102"></div>
                        <div class="suite-area suite-lounge" data-area="行政酒廊主厅">
                            <h3>行政酒廊主厅</h3><small>餐区 · 会客区 · 观景吧台</small>
                        </div>
                        <div class="suite-area suite-garden" data-area="屋顶花园露台">
                            <h3>屋顶花园露台</h3><small>ROOF GARDEN</small>
                        </div>
                    </div>
                    <div class="suite-bottom" id="suite1108"></div>
                </div>
                <div class="floor-side-label south">南侧 · 全景主景观面</div>
            </div>
        `;

        appendSuiteRoom('suite1101', map['1101']);
        appendSuiteRoom('suite1102', map['1102']);
        appendSuiteRoom('suite1103', map['1103']);
        appendSuiteRoom('suite1108', map['1108']);
        bindAreaClicks();
    }

    function appendSuiteRoom(containerId, room) {
        const box = document.getElementById(containerId);
        if (!box) return;
        if (!room) {
            box.className += ' suite-area';
            box.textContent = '暂无房态数据';
            return;
        }
        const card = roomCard(room);
        card.classList.add('suite-room');
        if (room.roomNo === '1108') {
            card.classList.add('suite-presidential');
        }
        const meta = SUITE_META[room.roomNo];
        if (meta) {
            const detail = document.createElement('div');
            detail.className = 'suite-detail';
            detail.textContent = meta;
            card.appendChild(detail);
        }
        box.appendChild(card);
    }

    function bindAreaClicks() {
        el.plan.querySelectorAll('[data-area]').forEach(function (area) {
            area.addEventListener('click', function () {
                const name = area.getAttribute('data-area');
                renderAreaDetail(name || '公共区域');
            });
        });
    }

    function renderLobbyPlan() {
        el.plan.innerHTML = `
            <div class="lobby-grid">
                <div class="lobby-core">
                    <h3>核心筒</h3>
                    <div class="core-items">
                        <span><i></i>客梯 ×3</span>
                        <span><i></i>服务梯 ×1</span>
                        <span><i></i>消防梯 ×2</span>
                        <span><i></i>行李通道</span>
                    </div>
                </div>
                <div class="lobby-west">
                    <div class="lobby-area area-retail" data-area="精品商店">
                        ${icon('bag')}
                        <h3>精品商店</h3>
                        <small>WEST · 西侧</small>
                        <span class="area-tag">W</span>
                    </div>
                    <div class="west-stack">
                        <div class="lobby-area area-security" data-area="安保控制室">
                            ${icon('shield')}
                            <h3>安保控制室</h3>
                            <small>SECURITY</small>
                        </div>
                        <div class="lobby-area area-luggage" data-area="行李房">
                            ${icon('suitcase')}
                            <h3>行李房</h3>
                            <small>LUGGAGE</small>
                        </div>
                    </div>
                </div>
                <div class="lobby-center">
                    <div class="atrium">
                        <div class="atrium-label">MAIN ATRIUM · 主大堂挑空区</div>
                        <div class="reception">
                            <span class="reception-dot"></span>
                            <strong>前台接待</strong>
                            <small>CHECK-IN · CHECK-OUT</small>
                        </div>
                    </div>
                </div>
                <div class="lobby-east">
                    <div class="lobby-area area-business" data-area="商务中心">
                        ${icon('briefcase')}
                        <h3>商务中心</h3>
                        <small>EAST · 东侧</small>
                        <span class="area-tag">E</span>
                    </div>
                    <div class="lobby-area area-bar" data-area="大堂吧 · 茶歇区">
                        ${icon('cup')}
                        <h3>大堂吧 · 茶歇区</h3>
                        <small>LOBBY BAR</small>
                    </div>
                </div>
                <div class="lobby-entrance">
                    <span>MAIN ENTRANCE · 主入口</span>
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor"
                         stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
                        <path d="M12 4v14M6 12l6 6 6-6"/>
                    </svg>
                </div>
            </div>
        `;

        bindAreaClicks();
    }

    function icon(name) {
        const paths = {
            bag: '<path d="M6 7h12l-1 13H7L6 7Z"/><path d="M9 7a3 3 0 0 1 6 0"/>',
            briefcase: '<rect x="4" y="7" width="16" height="12" rx="2"/><path d="M9 7V5h6v2"/>',
            shield: '<path d="M12 3 5 6v6c0 4 3 7 7 9 4-2 7-5 7-9V6l-7-3Z"/>',
            suitcase: '<rect x="5" y="7" width="14" height="12" rx="2"/><path d="M10 7V5h4v2M9 19v2M15 19v2"/>',
            cup: '<path d="M5 8h11v3a5 5 0 0 1-5 5H10a5 5 0 0 1-5-5V8Z"/><path d="M16 9h2a2 2 0 0 1 0 4h-2M7 21h9"/>',
            building: '<path d="M4 21V5l8-3 8 3v16M9 9h2M13 9h2M9 13h2M13 13h2M9 17h2M13 17h2"/>'
        };
        return '<svg class="area-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" '
            + 'stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round">'
            + (paths[name] || paths.building) + '</svg>';
    }

    function renderRoomFloor(floorRooms) {
        const sorted = floorRooms.slice().sort(function (a, b) {
            return String(a.roomNo).localeCompare(String(b.roomNo), 'zh-CN', { numeric: true });
        });
        const half = Math.ceil(sorted.length / 2);
        const left = sorted.slice(0, half);
        const right = sorted.slice(half);

        el.plan.innerHTML = `
            <div class="room-floor">
                <div class="floor-core">
                    <div class="core-chip">客梯</div>
                    <div class="core-chip">消防楼梯</div>
                </div>
                <div class="room-side left" id="roomSideLeft"></div>
                <div class="floor-corridor"><span>GUEST CORRIDOR · 客房走廊</span></div>
                <div class="room-side right" id="roomSideRight"></div>
            </div>
        `;

        const leftBox = document.getElementById('roomSideLeft');
        const rightBox = document.getElementById('roomSideRight');
        left.forEach(function (room) { leftBox.appendChild(roomCard(room)); });
        right.forEach(function (room) { rightBox.appendChild(roomCard(room)); });
    }

    function roomCard(room, compact) {
        const status = STATUS[room.status] ? room.status : 'DISABLED';
        const card = document.createElement('button');
        card.type = 'button';
        card.className = 'room-card status-' + STATUS[status].css
            + (compact ? ' compact' : '')
            + (room.id === selectedRoomId ? ' selected' : '');
        card.dataset.roomId = room.id;

        const no = document.createElement('span');
        no.className = 'room-no';
        no.textContent = room.roomNo;

        const type = document.createElement('span');
        type.className = 'room-type';
        type.textContent = room.roomType || '客房';

        const state = document.createElement('span');
        state.className = 'room-state';
        state.textContent = STATUS[status].label;

        card.append(no, type, state);

        if (status === 'OCCUPIED' && room.guestName) {
            const guest = document.createElement('span');
            guest.className = 'room-guest';
            guest.textContent = room.guestName;
            card.appendChild(guest);
        }

        card.addEventListener('click', function () {
            selectedRoomId = room.id;
            document.querySelectorAll('.room-card.selected').forEach(function (node) {
                node.classList.remove('selected');
            });
            card.classList.add('selected');
            renderRoomDetail(room);
        });
        return card;
    }

    function renderEmptyDetail() {
        el.detail.innerHTML = `
            <div class="fp-detail-empty">
                <div class="fp-detail-icon">⌂</div>
                <p>点击房间或公共区域查看详情</p>
            </div>
        `;
    }

    function renderRoomDetail(room) {
        const status = STATUS[room.status] ? room.status : 'DISABLED';
        el.detail.innerHTML = '';

        const no = document.createElement('div');
        no.className = 'detail-room-no';
        no.textContent = room.roomNo;

        const type = document.createElement('div');
        type.className = 'detail-type';
        type.textContent = room.roomType || '客房';

        const badge = document.createElement('div');
        badge.className = 'detail-status ' + STATUS[status].css;
        badge.textContent = STATUS[status].label;

        const list = document.createElement('div');
        list.className = 'detail-list';
        addDetailRow(list, '楼层', (room.floor || '-') + 'F');
        addDetailRow(list, '房型', room.roomType || '-');
        addDetailRow(list, '状态', STATUS[status].label);
        if (room.guestName) {
            addDetailRow(list, '住客', room.guestName);
        }
        if (room.checkInAt) {
            addDetailRow(list, '入住时间', formatTime(room.checkInAt));
        }
        if (room.checkOutAt) {
            addDetailRow(list, '预计退房', formatTime(room.checkOutAt));
        }

        el.detail.append(no, type, badge, list);

        if (room.status === 'OCCUPIED' && room.activeStayId) {
            const button = document.createElement('button');
            button.type = 'button';
            button.className = 'detail-action danger';
            button.textContent = '办理退房';
            button.addEventListener('click', function () {
                checkoutRoom(room, button);
            });
            el.detail.appendChild(button);
        } else if (room.status === 'AVAILABLE') {
            const link = document.createElement('a');
            link.className = 'detail-action';
            link.href = 'checkin.html?roomId=' + encodeURIComponent(room.id);
            link.textContent = '办理入住';
            el.detail.appendChild(link);
        }
    }

    function openCheckoutModal() {
        renderCheckoutList();
        el.checkoutModal.hidden = false;
    }

    function closeCheckoutModal() {
        el.checkoutModal.hidden = true;
    }

    function renderCheckoutList() {
        el.checkoutList.innerHTML = '';
        const occupied = rooms.filter(function (room) {
            return room.status === 'OCCUPIED' && room.activeStayId;
        }).sort(function (a, b) {
            return Number(a.roomNo) - Number(b.roomNo);
        });

        if (occupied.length === 0) {
            const empty = document.createElement('div');
            empty.className = 'checkout-empty';
            empty.textContent = '当前没有在住房间。';
            el.checkoutList.appendChild(empty);
            return;
        }

        occupied.forEach(function (room) {
            const row = document.createElement('div');
            row.className = 'checkout-item';

            const no = document.createElement('div');
            no.className = 'checkout-room';
            no.textContent = room.roomNo;

            const meta = document.createElement('div');
            meta.className = 'checkout-meta';
            const parts = [room.guestName || '住客'];
            if (room.checkInAt) {
                parts.push('入住 ' + formatTime(room.checkInAt));
            }
            if (room.checkOutAt) {
                parts.push('预计退房 ' + formatTime(room.checkOutAt));
            }
            meta.textContent = parts.join(' · ');

            const button = document.createElement('button');
            button.type = 'button';
            button.className = 'checkout-do';
            button.textContent = '办理退房';
            button.addEventListener('click', function () {
                checkoutRoom(room, button);
            });

            row.append(no, meta, button);
            el.checkoutList.appendChild(row);
        });
    }

    async function checkoutRoom(room, button) {
        const guest = room.guestName ? '（' + room.guestName + '）' : '';
        if (!window.confirm('确定为 ' + room.roomNo + ' 房' + guest + '办理退房吗？\n退房后房间 AI 将立即停用。')) {
            return;
        }
        button.disabled = true;
        button.textContent = '正在退房…';
        try {
            const data = await api('/api/guests/stays/' + encodeURIComponent(room.activeStayId) + '/checkout', {
                method: 'POST'
            });
            const extra = data && data.extractionScheduled ? '，偏好抽取已启动' : '';
            showToast(room.roomNo + ' 房已退房' + extra);
            closeCheckoutModal();
            if (room.floor) {
                selectedFloor = String(room.floor);
                selectedRoomId = null;
            }
            await loadRooms();
        } catch (e) {
            button.disabled = false;
            button.textContent = '办理退房';
            showToast('退房失败：' + e.message, true);
        }
    }

    let toastTimer = null;

    function showToast(message, isError) {
        let toast = document.getElementById('fpToast');
        if (!toast) {
            toast = document.createElement('div');
            toast.id = 'fpToast';
            toast.className = 'fp-toast';
            document.body.appendChild(toast);
        }
        toast.textContent = message;
        toast.classList.toggle('is-error', !!isError);
        toast.classList.add('show');
        clearTimeout(toastTimer);
        toastTimer = setTimeout(function () {
            toast.classList.remove('show');
        }, 2600);
    }

    function addDetailRow(parent, label, value) {
        const row = document.createElement('div');
        const l = document.createElement('span');
        l.textContent = label;
        const v = document.createElement('span');
        v.textContent = value;
        row.append(l, v);
        parent.appendChild(row);
    }

    function renderAreaDetail(name) {
        el.detail.innerHTML = '';
        const box = document.createElement('div');
        box.className = 'detail-area';
        const title = document.createElement('h3');
        title.textContent = name;
        const desc = document.createElement('p');
        desc.textContent = AREA_DETAILS[name] || '酒店公共区域。';
        box.append(title, desc);
        el.detail.appendChild(box);
    }

    function formatTime(value) {
        return value ? String(value).replace('T', ' ').slice(0, 16) : '-';
    }

    el.refreshBtn.addEventListener('click', loadRooms);
    el.checkoutBtn.addEventListener('click', openCheckoutModal);
    el.closeCheckoutModal.addEventListener('click', closeCheckoutModal);
    el.checkoutModal.addEventListener('click', function (e) {
        if (e.target === el.checkoutModal) {
            closeCheckoutModal();
        }
    });
    el.logoutBtn.addEventListener('click', function () {
        const token = localStorage.getItem(TOKEN_KEY);
        if (token) {
            fetch('/api/auth/logout', {
                method: 'POST',
                headers: { 'Authorization': 'Bearer ' + token },
                keepalive: true
            }).catch(function () {});
        }
        localStorage.removeItem(TOKEN_KEY);
        localStorage.removeItem(STAFF_KEY);
        window.location.href = 'frontdesk.html';
    });
    init();
})();
