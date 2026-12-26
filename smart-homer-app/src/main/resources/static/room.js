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
        connState: document.getElementById('connState'),
        headerStatus: document.getElementById('headerStatus'),
        connBadge: document.getElementById('connBadge'),
        roomChipText: document.getElementById('roomChipText'),
        messages: document.getElementById('roomMessages'),
        messageList: document.getElementById('roomMessageList'),
        welcome: document.getElementById('roomWelcome'),
        composer: document.getElementById('roomComposer'),
        input: document.getElementById('roomInput'),
        send: document.getElementById('roomSend'),
        quickButtons: document.querySelectorAll('.room-quick'),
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

    function escapeHtml(value) {
        return String(value == null ? '' : value)
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#39;');
    }

    function renderRoomContent(text) {
        let html = escapeHtml(text || '');
        html = html.replace(/!\[([^\]]*)\]\(((?:\/media\/|https?:\/\/)[^\s)]+)\)/g,
            function (match, alt, url) {
                return '<img class="room-image" src="' + url + '" alt="' + alt + '" loading="lazy">';
            });
        html = html.replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>');
        return html;
    }

    function syncWelcome() {
        if (el.welcome) {
            el.welcome.hidden = el.messageList.children.length > 0;
        }
    }

    function createMessageRow(role) {
        const row = document.createElement('div');
        row.className = 'msg ' + (role === 'user' ? 'msg-me' : 'msg-ai');

        const avatar = document.createElement('div');
        avatar.className = 'avatar ' + (role === 'user' ? 'avatar-me' : 'avatar-ai');
        avatar.textContent = role === 'user' ? '我' : 'AI';

        const body = document.createElement('div');
        body.className = 'msg-body';

        const content = document.createElement('div');
        content.className = 'msg-content' + (role === 'assistant' ? ' markdown' : '');

        body.appendChild(content);
        row.append(avatar, body);
        el.messageList.appendChild(row);
        syncWelcome();
        return content;
    }

    function appendMessage(role, text) {
        const content = createMessageRow(role);
        if (role === 'assistant') {
            content.innerHTML = renderRoomContent(text);
        } else {
            content.textContent = text;
        }
        return content;
    }

    function typingBubble() {
        const content = createMessageRow('assistant');
        content.innerHTML = '<div class="typing"><span></span><span></span><span></span></div>';
        return content;
    }

    function render(state) {
        const active = !!state.active;
        el.standby.hidden = active;
        el.active.hidden = !active;
        el.offline.hidden = true;
        el.connBadge.classList.remove('is-offline');
        const roomLabel = state.roomNo || (info && info.roomNo) || '--';

        if (active) {
            el.roomChipText.textContent = state.guestName ? state.guestName : '住客';
            el.connState.textContent = '已连接';
            el.headerStatus.textContent = '已连接 · 房间 ' + roomLabel;
            if (state.stayId !== activeStayId) {
                activeStayId = state.stayId;
                loadMessages();
            }
        } else {
            activeStayId = null;
            loadingMessages = false;
            streaming = false;
            el.messageList.innerHTML = '';
            syncWelcome();
            el.input.value = '';
            autoResize();
            el.input.disabled = false;
            updateSendButton();
            el.roomChipText.textContent = '未入住';
            el.connState.textContent = '已连接';
            el.headerStatus.textContent = '已连接 · 房间 ' + roomLabel;
        }
    }

    function showOffline() {
        el.offline.hidden = false;
        el.connState.textContent = '连接中断，重试中…';
        el.headerStatus.textContent = '连接中断';
        el.connBadge.classList.add('is-offline');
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
            el.messageList.innerHTML = '';
            const list = result.data || [];
            list.forEach(function (message) {
                appendMessage(message.role === 'user' ? 'user' : 'assistant', message.content);
            });
            syncWelcome();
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
        autoResize();
        el.input.disabled = true;
        updateSendButton();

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
                bubble.textContent = message || ('HTTP ' + res.status);
                if (res.status === 403) {
                    refresh();
                }
                return;
            }

            bubble.innerHTML = '';
            let rawText = '';
            const reader = res.body.getReader();
            const decoder = new TextDecoder();
            while (true) {
                const chunk = await reader.read();
                if (chunk.done) {
                    break;
                }
                const textChunk = decoder.decode(chunk.value, { stream: true });
                if (textChunk) {
                    rawText += textChunk;
                    bubble.innerHTML = renderRoomContent(rawText);
                    scrollBottom();
                }
            }
            const tail = decoder.decode();
            if (tail) {
                rawText += tail;
                bubble.innerHTML = renderRoomContent(rawText);
            }
            if (!rawText) {
                bubble.textContent = '抱歉，我没有听清，请再说一次。';
            }
        } catch (e) {
            bubble.innerHTML = '';
            bubble.textContent = '网络异常，请稍后再试。';
            showOffline();
        } finally {
            streaming = false;
            el.input.disabled = false;
            updateSendButton();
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

    function autoResize() {
        el.input.style.height = 'auto';
        el.input.style.height = Math.min(el.input.scrollHeight, 180) + 'px';
    }

    function updateSendButton() {
        el.send.disabled = streaming || !el.input.value.trim();
    }

    el.composer.addEventListener('submit', function (e) {
        e.preventDefault();
        send(el.input.value);
    });

    el.input.addEventListener('input', function () {
        autoResize();
        updateSendButton();
    });

    el.input.addEventListener('keydown', function (e) {
        if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) {
            e.preventDefault();
            if (!streaming) {
                send(el.input.value);
            }
        }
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
