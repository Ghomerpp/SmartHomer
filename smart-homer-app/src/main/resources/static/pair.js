(function () {
    'use strict';

    const TOKEN_KEY = 'roomDeviceToken';
    const INFO_KEY = 'roomDeviceInfo';

    const el = {
        input: document.getElementById('pairCodeInput'),
        button: document.getElementById('pairBtn'),
        status: document.getElementById('pairStatus'),
    };

    function setStatus(message, ok) {
        el.status.textContent = message || '';
        el.status.classList.toggle('is-ok', !!ok);
    }

    function sanitizeInput() {
        const digits = el.input.value.replace(/\D/g, '').slice(0, 6);
        if (el.input.value !== digits) {
            el.input.value = digits;
        }
    }

    async function checkPaired() {
        const token = localStorage.getItem(TOKEN_KEY);
        if (!token) {
            return;
        }
        try {
            const res = await fetch('/api/v1/room-devices/current', {
                headers: { 'X-Room-Token': token }
            });
            if (res.status === 200) {
                window.location.replace('room.html');
                return;
            }
        } catch (e) {
            // 网络异常时留在配对页
            return;
        }
        localStorage.removeItem(TOKEN_KEY);
        localStorage.removeItem(INFO_KEY);
    }

    async function pair() {
        sanitizeInput();
        const code = el.input.value;
        if (code.length !== 6) {
            setStatus('请输入 6 位配对码', false);
            return;
        }

        el.button.disabled = true;
        setStatus('正在配对…', false);
        try {
            const res = await fetch('/api/v1/room-device-pairings', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({
                    code: code,
                    deviceInfo: (navigator.userAgent || '').slice(0, 120)
                })
            });
            let result = null;
            try {
                result = await res.json();
            } catch (e) {
                // ignore
            }
            if (!res.ok || !result || result.code !== 200) {
                throw new Error((result && result.message) || ('HTTP ' + res.status));
            }

            localStorage.setItem(TOKEN_KEY, result.data.deviceToken);
            localStorage.setItem(INFO_KEY, JSON.stringify({
                deviceId: result.data.deviceId,
                deviceNo: result.data.deviceNo,
                roomId: result.data.roomId,
                roomNo: result.data.roomNo
            }));
            setStatus(result.data.roomNo + ' 房 · 配对成功，正在进入…', true);
            setTimeout(function () {
                window.location.replace('room.html');
            }, 1200);
        } catch (e) {
            setStatus(e.message, false);
            el.button.disabled = false;
        }
    }

    el.input.addEventListener('input', sanitizeInput);
    el.input.addEventListener('keydown', function (e) {
        if (e.key === 'Enter' && !e.isComposing) {
            pair();
        }
    });
    el.button.addEventListener('click', pair);

    checkPaired();
})();
