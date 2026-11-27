'use strict';

/**
 * @fileoverview Staff layout module for the iUEP admin and faculty portals.
 * Injects the portal header and sidebar; <body data-portal="faculty"> selects the faculty portal.
 * Reuses the shared theme system from utils.js.
 */

/* ----------------------------------------------
 *  Admin Navigation Configuration
 * ---------------------------------------------- */

const ADMIN_NAV_ITEMS = [
    {
        id: 'admin-queue',
        label: 'Application Queue',
        href: 'admin-id.html',
        icon: 'M160-160q-33 0-56.5-23.5T80-240v-480q0-33 23.5-56.5T160-800h640q33 0 56.5 23.5T880-720v480q0 33-23.5 56.5T800-160H160Zm0-80h640v-480H160v480Zm0 0v-480 480Zm120-40h400v-20q0-42-42.5-71T520-400q-75 0-117.5 29T360-300v20Zm200-160q33 0 56.5-23.5T640-520q0-33-23.5-56.5T560-600q-33 0-56.5 23.5T480-520q0 33 23.5 56.5T560-440Z',
    },
    {
        id: 'admin-history',
        label: 'Claimed History',
        href: 'admin-history.html',
        icon: 'M480-120q-75 0-140.5-28.5t-114-77q-48.5-48.5-77-114T120-480q0-75 28.5-140.5t77-114q48.5-48.5 114-77T480-840q82 0 155.5 35T760-706v-94h80v240H600v-80h110q-41-56-101-88t-129-32q-117 0-198.5 81.5T200-480q0 117 81.5 198.5T480-200q105 0 183.5-68T756-440h82q-15 137-117.5 228.5T480-120Zm112-192L440-464v-216h80v184l128 128-56 56Z',
    },
    {
        id: 'admin-credentials',
        label: 'Account Settings',
        href: 'admin-credentials.html',
        icon: 'M480-480q-66 0-113-47t-47-113q0-66 47-113t113-47q66 0 113 47t47 113q0 66-47 113t-113 47ZM160-160v-112q0-34 17.5-62.5T224-378q62-31 126-46.5T480-440q66 0 130 15.5T736-378q29 15 46.5 43.5T800-272v112H160Zm80-80h480v-32q0-11-5.5-20T700-306q-54-27-109-40.5T480-360q-56 0-111 13.5T260-306q-9 5-14.5 14t-5.5 20v32Zm240-320q33 0 56.5-23.5T560-640q0-33-23.5-56.5T480-720q-33 0-56.5 23.5T400-640q0 33 23.5 56.5T480-560Zm0-80Zm0 400Z',
    },
];

const ACCOUNT_ICON = ADMIN_NAV_ITEMS[ADMIN_NAV_ITEMS.length - 1].icon;

const FACULTY_NAV_ITEMS = [
    { id: 'faculty-students', label: 'Students', href: 'faculty-students.html', icon: 'M40-160v-112q0-34 17.5-62.5T104-378q62-31 126-46.5T360-440q66 0 130 15.5T616-378q29 15 46.5 43.5T680-272v112H40Zm720 0v-120q0-44-24.5-84.5T666-434q51 6 96 20.5t84 35.5q36 20 55 44.5t19 53.5v120H760ZM360-480q-66 0-113-47t-47-113q0-66 47-113t113-47q66 0 113 47t47 113q0 66-47 113t-113 47Zm400-160q0 66-47 113t-113 47q-11 0-28-2.5t-28-5.5q27-32 41.5-71t14.5-81q0-42-14.5-81T544-792q14-5 28-6.5t28-1.5q66 0 113 47t47 113ZM120-240h480v-32q0-11-5.5-20T580-306q-54-27-109-40.5T360-360q-56 0-111 13.5T140-306q-9 5-14.5 14t-5.5 20v32Zm240-320q33 0 56.5-23.5T440-640q0-33-23.5-56.5T360-720q-33 0-56.5 23.5T280-640q0 33 23.5 56.5T360-560Zm0 320Zm0-400Z' },
    { id: 'faculty-import', label: 'Import Students', href: 'faculty-import.html', icon: 'M440-320v-326L336-542l-56-58 200-200 200 200-56 58-104-104v326h-80ZM240-160q-33 0-56.5-23.5T160-240v-120h80v120h480v-120h80v120q0 33-23.5 56.5T720-160H240Z' },
    { id: 'faculty-account', label: 'Account Settings', href: 'faculty-account.html', icon: ACCOUNT_ICON },
];

/**
 * Pages pick their portal with <body data-portal="faculty">; anything else is the admin portal.
 * Each portal has its own nav, landing page, session key and login page.
 */
const PORTALS = {
    admin: {
        navItems: ADMIN_NAV_ITEMS,
        homeHref: 'admin-id.html',
        defaultPage: 'admin-queue',
        defaultName: 'ID Office Admin',
        sessionKey: 'iUEP_admin_session',
        sessionFlag: 'isAdmin',
        loginHref: 'admin.html',
        meEndpoint: '/admin/me',
    },
    faculty: {
        navItems: FACULTY_NAV_ITEMS,
        homeHref: 'faculty-students.html',
        defaultPage: 'faculty-students',
        defaultName: 'Faculty Portal',
        sessionKey: 'iUEP_faculty_session',
        sessionFlag: 'isFaculty',
        loginHref: 'faculty.html',
        meEndpoint: '/faculty/me',
    },
};

function currentPortal() {
    return PORTALS[document.body && document.body.dataset.portal] || PORTALS.admin;
}

/* ----------------------------------------------
 *  SVG Icon Templates (reused from student layout)
 * ---------------------------------------------- */

const ADMIN_ICONS = {
    sun: `<svg id="sun-icon" xmlns="http://www.w3.org/2000/svg" height="24px" viewBox="0 -960 960 960" width="24px" fill="#000000">
            <path d="M480-360q50 0 85-35t35-85q0-50-35-85t-85-35q-50 0-85 35t-35 85q0 50 35 85t85 35Zm0 80q-83 0-141.5-58.5T280-480q0-83 58.5-141.5T480-680q83 0 141.5 58.5T680-480q0 83-58.5 141.5T480-280ZM200-440H40v-80h160v80Zm720 0H760v-80h160v80ZM440-760v-160h80v160h-80Zm0 720v-160h80v160h-80ZM256-650l-101-97 57-59 96 100-52 56Zm492 496-97-101 53-55 101 97-57 59Zm-98-550 97-101 59 57-100 96-56-52ZM154-212l101-97 55 53-97 101-59-57Zm326-268Z"/>
        </svg>`,
    moon: `<svg id="moon-icon" xmlns="http://www.w3.org/2000/svg" height="24px" viewBox="0 -960 960 960" width="24px" fill="#000000" style="display: none;">
            <path d="M480-120q-150 0-255-105T120-480q0-150 105-255t255-105q14 0 27.5 1t26.5 3q-41 29-65.5 75.5T444-660q0 90 63 153t153 63q55 0 101-24.5t75-65.5q2 13 3 26.5t1 27.5q0 150-105 255T480-120Zm0-80q88 0 158-48.5T740-375q-20 5-40 8t-40 3q-123 0-209.5-86.5T364-660q0-20 3-40t8-40q-78 32-126.5 102T200-480q0 116 82 198t198 82Zm-10-270Z"/>
        </svg>`,
};

const PLACEHOLDER_IMG = 'data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7';

/* ----------------------------------------------
 *  HTML Templates
 * ---------------------------------------------- */

function buildAdminHeaderHTML() {
    const portal = currentPortal();
    return `
    <header id="header">
        <div id="header-left">
            <a href="${portal.homeHref}">
                <img src="Figma/iUEP Logo 2 - Transparent.png" alt="iUEP Logo" id="iUEP-logo-img">
            </a>
            <div class="header-left-text">
                <h2>UNIVERSITY OF EASTERN PHILIPPINES</h2>
                <p>University Town, Northern Samar</p>
            </div>
        </div>

        <div id="header-right">
            <button id="theme-toggle-btn" class="theme-toggle" aria-label="Toggle Dark Mode">
                ${ADMIN_ICONS.sun}
                ${ADMIN_ICONS.moon}
            </button>

            <div id="user-preview">
                <div class="user-preview-text">
                    <h2>${portal.defaultName}</h2>
                </div>
            </div>
        </div>
    </header>`;
}

function buildAdminSidebarHTML(currentPageId) {
    const navLinks = currentPortal().navItems.map((item) => {
        const isActive = item.id === currentPageId;
        const iconFill = isActive ? 'var(--uep-blue)' : 'var(--text-secondary)';

        return `
            <a href="${item.href}">
                <div class="nav-item">
                    <svg class="nav-icons" ${isActive ? 'id="current-page"' : ''} xmlns="http://www.w3.org/2000/svg" height="24px" viewBox="0 -960 960 960" width="24px" fill="${iconFill}">
                        <path d="${item.icon}"/>
                    </svg>
                    <h2 ${isActive ? 'id="current-page"' : ''}>${item.label}</h2>
                </div>
            </a>`;
    }).join('');

    return `
    <nav id="left-nav">
        <div id="nav-button-container">
            ${navLinks}
        </div>
    </nav>`;
}

/* ----------------------------------------------
 *  Theme (reuses same localStorage key as student)
 * ---------------------------------------------- */

function initTheme() {
    const theme = localStorage.getItem('theme') || 'light';
    document.documentElement.setAttribute('data-theme', theme);
    updateThemeIcons(theme);
}

function toggleTheme() {
    const current = document.documentElement.getAttribute('data-theme') || 'light';
    const next = current === 'light' ? 'dark' : 'light';
    document.documentElement.setAttribute('data-theme', next);
    localStorage.setItem('theme', next);
    updateThemeIcons(next);
}

function updateThemeIcons(theme) {
    const sunIcon = document.getElementById('sun-icon');
    const moonIcon = document.getElementById('moon-icon');
    if (!sunIcon || !moonIcon) return;

    if (theme === 'dark') {
        sunIcon.style.display = 'block';
        moonIcon.style.display = 'none';
        sunIcon.style.fill = 'var(--text-primary)';
    } else {
        sunIcon.style.display = 'none';
        moonIcon.style.display = 'block';
        moonIcon.style.fill = 'var(--text-primary)';
    }
}

/* ----------------------------------------------
 *  Admin Session Guard
 * ---------------------------------------------- */

function readPortalSession(portal) {
    try {
        const session = JSON.parse(sessionStorage.getItem(portal.sessionKey));
        return session && session[portal.sessionFlag] ? session : null;
    } catch {
        return null;
    }
}

function getAdminSession() {
    return readPortalSession(PORTALS.admin);
}

function getFacultySession() {
    return readPortalSession(PORTALS.faculty);
}

/** Sends the browser to the portal's login page, remembering the page to come back to. */
function redirectToLogin(portal = currentPortal()) {
    sessionStorage.removeItem(portal.sessionKey);
    const here = window.location.pathname.split('/').pop() + window.location.search;
    window.location.replace(`${portal.loginHref}?next=${encodeURIComponent(here)}`);
}

/**
 * Redirects to the portal's login page when there is no session for the current portal.
 * A stored session is then re-checked with the server in the background, so an expired
 * or signed-out cookie also ends up on the login page.
 */
function requirePortalAuth() {
    const portal = currentPortal();
    const session = readPortalSession(portal);
    if (!session) {
        redirectToLogin(portal);
        return null;
    }
    verifyPortalSession(portal);
    return session;
}

async function verifyPortalSession(portal) {
    try {
        const res = await fetch(`/api${portal.meEndpoint}`, { headers: { Accept: 'application/json' } });
        if (res.status >= 400 && res.status < 500) redirectToLogin(portal);
    } catch {
        /* offline or server down: keep the page, API calls will show their own errors */
    }
}

function requireAdminAuth() {
    return requirePortalAuth();
}

function requireFacultyAuth() {
    return requirePortalAuth();
}

/** Clears the portal session and the auth cookie, then returns to the login page. */
async function adminLogout() {
    const portal = currentPortal();
    sessionStorage.removeItem(portal.sessionKey);
    try {
        await fetch('/api/auth/logout', { method: 'POST' });
    } catch {
        /* still leave the page even if the request fails */
    }
    window.location.href = portal.loginHref;
}

/* ----------------------------------------------
 *  Injection & Init
 * ---------------------------------------------- */

function loadAdminHeader() {
    const portal = currentPortal();
    const session = readPortalSession(portal);

    if (!document.getElementById('header')) {
        document.body.insertAdjacentHTML('afterbegin', buildAdminHeaderHTML());

        // Update display name from session
        if (session) {
            const nameEl = document.querySelector('#user-preview .user-preview-text h2');
            if (nameEl) nameEl.textContent = session.displayName || portal.defaultName;
        }

        const toggleBtn = document.getElementById('theme-toggle-btn');
        if (toggleBtn) {
            toggleBtn.addEventListener('click', toggleTheme);
        }

        // Add logout on admin name click
        const userPreview = document.getElementById('user-preview');
        if (userPreview) {
            userPreview.style.cursor = 'pointer';
            userPreview.title = 'Click to logout';
            userPreview.addEventListener('click', adminLogout);
        }
    }

    // Suppress favicon 404
    if (!document.querySelector('link[rel="icon"]')) {
        const link = document.createElement('link');
        link.rel = 'icon';
        link.href = 'data:,';
        document.head.appendChild(link);
    }
}

function loadAdminSidebar() {
    const currentPageId = document.body.dataset.page || currentPortal().defaultPage;
    const mainEl = document.querySelector('.main');
    if (mainEl) {
        mainEl.insertAdjacentHTML('afterbegin', buildAdminSidebarHTML(currentPageId));
    }
}

function initAdminLayout() {
    // Guard: redirect if not authenticated for this portal (admin or faculty)
    if (!requirePortalAuth()) return;
    // A 401/403 from any API call may mean the session expired: re-check it (a wrong password also returns 401).
    window.onApiAuthFailure = () => verifyPortalSession(currentPortal());

    loadAdminHeader();
    loadAdminSidebar();
    initTheme();
}

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', initAdminLayout);
} else {
    initAdminLayout();
}
