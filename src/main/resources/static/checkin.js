(function () {
    'use strict';

    const TOKEN_KEY = 'staffToken';
    const STAFF_KEY = 'staffInfo';

    const el = {
        authNotice: document.getElementById('authNotice'),
        app: document.getElementById('checkinApp'),
        staffName: document.getElementById('staffName'),
        hotelLabel: document.getElementById('hotelLabel'),
        logoutBtn: document.getElementById('logoutBtn'),
        roomSelect: document.getElementById('roomSelect'),
        phone: document.getElementById('phone'),
        phoneHint: document.getElementById('phoneHint'),
        idCard: document.getElementById('idCard'),
        displayName: document.getElementById('displayName'),
        checkInAt: document.getElementById('checkInAt'),
        checkOutAt: document.getElementById('checkOutAt'),
        nightsMinus: document.getElementById('nightsMinus'),
        nightsPlus: document.getElementById('nightsPlus'),
        nightsValue: document.getElementById('nightsValue'),
        nightsHint: document.getElementById('nightsHint'),
        reservationId: document.getElementById('reservationId'),
        preferenceConsent: document.getElementById('preferenceConsent'),
        checkInBtn: document.getElementById('checkInBtn'),
        status: document.getElementById('checkInStatus'),
    };

    let staff = null;
    let hotelId = null;

    const WEEKDAYS = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'];
    let activePicker = null;

    function pad2(n) {
        return n < 10 ? '0' + n : String(n);
    }

    function startOfDay(date) {
        return new Date(date.getFullYear(), date.getMonth(), date.getDate());
    }

    function sameDay(a, b) {
        return a.getFullYear() === b.getFullYear()
            && a.getMonth() === b.getMonth()
            && a.getDate() === b.getDate();
    }

    function formatValue(date) {
        return date.getFullYear() + '-' + pad2(date.getMonth() + 1) + '-' + pad2(date.getDate())
            + 'T' + pad2(date.getHours()) + ':' + pad2(date.getMinutes());
    }

    function formatDisplay(date) {
        return (date.getMonth() + 1) + '月' + date.getDate() + '日 '
            + WEEKDAYS[date.getDay()] + ' ' + pad2(date.getHours()) + ':' + pad2(date.getMinutes());
    }

    function chevronIcon(dir) {
        const path = dir === 'left' ? 'M15 5L9 12l6 7' : 'M9 5l6 7-6 7';
        return '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" '
            + 'stroke-linecap="round" stroke-linejoin="round"><path d="' + path + '"/></svg>';
    }

    function clockIcon() {
        return '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" '
            + 'stroke-linecap="round" stroke-linejoin="round">'
            + '<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 1.8"/></svg>';
    }

    function createDateTimePicker(config) {
        const root = document.getElementById(config.fieldId);
        const trigger = document.getElementById(config.triggerId);
        const input = document.getElementById(config.inputId);
        const valueSpan = trigger.querySelector('.dt-value');

        let value = null;
        let viewYear = new Date().getFullYear();
        let viewMonth = new Date().getMonth();
        let hour = config.defaultHour != null ? config.defaultHour : 14;
        let minute = 0;

        const pop = document.createElement('div');
        pop.className = 'dt-pop';
        pop.hidden = true;
        pop.innerHTML =
            '<div class="dt-head">'
            + '  <div class="dt-nav">'
            + '    <button type="button" class="dt-icon-btn dt-prev" aria-label="上个月">' + chevronIcon('left') + '</button>'
            + '    <span class="dt-month"></span>'
            + '    <button type="button" class="dt-icon-btn dt-next" aria-label="下个月">' + chevronIcon('right') + '</button>'
            + '  </div>'
            + '  <button type="button" class="dt-today-link">今天</button>'
            + '</div>'
            + '<div class="dt-week">'
            + ['一', '二', '三', '四', '五', '六', '日'].map(function (w) {
                return '<span>' + w + '</span>';
            }).join('')
            + '</div>'
            + '<div class="dt-grid"></div>'
            + '<div class="dt-time-head">'
            + '  <span class="dt-time-label">' + clockIcon() + '时间</span>'
            + '  <span class="dt-time-value"></span>'
            + '</div>'
            + '<div class="dt-wheel">'
            + '  <div class="dt-wheel-box"><span class="dt-wheel-cap">时</span>'
            + '    <div class="dt-wheel-col dt-hours"></div></div>'
            + '  <div class="dt-wheel-box"><span class="dt-wheel-cap">分</span>'
            + '    <div class="dt-wheel-col dt-minutes"></div></div>'
            + '</div>'
            + '<div class="dt-foot">'
            + '  <button type="button" class="dt-clear">清除</button>'
            + '  <button type="button" class="primary-btn dt-ok">确定</button>'
            + '</div>';
        root.appendChild(pop);

        const monthLabel = pop.querySelector('.dt-month');
        const grid = pop.querySelector('.dt-grid');
        const hoursCol = pop.querySelector('.dt-hours');
        const minutesCol = pop.querySelector('.dt-minutes');
        const timeValue = pop.querySelector('.dt-time-value');

        for (let h = 0; h < 24; h++) {
            const btn = document.createElement('button');
            btn.type = 'button';
            btn.className = 'dt-wheel-item';
            btn.dataset.hour = String(h);
            btn.textContent = pad2(h);
            hoursCol.appendChild(btn);
        }
        for (let m = 0; m < 60; m += 5) {
            const btn = document.createElement('button');
            btn.type = 'button';
            btn.className = 'dt-wheel-item';
            btn.dataset.minute = String(m);
            btn.textContent = pad2(m);
            minutesCol.appendChild(btn);
        }

        function minDay() {
            const base = typeof config.minDate === 'function'
                ? config.minDate()
                : (config.minDate || new Date());
            return startOfDay(base);
        }

        function notifyChange() {
            if (typeof config.onChange === 'function') {
                config.onChange(value);
            }
        }

        function updateLabel() {
            timeValue.textContent = pad2(hour) + ':' + pad2(minute);
            hoursCol.querySelectorAll('.dt-wheel-item').forEach(function (btn) {
                btn.classList.toggle('is-selected', Number(btn.dataset.hour) === hour);
            });
            minutesCol.querySelectorAll('.dt-wheel-item').forEach(function (btn) {
                btn.classList.toggle('is-selected', Number(btn.dataset.minute) === minute);
            });
        }

        function updateDisplay() {
            if (value) {
                input.value = formatValue(value);
                valueSpan.textContent = formatDisplay(value);
                valueSpan.classList.remove('is-placeholder');
                trigger.classList.add('has-value');
            } else {
                input.value = '';
                valueSpan.textContent = config.placeholder;
                valueSpan.classList.add('is-placeholder');
                trigger.classList.remove('has-value');
            }
        }

        function renderCalendar() {
            monthLabel.textContent = viewYear + ' 年 ' + (viewMonth + 1) + ' 月';
            grid.innerHTML = '';
            const first = new Date(viewYear, viewMonth, 1);
            const offset = (first.getDay() + 6) % 7;
            const today = startOfDay(new Date());
            const min = minDay();
            const frag = document.createDocumentFragment();

            for (let i = 0; i < 42; i++) {
                const date = new Date(viewYear, viewMonth, 1 + (i - offset));
                const btn = document.createElement('button');
                btn.type = 'button';
                btn.className = 'dt-day';
                btn.textContent = String(date.getDate());
                if (date.getMonth() !== viewMonth) {
                    btn.classList.add('is-out');
                }
                if (sameDay(date, today)) {
                    btn.classList.add('is-today');
                }
                if (value && sameDay(date, value)) {
                    btn.classList.add('is-selected');
                }
                if (startOfDay(date) < min) {
                    btn.classList.add('is-disabled');
                }
                btn.addEventListener('click', function () {
                    if (btn.classList.contains('is-disabled')) {
                        return;
                    }
                    selectDate(date);
                });
                frag.appendChild(btn);
            }
            grid.appendChild(frag);
        }

        function selectDate(date) {
            value = new Date(date.getFullYear(), date.getMonth(), date.getDate(), hour, minute);
            viewYear = date.getFullYear();
            viewMonth = date.getMonth();
            renderCalendar();
            updateDisplay();
            notifyChange();
        }

        function shiftMonth(delta) {
            viewMonth += delta;
            if (viewMonth < 0) {
                viewMonth = 11;
                viewYear--;
            } else if (viewMonth > 11) {
                viewMonth = 0;
                viewYear++;
            }
            renderCalendar();
        }

        function centerScroll(col, smooth) {
            const selected = col.querySelector('.dt-wheel-item.is-selected');
            if (!selected) {
                return;
            }
            const top = selected.offsetTop - col.offsetTop
                - col.clientHeight / 2 + selected.offsetHeight / 2;
            if (smooth && col.scrollTo) {
                col.scrollTo({ top: top, behavior: 'smooth' });
            } else {
                col.scrollTop = top;
            }
        }

        function positionPopover() {
            pop.classList.remove('dt-pop--up');
            const rect = pop.getBoundingClientRect();
            const triggerRect = trigger.getBoundingClientRect();
            if (rect.bottom > window.innerHeight - 12
                && triggerRect.top > rect.height + 16) {
                pop.classList.add('dt-pop--up');
            }
        }

        function show() {
            if (activePicker && activePicker !== api) {
                activePicker.close();
            }
            activePicker = api;
            if (value) {
                viewYear = value.getFullYear();
                viewMonth = value.getMonth();
                hour = value.getHours();
                minute = value.getMinutes();
            } else {
                const now = new Date();
                viewYear = now.getFullYear();
                viewMonth = now.getMonth();
            }
            renderCalendar();
            updateLabel();
            pop.hidden = false;
            trigger.classList.add('is-open');
            positionPopover();
            centerScroll(hoursCol);
            centerScroll(minutesCol);
        }

        function hide() {
            pop.hidden = true;
            trigger.classList.remove('is-open');
            if (activePicker === api) {
                activePicker = null;
            }
        }

        hoursCol.addEventListener('click', function (e) {
            const btn = e.target.closest('.dt-wheel-item');
            if (!btn) {
                return;
            }
            hour = Number(btn.dataset.hour);
            if (value) {
                value = new Date(value.getFullYear(), value.getMonth(), value.getDate(), hour, minute);
                updateDisplay();
                notifyChange();
            }
            updateLabel();
            centerScroll(hoursCol, true);
        });

        minutesCol.addEventListener('click', function (e) {
            const btn = e.target.closest('.dt-wheel-item');
            if (!btn) {
                return;
            }
            minute = Number(btn.dataset.minute);
            if (value) {
                value = new Date(value.getFullYear(), value.getMonth(), value.getDate(), hour, minute);
                updateDisplay();
                notifyChange();
            }
            updateLabel();
            centerScroll(minutesCol, true);
        });

        trigger.addEventListener('click', function () {
            if (pop.hidden) {
                show();
            } else {
                hide();
            }
        });
        pop.querySelector('.dt-prev').addEventListener('click', function () { shiftMonth(-1); });
        pop.querySelector('.dt-next').addEventListener('click', function () { shiftMonth(1); });
        pop.querySelector('.dt-today-link').addEventListener('click', function () {
            const now = new Date();
            viewYear = now.getFullYear();
            viewMonth = now.getMonth();
            renderCalendar();
        });
        pop.querySelector('.dt-clear').addEventListener('click', function () {
            value = null;
            updateDisplay();
            hide();
            notifyChange();
        });
        pop.querySelector('.dt-ok').addEventListener('click', hide);

        document.addEventListener('mousedown', function (e) {
            if (!pop.hidden && !root.contains(e.target)) {
                hide();
            }
        });
        document.addEventListener('keydown', function (e) {
            if (e.key === 'Escape' && !pop.hidden) {
                hide();
            }
        });

        const api = {
            getValue: function () {
                return value ? new Date(value.getTime()) : null;
            },
            setValue: function (date) {
                value = date ? new Date(date.getTime()) : null;
                if (value) {
                    hour = value.getHours();
                    minute = value.getMinutes();
                }
                updateDisplay();
                updateLabel();
            },
            close: hide
        };

        updateDisplay();
        updateLabel();
        return api;
    }

    function setStatus(message, isError) {
        el.status.textContent = message || '';
        el.status.classList.toggle('is-error', !!isError);
    }

    function showAuthNotice() {
        el.authNotice.hidden = false;
        el.app.hidden = true;
    }

    function showApp() {
        el.authNotice.hidden = true;
        el.app.hidden = false;
        el.staffName.textContent = staff ? staff.displayName : '';
        hotelId = staff && staff.hotelId ? staff.hotelId : 1;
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
        if (!localStorage.getItem(TOKEN_KEY)) {
            showAuthNotice();
            return;
        }
        try {
            staff = await api('/api/v1/auth/sessions/current');
            localStorage.setItem(STAFF_KEY, JSON.stringify(staff));
            showApp();
            await loadRooms();
        } catch (e) {
            showAuthNotice();
        }
    }

    async function loadRooms() {
        el.roomSelect.innerHTML = '';
        try {
            const rooms = await api('/api/v1/rooms?hotelId=' + encodeURIComponent(hotelId));
            const available = (rooms || []).filter(function (room) {
                return room.available;
            });
            if (available.length === 0) {
                const option = document.createElement('option');
                option.value = '';
                option.textContent = '暂无空闲房间';
                el.roomSelect.appendChild(option);
                return;
            }
            available.forEach(function (room) {
                const option = document.createElement('option');
                option.value = room.id;
                option.textContent = room.roomNo
                    + (room.floor ? ' · ' + room.floor + 'F' : '')
                    + (room.roomType ? ' · ' + room.roomType : '');
                el.roomSelect.appendChild(option);
            });
            applyPreselectedRoom(available);
        } catch (e) {
            setStatus('房间加载失败：' + e.message, true);
        }
    }

    function applyPreselectedRoom(available) {
        const roomId = new URLSearchParams(window.location.search).get('roomId');
        if (!roomId) {
            return;
        }
        const target = available.find(function (room) {
            return String(room.id) === roomId;
        });
        if (!target) {
            setStatus('该房间已不可入住，请重新选择', true);
            return;
        }
        el.roomSelect.value = String(target.id);
    }

    let phoneLookupTimer = null;
    let phoneGuest = null;

    function onPhoneInput() {
        const phone = el.phone.value.replace(/\D/g, '').slice(0, 11);
        if (el.phone.value !== phone) {
            el.phone.value = phone;
        }
        clearTimeout(phoneLookupTimer);
        phoneGuest = null;
        el.phoneHint.textContent = '';
        el.idCard.placeholder = '身份证号（至少 17 位）';
        if (phone.length !== 11 || !hotelId) {
            return;
        }
        phoneLookupTimer = setTimeout(function () {
            lookupPhone(phone);
        }, 400);
    }

    async function lookupPhone(phone) {
        try {
            const guest = await api('/api/v1/guests?hotelId='
                + encodeURIComponent(hotelId) + '&phone=' + encodeURIComponent(phone));
            if (phone !== el.phone.value) {
                return;
            }
            if (guest) {
                phoneGuest = guest;
                if (!el.displayName.value.trim() && guest.displayName) {
                    el.displayName.value = guest.displayName;
                }
                el.idCard.placeholder = '已匹配后四位 '
                    + (guest.idCardLast4 || '----') + '，无需重复填写';
                el.phoneHint.textContent = '已识别老住客：'
                    + (guest.displayName || '未登记姓名')
                    + '，身份证后四位 ' + (guest.idCardLast4 || '----');
            } else {
                phoneGuest = null;
                el.idCard.placeholder = '身份证号（至少 17 位）';
                el.phoneHint.textContent = '新住客，请填写身份证号和姓名';
            }
        } catch (e) {
            el.phoneHint.textContent = '';
        }
    }

    async function checkIn() {
        const roomId = Number(el.roomSelect.value);
        if (!roomId) {
            setStatus('请选择空闲房间', true);
            return;
        }
        const phone = el.phone.value.replace(/\D/g, '');
        const idCard = el.idCard.value.trim();
        if (!/^1\d{10}$/.test(phone)) {
            setStatus('请输入 11 位手机号', true);
            return;
        }
        if (idCard && !/^\d{17}[\dXx]?$/.test(idCard)) {
            setStatus('身份证号至少 17 位，最后一位可以是 X', true);
            return;
        }
        if (!idCard && !phoneGuest) {
            setStatus('新住客请填写身份证号', true);
            return;
        }

        el.checkInBtn.disabled = true;
        setStatus('正在办理入住…', false);
        try {
            const data = await api('/api/v1/stays', {
                method: 'POST',
                body: JSON.stringify({
                    hotelId: hotelId,
                    roomId: roomId,
                    phone: phone,
                    idCard: idCard || null,
                    displayName: el.displayName.value.trim() || null,
                    reservationId: el.reservationId.value.trim() || null,
                    checkInAt: el.checkInAt.value || null,
                    checkOutAt: el.checkOutAt.value || null,
                    operatorId: staff ? staff.id : null,
                    preferenceConsent: el.preferenceConsent.checked,
                }),
            });
            setStatus('入住成功：房间 ' + data.roomNo + '，入住 ID ' + data.stayId, false);
            setTimeout(function () {
                window.location.href = 'floorplan.html';
            }, 1200);
        } catch (e) {
            setStatus('入住失败：' + e.message, true);
            el.checkInBtn.disabled = false;
        }
    }

    const checkInPicker = createDateTimePicker({
        fieldId: 'checkInAtField',
        triggerId: 'checkInAtBtn',
        inputId: 'checkInAt',
        placeholder: '选择入住时间',
        defaultHour: 14,
        onChange: updateStayPlan
    });

    let nights = 1;

    function updateStayPlan() {
        const checkIn = checkInPicker.getValue();
        if (!checkIn) {
            el.checkOutAt.value = '';
            el.nightsHint.textContent = '请先选择入住时间';
            return;
        }
        const checkOut = new Date(
            checkIn.getFullYear(),
            checkIn.getMonth(),
            checkIn.getDate() + nights,
            12, 0
        );
        el.checkOutAt.value = formatValue(checkOut);
        el.nightsHint.textContent = '预计退房：' + formatDisplay(checkOut);
    }

    function setNights(next) {
        nights = Math.max(1, Math.min(30, next));
        el.nightsValue.textContent = nights + ' 晚';
        el.nightsMinus.disabled = nights <= 1;
        el.nightsPlus.disabled = nights >= 30;
        updateStayPlan();
    }

    el.nightsMinus.addEventListener('click', function () { setNights(nights - 1); });
    el.nightsPlus.addEventListener('click', function () { setNights(nights + 1); });

    function roundNowToFive() {
        const now = new Date();
        now.setSeconds(0, 0);
        now.setMinutes(now.getMinutes() - (now.getMinutes() % 5));
        return now;
    }

    checkInPicker.setValue(roundNowToFive());
    setNights(1);

    el.phone.addEventListener('input', onPhoneInput);
    el.checkInBtn.addEventListener('click', checkIn);
    el.logoutBtn.addEventListener('click', function () {
        const token = localStorage.getItem(TOKEN_KEY);
        if (token) {
            fetch('/api/v1/auth/sessions/current', {
                method: 'DELETE',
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
