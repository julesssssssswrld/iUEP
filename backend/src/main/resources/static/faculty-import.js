'use strict';

/**
 * @fileoverview Bulk student import. The file is parsed in the browser with SheetJS,
 * checked row by row, and only rows without problems are sent to the server.
 */

const FacultyImport = (() => {
    const $ = (id) => document.getElementById(id);
    const MAX_ROWS = 500;
    const FIELDS = ['stuId', 'firstName', 'middleName', 'lastName', 'course', 'yearLevel', 'section', 'birthday', 'email'];

    /** Accepted header spellings (lower-case, letters and digits only) for each field. */
    const HEADER_ALIASES = {
        stuId: ['stuid', 'studentid', 'studentno', 'studentnumber', 'idnumber', 'id'],
        firstName: ['firstname', 'givenname', 'first'],
        middleName: ['middlename', 'middle', 'mi'],
        lastName: ['lastname', 'surname', 'familyname', 'last'],
        course: ['course', 'program', 'coursecode'],
        yearLevel: ['yearlevel', 'year', 'yr'],
        section: ['section', 'sec'],
        birthday: ['birthday', 'birthdate', 'dateofbirth', 'dob'],
        email: ['email', 'emailaddress'],
    };

    let courseCodes = new Set();
    let parsedRows = [];   // [{ rowNumber, data, error }]

    /* ── Parsing ── */

    function headerToField(header) {
        const key = String(header).toLowerCase().replace(/[^a-z0-9]/g, '');
        return Object.keys(HEADER_ALIASES).find((f) => HEADER_ALIASES[f].includes(key)) || null;
    }

    function pad(n) {
        return String(n).padStart(2, '0');
    }

    /** Excel serial numbers, Date-like strings and ISO strings all become YYYY-MM-DD. */
    function normalizeBirthday(value) {
        if (value === '' || value === null || value === undefined) return '';
        if (typeof value === 'number') {
            const d = XLSX.SSF.parse_date_code(value);
            return d ? `${d.y}-${pad(d.m)}-${pad(d.d)}` : String(value);
        }
        const text = String(value).trim();
        if (/^\d{4}-\d{2}-\d{2}$/.test(text)) return text;
        const parsed = new Date(text);
        if (!Number.isNaN(parsed.getTime())) {
            return `${parsed.getFullYear()}-${pad(parsed.getMonth() + 1)}-${pad(parsed.getDate())}`;
        }
        return text;
    }

    function rowToStudent(raw) {
        const data = {};
        Object.entries(raw).forEach(([header, value]) => {
            const field = headerToField(header);
            if (field && data[field] === undefined) data[field] = value;
        });
        FIELDS.forEach((f) => {
            if (f === 'birthday') return;
            data[f] = data[f] === undefined || data[f] === null ? '' : String(data[f]).trim();
        });
        data.birthday = normalizeBirthday(data.birthday);
        data.course = data.course.toUpperCase();
        data.section = data.section.toUpperCase();
        data.yearLevel = data.yearLevel.replace(/\D/g, '').slice(0, 1);
        return data;
    }

    /** Mirrors the server rules so problems show up before anything is sent. */
    function validate(s, seenIds) {
        if (!/^\d{6}$/.test(s.stuId)) return 'Student ID must be 6 digits';
        if (seenIds.has(s.stuId)) return 'Duplicate student ID in file';
        if (!s.firstName || !s.lastName) return 'First and last name are required';
        if (!s.course) return 'Course is missing';
        if (courseCodes.size && !courseCodes.has(s.course)) return `Unknown course ${s.course}`;
        if (!/^[1-5]$/.test(s.yearLevel)) return 'Year level must be 1-5';
        if (!/^[A-Z]{1,2}$/.test(s.section)) return 'Section must be 1-2 letters';
        if (!/^\d{4}-\d{2}-\d{2}$/.test(s.birthday) || Number.isNaN(Date.parse(s.birthday))) return 'Birthday must be a date (YYYY-MM-DD)';
        if (s.email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(s.email)) return 'Email is not valid';
        return null;
    }

    async function readWorkbook(file) {
        if (/\.csv$/i.test(file.name)) {
            // raw: keep IDs like "012345" as text instead of numbers
            return XLSX.read(await file.text(), { type: 'string', raw: true });
        }
        return XLSX.read(await file.arrayBuffer(), { type: 'array' });
    }

    async function handleFile(e) {
        const file = e.target.files[0];
        $('import-file-name').textContent = file ? file.name : 'Click to choose a file, or drag it here';
        Staff.clearMsg($('file-message'));
        $('result-card').classList.add('hidden');
        $('preview-card').classList.add('hidden');
        if (!file) return;

        if (typeof XLSX === 'undefined') {
            Staff.showMsg($('file-message'), 'The spreadsheet reader failed to load. Check your internet connection and reload.');
            return;
        }

        try {
            const wb = await readWorkbook(file);
            const sheet = wb.Sheets[wb.SheetNames[0]];
            const rawRows = XLSX.utils.sheet_to_json(sheet, { defval: '', raw: true });
            if (!rawRows.length) {
                Staff.showMsg($('file-message'), 'The first sheet has no data rows.');
                return;
            }
            if (rawRows.length > MAX_ROWS) {
                Staff.showMsg($('file-message'), `The file has ${rawRows.length} rows; at most ${MAX_ROWS} can be imported at once. Split it into smaller files.`);
                return;
            }
            const firstFields = Object.keys(rawRows[0]).map(headerToField);
            if (!firstFields.includes('stuId') || !firstFields.includes('lastName')) {
                Staff.showMsg($('file-message'), 'Could not find the stuId and lastName columns. Use the template headers.');
                return;
            }

            const seen = new Set();
            parsedRows = rawRows.map((raw, i) => {
                const data = rowToStudent(raw);
                const error = validate(data, seen);
                if (/^\d{6}$/.test(data.stuId)) seen.add(data.stuId);
                return { rowNumber: i + 2, data, error }; // +2: header row and 1-based rows
            });
            renderPreview();
        } catch (err) {
            Staff.showMsg($('file-message'), `Could not read the file: ${err.message}`);
        }
    }

    function renderPreview() {
        const valid = parsedRows.filter((r) => !r.error).length;
        const invalid = parsedRows.length - valid;
        $('preview-summary').textContent = `${parsedRows.length} row(s): ${valid} ready to import`
            + (invalid ? `, ${invalid} with problems (these will not be imported)` : '');
        $('import-btn').disabled = valid === 0;
        $('import-btn').textContent = `Import ${valid} student(s)`;

        $('preview-body').innerHTML = parsedRows.map(({ rowNumber, data: s, error }) => `
            <tr class="${error ? 'row-error' : ''}">
                <td>${rowNumber}</td>
                <td class="code-column">${Staff.escapeHtml(s.stuId)}</td>
                <td>${Staff.escapeHtml(`${s.lastName}, ${s.firstName} ${s.middleName}`.trim())}</td>
                <td>${Staff.escapeHtml(s.course)}</td>
                <td>${Staff.escapeHtml(s.yearLevel)}</td>
                <td>${Staff.escapeHtml(s.section)}</td>
                <td>${Staff.escapeHtml(s.birthday)}</td>
                <td class="hide-mobile">${Staff.escapeHtml(s.email)}</td>
                <td>${error ? `<span class="cell-error">${Staff.escapeHtml(error)}</span>` : '<span class="badge badge-ok">Ready</span>'}</td>
            </tr>`).join('');
        $('preview-card').classList.remove('hidden');
    }

    /* ── Import ── */

    async function runImport() {
        const toSend = parsedRows.filter((r) => !r.error);
        if (!toSend.length) return;

        const btn = $('import-btn');
        btn.disabled = true;
        btn.textContent = 'Importing...';
        try {
            const result = await apiFetch('/faculty/students/import', {
                method: 'POST',
                body: Staff.jsonBody({ rows: toSend.map((r) => r.data) }),
            });
            // Server rows are 1-based positions in what we sent; map them back to file rows.
            const fileRow = (n) => (toSend[n - 1] ? toSend[n - 1].rowNumber : n);
            const lines = [
                ...result.created.map((r) => ({ row: fileRow(r.row), stuId: r.stuId, text: 'Created', ok: true })),
                ...result.skipped.map((r) => ({ row: fileRow(r.row), stuId: r.stuId, text: `Skipped: ${r.message}` })),
                ...result.errors.map((r) => ({ row: fileRow(r.row), stuId: r.stuId, text: `Error: ${r.message}`, error: true })),
            ].sort((a, b) => a.row - b.row);

            $('result-summary').textContent = `${result.created.length} created, ${result.skipped.length} skipped, ${result.errors.length} failed.`;
            $('result-body').innerHTML = lines.map((l) => `
                <tr class="${l.error ? 'row-error' : ''}">
                    <td>${l.row}</td>
                    <td class="code-column">${Staff.escapeHtml(l.stuId)}</td>
                    <td>${l.ok ? '<span class="badge badge-ok">Created</span>' : Staff.escapeHtml(l.text)}</td>
                </tr>`).join('');
            $('result-card').classList.remove('hidden');
            $('preview-card').classList.add('hidden');
            $('import-file').value = '';
            parsedRows = [];
            $('result-card').scrollIntoView({ behavior: 'smooth', block: 'start' });
        } catch (err) {
            Staff.showMsg($('file-message'), `Import failed: ${err.message}`);
            btn.disabled = false;
            btn.textContent = 'Retry import';
        }
    }

    function downloadTemplate() {
        if (typeof XLSX === 'undefined') {
            Staff.showMsg($('file-message'), 'The spreadsheet library failed to load. Check your internet connection and reload.');
            return;
        }
        const sheet = XLSX.utils.aoa_to_sheet([
            FIELDS,
            ['240001', 'Juan', 'Santos', 'Dela Cruz', 'BSIT', '3', 'E', '2004-05-12', 'juan@example.com'],
        ]);
        sheet['!cols'] = FIELDS.map(() => ({ wch: 14 }));
        const wb = XLSX.utils.book_new();
        XLSX.utils.book_append_sheet(wb, sheet, 'Students');
        XLSX.writeFile(wb, 'iuep-student-import-template.xlsx');
    }

    /** Lets a file be dropped onto the picker; it is handed to the same change handler. */
    function initDropzone() {
        const zone = $('import-dropzone');
        const input = $('import-file');
        ['dragenter', 'dragover'].forEach((type) => zone.addEventListener(type, (e) => {
            e.preventDefault();
            zone.classList.add('dragging');
        }));
        ['dragleave', 'drop'].forEach((type) => zone.addEventListener(type, () => zone.classList.remove('dragging')));
        zone.addEventListener('drop', (e) => {
            e.preventDefault();
            if (!e.dataTransfer.files.length) return;
            input.files = e.dataTransfer.files;
            input.dispatchEvent(new Event('change'));
        });
    }

    async function init() {
        if (!getFacultySession()) return; // admin-layout.js redirects to login

        $('import-file').addEventListener('change', handleFile);
        initDropzone();
        $('import-btn').addEventListener('click', runImport);
        $('template-btn').addEventListener('click', downloadTemplate);

        try {
            const courses = await Staff.loadCourses();
            courseCodes = new Set(courses.map((c) => c.courseCode));
        } catch {
            // The server still validates courses; the preview just cannot flag them.
        }
    }

    return { init };
})();

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', FacultyImport.init);
} else {
    FacultyImport.init();
}
