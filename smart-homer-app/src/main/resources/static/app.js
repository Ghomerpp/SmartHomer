/* ============================================================
   Spring AI 助手 —— 前端交互
   ============================================================ */
(function () {
    'use strict';

    /* ---------------- DOM ---------------- */
    const el = {
        messages:  document.getElementById('messages'),
        welcome:   document.getElementById('welcome'),
        input:     document.getElementById('input'),
        send:      document.getElementById('send'),
        newChat:   document.getElementById('newChat'),
        syncDevices: document.getElementById('syncDevices'),
        syncStatus:  document.getElementById('syncStatus'),
        history:   document.getElementById('history'),
        chatTitle: document.getElementById('chatTitle'),

        openKnowledge:  document.getElementById('openKnowledge'),
        knowledgeModal: document.getElementById('knowledgeModal'),
        closeKnowledge: document.getElementById('closeKnowledge'),
        kbFile:         document.getElementById('kbFile'),
        kbFileName:     document.getElementById('kbFileName'),
        kbFileClear:    document.getElementById('kbFileClear'),
        kbTitle:        document.getElementById('kbTitle'),
        kbUpload:       document.getElementById('kbUpload'),
        kbRefresh:      document.getElementById('kbRefresh'),
        kbStatus:       document.getElementById('kbStatus'),
        kbList:         document.getElementById('kbList'),
        kbNew:          document.getElementById('kbNew'),
        kbTabs:         document.getElementById('kbTabs'),
        kbCurrent:      document.getElementById('kbCurrent'),
        kbForm:         document.getElementById('kbForm'),
        kbNameInput:    document.getElementById('kbNameInput'),
        kbDescInput:    document.getElementById('kbDescInput'),
        kbCancel:       document.getElementById('kbCancel'),
        knowledgePreviewModal: document.getElementById('knowledgePreviewModal'),
        closeKnowledgePreview: document.getElementById('closeKnowledgePreview'),
        knowledgePreviewTitle: document.getElementById('knowledgePreviewTitle'),
        knowledgePreviewMeta:  document.getElementById('knowledgePreviewMeta'),
        knowledgePreviewBody:  document.getElementById('knowledgePreviewBody'),

        llmSwitch:      document.getElementById('llmSwitch'),
        llmCurrent:     document.getElementById('llmCurrent'),
        llmCurrentText: document.getElementById('llmCurrentText'),
        llmMenu:        document.getElementById('llmMenu'),
        llmDot:         document.getElementById('llmDot'),
        llmStatus:      document.getElementById('llmStatus'),

        renameModal:    document.getElementById('renameModal'),
        renameInput:    document.getElementById('renameInput'),
        renameCancel:   document.getElementById('renameCancel'),
        renameConfirm:  document.getElementById('renameConfirm'),
    };

    const ICON_SEND = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 19V5M5 12l7-7 7 7"/></svg>';
    const ICON_STOP = '<svg viewBox="0 0 24 24" fill="currentColor"><rect x="7" y="7" width="10" height="10" rx="2.6"/></svg>';

    const MAX_INPUT_HEIGHT = 200;

    /* ---------------- 状态 ---------------- */
    let chatting    = false;
    let abortCtrl   = null;
    let markedReady = false;

    let sessions = [];        // 服务端会话列表 { sessionId, title, pinned, lastActiveAt, createdAt }
    let activeId = null;
    let openSeq  = 0;
    let historyMenu = null;
    let renameSessionId = null;

    let kbPollTimer = null;
    let kbUploading = false;
    let knowledgeBases = [];
    let selectedKbId = null;
    let editingKbId = null;
    let llmStatusTimer = null;
    let llmConfig = null;
    let llmModelsByProvider = {};

    /* ============================================================
       Markdown：多 CDN 依次降级加载，全失败就退化成纯文本
       ============================================================ */
    const CDN_LIST = [
        'https://cdn.jsdelivr.net/npm/marked@12.0.2/marked.min.js',
        'https://unpkg.com/marked@12.0.2/marked.min.js',
        'https://cdn.bootcdn.net/ajax/libs/marked/12.0.2/marked.min.js',
    ];

    function loadScript(url) {
        return new Promise(function (resolve, reject) {
            const s = document.createElement('script');
            s.src = url;
            s.onload = resolve;
            s.onerror = function () { reject(new Error('加载失败: ' + url)); };
            document.head.appendChild(s);
        });
    }

    async function initMarkdown() {
        for (const url of CDN_LIST) {
            try {
                await loadScript(url);
                if (typeof window.marked !== 'undefined') {
                    window.marked.setOptions({ gfm: true, breaks: true });
                    markedReady = true;
                    console.info('[markdown] 已从 CDN 加载 marked.js:', url);
                    return;
                }
            } catch (e) {
                console.warn('[markdown]', e.message);
            }
        }
        console.warn('[markdown] 所有 CDN 均不可用，降级为纯文本显示');
    }

    /* 纯文本降级用：只是把特殊字符转义，不做任何 Markdown 解析 */
    function escapeHtml(s) {
        return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
    }

    /*
     * 安全处理：渲染完再清理，而不是渲染前转义。
     * 渲染前转义会破坏 Markdown 自身的语法（">" 引用、"<" 会被二次转义），
     * 所以改成让 marked 正常解析，再把产出 HTML 里的脚本/事件属性摘掉。
     * DOMParser 生成的是惰性文档，脚本和图片都不会真正执行或加载。
     */
    function sanitize(html) {
        const doc = new DOMParser().parseFromString(html, 'text/html');

        doc.querySelectorAll('script,style,iframe,object,embed,link,meta,base,form').forEach(function (n) {
            n.remove();
        });

        doc.querySelectorAll('*').forEach(function (el) {
            Array.prototype.slice.call(el.attributes).forEach(function (attr) {
                const name  = attr.name.toLowerCase();
                const value = attr.value.replace(/\s+/g, '').toLowerCase();
                if (name.indexOf('on') === 0 || name === 'srcdoc') {
                    el.removeAttribute(attr.name);
                } else if ((name === 'href' || name === 'src' || name === 'xlink:href')
                           && value.indexOf('javascript:') === 0) {
                    el.removeAttribute(attr.name);
                }
            });
        });

        return doc.body.innerHTML;
    }

    function renderMarkdown(text) {
        const src = text || '';
        if (!markedReady || typeof window.marked === 'undefined') {
            return '<div class="plain">' + escapeHtml(src) + '</div>';
        }
        try {
            return sanitize(window.marked.parse(src));
        } catch (e) {
            console.error('[markdown] 渲染失败', e);
            return '<div class="plain">' + escapeHtml(src) + '</div>';
        }
    }

    /* ============================================================
       消息构建
       ============================================================ */
    function buildUserMsg(text) {
        const row  = document.createElement('div');
        row.className = 'msg msg-me';

        const avatar = document.createElement('div');
        avatar.className = 'avatar avatar-me';
        avatar.textContent = '我';

        const body = document.createElement('div');
        body.className = 'msg-body';

        const content = document.createElement('div');
        content.className = 'msg-content';
        content.textContent = text;          // textContent 天然防注入

        body.appendChild(content);
        row.append(avatar, body);
        return row;
    }

    function buildAiMsg(html) {
        const row = document.createElement('div');
        row.className = 'msg msg-ai';

        const avatar = document.createElement('div');
        avatar.className = 'avatar avatar-ai';
        avatar.textContent = 'AI';

        const body = document.createElement('div');
        body.className = 'msg-body';

        const content = document.createElement('div');
        content.className = 'msg-content';

        const md = document.createElement('div');
        md.className = 'markdown';
        if (html !== undefined) md.innerHTML = html;

        content.appendChild(md);
        body.appendChild(content);
        row.append(avatar, body);
        return row;
    }

    /* 把光标塞到最深的最后一个元素里，让它紧贴文字而不是另起一行 */
    function appendCaret(root) {
        let node = root;
        while (node.lastElementChild && node.lastElementChild.tagName !== 'PRE') {
            node = node.lastElementChild;
        }
        const caret = document.createElement('span');
        caret.className = 'caret';
        node.appendChild(caret);
    }

    /* ============================================================
       流式渲染句柄
       ============================================================ */
    function createStreamingAiMsg() {
        const row     = buildAiMsg();
        const content = row.querySelector('.msg-content');
        const md      = row.querySelector('.markdown');

        const typing = document.createElement('div');
        typing.className = 'typing';
        typing.innerHTML = '<span></span><span></span><span></span>';
        content.insertBefore(typing, md);
        md.style.display = 'none';

        let raw       = '';
        let began     = false;
        let scheduled = false;
        let frame     = 0;
        let done      = false;

        function paint() {
            scheduled = false;
            frame = 0;
            md.innerHTML = renderMarkdown(raw);
            appendCaret(md);
            scrollToBottom();
        }

        /* 收尾时取消排队中的那一帧，否则它会在 finish() 清掉光标之后又把光标加回来 */
        function stopPaint() {
            done = true;
            scheduled = false;
            if (frame) { cancelAnimationFrame(frame); frame = 0; }
        }

        return {
            element: row,

            push(chunk) {
                if (!chunk || done) return;
                if (!began) {
                    began = true;
                    typing.remove();
                    md.style.display = '';
                }
                raw += chunk;
                if (!scheduled) {
                    scheduled = true;
                    frame = requestAnimationFrame(paint);
                }
            },

            finish() {
                stopPaint();
                typing.remove();
                md.style.display = '';
                md.innerHTML = renderMarkdown(raw) ||
                    '<span style="color:var(--text-3)">（模型没有返回内容）</span>';
                scrollToBottom();
                return raw;
            },

            fail(message) {
                stopPaint();
                typing.remove();
                md.style.display = '';
                md.innerHTML = '<div class="err">请求失败：' + escapeHtml(message) + '</div>';
                scrollToBottom();
            },
        };
    }

    /* ============================================================
       视图辅助
       ============================================================ */
    function scrollToBottom(force) {
        const box = el.messages;
        const nearBottom = box.scrollHeight - box.scrollTop - box.clientHeight < 140;
        if (force || nearBottom) box.scrollTop = box.scrollHeight;
    }

    function clearMessages() {
        el.messages.querySelectorAll('.msg').forEach(function (n) { n.remove(); });
    }

    function hideWelcome() { el.welcome.style.display = 'none'; }
    function showWelcome() { el.welcome.style.display = ''; }

    function isWelcomeVisible() { return el.welcome.style.display !== 'none'; }

    function autoResize() {
        el.input.style.height = 'auto';
        el.input.style.height = Math.min(el.input.scrollHeight, MAX_INPUT_HEIGHT) + 'px';
    }

    function updateSendButton() {
        if (chatting) {
            el.send.disabled = false;
            el.send.title = '停止生成';
            el.send.innerHTML = ICON_STOP;
        } else {
            el.send.title = '发送';
            el.send.innerHTML = ICON_SEND;
            el.send.disabled = el.input.value.trim() === '';
        }
    }

    /* ============================================================
       会话管理
       ============================================================ */
    function newSessionId() {
        if (window.crypto && typeof crypto.randomUUID === 'function') {
            return crypto.randomUUID();
        }
        return 'sess-' + Date.now() + '-' + Math.random().toString(16).slice(2);
    }

    function findSession(id) {
        return sessions.find(function (s) { return s.sessionId === id; }) || null;
    }

    async function loadSessions() {
        try {
            const res = await fetch('/api/v1/chat/sessions');
            const result = await res.json();
            if (!res.ok || result.code !== 200) {
                throw new Error(result.message || ('HTTP ' + res.status));
            }
            sessions = Array.isArray(result.data) ? result.data : [];
            renderHistory();

            const current = activeId ? findSession(activeId) : null;
            if (current) {
                el.chatTitle.textContent = current.title || '对话';
            }
        } catch (e) {
            console.warn('加载会话列表失败', e);
            renderHistory();
        }
    }

    function renderHistory() {
        el.history.innerHTML = '';

        if (sessions.length === 0) {
            const empty = document.createElement('div');
            empty.className = 'history-empty';
            empty.textContent = '还没有对话，点上面「新建对话」开始吧';
            el.history.appendChild(empty);
            return;
        }

        sessions.forEach(function (session) {
            const row = document.createElement('div');
            row.className = 'history-row';

            const item = document.createElement('button');
            item.className = 'history-item' + (session.sessionId === activeId ? ' active' : '');
            if (session.pinned) item.classList.add('pinned');
            item.textContent = session.title || '未命名对话';
            item.title = item.textContent;
            item.addEventListener('click', function () {
                openConversation(session.sessionId);
            });

            const more = document.createElement('button');
            more.type = 'button';
            more.className = 'history-more';
            more.title = '更多操作';
            more.textContent = '⋯';
            more.addEventListener('click', function (e) {
                e.stopPropagation();
                openHistoryMenu(session, more);
            });

            row.append(item, more);
            el.history.appendChild(row);
        });
    }

    function closeHistoryMenu() {
        if (historyMenu) {
            historyMenu.remove();
            historyMenu = null;
        }
    }

    function createHistoryMenuItem(text, danger, onClick) {
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.textContent = text;
        if (danger) {
            btn.classList.add('danger');
        }
        btn.addEventListener('click', function (e) {
            e.stopPropagation();
            closeHistoryMenu();
            onClick();
        });
        return btn;
    }

    function openHistoryMenu(session, anchor) {
        closeHistoryMenu();

        const menu = document.createElement('div');
        menu.className = 'history-menu';
        menu.appendChild(createHistoryMenuItem('重命名', false, function () {
            openRenameModal(session);
        }));
        menu.appendChild(createHistoryMenuItem(session.pinned ? '取消置顶' : '置顶', false, function () {
            togglePin(session);
        }));
        menu.appendChild(createHistoryMenuItem('删除', true, function () {
            deleteSession(session.sessionId);
        }));

        document.body.appendChild(menu);

        const rect = anchor.getBoundingClientRect();
        const width = 150;
        const height = 140;
        const left = Math.max(8, Math.min(rect.right - width, window.innerWidth - width - 8));
        let top = rect.bottom + 6;
        if (top + height > window.innerHeight - 8) {
            top = Math.max(8, rect.top - height - 6);
        }
        menu.style.left = left + 'px';
        menu.style.top = top + 'px';
        historyMenu = menu;
    }

    function openRenameModal(session) {
        renameSessionId = session.sessionId;
        el.renameInput.value = session.title || '';
        el.renameModal.hidden = false;
        setTimeout(function () {
            el.renameInput.focus();
            el.renameInput.select();
        }, 0);
    }

    function closeRenameModal() {
        el.renameModal.hidden = true;
        renameSessionId = null;
    }

    async function patchSession(sessionId, body) {
        const res = await fetch('/api/v1/chat/sessions/' + encodeURIComponent(sessionId), {
            method: 'PATCH',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(body),
        });
        const result = await res.json();
        if (!res.ok || result.code !== 200) {
            throw new Error(result.message || ('HTTP ' + res.status));
        }
        return result.data;
    }

    async function confirmRename() {
        if (!renameSessionId) return;

        const title = el.renameInput.value.trim();
        if (!title) {
            el.renameInput.focus();
            return;
        }

        const sessionId = renameSessionId;
        try {
            const updated = await patchSession(sessionId, { title: title });
            closeRenameModal();
            if (activeId === sessionId) {
                el.chatTitle.textContent = updated.title;
            }
            await loadSessions();
        } catch (e) {
            window.alert('重命名失败：' + e.message);
        }
    }

    async function togglePin(session) {
        try {
            await patchSession(session.sessionId, { pinned: !session.pinned });
            await loadSessions();
        } catch (e) {
            window.alert('置顶失败：' + e.message);
        }
    }

    async function openConversation(id) {
        if (chatting) return;            // 生成中不切会话，避免视图错乱

        const seq = ++openSeq;
        activeId = id;
        renderHistory();

        const session = findSession(id);
        el.chatTitle.textContent = session ? (session.title || '对话') : '对话';

        try {
            const res = await fetch('/api/v1/chat/sessions/' + encodeURIComponent(id) + '/messages');
            const result = await res.json();
            if (!res.ok || result.code !== 200) {
                throw new Error(result.message || ('HTTP ' + res.status));
            }
            if (seq !== openSeq || activeId !== id) return;

            const msgs = Array.isArray(result.data) ? result.data : [];
            clearMessages();
            if (msgs.length === 0) {
                showWelcome();
            } else {
                hideWelcome();
                msgs.forEach(function (m) {
                    const row = m.role === 'user'
                        ? buildUserMsg(m.content)
                        : buildAiMsg(renderMarkdown(m.content));
                    el.messages.appendChild(row);
                });
                scrollToBottom(true);
            }
        } catch (e) {
            if (seq !== openSeq || activeId !== id) return;
            clearMessages();
            showWelcome();
            el.chatTitle.textContent = '加载失败';
            console.warn('加载会话消息失败', e);
        }
    }

    async function deleteSession(id) {
        if (!window.confirm('删除这个对话记录吗？')) return;

        try {
            const res = await fetch('/api/v1/chat/sessions/' + encodeURIComponent(id), { method: 'DELETE' });
            const result = await res.json();
            if (!res.ok || result.code !== 200) {
                throw new Error(result.message || ('HTTP ' + res.status));
            }
            if (activeId === id) {
                startNewChat();
            }
            await loadSessions();
        } catch (e) {
            console.error('删除会话失败', e);
            window.alert('删除失败：' + e.message);
        }
    }

    function startNewChat() {
        if (chatting) abortCtrl && abortCtrl.abort();

        openSeq++;
        activeId = null;
        clearMessages();
        showWelcome();
        el.chatTitle.textContent = '新对话';
        el.input.value = '';
        autoResize();
        updateSendButton();
        renderHistory();
        el.input.focus();
    }

    /* ============================================================
       发送 & 流式接收
       ============================================================ */
    async function send(text) {
        const message = (text || '').trim();
        if (!message || chatting) return;

        /* 1. 准备会话 */
        if (!activeId) {
            activeId = newSessionId();
        }
        const sessionId = activeId;
        if (!findSession(sessionId)) {
            el.chatTitle.textContent = message.length > 18 ? message.slice(0, 18) + '…' : message;
        }

        /* 2. 上屏 */
        hideWelcome();
        el.messages.appendChild(buildUserMsg(message));
        scrollToBottom(true);

        el.input.value = '';
        autoResize();

        /* 3. 进入生成状态 */
        chatting  = true;
        abortCtrl = new AbortController();
        updateSendButton();
        renderHistory();

        const ai = createStreamingAiMsg();
        el.messages.appendChild(ai.element);
        scrollToBottom(true);

        /* 4. 流式读取 */
        try {
            const res = await fetch('/api/v1/chat/messages', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ message: message, sessionId: sessionId }),
                signal: abortCtrl.signal,
            });
            if (!res.ok) throw new Error('HTTP ' + res.status);
            if (!res.body) throw new Error('当前浏览器不支持流式读取');

            const reader  = res.body.getReader();
            const decoder = new TextDecoder('utf-8');

            while (true) {
                const chunk = await reader.read();
                if (chunk.done) break;
                ai.push(decoder.decode(chunk.value, { stream: true }));
            }
            ai.push(decoder.decode());     // 冲掉解码器里残留的半个字符

            ai.finish();

        } catch (err) {
            if (err.name === 'AbortError') {
                ai.finish();                          // 保留已经生成的部分
            } else {
                console.error(err);
                ai.fail(err.message);
            }
        } finally {
            chatting  = false;
            abortCtrl = null;
            updateSendButton();
            await loadSessions();
            refreshLlmStatus();
            el.input.focus();
        }
    }

    /* ============================================================
       大模型切换
       ============================================================ */
    const LLM_PROVIDER_LABELS = {
        ollama: 'Ollama',
        deepseek: 'DeepSeek',
    };

    function setLlmStatus(text, isError) {
        el.llmStatus.textContent = text || '';
        el.llmStatus.classList.toggle('is-error', !!isError);
        if (llmStatusTimer) {
            clearTimeout(llmStatusTimer);
            llmStatusTimer = null;
        }
        if (text) {
            llmStatusTimer = setTimeout(function () {
                el.llmStatus.textContent = '';
                llmStatusTimer = null;
            }, 4000);
        }
    }

    async function fetchLlmModels(provider) {
        try {
            const res = await fetch('/api/v1/llm-models?provider=' + encodeURIComponent(provider));
            const result = await res.json();
            if (!res.ok || result.code !== 200) return [];
            return Array.isArray(result.data) ? result.data : [];
        } catch (e) {
            return [];
        }
    }

    function providerLabel(name) {
        return LLM_PROVIDER_LABELS[name] || name;
    }

    function closeLlmMenu() {
        el.llmMenu.hidden = true;
    }

    function renderLlmUi(config, modelsByProvider) {
        llmConfig = config || {};
        llmModelsByProvider = modelsByProvider || llmModelsByProvider || {};

        const effectiveProvider = llmConfig.effectiveProvider || llmConfig.activeProvider || '';
        const effectiveModel = llmConfig.effectiveModel || llmConfig.model || '';
        const providers = llmConfig.providers || [];
        const current = providers.find(function (p) { return p.name === effectiveProvider; });
        const available = !current || current.available !== false;

        el.llmCurrentText.textContent = providerLabel(effectiveProvider) + ' · ' + effectiveModel;
        el.llmDot.classList.toggle('down', !available);
        el.llmDot.title = available ? '模型服务正常' : '当前模型不可用';
        el.llmCurrent.title = '当前生效：' + effectiveProvider + ' / ' + effectiveModel;

        el.llmMenu.innerHTML = '';
        providers.forEach(function (provider) {
            const group = document.createElement('div');
            group.className = 'llm-group';

            const title = document.createElement('div');
            title.className = 'llm-group-title';
            const dot = document.createElement('span');
            dot.className = 'llm-dot' + (provider.available === false ? ' down' : '');
            const name = document.createElement('span');
            name.textContent = providerLabel(provider.name);
            title.append(dot, name);
            if (provider.available === false) {
                const state = document.createElement('span');
                state.className = 'llm-group-state';
                state.textContent = '不可用';
                title.appendChild(state);
            }
            group.appendChild(title);

            const models = [];
            [provider.defaultModel].concat(llmModelsByProvider[provider.name] || [])
                .forEach(function (model) {
                    if (model && models.indexOf(model) === -1) models.push(model);
                });

            models.forEach(function (model) {
                const option = document.createElement('button');
                option.type = 'button';
                option.className = 'llm-option';
                if (provider.name === effectiveProvider && model === effectiveModel) {
                    option.classList.add('selected');
                }
                if (provider.available === false) {
                    option.classList.add('unavailable');
                }

                const label = document.createElement('span');
                label.textContent = model;

                const check = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
                check.setAttribute('class', 'check');
                check.setAttribute('viewBox', '0 0 24 24');
                check.setAttribute('fill', 'none');
                check.setAttribute('stroke', 'currentColor');
                check.setAttribute('stroke-width', '2');
                check.setAttribute('stroke-linecap', 'round');
                check.setAttribute('stroke-linejoin', 'round');
                const path = document.createElementNS('http://www.w3.org/2000/svg', 'path');
                path.setAttribute('d', 'm5 12 5 5 9-10');
                check.appendChild(path);

                option.append(label, check);
                option.addEventListener('click', function () {
                    closeLlmMenu();
                    switchLlm(provider.name, model);
                });
                group.appendChild(option);
            });

            el.llmMenu.appendChild(group);
        });
    }

    async function loadLlmConfig() {
        el.llmCurrent.disabled = true;
        try {
            const res = await fetch('/api/v1/llm-config');
            const result = await res.json();
            if (!res.ok || result.code !== 200) {
                throw new Error(result.message || ('HTTP ' + res.status));
            }

            const config = result.data || {};
            const modelsByProvider = {};
            await Promise.all((config.providers || []).map(async function (provider) {
                modelsByProvider[provider.name] = await fetchLlmModels(provider.name);
            }));

            renderLlmUi(config, modelsByProvider);
        } catch (e) {
            el.llmCurrentText.textContent = '模型切换不可用';
            setLlmStatus(e.message, true);
        } finally {
            el.llmCurrent.disabled = false;
        }
    }

    async function refreshLlmStatus() {
        try {
            const res = await fetch('/api/v1/llm-config');
            const result = await res.json();
            if (!res.ok || result.code !== 200) return;
            renderLlmUi(result.data || {}, llmModelsByProvider);
        } catch (e) {
            // 健康状态刷新失败不打扰用户
        }
    }

    async function switchLlm(provider, model) {
        el.llmCurrent.disabled = true;
        el.llmDot.classList.add('busy');
        setLlmStatus('');
        try {
            const res = await fetch('/api/v1/llm-config', {
                method: 'PUT',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ provider: provider, model: model }),
            });
            const result = await res.json();
            if (!res.ok || result.code !== 200) {
                throw new Error(result.message || ('HTTP ' + res.status));
            }
            renderLlmUi(result.data || {}, llmModelsByProvider);
        } catch (e) {
            setLlmStatus('切换失败：' + e.message, true);
            await refreshLlmStatus();
        } finally {
            el.llmCurrent.disabled = false;
            el.llmDot.classList.remove('busy');
        }
    }

    /* ============================================================
       知识库管理
       ============================================================ */
    const KB_STATUS = {
        UPLOADED:   { text: '待处理', cls: 'badge-uploaded' },
        PROCESSING: { text: '索引中', cls: 'badge-processing' },
        READY:      { text: '已就绪', cls: 'badge-ready' },
        FAILED:     { text: '失败',   cls: 'badge-failed' },
    };

    function isKbPending(doc) {
        return doc.status === 'UPLOADED' || doc.status === 'PROCESSING';
    }

    function setKbStatus(text, isError) {
        el.kbStatus.textContent = text;
        el.kbStatus.classList.toggle('is-error', !!isError);
    }

    function formatKbDate(value) {
        return value ? String(value).replace('T', ' ').slice(0, 16) : '';
    }

    function stopKbPoll() {
        if (kbPollTimer) {
            clearTimeout(kbPollTimer);
            kbPollTimer = null;
        }
    }

    function scheduleKbPoll() {
        if (kbPollTimer || el.knowledgeModal.hidden) return;
        kbPollTimer = setTimeout(function () {
            kbPollTimer = null;
            if (!el.knowledgeModal.hidden) loadKnowledge();
        }, 2000);
    }

    async function openKnowledgePanel() {
        el.knowledgeModal.hidden = false;
        el.kbStatus.classList.remove('is-error');
        hideKbForm();
        setKbStatus('正在加载…');
        await reloadKnowledgePanel();
    }

    function closeKnowledgePanel() {
        el.knowledgeModal.hidden = true;
        hideKbForm();
        closeKnowledgePreview();
        stopKbPoll();
        el.input.focus();
    }

    async function reloadKnowledgePanel() {
        await loadKnowledgeBases();
        await loadKnowledge();
    }

    async function knowledgeApi(url, options) {
        const res = await fetch(url, options);
        let result = null;
        try {
            result = await res.json();
        } catch (e) {
            // ignore
        }
        if (!res.ok || !result || result.code !== 200) {
            throw new Error((result && result.message) || ('HTTP ' + res.status));
        }
        return result.data;
    }

    async function loadKnowledgeBases() {
        try {
            const data = await knowledgeApi('/api/v1/knowledge-bases');
            knowledgeBases = Array.isArray(data) ? data : [];
            if (!knowledgeBases.some(function (kb) { return kb.id === selectedKbId; })) {
                const defaultBase = knowledgeBases.find(function (kb) {
                    return kb.name === '默认知识库';
                });
                selectedKbId = defaultBase
                    ? defaultBase.id
                    : (knowledgeBases[0] ? knowledgeBases[0].id : null);
            }
            renderKnowledgeBases();
        } catch (e) {
            knowledgeBases = [];
            renderKnowledgeBases();
            setKbStatus('知识库列表加载失败：' + e.message, true);
        }
    }

    function renderKnowledgeBases() {
        el.kbTabs.innerHTML = '';
        if (knowledgeBases.length === 0) {
            const empty = document.createElement('div');
            empty.className = 'kb-tabs-empty';
            empty.textContent = '还没有知识库，点击右上角“新建知识库”创建一个。';
            el.kbTabs.appendChild(empty);
        } else {
            knowledgeBases.forEach(function (kb) {
                const tab = document.createElement('button');
                tab.type = 'button';
                tab.className = 'kb-tab'
                    + (kb.id === selectedKbId ? ' active' : '')
                    + (kb.status === 1 ? '' : ' is-disabled');
                tab.title = kb.description || kb.name;
                const dot = document.createElement('i');
                dot.className = 'kb-tab-dot';
                const name = document.createElement('span');
                name.className = 'kb-tab-name';
                name.textContent = kb.name;
                const count = document.createElement('span');
                count.className = 'kb-tab-count';
                count.textContent = (kb.documentCount || 0) + ' 篇';
                tab.append(dot, name, count);
                tab.addEventListener('click', function () {
                    if (selectedKbId === kb.id) return;
                    selectedKbId = kb.id;
                    hideKbForm();
                    renderKnowledgeBases();
                    loadKnowledge();
                });
                el.kbTabs.appendChild(tab);
            });
        }
        renderKbCurrent();
    }

    function renderKbCurrent() {
        el.kbCurrent.innerHTML = '';
        const kb = knowledgeBases.find(function (item) { return item.id === selectedKbId; });
        if (!kb) {
            el.kbCurrent.hidden = true;
            return;
        }
        el.kbCurrent.hidden = false;

        const info = document.createElement('div');
        info.className = 'kb-current-info';
        const nameRow = document.createElement('div');
        nameRow.className = 'kb-current-name';
        const name = document.createElement('span');
        name.textContent = kb.name;
        const status = document.createElement('span');
        status.className = 'kb-current-status' + (kb.status === 1 ? '' : ' is-disabled');
        status.textContent = kb.status === 1 ? '检索中' : '已停用';
        nameRow.append(name, status);
        const desc = document.createElement('div');
        desc.className = 'kb-current-desc';
        desc.textContent = kb.description || '暂无说明';
        desc.title = kb.description || '';
        info.append(nameRow, desc);

        const actions = document.createElement('div');
        actions.className = 'kb-current-actions';

        const edit = document.createElement('button');
        edit.type = 'button';
        edit.className = 'kp-action';
        edit.textContent = '编辑';
        edit.addEventListener('click', function () {
            showKbForm(kb);
        });

        const toggle = document.createElement('button');
        toggle.type = 'button';
        toggle.className = 'kp-action';
        toggle.textContent = kb.status === 1 ? '停用' : '启用';
        toggle.addEventListener('click', function () {
            toggleKnowledgeBase(kb, toggle);
        });

        const del = document.createElement('button');
        del.type = 'button';
        del.className = 'kp-action danger';
        del.textContent = '删除';
        del.addEventListener('click', function () {
            deleteKnowledgeBase(kb, del);
        });

        actions.append(edit, toggle, del);
        el.kbCurrent.append(info, actions);
    }

    function showKbForm(kb) {
        editingKbId = kb ? kb.id : null;
        el.kbNameInput.value = kb ? (kb.name || '') : '';
        el.kbDescInput.value = kb ? (kb.description || '') : '';
        el.kbForm.hidden = false;
        el.kbNameInput.focus();
    }

    function hideKbForm() {
        editingKbId = null;
        el.kbForm.hidden = true;
        el.kbNameInput.value = '';
        el.kbDescInput.value = '';
    }

    async function saveKnowledgeBase(event) {
        if (event) event.preventDefault();
        const name = el.kbNameInput.value.trim();
        if (!name) {
            setKbStatus('请填写知识库名称', true);
            el.kbNameInput.focus();
            return;
        }
        const payload = {
            name: name,
            description: el.kbDescInput.value.trim()
        };
        const editing = editingKbId != null;
        try {
            const data = await knowledgeApi(
                editing ? '/api/v1/knowledge-bases/' + editingKbId : '/api/v1/knowledge-bases',
                {
                    method: editing ? 'PUT' : 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify(payload)
                });
            hideKbForm();
            if (!editing && data && data.id != null) {
                selectedKbId = data.id;
            }
            await reloadKnowledgePanel();
            setKbStatus(editing ? '知识库已保存' : '知识库已创建，可以上传文档了');
        } catch (e) {
            setKbStatus((editing ? '保存失败：' : '创建失败：') + e.message, true);
        }
    }

    async function toggleKnowledgeBase(kb, btn) {
        if (btn.disabled) return;
        const nextStatus = kb.status === 1 ? 0 : 1;
        btn.disabled = true;
        btn.textContent = '处理中…';
        try {
            await knowledgeApi('/api/v1/knowledge-bases/' + kb.id, {
                method: 'PUT',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ status: nextStatus })
            });
            await loadKnowledgeBases();
            setKbStatus(nextStatus === 1
                ? '已启用“' + kb.name + '”，现在会参与检索'
                : '已停用“' + kb.name + '”，不会再被检索到');
        } catch (e) {
            btn.disabled = false;
            btn.textContent = kb.status === 1 ? '停用' : '启用';
            setKbStatus('操作失败：' + e.message, true);
        }
    }

    async function deleteKnowledgeBase(kb, btn) {
        if (btn.disabled) return;
        if (!window.confirm('确定删除知识库“' + kb.name + '”吗？只有空知识库可以删除。')) return;
        btn.disabled = true;
        btn.textContent = '删除中…';
        try {
            await knowledgeApi('/api/v1/knowledge-bases/' + kb.id, { method: 'DELETE' });
            if (selectedKbId === kb.id) {
                selectedKbId = null;
            }
            await reloadKnowledgePanel();
            setKbStatus('知识库已删除');
        } catch (e) {
            btn.disabled = false;
            btn.textContent = '删除';
            setKbStatus('删除失败：' + e.message, true);
        }
    }

    function closeKnowledgePreview() {
        if (el.knowledgePreviewModal) {
            el.knowledgePreviewModal.hidden = true;
        }
    }

    async function openKnowledgePreview(id) {
        el.knowledgePreviewModal.hidden = false;
        el.knowledgePreviewTitle.textContent = '加载中…';
        el.knowledgePreviewMeta.textContent = '';
        el.knowledgePreviewBody.innerHTML = '';
        try {
            const res = await fetch('/api/v1/knowledge-documents/' + id + '/chunks');
            const result = await res.json();
            if (!res.ok || result.code !== 200) {
                throw new Error(result.message || ('HTTP ' + res.status));
            }
            renderKnowledgePreview(result.data || {});
        } catch (e) {
            el.knowledgePreviewTitle.textContent = '文档预览';
            el.knowledgePreviewMeta.textContent = '';
            const empty = document.createElement('div');
            empty.className = 'kp-preview-empty';
            empty.textContent = '加载预览失败：' + e.message;
            el.knowledgePreviewBody.appendChild(empty);
        }
    }

    function renderKnowledgePreview(doc) {
        el.knowledgePreviewTitle.textContent = doc.title || doc.fileName || ('文档 #' + doc.id);
        const metaParts = [];
        if (doc.fileName) metaParts.push(doc.fileName);
        const status = KB_STATUS[doc.status];
        if (status) metaParts.push(status.text);
        if (doc.chunkCount != null) metaParts.push((doc.chunkCount || 0) + ' 个片段');
        if (doc.createdAt) metaParts.push(formatKbDate(doc.createdAt));
        el.knowledgePreviewMeta.textContent = metaParts.join(' · ');
        el.knowledgePreviewBody.innerHTML = '';

        const chunks = doc.chunks || [];
        if (!chunks.length) {
            const empty = document.createElement('div');
            empty.className = 'kp-preview-empty';
            if (doc.status === 'UPLOADED' || doc.status === 'PROCESSING') {
                empty.textContent = '文档还在索引中，完成后即可预览切块内容。';
            } else if (doc.status === 'FAILED') {
                empty.textContent = '文档索引失败，暂无切块内容。' + (doc.errorMessage ? ' ' + doc.errorMessage : '');
            } else {
                empty.textContent = '文档暂无可预览的切块内容。';
            }
            el.knowledgePreviewBody.appendChild(empty);
            return;
        }

        chunks.forEach(function (chunk) {
            const card = document.createElement('div');
            card.className = 'kp-chunk';

            const head = document.createElement('div');
            head.className = 'kp-chunk-head';
            const index = document.createElement('strong');
            index.textContent = '片段 ' + ((chunk.chunkIndex != null ? chunk.chunkIndex : 0) + 1);
            head.appendChild(index);
            const parts = [];
            if (chunk.charCount != null) parts.push(chunk.charCount + ' 字');
            if (chunk.pageNo != null) parts.push('第 ' + chunk.pageNo + ' 页');
            if (chunk.section) parts.push(chunk.section);
            parts.forEach(function (part) {
                const span = document.createElement('span');
                span.textContent = part;
                head.appendChild(span);
            });

            const content = document.createElement('pre');
            content.className = 'kp-chunk-content';
            content.textContent = chunk.content || '';

            card.append(head, content);
            el.knowledgePreviewBody.appendChild(card);
        });
    }

    async function loadKnowledge() {
        try {
            const url = selectedKbId == null
                ? '/api/v1/knowledge-documents'
                : '/api/v1/knowledge-documents?knowledgeBaseId=' + encodeURIComponent(selectedKbId);
            const res = await fetch(url);
            if (!res.ok) throw new Error('HTTP ' + res.status);
            const result = await res.json();
            if (result.code !== 200) throw new Error(result.message || '加载失败');

            const docs = result.data || [];
            renderKnowledge(docs);

            const pending = docs.filter(isKbPending).length;
            const failed  = docs.filter(function (d) { return d.status === 'FAILED'; }).length;
            const current = knowledgeBases.find(function (kb) { return kb.id === selectedKbId; });
            const prefix = current ? '“' + current.name + '”共 ' : '共 ';

            if (pending > 0) {
                setKbStatus(prefix + docs.length + ' 个文档，' + pending + ' 个处理中，页面会自动刷新…');
            } else if (failed > 0) {
                setKbStatus(prefix + docs.length + ' 个文档，' + failed + ' 个索引失败');
            } else {
                setKbStatus(prefix + docs.length + ' 个文档');
            }

            if (pending > 0) scheduleKbPoll();
            else stopKbPoll();
        } catch (e) {
            setKbStatus('加载失败：' + e.message, true);
        }
    }

    function renderKnowledge(docs) {
        el.kbList.innerHTML = '';

        if (docs.length === 0) {
            const empty = document.createElement('div');
            empty.className = 'kp-empty';
            const current = knowledgeBases.find(function (kb) { return kb.id === selectedKbId; });
            empty.textContent = (current ? '“' + current.name + '”' : '知识库')
                + '还是空的。上传一份酒店规则、活动说明或常见问题，然后在对话里直接提问。';
            el.kbList.appendChild(empty);
            return;
        }

        docs.forEach(function (doc) {
            const item = document.createElement('div');
            item.className = 'kp-item';

            const info = document.createElement('div');
            info.className = 'kp-item-info';

            const title = document.createElement('div');
            title.className = 'kp-item-title clickable';
            title.textContent = doc.title || doc.fileName || ('文档 #' + doc.id);
            title.title = '点击预览文档内容';
            title.addEventListener('click', function () {
                openKnowledgePreview(doc.id);
            });

            const meta = document.createElement('div');
            meta.className = 'kp-item-meta';
            const parts = [];
            if (doc.fileName) parts.push(doc.fileName);
            parts.push((doc.chunkCount || 0) + ' 个片段');
            if (doc.createdAt) parts.push(formatKbDate(doc.createdAt));
            parts.forEach(function (part) {
                const span = document.createElement('span');
                span.textContent = part;
                meta.appendChild(span);
            });

            info.append(title, meta);

            if (doc.status === 'FAILED' && doc.errorMessage) {
                const err = document.createElement('div');
                err.className = 'kp-item-error';
                err.textContent = doc.errorMessage;
                info.appendChild(err);
            }

            const status = KB_STATUS[doc.status] || { text: doc.status, cls: 'badge-uploaded' };
            const badge = document.createElement('span');
            badge.className = 'kp-badge ' + status.cls;
            badge.textContent = status.text;

            const actions = document.createElement('div');
            actions.className = 'kp-actions';

            const preview = document.createElement('button');
            preview.className = 'kp-action';
            preview.textContent = '预览';
            preview.addEventListener('click', function () {
                openKnowledgePreview(doc.id);
            });

            const reindex = document.createElement('button');
            reindex.className = 'kp-action';
            reindex.textContent = '重建';
            reindex.disabled = isKbPending(doc);
            reindex.addEventListener('click', function () {
                reindexKnowledge(doc.id, reindex);
            });

            const del = document.createElement('button');
            del.className = 'kp-action danger';
            del.textContent = '删除';
            del.addEventListener('click', function () {
                deleteKnowledge(doc.id, del);
            });

            actions.append(preview, reindex, del);
            item.append(info, badge, actions);
            el.kbList.appendChild(item);
        });
    }

    async function uploadKnowledge() {
        const file = el.kbFile.files && el.kbFile.files[0];
        if (!file) {
            setKbStatus('请先选择要上传的文件', true);
            return;
        }
        if (kbUploading) return;

        kbUploading = true;
        el.kbUpload.disabled = true;
        el.kbUpload.textContent = '上传中…';
        el.kbFileClear.disabled = true;
        setKbStatus('正在上传并写入任务队列…');

        try {
            const form = new FormData();
            form.append('file', file);
            const title = el.kbTitle.value.trim();
            if (title) form.append('title', title);
            if (selectedKbId != null) {
                form.append('knowledgeBaseId', String(selectedKbId));
            }

            const res = await fetch('/api/v1/knowledge-documents', { method: 'POST', body: form });
            const result = await res.json();
            if (!res.ok || result.code !== 200) {
                throw new Error(result.message || ('HTTP ' + res.status));
            }

            const data = result.data || {};
            const message = data.status === 'READY'
                ? '这个文件已经在知识库里了，直接复用已有文档'
                : '上传成功，已进入索引队列';

            el.kbFile.value = '';
            el.kbFileName.textContent = '选择文件';
            el.kbFileClear.hidden = true;
            el.kbTitle.value = '';

            await reloadKnowledgePanel();
            setKbStatus(message);
            scheduleKbPoll();
        } catch (e) {
            setKbStatus('上传失败：' + e.message, true);
        } finally {
            kbUploading = false;
            el.kbUpload.disabled = false;
            el.kbUpload.textContent = '上传并索引';
            el.kbFileClear.disabled = false;
        }
    }

    async function reindexKnowledge(id, btn) {
        if (btn.disabled) return;
        btn.disabled = true;
        btn.textContent = '提交中…';
        try {
            const res = await fetch('/api/v1/knowledge-documents/' + id + '/index-tasks', { method: 'POST' });
            const result = await res.json();
            if (!res.ok || result.code !== 200) {
                throw new Error(result.message || ('HTTP ' + res.status));
            }
            await reloadKnowledgePanel();
            setKbStatus('已提交重建，正在排队…');
            scheduleKbPoll();
        } catch (e) {
            setKbStatus('重建失败：' + e.message, true);
            btn.disabled = false;
            btn.textContent = '重建';
        }
    }

    async function deleteKnowledge(id, btn) {
        if (btn.disabled) return;
        if (!window.confirm('确定删除这个文档吗？相关的切片、向量和文件都会被清理。')) return;

        btn.disabled = true;
        btn.textContent = '删除中…';
        try {
            const res = await fetch('/api/v1/knowledge-documents/' + id, { method: 'DELETE' });
            const result = await res.json();
            if (!res.ok || result.code !== 200) {
                throw new Error(result.message || ('HTTP ' + res.status));
            }
            await reloadKnowledgePanel();
            setKbStatus('已删除，后台正在清理向量和文件');
        } catch (e) {
            setKbStatus('删除失败：' + e.message, true);
            btn.disabled = false;
            btn.textContent = '删除';
        }
    }

    /* ============================================================
       事件绑定
       ============================================================ */
    el.send.addEventListener('click', function () {
        if (chatting) {
            abortCtrl && abortCtrl.abort();
            return;
        }
        send(el.input.value);
    });

    el.input.addEventListener('input', function () {
        autoResize();
        updateSendButton();
    });

    el.input.addEventListener('keydown', function (e) {
        if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) {
            e.preventDefault();
            if (!chatting) send(el.input.value);
        }
    });

    el.newChat.addEventListener('click', startNewChat);
    el.syncDevices.addEventListener('click', syncDevices);

    el.llmCurrent.addEventListener('click', function (e) {
        e.stopPropagation();
        el.llmMenu.hidden = !el.llmMenu.hidden;
    });

    document.addEventListener('click', function (e) {
        if (!el.llmSwitch.contains(e.target)) closeLlmMenu();
        if (historyMenu && !historyMenu.contains(e.target)) closeHistoryMenu();
    });

    window.addEventListener('scroll', closeHistoryMenu, true);
    window.addEventListener('resize', closeHistoryMenu);

    el.renameCancel.addEventListener('click', closeRenameModal);
    el.renameConfirm.addEventListener('click', confirmRename);
    el.renameModal.addEventListener('click', function (e) {
        if (e.target === el.renameModal) closeRenameModal();
    });
    el.renameInput.addEventListener('keydown', function (e) {
        if (e.key === 'Enter' && !e.isComposing) {
            e.preventDefault();
            confirmRename();
        } else if (e.key === 'Escape') {
            e.preventDefault();
            closeRenameModal();
        }
    });

    /* 知识库弹层 */
    el.openKnowledge.addEventListener('click', openKnowledgePanel);
    el.closeKnowledge.addEventListener('click', closeKnowledgePanel);
    el.closeKnowledgePreview.addEventListener('click', closeKnowledgePreview);
    el.kbRefresh.addEventListener('click', reloadKnowledgePanel);
    el.kbUpload.addEventListener('click', uploadKnowledge);
    el.kbNew.addEventListener('click', function () {
        showKbForm(null);
    });
    el.kbForm.addEventListener('submit', saveKnowledgeBase);
    el.kbCancel.addEventListener('click', hideKbForm);

    el.kbFile.addEventListener('change', function () {
        const file = el.kbFile.files && el.kbFile.files[0];
        el.kbFileName.textContent = file ? file.name : '选择文件';
        el.kbFileClear.hidden = !file;
    });

    el.kbFileClear.addEventListener('click', function () {
        if (kbUploading) return;
        el.kbFile.value = '';
        el.kbFileName.textContent = '选择文件';
        el.kbFileClear.hidden = true;
    });

    el.kbTitle.addEventListener('keydown', function (e) {
        if (e.key === 'Enter' && !e.isComposing) {
            e.preventDefault();
            uploadKnowledge();
        }
    });

    el.knowledgeModal.addEventListener('click', function (e) {
        if (e.target === el.knowledgeModal) closeKnowledgePanel();
    });

    el.knowledgePreviewModal.addEventListener('click', function (e) {
        if (e.target === el.knowledgePreviewModal) closeKnowledgePreview();
    });

    document.addEventListener('keydown', function (e) {
        if (e.key !== 'Escape') return;
        closeLlmMenu();
        closeHistoryMenu();
        if (!el.renameModal.hidden) closeRenameModal();
        if (!el.knowledgePreviewModal.hidden) closeKnowledgePreview();
        if (!el.knowledgeModal.hidden) closeKnowledgePanel();
    });

    async function syncDevices() {
        if (el.syncDevices.disabled) return;

        el.syncDevices.disabled = true;
        el.syncStatus.textContent = '正在同步设备…';
        try {
            const res = await fetch('/api/v1/device-sync-jobs', { method: 'POST' });
            if (!res.ok) throw new Error('HTTP ' + res.status);

            const result = await res.json();
            if (result.code !== 200) throw new Error(result.message || '同步失败');

            const data = result.data || {};
            if (data.skipped) {
                el.syncStatus.textContent = '已有同步任务正在运行，请稍后再试';
            } else {
                el.syncStatus.textContent = '同步完成：新增 ' + data.added
                    + '，更新 ' + data.updated
                    + '，删除 ' + data.unavailable;
            }
        } catch (e) {
            el.syncStatus.textContent = '同步失败：' + e.message;
        } finally {
            el.syncDevices.disabled = false;
        }
    }

    document.querySelectorAll('.suggestion').forEach(function (btn) {
        btn.addEventListener('click', function () {
            if (chatting) return;
            send(btn.textContent);
        });
    });

    /* ============================================================
       启动
       ============================================================ */
    autoResize();
    updateSendButton();
    renderHistory();
    loadSessions();
    loadLlmConfig();
    setInterval(refreshLlmStatus, 10000);
    initMarkdown();
    el.input.focus();

    if (window.location.hash === '#knowledge') {
        openKnowledgePanel();
    }

})();
