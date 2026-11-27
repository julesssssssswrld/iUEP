'use strict';

/**
 * @fileoverview Small helpers shared by the faculty portal pages. Everything
 * lives on one namespace object so it cannot clash with globals from
 * admin-layout.js or utils.js.
 */

const Staff = (() => {
    const ICON_PATHS = {
        edit: 'M200-200h57l391-391-57-57-391 391v57Zm-80 80v-170l528-527q12-11 26.5-17t30.5-6q16 0 31 6t26 18l55 56q12 11 17.5 26t5.5 30q0 16-5.5 30.5T817-647L290-120H120Zm640-584-56-56 56 56Zm-141 85-28-29 57 57-29-28Z',
        delete: 'M280-120q-33 0-56.5-23.5T200-200v-520h-40v-80h200v-40h240v40h200v80h-40v520q0 33-23.5 56.5T680-120H280Zm400-600H280v520h400v-520ZM360-280h80v-360h-80v360Zm160 0h80v-360h-80v360ZM280-720v520-520Z',
        grades: 'M480-120 200-272v-240L40-600l440-240 440 240v320h-80v-276l-80 44v240L480-120Zm0-332 274-148-274-148-274 148 274 148Zm0 241 200-108v-151L480-360 280-470v151l200 108Zm0-241Zm0 90Zm0 0Z',
        key: 'M280-400q-33 0-56.5-23.5T200-480q0-33 23.5-56.5T280-560q33 0 56.5 23.5T360-480q0 33-23.5 56.5T280-400Zm0 160q-100 0-170-70T40-480q0-100 70-170t170-70q67 0 121.5 33t86.5 87h352l120 120-180 180-80-60-80 60-85-60h-47q-32 54-86.5 87T280-240Zm0-80q56 0 98.5-34t56.5-86h125l58 41 82-61 71 55 75-75-40-40H435q-14-52-56.5-86T280-640q-66 0-113 47t-47 113q0 66 47 113t113 47Z',
    };

    /** An icon-only button for table rows. */
    function iconButton(kind, label, dataAttrs = {}) {
        const fill = kind === 'delete' ? '#ef4444' : 'var(--text-primary)';
        const attrs = Object.entries(dataAttrs)
            .map(([k, v]) => `data-${k}="${escapeHtml(v)}"`).join(' ');
        return `<button type="button" class="btn-icon" data-action="${kind}" ${attrs} title="${escapeHtml(label)}" aria-label="${escapeHtml(label)}">
            <svg xmlns="http://www.w3.org/2000/svg" height="22px" viewBox="0 -960 960 960" width="22px" fill="${fill}"><path d="${ICON_PATHS[kind]}"/></svg>
        </button>`;
    }

    function escapeHtml(value) {
        if (value === null || value === undefined) return '';
        return String(value)
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#39;');
    }

    function showMsg(el, text, type = 'error') {
        if (!el) return;
        el.textContent = text;
        el.className = `admin-inline-message show ${type}`;
    }

    function clearMsg(el) {
        if (!el) return;
        el.className = 'admin-inline-message';
        el.textContent = '';
    }

    function fullName(s) {
        const middle = s.middleName ? ` ${s.middleName.charAt(0)}.` : '';
        return `${s.lastName || ''}, ${s.firstName || ''}${middle}`;
    }

    let coursesPromise = null;
    /** Course list from the public /api/courses endpoint (cached per page), as {courseCode, courseName, college}. */
    function loadCourses() {
        if (!coursesPromise) {
            coursesPromise = apiFetch('/courses').then((list) => list.map((c) => ({
                courseCode: c.courseCode ?? c.course_code,
                courseName: c.courseName ?? c.course_name,
                college: c.college,
            }))).catch((err) => {
                coursesPromise = null;
                throw err;
            });
        }
        return coursesPromise;
    }

    function courseOptions(courses, selected = '') {
        return courses.map((c) => `<option value="${escapeHtml(c.courseCode)}" ${c.courseCode === selected ? 'selected' : ''}>${escapeHtml(c.courseCode)} — ${escapeHtml(c.courseName)}</option>`).join('');
    }

    function jsonBody(data) {
        return JSON.stringify(data);
    }

    function formatDate(value) {
        if (!value) return '—';
        const d = new Date(value);
        if (Number.isNaN(d.getTime())) return String(value);
        return d.toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' });
    }

    return { iconButton, escapeHtml, showMsg, clearMsg, fullName, loadCourses, courseOptions, jsonBody, formatDate };
})();
