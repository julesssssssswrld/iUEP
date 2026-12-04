'use strict';

/**
 * @fileoverview Faculty view of one student: profile plus grade add / edit / delete.
 * Opened as faculty-student.html?stuId=123456.
 */

const FacultyStudent = (() => {
    const $ = (id) => document.getElementById(id);
    const stuId = new URLSearchParams(window.location.search).get('stuId') || '';
    let grades = [];
    let editingGradeId = null;

    function yearLabel(n) {
        return { 1: '1st Year', 2: '2nd Year', 3: '3rd Year', 4: '4th Year', 5: '5th Year' }[n] || `Year ${n}`;
    }

    /** Most recent academic year on record, or the current school year (June start). */
    function defaultAcademicYear() {
        const latest = grades.map((g) => g.academicYear).sort().pop();
        if (latest) return latest;
        const now = new Date();
        const start = now.getMonth() >= 5 ? now.getFullYear() : now.getFullYear() - 1;
        return `${start}-${start + 1}`;
    }

    /* ── Profile ── */

    async function loadProfile() {
        const s = await apiFetch(`/faculty/students/${encodeURIComponent(stuId)}`);
        const name = [s.firstName, s.middleName, s.lastName].filter(Boolean).join(' ');
        $('admin-page-heading').textContent = name;
        document.title = `iUEP | Faculty — ${name}`;
        $('p-stuId').textContent = s.stuId;
        $('p-course').textContent = s.course || '—';
        $('p-yearSection').textContent = [s.yearLevel, s.section].filter(Boolean).join('-') || '—';
        $('p-birthday').textContent = Staff.formatDate(s.birthday && `${s.birthday}T00:00:00`);
        $('p-email').textContent = s.email || '—';
        $('p-registered').innerHTML = s.registered
            ? '<span class="badge badge-ok">Registered</span>'
            : '<span class="badge badge-muted">Not yet registered</span>';
        $('g-yearLevel').dataset.default = s.yearLevel || '';
    }

    /* ── Grades ── */

    async function loadGrades() {
        grades = await apiFetch(`/faculty/students/${encodeURIComponent(stuId)}/grades`);
        renderGrades();
    }

    function renderGrades() {
        $('grades-empty').classList.toggle('hidden', grades.length > 0);

        const groups = new Map();
        grades.forEach((g) => {
            const key = `${g.yearLevel}|${g.semester}|${g.academicYear}`;
            if (!groups.has(key)) groups.set(key, []);
            groups.get(key).push(g);
        });

        $('grades-container').innerHTML = [...groups.entries()].map(([key, rows]) => {
            const [year, sem, ay] = key.split('|');
            return `
                <h3 class="grade-group-title">${yearLabel(Number(year))} · ${Staff.escapeHtml(sem)} · A.Y. ${Staff.escapeHtml(ay)}</h3>
                <div class="table-scroll">
                    <table class="staff-table">
                        <thead><tr><th>Code</th><th>Description</th><th>Grade</th><th class="actions-head">Actions</th></tr></thead>
                        <tbody>
                            ${rows.map((g) => `
                                <tr>
                                    <td class="code-column">${Staff.escapeHtml(g.subjectCode)}</td>
                                    <td>${Staff.escapeHtml(g.description)}</td>
                                    <td><strong>${Staff.escapeHtml(g.grade)}</strong></td>
                                    <td><div class="row-actions">
                                        ${Staff.iconButton('edit', 'Edit grade', { id: g.id })}
                                        ${Staff.iconButton('delete', 'Delete grade', { id: g.id })}
                                    </div></td>
                                </tr>`).join('')}
                        </tbody>
                    </table>
                </div>`;
        }).join('');
    }

    async function loadSubjects() {
        const subjects = await apiFetch('/faculty/subjects');
        $('g-subjectCode').innerHTML = '<option value="">Select a subject</option>' + subjects.map((s) =>
            `<option value="${Staff.escapeHtml(s.subjectCode)}">${Staff.escapeHtml(s.subjectCode)} — ${Staff.escapeHtml(s.description)}</option>`).join('');
    }

    function openGradeForm(grade) {
        editingGradeId = grade ? grade.id : null;
        const form = $('grade-form');
        form.reset();
        Staff.clearMsg($('grade-form-message'));
        $('grade-form-title').textContent = grade ? 'Edit Grade' : 'Add Grade';

        if (grade) {
            ['subjectCode', 'grade', 'semester', 'academicYear'].forEach((k) => { form.elements[k].value = grade[k]; });
            form.elements.yearLevel.value = String(grade.yearLevel);
        } else {
            form.elements.academicYear.value = defaultAcademicYear();
            form.elements.yearLevel.value = $('g-yearLevel').dataset.default || '1';
        }
        $('grade-popover').showPopover();
        $('g-subjectCode').focus();
    }

    async function submitGrade(e) {
        e.preventDefault();
        const form = e.target;
        const msg = $('grade-form-message');
        Staff.clearMsg(msg);

        const data = {};
        ['subjectCode', 'grade', 'semester', 'academicYear', 'yearLevel'].forEach((k) => { data[k] = form.elements[k].value.trim(); });

        if (!data.subjectCode) return Staff.showMsg(msg, 'Please choose a subject.');
        const ay = /^(\d{4})-(\d{4})$/.exec(data.academicYear);
        if (!ay || Number(ay[2]) !== Number(ay[1]) + 1) return Staff.showMsg(msg, 'Academic year must look like 2025-2026.');

        const btn = $('grade-form-submit');
        btn.disabled = true;
        try {
            if (editingGradeId) {
                await apiFetch(`/faculty/grades/${editingGradeId}`, { method: 'PUT', body: Staff.jsonBody(data) });
            } else {
                await apiFetch(`/faculty/students/${encodeURIComponent(stuId)}/grades`, { method: 'POST', body: Staff.jsonBody(data) });
            }
            $('grade-popover').hidePopover();
            Staff.showMsg($('page-message'), editingGradeId ? 'Grade updated.' : 'Grade added.', 'success');
            await loadGrades();
        } catch (err) {
            Staff.showMsg(msg, err.message);
        } finally {
            btn.disabled = false;
        }
    }

    async function deleteGrade(grade) {
        if (!window.confirm(`Delete the ${grade.subjectCode} grade (${grade.grade}, ${grade.semester} ${grade.academicYear})?`)) return;
        try {
            await apiFetch(`/faculty/grades/${grade.id}`, { method: 'DELETE' });
            Staff.showMsg($('page-message'), 'Grade deleted.', 'success');
            await loadGrades();
        } catch (err) {
            Staff.showMsg($('page-message'), err.message);
        }
    }

    function handleGradesClick(e) {
        const btn = e.target.closest('button[data-action]');
        if (!btn) return;
        const grade = grades.find((g) => String(g.id) === btn.dataset.id);
        if (!grade) return;
        if (btn.dataset.action === 'edit') openGradeForm(grade);
        if (btn.dataset.action === 'delete') deleteGrade(grade);
    }

    async function init() {
        if (!getFacultySession()) return; // admin-layout.js redirects to login

        if (!/^\d{6}$/.test(stuId)) {
            Staff.showMsg($('page-message'), 'No student selected. Go back to the student list.');
            return;
        }

        $('grades-container').addEventListener('click', handleGradesClick);
        $('add-grade-btn').addEventListener('click', () => openGradeForm(null));
        $('grade-form').addEventListener('submit', submitGrade);
        document.querySelectorAll('[data-close-popover]').forEach((b) =>
            b.addEventListener('click', () => b.closest('[popover]').hidePopover()));

        try {
            await Promise.all([loadProfile(), loadGrades(), loadSubjects()]);
        } catch (err) {
            Staff.showMsg($('page-message'), err.message);
        }
    }

    return { init };
})();

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', FacultyStudent.init);
} else {
    FacultyStudent.init();
}
