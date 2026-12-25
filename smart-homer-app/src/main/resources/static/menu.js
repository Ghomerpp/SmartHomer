(function () {
    'use strict';

    const el = {
        title: document.getElementById('menuTitle'),
        desc: document.getElementById('menuDesc'),
        switchBox: document.getElementById('menuSwitch'),
        search: document.getElementById('menuSearch'),
        categoryNav: document.getElementById('categoryNav'),
        body: document.getElementById('menuBody'),
        state: document.getElementById('menuState'),
    };

    let detail = null;
    let menuList = [];
    let keyword = '';

    const params = new URLSearchParams(window.location.search);
    const menuIdParam = params.get('menuId');
    const hotelId = params.get('hotelId') || '1';

    async function fetchJson(url) {
        const res = await fetch(url);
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

    async function init() {
        try {
            if (menuIdParam) {
                detail = await fetchJson('/api/v1/menus/' + encodeURIComponent(menuIdParam));
                renderDetail();
                return;
            }
            menuList = await fetchJson('/api/v1/menus?hotelId=' + encodeURIComponent(hotelId)) || [];
            if (!menuList.length) {
                el.title.textContent = '暂无菜单';
                el.desc.textContent = '酒店还没有上架电子菜单，请稍后再来。';
                el.state.textContent = '暂无菜单内容';
                return;
            }
            const jsDay = new Date().getDay();
            const todayWeekday = jsDay === 0 ? 7 : jsDay;
            const initialMenu = menuList.find(function (menu) {
                return menu.weekday === todayWeekday;
            }) || menuList[0];
            renderSwitch(initialMenu.id);
            detail = await fetchJson('/api/v1/menus/' + encodeURIComponent(initialMenu.id));
            renderDetail();
        } catch (e) {
            el.title.textContent = '菜单加载失败';
            el.desc.textContent = '';
            el.state.textContent = e.message || '请稍后再试';
        }
    }

    function renderSwitch(activeMenuId) {
        if (menuList.length <= 1) {
            el.switchBox.hidden = true;
            return;
        }
        el.switchBox.hidden = false;
        el.switchBox.innerHTML = '';
        menuList.forEach(function (menu) {
            const btn = document.createElement('button');
            btn.type = 'button';
            btn.textContent = menu.name;
            btn.className = menu.id === activeMenuId ? 'active' : '';
            btn.addEventListener('click', async function () {
                el.state.textContent = '正在加载菜单…';
                try {
                    detail = await fetchJson('/api/v1/menus/' + encodeURIComponent(menu.id));
                    el.switchBox.querySelectorAll('button').forEach(function (b) {
                        b.classList.remove('active');
                    });
                    btn.classList.add('active');
                    renderDetail();
                } catch (e) {
                    el.state.textContent = e.message;
                }
            });
            el.switchBox.appendChild(btn);
        });
    }

    function renderDetail() {
        if (!detail || !detail.menu) {
            el.state.textContent = '菜单不存在';
            return;
        }
        const menu = detail.menu;
        document.title = menu.name + ' · 电子菜单';
        el.title.textContent = menu.name || '电子菜单';
        el.desc.textContent = menu.description || '';
        el.desc.hidden = !menu.description;
        renderCategoryNav();
        renderSections();
    }

    function visibleCategories() {
        if (!detail || !detail.categories) return [];
        return detail.categories.filter(function (category) {
            return category.items && category.items.length > 0;
        });
    }

    function renderCategoryNav() {
        const cats = visibleCategories().filter(function (category) {
            return category.items.some(matchesKeyword);
        });
        el.categoryNav.innerHTML = '';
        cats.forEach(function (category, index) {
            const btn = document.createElement('button');
            btn.type = 'button';
            btn.className = 'menu-cat-link' + (index === 0 ? ' active' : '');
            btn.textContent = category.name;
            btn.addEventListener('click', function () {
                const target = document.getElementById(sectionId(category));
                if (target) {
                    target.scrollIntoView({ behavior: 'smooth', block: 'start' });
                }
                el.categoryNav.querySelectorAll('.menu-cat-link').forEach(function (b) {
                    b.classList.remove('active');
                });
                btn.classList.add('active');
            });
            el.categoryNav.appendChild(btn);
        });
    }

    function matchesKeyword(item) {
        if (!keyword) return true;
        const haystack = ((item.name || '') + ' ' + (item.tags || '') + ' ' + (item.description || ''))
            .toLowerCase();
        return haystack.indexOf(keyword) >= 0;
    }

    function sectionId(category) {
        return 'menu-section-' + (category.id == null ? 'other' : category.id);
    }

    function renderSections() {
        el.body.innerHTML = '';
        const cats = visibleCategories();
        let total = 0;
        cats.forEach(function (category) {
            if (!category.items.some(matchesKeyword)) {
                return;
            }
            const section = document.createElement('section');
            section.className = 'menu-section';
            section.id = sectionId(category);

            const head = document.createElement('div');
            head.className = 'menu-section-head';
            const h2 = document.createElement('h2');
            h2.textContent = category.name;
            const count = document.createElement('span');
            count.className = 'menu-section-count';
            const matched = category.items.filter(matchesKeyword);
            count.textContent = matched.length + ' 道';
            head.append(h2, count);

            const grid = document.createElement('div');
            grid.className = 'menu-grid';
            matched.forEach(function (item) {
                total++;
                grid.appendChild(renderDishCard(item));
            });
            section.append(head, grid);
            el.body.appendChild(section);
        });

        if (total === 0) {
            el.body.innerHTML = '';
            el.state = document.createElement('div');
            el.state.className = 'menu-state';
            el.state.textContent = keyword ? '没有找到相关菜品' : '菜单暂无可展示的菜品';
            el.body.appendChild(el.state);
        }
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

    function renderDishCard(item) {
        const card = document.createElement('article');
        card.className = 'dish-card' + (item.status === 2 ? ' sold-out' : '');

        const imageBox = document.createElement('div');
        imageBox.className = 'dish-image';
        if (item.imageUrl) {
            const img = document.createElement('img');
            img.src = item.imageUrl;
            img.alt = item.name || '';
            img.loading = 'lazy';
            imageBox.appendChild(img);
        } else {
            const placeholder = document.createElement('div');
            placeholder.className = 'dish-image-placeholder';
            placeholder.textContent = '🍽';
            imageBox.appendChild(placeholder);
        }
        if (item.status === 2) {
            const mask = document.createElement('div');
            mask.className = 'dish-soldout-mask';
            mask.textContent = '今日售罄';
            imageBox.appendChild(mask);
        }

        const info = document.createElement('div');
        info.className = 'dish-info';
        const name = document.createElement('div');
        name.className = 'dish-name';
        name.textContent = item.name || '-';
        info.appendChild(name);

        if (item.tags) {
            const tags = document.createElement('div');
            tags.className = 'dish-tags';
            item.tags.split(/[,，]/).filter(function (t) { return t.trim(); })
                .slice(0, 4)
                .forEach(function (tag) {
                    const span = document.createElement('span');
                    span.className = 'dish-tag';
                    const cleanTag = tag.trim();
                    span.textContent = cleanTag;
                    applyTagColor(span, cleanTag);
                    tags.appendChild(span);
                });
            info.appendChild(tags);
        }

        const bottom = document.createElement('div');
        bottom.className = 'dish-bottom';
        const price = document.createElement('div');
        price.className = 'dish-price';
        price.textContent = '¥' + Number(item.price || 0).toFixed(2);
        const unit = document.createElement('small');
        unit.textContent = item.unit ? ' / ' + item.unit : '';
        price.appendChild(unit);
        bottom.appendChild(price);

        if (item.mealPeriods) {
            const meal = document.createElement('span');
            meal.className = 'dish-meal';
            meal.textContent = item.mealPeriods;
            bottom.appendChild(meal);
        }
        info.appendChild(bottom);

        card.append(imageBox, info);
        return card;
    }

    el.search.addEventListener('input', function () {
        keyword = el.search.value.trim().toLowerCase();
        renderCategoryNav();
        renderSections();
    });

    init();
})();
