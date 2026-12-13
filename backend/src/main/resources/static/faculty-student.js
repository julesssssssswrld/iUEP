'use strict';

/**
 * @fileoverview Faculty view of one student: profile, a term's grades at once, and
 * single grade add / edit / delete.
 * Opened as faculty-student.html?stuId=123456.
 */

const FacultyStudent = (() => {
    const $ = (id) => document.getElementById(id);
    const stuId = new URLSearchParams(window.location.search).get('stuId') || '';
    let student = {};
    let grades = [];
    let editingGradeId = null;
    let termSubjects = [];
    let termRequest = 0;    // ignores a slower reply for a term that is no longer selected

    function yearLabel(n) {
        return { 1: '1st Year', 2: '2nd Year', 3: '3rd Year', 4: '4th Year', 5: '5th Year' }[n] || `Year ${n}`;
    }

    /** The calendar year the current school year started in (June start). */
    function currentSchoolYear() {
        const now = new Date();
        return now.getMonth() >= 5 ? now.getFullYear() : now.getFullYear() - 1;
    }

    /** Most recent academic year on record, or the current school year. */
    function defaultAcademicYear() {
        const latest = grades.map((g) => g.academicYear).sort().pop();
        if (latest) return latest;
        const start = currentSchoolYear();
        return `${start}-${start + 1}`;
    }

    function isAcademicYear(text) {
        const match = /^(\d{4})-(\d{4})$/.exec(text);
        return !!match && Number(match[2]) === Number(match[1]) + 1;
    }

    /* ── Profile ── */

    async function loadProfile() {
        const [s, courses] = await Promise.all([
            apiFetch(`/faculty/students/${encodeURIComponent(stuId)}`),
            Staff.loadCourses().catch(() => []), // only the college name depends on it
        ]);
        student = s;
        const name = [s.firstName, s.middleName, s.lastName].filter(Boolean).join(' ');
        $('admin-page-heading').textContent = name;
        document.title = `iUEP | Faculty — ${name}`;
        $('p-stuId').textContent = s.stuId;
        // Written the way the ID card prints it
        $('p-printedName').textContent = [s.firstName, s.middleName && `${s.middleName.charAt(0)}.`, s.lastName]
            .filter(Boolean).join(' ').toUpperCase();
        $('p-course').textContent = s.course || '—';
        $('p-college').textContent = courses.find((c) => c.courseCode === s.course)?.college || '—';
        $('p-yearSection').textContent = [s.yearLevel, s.section].filter(Boolean).join('-') || '—';
        $('p-birthday').textContent = Staff.formatDate(s.birthday && `${s.birthday}T00:00:00`);
        $('p-email').textContent = s.email || '—';
        $('p-registered').innerHTML = s.registered
            ? '<span class="badge badge-ok">Registered</span>'
            : '<span class="badge badge-muted">Not yet registered</span>';
        $('g-yearLevel').dataset.default = s.yearLevel || '';

        // Only BSIT has a curriculum to list a term's subjects from
        const hasCurriculum = s.course === 'BSIT';
        $('term-grades-btn').classList.toggle('hidden', !hasCurriculum);
        $('add-grade-btn').className = hasCurriculum ? 'btn-secondary' : 'btn-primary';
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
                <h3 class="card-group-title">${yearLabel(Number(year))} · ${Staff.escapeHtml(sem)} · A.Y. ${Staff.escapeHtml(ay)}</h3>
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
        if (!isAcademicYear(data.academicYear)) return Staff.showMsg(msg, 'Academic year must look like 2025-2026.');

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

    /* ── Term grades ── */

    /** The academic year already recorded for the term, otherwise counted back from the current one. */
    function termAcademicYear(yearLevel, semester) {
        const recorded = grades.filter((g) => g.yearLevel === yearLevel && g.semester === semester)
            .map((g) => g.academicYear).sort().pop();
        if (recorded) return recorded;
        const start = currentSchoolYear() - (Number(student.yearLevel || yearLevel) - yearLevel);
        return `${start}-${start + 1}`;
    }

    function renderTermRows() {
        const form = $('term-form').elements;
        const semester = form.semester.value;
        const academicYear = form.academicYear.value.trim();
        const gradeOptions = $('g-grade').innerHTML;
        // Choices not saved yet survive a corrected academic year
        const picked = new Map([...$('term-rows').querySelectorAll('select:not([data-recorded])')]
            .map((s) => [s.dataset.code, s.value]));

        $('term-rows').innerHTML = termSubjects.map((s) => {
            const code = Staff.escapeHtml(s.subjectCode);
            const recorded = grades.some((g) => g.subjectCode === s.subjectCode
                && g.semester === semester && g.academicYear === academicYear);
            return `
                <tr>
                    <td class="code-column">${code}</td>
                    <td>${Staff.escapeHtml(s.description)}</td>
                    <td><select class="admin-input" data-code="${code}" ${recorded ? 'data-recorded' : ''} aria-label="Grade for ${code}">
                        ${recorded ? '' : '<option value="">—</option>'}${gradeOptions}
                    </select></td>
                </tr>`;
        }).join('');

        $('term-rows').querySelectorAll('select').forEach((select) => {
            const recorded = grades.find((g) => g.subjectCode === select.dataset.code
                && g.semester === semester && g.academicYear === academicYear);
            select.value = recorded ? recorded.grade : picked.get(select.dataset.code) || '';
        });
    }

    /** Loads the chosen term's subjects and resets the academic year to match it. */
    async function loadTerm() {
        const form = $('term-form').elements;
        const yearLevel = Number(form.yearLevel.value);
        const semester = form.semester.value;
        const request = ++termRequest;
        termSubjects = [];
        $('term-rows').innerHTML = '';
        $('term-empty').classList.add('hidden');
        $('term-submit').disabled = true;
        Staff.clearMsg($('term-message'));
        form.academicYear.value = termAcademicYear(yearLevel, semester);

        try {
            const query = new URLSearchParams({ yearLevel, semester });
            const subjects = await apiFetch(`/faculty/students/${encodeURIComponent(stuId)}/curriculum?${query}`);
            if (request !== termRequest) return;
            termSubjects = subjects;
            renderTermRows();
            $('term-empty').classList.toggle('hidden', subjects.length > 0);
            $('term-submit').disabled = subjects.length === 0;
        } catch (err) {
            if (request === termRequest) Staff.showMsg($('term-message'), err.message);
        }
    }

    function openTermForm() {
        const form = $('term-form');
        form.reset();
        const current = Number(student.yearLevel) || 5;
        form.elements.yearLevel.innerHTML = Array.from({ length: current }, (_, i) =>
            `<option value="${i + 1}">${i + 1}</option>`).join('');
        form.elements.yearLevel.value = String(current);
        $('term-popover').showPopover();
        form.elements.yearLevel.focus();
        loadTerm();
    }

    async function submitTerm(e) {
        e.preventDefault();
        const form = e.target.elements;
        const msg = $('term-message');
        Staff.clearMsg(msg);

        const academicYear = form.academicYear.value.trim();
        if (!isAcademicYear(academicYear)) return Staff.showMsg(msg, 'Academic year must look like 2025-2026.');
        const rows = [...$('term-rows').querySelectorAll('select')]
            .filter((s) => s.value)
            .map((s) => ({ subjectCode: s.dataset.code, grade: s.value }));
        if (!rows.length) return Staff.showMsg(msg, 'Choose at least one grade.');

        const btn = $('term-submit');
        btn.disabled = true;
        try {
            await apiFetch(`/faculty/students/${encodeURIComponent(stuId)}/grades/term`, {
                method: 'PUT',
                body: Staff.jsonBody({ yearLevel: form.yearLevel.value, semester: form.semester.value, academicYear, grades: rows }),
            });
            $('term-popover').hidePopover();
            Staff.showMsg($('page-message'), 'Grades saved.', 'success');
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
        $('term-grades-btn').addEventListener('click', openTermForm);
        $('term-form').addEventListener('submit', submitTerm);
        ['t-yearLevel', 't-semester'].forEach((id) => $(id).addEventListener('change', loadTerm));
        $('t-academicYear').addEventListener('input', renderTermRows);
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
