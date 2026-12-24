(function () {
    'use strict';

    const TOKEN_KEY = 'staffToken';
    const STAFF_KEY = 'staffInfo';

    const el = {
        username: document.getElementById('username'),
        password: document.getElementById('password'),
        loginBtn: document.getElementById('loginBtn'),
        loginError: document.getElementById('loginError'),
    };

    function nextPage() {
        const next = new URLSearchParams(window.location.search).get('next');
        return next === 'cleaner.html' ? 'cleaner.html' : 'floorplan.html';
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
            const res = await fetch('/api/v1/auth/sessions', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ username: username, password: password }),
            });
            const result = await res.json();
            if (!res.ok || !result || result.code !== 200) {
                throw new Error((result && result.message) || ('HTTP ' + res.status));
            }
            localStorage.setItem(TOKEN_KEY, result.data.token);
            localStorage.setItem(STAFF_KEY, JSON.stringify(result.data.staff));
            window.location.replace(nextPage());
        } catch (e) {
            el.loginError.textContent = e.message;
        } finally {
            el.loginBtn.disabled = false;
        }
    }

    async function redirectIfLoggedIn() {
        const token = localStorage.getItem(TOKEN_KEY);
        if (!token) {
            return;
        }
        try {
            const res = await fetch('/api/v1/auth/sessions/current', {
                headers: { 'Authorization': 'Bearer ' + token },
            });
            const result = await res.json();
            if (res.ok && result && result.code === 200) {
                localStorage.setItem(STAFF_KEY, JSON.stringify(result.data));
                window.location.replace(nextPage());
                return;
            }
        } catch (e) {
            // fall through to login
        }
        localStorage.removeItem(TOKEN_KEY);
        localStorage.removeItem(STAFF_KEY);
    }

    el.loginBtn.addEventListener('click', login);
    el.password.addEventListener('keydown', function (e) {
        if (e.key === 'Enter' && !e.isComposing) {
            login();
        }
    });

    redirectIfLoggedIn();
})();
