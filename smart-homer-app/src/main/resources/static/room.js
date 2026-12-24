(function () {
    'use strict';

    const TOKEN_KEY = 'roomDeviceToken';
    const INFO_KEY = 'roomDeviceInfo';
    const POLL_MS = 30000;

    const el = {
        roomNo: document.getElementById('roomNo'),
        deviceNo: document.getElementById('deviceNo'),
        clock: document.getElementById('clock'),
        offline: document.getElementById('offlineBanner'),
        standby: document.getElementById('standbyView'),
        active: document.getElementById('activeView'),
        greeting: document.getElementById('greeting'),
        connState: document.getElementById('connState'),
        messages: document.getElementById('roomMessages'),
        composer: document.getElementById('roomComposer'),
        input: document.getElementById('roomInput'),
        send: document.getElementById('roomSend'),
        quickButtons: document.querySelectorAll('.room-quick button'),
    };

    const token = localStorage.getItem(TOKEN_KEY);
    if (!token) {
        window.location.replace('pair.html');
        return;
    }

    let info = null;
    try {
        info = JSON.parse(localStorage.getItem(INFO_KEY) || 'null');
    } catch (e) {
        info = null;
    }
    if (info && info.roomNo) {
        el.roomNo.textContent = info.roomNo;
    }
    if (info && info.deviceNo) {
        el.deviceNo.textContent = info.deviceNo;
    }

    let activeStayId = null;
    let loadingMessages = false;
    let streaming = false;

    function updateClock() {
        const now = new Date();
        const pad = function (n) { return n < 10 ? '0' + n : String(n); };
        el.clock.textContent = pad(now.getHours()) + ':' + pad(now.getMinutes());
    }

    function scrollBottom() {
        el.messages.scrollTop = el.messages.scrollHeight;
    }

    function appendMessage(role, text) {
        const row = document.createElement('div');
        row.className = 'room-msg ' + role;
        const bubble = document.createElement('div');
        bubble.className = 'room-bubble';
        bubble.textContent = text;
        row.appendChild(bubble);
        el.messages.appendChild(row);
        return bubble;
    }

    function typingBubble() {
        const bubble = appendMessage('assistant', '');
        bubble.classList.add('is-typing');
        const dot1 = document.createElement('span');
        const dot2 = document.createElement('span');
        const dot3 = document.createElement('span');
        bubble.append(dot1, dot2, dot3);
        return bubble;
    }

    function render(state) {
        const active = !!state.active;
        el.standby.hidden = active;
        el.active.hidden = !active;
        if (active) {
            el.greeting.textContent = state.guestName ? state.guestName + '，您好' : '您好';
            if (state.stayId !== activeStayId) {
                activeStayId = state.stayId;
                loadMessages();
            }
        } else {
            activeStayId = null;
            loadingMessages = false;
            streaming = false;
            el.messages.innerHTML = '';
            el.input.value = '';
            el.input.disabled = false;
            el.send.disabled = false;
        }
        el.offline.hidden = true;
        el.connState.textContent = '已连接 · 房间 ' + (state.roomNo || '--');
    }

    function showOffline() {
        el.offline.hidden = false;
        el.connState.textContent = '连接中断，重试中…';
    }

    function leaveToPair() {
        localStorage.removeItem(TOKEN_KEY);
        localStorage.removeItem(INFO_KEY);
        window.location.replace('pair.html');
    }

    async function loadMessages() {
        if (loadingMessages) {
            return;
        }
        loadingMessages = true;
        try {
            const res = await fetch('/api/v1/room-devices/current/messages', {
                headers: { 'X-Room-Token': token }
            });
            if (res.status === 401) {
                leaveToPair();
                return;
            }
            let result = null;
            try {
                result = await res.json();
            } catch (e) {
                result = null;
            }
            if (!res.ok || !result || result.code !== 200) {
                return;
            }
            el.messages.innerHTML = '';
            const list = result.data || [];
            if (list.length === 0) {
                appendMessage('assistant', '您好，我是您的房间助手，可以帮您控制灯光、空调和窗帘。');
            } else {
                list.forEach(function (message) {
                    appendMessage(message.role === 'user' ? 'user' : 'assistant', message.content);
                });
            }
            scrollBottom();
        } catch (e) {
            // 网络异常时保留现有界面
        } finally {
            loadingMessages = false;
        }
    }

    async function send(text) {
        const value = (text || '').trim();
        if (!value || streaming) {
            return;
        }
        streaming = true;
        el.input.value = '';
        el.input.disabled = true;
        el.send.disabled = true;

        appendMessage('user', value);
        const bubble = typingBubble();
        scrollBottom();

        try {
            const res = await fetch('/api/v1/room-devices/current/messages', {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                    'X-Room-Token': token
                },
                body: JSON.stringify({ message: value })
            });
            if (res.status === 401) {
                leaveToPair();
                return;
            }
            if (!res.ok) {
                const message = await res.text();
                bubble.classList.remove('is-typing');
                bubble.textContent = message || ('HTTP ' + res.status);
                if (res.status === 403) {
                    refresh();
                }
                return;
            }

            bubble.classList.remove('is-typing');
            bubble.textContent = '';
            const reader = res.body.getReader();
            const decoder = new TextDecoder();
            while (true) {
                const chunk = await reader.read();
                if (chunk.done) {
                    break;
                }
                const textChunk = decoder.decode(chunk.value, { stream: true });
                if (textChunk) {
                    bubble.textContent += textChunk;
                    scrollBottom();
                }
            }
            const tail = decoder.decode();
            if (tail) {
                bubble.textContent += tail;
            }
            if (!bubble.textContent) {
                bubble.textContent = '抱歉，我没有听清，请再说一次。';
            }
        } catch (e) {
            bubble.classList.remove('is-typing');
            bubble.textContent = '网络异常，请稍后再试。';
            showOffline();
        } finally {
            streaming = false;
            el.input.disabled = false;
            el.send.disabled = false;
            el.input.focus();
            scrollBottom();
        }
    }

    async function refresh() {
        try {
            const res = await fetch('/api/v1/room-devices/current', {
                headers: { 'X-Room-Token': token }
            });
            if (res.status === 401) {
                leaveToPair();
                return;
            }
            const result = await res.json();
            if (!res.ok || !result || result.code !== 200) {
                throw new Error((result && result.message) || ('HTTP ' + res.status));
            }
            render(result.data);
        } catch (e) {
            showOffline();
        }
    }

    el.composer.addEventListener('submit', function (e) {
        e.preventDefault();
        send(el.input.value);
    });

    el.quickButtons.forEach(function (button) {
        button.addEventListener('click', function () {
            send(button.getAttribute('data-prompt') || button.textContent);
        });
    });

    updateClock();
    setInterval(updateClock, 1000);
    refresh();
    setInterval(refresh, POLL_MS);

    document.addEventListener('visibilitychange', function () {
        if (!document.hidden) {
            refresh();
        }
    });
})();
