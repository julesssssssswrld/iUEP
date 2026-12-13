'use strict';

/**
 * @fileoverview Faculty dashboard: list, filter, search, add, edit and delete students.
 * All students are loaded once and filtered in the browser.
 */

const FacultyStudents = (() => {
    let students = [];
    let editingId = null;   // stuId being edited, or null when adding
    let deletingId = null;
    const $ = (id) => document.getElementById(id);

    /* ── Loading ── */

    async function loadStudents() {
        try {
            students = await apiFetch('/faculty/students');
            Staff.clearMsg($('list-message'));
        } catch (err) {
            students = [];
            Staff.showMsg($('list-message'), `Could not load students: ${err.message}`);
        }
        refreshSectionFilter();
        render();
    }

    async function loadCourseFilters() {
        try {
            const courses = await Staff.loadCourses();
            $('filter-course').insertAdjacentHTML('beforeend',
                courses.map((c) => `<option value="${Staff.escapeHtml(c.courseCode)}">${Staff.escapeHtml(c.courseCode)}</option>`).join(''));
            $('f-course').innerHTML = Staff.courseOptions(courses);
        } catch (err) {
            Staff.showMsg($('list-message'), `Could not load courses: ${err.message}`);
        }
    }

    /** Section options come from the data, limited by the chosen course and year. */
    function refreshSectionFilter() {
        const select = $('filter-section');
        const current = select.value;
        const course = $('filter-course').value;
        const year = $('filter-year').value;
        const sections = [...new Set(students
            .filter((s) => (!course || s.course === course) && (!year || s.yearLevel === year))
            .map((s) => s.section).filter(Boolean))].sort();
        select.innerHTML = '<option value="">All sections</option>'
            + sections.map((s) => `<option value="${Staff.escapeHtml(s)}">${Staff.escapeHtml(s)}</option>`).join('');
        if (sections.includes(current)) select.value = current;
    }

    /* ── Filtering & rendering ── */

    function haystack(s) {
        return [s.stuId, s.firstName, s.middleName, s.lastName, s.email, s.course, s.section]
            .filter(Boolean).join(' ').toLowerCase();
    }

    function filtered() {
        const course = $('filter-course').value;
        const year = $('filter-year').value;
        const section = $('filter-section').value;
        const tokens = $('admin-search-input').value.toLowerCase().split(/\s+/).filter(Boolean);
        return students.filter((s) => (!course || s.course === course)
            && (!year || s.yearLevel === year)
            && (!section || s.section === section)
            && tokens.every((t) => haystack(s).includes(t)));
    }

    function render() {
        const rows = filtered();
        $('stat-total').textContent = students.length;
        $('stat-shown').textContent = rows.length;
        $('stat-registered').textContent = rows.filter((s) => s.registered).length;
        $('stat-sections').textContent = new Set(rows.map((s) => `${s.course} ${s.yearLevel}-${s.section}`)).size;

        $('students-empty').classList.toggle('hidden', rows.length > 0);
        $('students-empty-text').textContent = students.length ? 'No students match these filters.' : 'No students yet. Add one or import a class list.';

        $('students-body').innerHTML = rows.map((s) => `
            <tr>
                <td class="code-column">${Staff.escapeHtml(s.stuId)}</td>
                <td><a class="back-link" style="margin:0" href="faculty-student.html?stuId=${encodeURIComponent(s.stuId)}">${Staff.escapeHtml(Staff.fullName(s))}</a></td>
                <td>${Staff.escapeHtml(s.course)}</td>
                <td>${Staff.escapeHtml(s.yearLevel)}</td>
                <td>${Staff.escapeHtml(s.section)}</td>
                <td class="hide-mobile">${s.registered
                    ? '<span class="badge badge-ok">Registered</span>'
                    : '<span class="badge badge-muted">Not yet</span>'}</td>
                <td>
                    <div class="row-actions">
                        ${Staff.iconButton('grades', 'View profile & grades', { id: s.stuId })}
                        ${Staff.iconButton('edit', 'Edit student', { id: s.stuId })}
                        ${Staff.iconButton('delete', 'Delete student', { id: s.stuId })}
                    </div>
                </td>
            </tr>`).join('');
    }

    /* ── Add / edit ── */

    function openForm(student) {
        editingId = student ? student.stuId : null;
        const form = $('student-form');
        form.reset();
        Staff.clearMsg($('student-form-message'));
        $('student-form-title').textContent = student ? 'Edit Student' : 'Add Student';
        $('f-stuId').disabled = !!student;
        $('f-email').disabled = !!student?.registered;

        if (student) {
            ['stuId', 'firstName', 'middleName', 'lastName', 'course', 'yearLevel', 'section', 'birthday', 'email']
                .forEach((k) => { form.elements[k].value = student[k] || ''; });
        } else {
            // Pre-fill from the active filters to speed up adding a class
            if ($('filter-course').value) form.elements.course.value = $('filter-course').value;
            if ($('filter-year').value) form.elements.yearLevel.value = $('filter-year').value;
            if ($('filter-section').value) form.elements.section.value = $('filter-section').value;
        }
        $('student-popover').showPopover();
        (student ? $('f-firstName') : $('f-stuId')).focus();
    }

    function validateForm(data) {
        if (!editingId && !/^\d{6}$/.test(data.stuId)) return 'Student ID must be exactly 6 digits.';
        if (!data.firstName || !data.lastName) return 'First and last name are required.';
        if (!data.birthday) return 'Birthday is required.';
        if (!data.course) return 'Course is required.';
        if (!/^[A-Za-z]{1,2}$/.test(data.section)) return 'Section must be 1-2 letters (e.g. E).';
        if (data.email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(data.email)) return 'Email address is not valid.';
        return null;
    }

    async function submitForm(e) {
        e.preventDefault();
        const form = e.target;
        const msg = $('student-form-message');
        Staff.clearMsg(msg);

        const data = {};
        ['stuId', 'firstName', 'middleName', 'lastName', 'course', 'yearLevel', 'section', 'birthday', 'email']
            .forEach((k) => { data[k] = form.elements[k].value.trim(); });
        data.section = data.section.toUpperCase();

        const error = validateForm(data);
        if (error) {
            Staff.showMsg(msg, error);
            return;
        }

        const btn = $('student-form-submit');
        btn.disabled = true;
        try {
            if (editingId) {
                delete data.stuId;
                await apiFetch(`/faculty/students/${encodeURIComponent(editingId)}`, { method: 'PUT', body: Staff.jsonBody(data) });
            } else {
                await apiFetch('/faculty/students', { method: 'POST', body: Staff.jsonBody(data) });
            }
            $('student-popover').hidePopover();
            Staff.showMsg($('list-message'), editingId ? 'Student updated.' : `Student ${data.stuId} added.`, 'success');
            await loadStudents();
        } catch (err) {
            Staff.showMsg(msg, err.message);
        } finally {
            btn.disabled = false;
        }
    }

    /* ── Delete ── */

    function openDelete(student) {
        deletingId = student.stuId;
        $('delete-name').textContent = `${student.firstName} ${student.lastName}`;
        $('delete-stuid').textContent = student.stuId;
        Staff.clearMsg($('delete-message'));
        $('delete-popover').showPopover();
    }

    async function confirmDelete() {
        const btn = $('delete-confirm-btn');
        btn.disabled = true;
        try {
            const res = await apiFetch(`/faculty/students/${encodeURIComponent(deletingId)}`, { method: 'DELETE' });
            $('delete-popover').hidePopover();
            Staff.showMsg($('list-message'),
                `Student ${deletingId} deleted (${res.deletedGrades} grade(s), ${res.deletedIdApplications} ID application(s)).`, 'success');
            await loadStudents();
        } catch (err) {
            Staff.showMsg($('delete-message'), err.message);
        } finally {
            btn.disabled = false;
        }
    }

    /* ── Wiring ── */

    function handleTableClick(e) {
        const btn = e.target.closest('button[data-action]');
        if (!btn) return;
        const student = students.find((s) => s.stuId === btn.dataset.id);
        if (!student) return;
        if (btn.dataset.action === 'grades') window.location.href = `faculty-student.html?stuId=${encodeURIComponent(student.stuId)}`;
        if (btn.dataset.action === 'edit') openForm(student);
        if (btn.dataset.action === 'delete') openDelete(student);
    }

    function init() {
        if (!getFacultySession()) return; // admin-layout.js redirects to login

        $('students-body').addEventListener('click', handleTableClick);
        $('add-student-btn').addEventListener('click', () => openForm(null));
        $('student-form').addEventListener('submit', submitForm);
        $('delete-confirm-btn').addEventListener('click', confirmDelete);
        document.querySelectorAll('[data-close-popover]').forEach((b) =>
            b.addEventListener('click', () => b.closest('[popover]').hidePopover()));

        ['filter-course', 'filter-year'].forEach((id) => $(id).addEventListener('change', () => {
            refreshSectionFilter();
            render();
        }));
        $('filter-section').addEventListener('change', render);
        $('admin-search-input').addEventListener('input', render);

        loadCourseFilters();
        loadStudents();
    }

    return { init };
})();

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', FacultyStudents.init);
} else {
    FacultyStudents.init();
}
