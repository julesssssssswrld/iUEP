'use strict';

/**
 * @fileoverview ID Production page logic for the iUEP portal.
 * Manages the student ID application workflow:
 *   State 1: No ID → show placeholder, enable apply button
 *   State 2: Application in progress → show status bar
 *   State 3: ID ready/active → show full card, enable lost/damaged report
 *   Rejected: Show rejection banner, re-enable apply
 *
 * Now also renders the SVG ID card via id-card-svg.js and
 * enforces an auth guard for unauthenticated visitors.
 */

/* ──────────────────────────────────────────────
 *  Constants
 * ────────────────────────────────────────────── */

const STATUS_STEPS = ['uploaded', 'received', 'processing', 'completed', 'claimed'];

/**
 * Resolves the current student ID.
 * Uses session user if available, falls back to '202101' for demo.
 */
function getCurrentStudentId() {
    const user = (typeof getSessionUser === 'function') ? getSessionUser() : null;
    return user?.stu_id || '202101';
}

/* ──────────────────────────────────────────────
 *  DOM References (lazy-initialized)
 * ────────────────────────────────────────────── */

let DOM = {};

function cacheDom() {
    DOM = {
        container: document.getElementById('id-card-container'),
        svgTarget: document.getElementById('id-card-svg-target'),
        course: document.getElementById('id-course'),
        year: document.getElementById('id-year'),
        section: document.getElementById('id-section'),
        library: document.getElementById('id-library'),
        statusContainer: document.getElementById('id-status-container'),
        statusSteps: document.querySelectorAll('.id-status-step'),
        connectors: document.querySelectorAll('.step-connector'),
        rejectionBanner: document.getElementById('id-rejection-banner'),
        rejectionReason: document.getElementById('rejection-reason'),
        noRecord: document.getElementById('id-no-record'),
        readyNotice: document.getElementById('id-ready-notice'),
        applyBtn: document.getElementById('id-apply-btn'),
        lostBtn: document.getElementById('id-lost-btn'),
        claimedNotice: document.getElementById('id-claimed-notice'),
        formPopover: document.getElementById('id-application-form'),
        form: document.getElementById('id-form'),
        formClose: document.getElementById('id-form-close'),
        formCancel: document.getElementById('id-form-cancel'),
        formPhoto: document.getElementById('id-form-photo'),
        formCor: document.getElementById('id-form-cor'),
        formCorDrop: document.getElementById('id-form-cor-drop'),
        formCorPreview: document.getElementById('id-form-cor-preview'),
        formCorImage: document.getElementById('id-form-cor-image'),
        formCorName: document.getElementById('id-form-cor-name'),
        formCorSize: document.getElementById('id-form-cor-size'),
        formCorRemove: document.getElementById('id-form-cor-remove'),
        formLib: document.getElementById('id-form-lib'),
        formPhotoPreview: document.getElementById('id-form-photo-preview'),
        formPhotoCrop: document.getElementById('id-form-photo-crop'),
        formPhotoChange: document.getElementById('id-form-photo-change'),
        authGuard: document.getElementById('id-auth-guard'),
        content: document.getElementById('id-production-content'),
        fullscreenPopover: document.getElementById('id-fullscreen-popover'),
        fullscreenSvgTarget: document.getElementById('id-fullscreen-svg-target'),
        fullscreenClose: document.getElementById('id-fullscreen-close'),
        lostPopover: document.getElementById('id-lost-popover'),
        lostClose: document.getElementById('id-lost-close'),
        lostCancel: document.getElementById('id-lost-cancel'),
        lostForm: document.getElementById('id-lost-form'),
        lostReason: document.getElementById('id-lost-reason')
    };
}

/* ──────────────────────────────────────────────
 *  Auth Guard
 * ────────────────────────────────────────────── */

/**
 * Checks if a user is logged in. If not, shows the auth guard
 * and hides the page content.
 * @returns {boolean} True if user is authenticated.
 */
function checkAuth() {
    const user = (typeof getSessionUser === 'function') ? getSessionUser() : null;

    if (!user) {
        if (DOM.authGuard) DOM.authGuard.classList.remove('hidden');
        if (DOM.content) DOM.content.classList.add('hidden');
        return false;
    }

    if (DOM.authGuard) DOM.authGuard.classList.add('hidden');
    if (DOM.content) DOM.content.classList.remove('hidden');
    return true;
}

/* ──────────────────────────────────────────────
 *  SVG ID Card Rendering
 * ────────────────────────────────────────────── */

/** Cached UEP seal logo base64 (loaded once) */
let _logoBase64Cache = null;

/**
 * Loads the UEP seal as base64 (cached after first load).
 * @returns {Promise<string>} base64 data URI of the logo.
 */
async function loadLogoBase64() {
    if (_logoBase64Cache) return _logoBase64Cache;

    return new Promise((resolve) => {
        const img = new Image();
        img.crossOrigin = 'anonymous';
        img.onload = () => {
            const canvas = document.createElement('canvas');
            canvas.width = img.naturalWidth;
            canvas.height = img.naturalHeight;
            canvas.getContext('2d').drawImage(img, 0, 0);
            _logoBase64Cache = canvas.toDataURL('image/png');
            resolve(_logoBase64Cache);
        };
        img.onerror = () => resolve('');
        img.src = 'Figma/UEP Logo.png';
    });
}

/**
 * Builds the card data object from app/user data for SVG rendering.
 * Shared between renderSvgIdCard() and openFullscreenCard().
 * @param {Object|null} app - Application data
 * @returns {Promise<Object>} Card data for generateIdCardSVG()
 */
async function buildCardData(app) {
    const user = (typeof getSessionUser === 'function') ? getSessionUser() : null;
    const logoBase64 = await loadLogoBase64();

    const sourceUser = app?.first_name ? app : user;
    let studentName = 'STUDENT NAME';
    if (sourceUser) {
        const parts = [];
        if (sourceUser.first_name) parts.push(sourceUser.first_name.toUpperCase());
        if (sourceUser.middle_name) parts.push(sourceUser.middle_name.charAt(0).toUpperCase() + '.');
        if (sourceUser.last_name) parts.push(sourceUser.last_name.toUpperCase());
        studentName = parts.join(' ') || 'STUDENT NAME';
    }

    const activeCourse = app?.course || user?.course;
    const college = app?.college || getCollegeFromCourse(activeCourse) || 'COLLEGE OF SCIENCE';

    return {
        studentName,
        studentId: app?.student_id || user?.stu_id || '000000',
        course: activeCourse || 'BSIT',
        college,
        photoBase64: app?.photo_url || '',
        logoBase64,
    };
}

/**
 * Renders the SVG ID card into the target div using current session user data
 * and (optionally) application data.
 * @param {Object|null} app - Application data (photo, course, etc.)
 */
async function renderSvgIdCard(app) {
    if (!DOM.svgTarget || typeof generateIdCardSVG !== 'function') return;
    showIdCardLoading();
    DOM.svgTarget.innerHTML = generateIdCardSVG(await buildCardData(app));
}

/**
 * Tries to fetch and render the persistent digital ID.
 * If not found, renders a placeholder with the fallback message.
 */
async function loadPersistentDigitalId(fallbackMessage = 'No University ID on record') {
    showIdCardLoading();
    try {
        const stuId = getCurrentStudentId();
        const app = await apiFetch(`/id-application/${stuId}/digital-id`);
        if (app && app !== 'null') {
            renderSvgIdCard(app);
            _currentApp = app;
            DOM.svgTarget.classList.add('id-card-clickable');
        } else {
            showPlaceholder(fallbackMessage);
        }
    } catch (e) {
        console.error('Error fetching digital ID:', e);
        showPlaceholder(fallbackMessage);
    }
}

/**
 * Shows a loading skeleton in the SVG target area while the card loads.
 */
function showIdCardLoading() {
    if (!DOM.svgTarget) return;
    DOM.svgTarget.innerHTML = `
        <div class="id-card-skeleton" aria-busy="true" aria-label="Loading ID card">
            <div class="skeleton-pulse skeleton-photo"></div>
            <div class="skeleton-pulse skeleton-line skeleton-line-wide"></div>
            <div class="skeleton-pulse skeleton-line skeleton-line-narrow"></div>
            <div class="skeleton-pulse skeleton-line skeleton-line-mid"></div>
        </div>
    `;
}

function showPlaceholder(message = 'No ID on record') {
    if (!DOM.svgTarget) return;

    DOM.svgTarget.innerHTML = `
        <div class="id-card-placeholder">
            <svg xmlns="http://www.w3.org/2000/svg" height="48px" viewBox="0 -960 960 960" width="48px" fill="var(--text-secondary)">
                <path d="M560-440h200v-80H560v80Zm0-120h200v-80H560v80ZM200-320h320v-22q0-45-44-71.5T360-440q-72 0-116 26.5T200-342v22Zm160-160q33 0 56.5-23.5T440-560q0-33-23.5-56.5T360-640q-33 0-56.5 23.5T280-560q0 33 23.5 56.5T360-480ZM160-160q-33 0-56.5-23.5T80-240v-480q0-33 23.5-56.5T160-800h640q33 0 56.5 23.5T880-720v480q0 33-23.5 56.5T800-160H160Z"/>
            </svg>
            <p class="sub-text">${message}</p>
        </div>
    `;
}

/**
 * Course-to-college mapping (fetched from DB, cached after first load).
 * @type {Object<string, string>}
 */
let _courseCollegeMap = {};

/**
 * Fetches all course-to-college mappings from the API and caches them.
 * Call this once during initialization.
 */
async function loadCourseMap() {
    try {
        const courses = await apiFetch('/courses');
        _courseCollegeMap = {};
        for (const c of courses) {
            _courseCollegeMap[c.course_code.toUpperCase()] = c.college;
        }
    } catch (e) {
        console.error('Failed to load course map:', e);
    }
}

/**
 * Maps a course abbreviation to its parent college name.
 * Uses the cached map from the DB.
 * @param {string} course - Course abbreviation (e.g. "BSIT").
 * @returns {string} College name.
 */
function getCollegeFromCourse(course) {
    if (!course) return 'COLLEGE OF SCIENCE';
    return _courseCollegeMap[course.toUpperCase()] || 'COLLEGE OF SCIENCE';
}

/* ──────────────────────────────────────────────
 *  State Management
 * ────────────────────────────────────────────── */

/**
 * Fetches the latest ID application from the API.
 * @returns {Promise<Object|null>} Application data or null.
 */
async function getIdApplication() {
    try {
        const stuId = getCurrentStudentId();
        const result = await apiFetch(`/id-application/${stuId}`);
        // Backend returns string "null" when no application exists
        if (result === null || result === 'null' || result === undefined) return null;
        return result;
    } catch (e) {
        console.error('Error fetching ID application:', e);
        return null;
    }
}

/* ──────────────────────────────────────────────
 *  Rendering
 * ────────────────────────────────────────────── */

/**
 * Master render — reads state and updates the UI accordingly.
 */
async function renderIdPage() {
    const app = await getIdApplication();

    if (!app) {
        renderNoId();
    } else if (app.status === 'rejected') {
        renderRejected(app);
    } else if (app.status === 'claimed') {
        renderClaimed(app);
    } else if (app.status === 'completed') {
        renderCompleted(app);
    } else if (app.status === 'lost_requested') {
        renderLostRequested(app);
    } else if (app.status === 'lost_declined') {
        renderLostDeclined(app);
    } else if (app.status === 'lost') {
        renderLostApproved(app);
    } else {
        renderInProgress(app);
    }
}

/** State 1: No ID on record */
function renderNoId() {
    // Attempt to load digital ID from ledger, otherwise show placeholder
    loadPersistentDigitalId('No University ID on record');

    // Info values — pull from session user when no application exists
    const user = (typeof getSessionUser === 'function') ? getSessionUser() : null;
    DOM.course.textContent = user?.course || '—';
    DOM.year.textContent = user?.year_level || '—';
    DOM.section.textContent = user?.section || '—';
    DOM.library.textContent = '—';

    // Status — always visible, all steps inactive
    DOM.noRecord.classList.remove('hidden');
    DOM.readyNotice.classList.add('hidden');
    DOM.claimedNotice.classList.add('hidden');
    DOM.rejectionBanner.classList.add('hidden');

    // Buttons — apply enabled, lost disabled
    DOM.applyBtn.disabled = false;
    DOM.applyBtn.classList.remove('btn-disabled');
    DOM.lostBtn.disabled = true;
    DOM.lostBtn.classList.add('btn-disabled');

    // Reset status bar (all gray)
    DOM.statusSteps.forEach((step) => {
        step.classList.remove('active', 'completed', 'rejected');
    });
    DOM.connectors.forEach((c) => c.classList.remove('active'));
}

/** State 2 & 3: Application uploaded or processing */
function renderInProgress(app) {
    // Attempt to load digital ID from ledger, otherwise show placeholder
    loadPersistentDigitalId('ID application in progress...');
    populateCardInfo(app);

    DOM.noRecord.classList.add('hidden');
    DOM.readyNotice.classList.add('hidden');
    DOM.claimedNotice.classList.add('hidden');
    DOM.rejectionBanner.classList.add('hidden');

    updateStatusBar(app.status);

    // Buttons — both disabled during processing
    DOM.applyBtn.disabled = true;
    DOM.applyBtn.classList.add('btn-disabled');
    DOM.lostBtn.disabled = true;
    DOM.lostBtn.classList.add('btn-disabled');
}

/** State 3: ID completed — ready for pickup or claimed */
function renderCompleted(app) {
    // Only completed status shows the real SVG ID card
    renderSvgIdCard(app);
    populateCardInfo(app);

    // Make the card clickable for fullscreen view
    _currentApp = app;
    DOM.svgTarget.classList.add('id-card-clickable');

    DOM.noRecord.classList.add('hidden');
    DOM.readyNotice.classList.remove('hidden');
    DOM.claimedNotice.classList.add('hidden');
    DOM.rejectionBanner.classList.add('hidden');

    updateStatusBar('completed');

    // Apply disabled, lost disabled
    DOM.applyBtn.disabled = true;
    DOM.applyBtn.classList.add('btn-disabled');
    DOM.lostBtn.disabled = true;
    DOM.lostBtn.classList.add('btn-disabled');
}

/** State 4: ID claimed — student already picked it up */
function renderClaimed(app) {
    renderSvgIdCard(app);
    populateCardInfo(app);

    // Make the card clickable for fullscreen view
    _currentApp = app;
    DOM.svgTarget.classList.add('id-card-clickable');

    DOM.noRecord.classList.add('hidden');
    DOM.readyNotice.classList.add('hidden');
    DOM.claimedNotice.classList.remove('hidden');
    DOM.rejectionBanner.classList.add('hidden');

    updateStatusBar('claimed');

    // Apply disabled, lost enabled
    DOM.applyBtn.disabled = true;
    DOM.applyBtn.classList.add('btn-disabled');
    DOM.lostBtn.disabled = false;
    DOM.lostBtn.classList.remove('btn-disabled');
}

/** Rejected state */
function renderRejected(app) {
    // Attempt to load digital ID from ledger, otherwise show placeholder
    loadPersistentDigitalId('Application was rejected');
    populateCardInfo(app);

    DOM.noRecord.classList.add('hidden');
    DOM.readyNotice.classList.add('hidden');
    DOM.claimedNotice.classList.add('hidden');
    DOM.rejectionBanner.classList.remove('hidden');
    DOM.rejectionBanner.querySelector('strong').textContent = 'Rejected:';
    DOM.rejectionReason.textContent = app.rejection_reason || 'No reason provided.';

    // Reset status bar to show rejection
    DOM.statusSteps.forEach((step) => {
        step.classList.remove('active', 'completed');
        step.classList.add('rejected');
    });
    DOM.connectors.forEach((c) => {
        c.classList.remove('active');
        c.classList.add('rejected');
    });

    // Re-enable apply, lost disabled
    DOM.applyBtn.disabled = false;
    DOM.applyBtn.classList.remove('btn-disabled');
    DOM.lostBtn.disabled = true;
    DOM.lostBtn.classList.add('btn-disabled');
}

/** Lost Requested state */
function renderLostRequested(app) {
    loadPersistentDigitalId('Replacement Request Pending');
    populateCardInfo(app);

    DOM.noRecord.classList.add('hidden');
    DOM.readyNotice.classList.add('hidden');
    DOM.claimedNotice.classList.add('hidden');
    DOM.rejectionBanner.classList.remove('hidden'); // Repurpose banner for pending lost
    DOM.rejectionBanner.querySelector('strong').textContent = 'Replacement Request Pending:';
    DOM.rejectionReason.textContent = 'Your request is awaiting admin approval. Reason: ' + (app.lost_reason || '');

    // Reset status bar (all gray)
    DOM.statusSteps.forEach((step) => step.classList.remove('active', 'completed', 'rejected'));
    DOM.connectors.forEach((c) => c.classList.remove('active', 'rejected'));

    // Both disabled
    DOM.applyBtn.disabled = true;
    DOM.applyBtn.classList.add('btn-disabled');
    DOM.lostBtn.disabled = true;
    DOM.lostBtn.classList.add('btn-disabled');
}

/** Lost Declined state */
function renderLostDeclined(app) {
    loadPersistentDigitalId('Replacement Request Declined');
    populateCardInfo(app);

    DOM.noRecord.classList.add('hidden');
    DOM.readyNotice.classList.add('hidden');
    DOM.claimedNotice.classList.add('hidden');
    DOM.rejectionBanner.classList.remove('hidden');
    DOM.rejectionBanner.querySelector('strong').textContent = 'Replacement Request Declined:';
    DOM.rejectionReason.textContent = app.rejection_reason || 'No reason provided.';

    // Reset status bar
    DOM.statusSteps.forEach((step) => step.classList.remove('active', 'completed', 'rejected'));
    DOM.connectors.forEach((c) => c.classList.remove('active', 'rejected'));

    // Apply disabled, lost re-enabled (they can try requesting again)
    DOM.applyBtn.disabled = true;
    DOM.applyBtn.classList.add('btn-disabled');
    DOM.lostBtn.disabled = false;
    DOM.lostBtn.classList.remove('btn-disabled');
}

/** Lost Approved state — admin confirmed the ID is lost, student can re-apply */
function renderLostApproved(app) {
    loadPersistentDigitalId('ID Reported as Lost/Damaged');
    populateCardInfo(app);

    DOM.noRecord.classList.add('hidden');
    DOM.readyNotice.classList.add('hidden');
    DOM.claimedNotice.classList.add('hidden');
    DOM.rejectionBanner.classList.remove('hidden');
    DOM.rejectionBanner.querySelector('strong').textContent = 'ID Marked as Lost/Damaged:';
    DOM.rejectionReason.textContent = 'You may now apply for a replacement. Your digital ID stays available while the new card is made.';

    // Reset status bar
    DOM.statusSteps.forEach((step) => step.classList.remove('active', 'completed', 'rejected'));
    DOM.connectors.forEach((c) => c.classList.remove('active', 'rejected'));

    // Enable apply (for replacement), disable lost
    DOM.applyBtn.disabled = false;
    DOM.applyBtn.classList.remove('btn-disabled');
    DOM.lostBtn.disabled = true;
    DOM.lostBtn.classList.add('btn-disabled');
}

/**
 * Fills the info panel (right side) with application data.
 * Does NOT render the SVG card — that's handled per-state.
 * @param {Object} app - Application data.
 */
function populateCardInfo(app) {
    const user = (typeof getSessionUser === 'function') ? getSessionUser() : null;
    DOM.course.textContent = app.course || user?.course || '—';
    DOM.year.textContent = app.year_level || user?.year_level || '—';
    DOM.section.textContent = app.section || user?.section || '—';
    DOM.library.textContent = app.library_id || '—';
}

/**
 * Updates the step progress bar to reflect current status.
 * @param {string} currentStatus - One of: uploaded, received, processing, ready.
 */
function updateStatusBar(currentStatus) {
    const currentIdx = STATUS_STEPS.indexOf(currentStatus);

    DOM.statusSteps.forEach((stepEl, i) => {
        stepEl.classList.remove('active', 'completed', 'rejected');
        if (i < currentIdx) {
            stepEl.classList.add('completed');
        } else if (i === currentIdx) {
            stepEl.classList.add('active');
        }
    });

    DOM.connectors.forEach((connector, i) => {
        connector.classList.remove('active', 'rejected');
        if (i < currentIdx) {
            connector.classList.add('active');
        }
    });
}

/* ──────────────────────────────────────────────
 *  Application Form
 * ────────────────────────────────────────────── */

function openApplicationForm() {
    DOM.formPopover.showPopover();
    DOM.form.reset();
    clearIdPhoto();
    clearCor();

    // Populate student info fields from the current session user
    const user = (typeof getSessionUser === 'function') ? getSessionUser() : null;
    if (user) {
        const formFirstName = document.getElementById('id-form-first-name');
        const formMiddleName = document.getElementById('id-form-middle-name');
        const formLastName = document.getElementById('id-form-last-name');
        const formCourse = document.getElementById('id-form-course');
        const formYear = document.getElementById('id-form-year');
        const formSection = document.getElementById('id-form-section');
        if (formFirstName) formFirstName.value = user.first_name || '—';
        if (formMiddleName) formMiddleName.value = user.middle_name || '—';
        if (formLastName) formLastName.value = user.last_name || '—';
        if (formCourse) formCourse.value = user.course || '—';
        if (formYear) formYear.value = user.year_level || '—';
        if (formSection) formSection.value = user.section || '—';

        // Re-populate student ID (form.reset() wipes it back to the HTML default)
        const formStuIdEls = DOM.form.querySelectorAll('.display-stu-id');
        formStuIdEls.forEach((el) => { el.value = user.stu_id || '000000'; });
    }
}

function closeApplicationForm() {
    DOM.formPopover.hidePopover();
}

function showToast(message, isError = false) {
    const toast = document.getElementById('id-toast');
    if (!toast) {
        alert(message); // Fallback
        return;
    }
    toast.textContent = message;
    toast.style.color = isError ? '#ef4444' : 'var(--text-primary)';
    
    try {
        toast.showPopover();
        setTimeout(() => {
            try { toast.hidePopover(); } catch (e) {}
        }, 3000);
    } catch (e) {
        alert(message); // Fallback if popover not supported
    }
}

/**
 * Handles form submission: converts both images and sends the application.
 * @param {Event} e - Submit event.
 */
async function handleFormSubmit(e) {
    e.preventDefault();

    const corFile = DOM.formCor.files[0];
    const libraryId = DOM.formLib.value.trim();

    // The photo input is hidden, so the browser cannot report it as missing
    if (!_idPhoto) {
        showToast('Please choose an ID photo.', true);
        DOM.formPhotoPreview.focus();
        return;
    }

    if (!corFile || !libraryId) {
        return; // HTML5 validation will handle this
    }

    // Validate LID# format: LID#: XX-XX-XXX
    if (!/^LID#:\s?\d{2}-\d{2}-\d{3}$/.test(libraryId)) {
        showToast('Library ID must be in the format: LID#: 00-00-000', true);
        DOM.formLib.focus();
        return;
    }

    // Enter submitting state
    const submitBtn = document.getElementById('id-form-submit');
    const originalText = submitBtn.textContent;
    submitBtn.disabled = true;
    submitBtn.classList.add('btn-submitting');
    submitBtn.innerHTML = `<span class="btn-spinner"></span>Submitting...`;

    try {
        const photoBase64 = await toUploadDataUrl(_idPhoto, IMAGE_UPLOADS.idPhoto, _idPhotoCrop.getCrop());
        let corBase64;
        try {
            corBase64 = await toUploadDataUrl(corFile, IMAGE_UPLOADS.cor);
        } catch (err) {
            clearCor();
            DOM.formCor.focus();
            showToast(err.message, true);
            return;
        }

        const studentId = getCurrentStudentId();

        await apiFetch('/id-application', {
            method: 'POST',
            body: JSON.stringify({
                studentId,
                photoBase64,
                corBase64,
                libraryId,
            }),
        });

        closeApplicationForm();
        showToast('Application submitted successfully!');
        await renderIdPage();
    } catch (err) {
        console.error('Failed to submit application:', err);
        showToast(`Failed to submit application: ${err.message}`, true);
    } finally {
        // Restore button state
        submitBtn.disabled = false;
        submitBtn.classList.remove('btn-submitting');
        submitBtn.textContent = originalText;
    }
}

/**
 * Handles the "Report Lost / Damaged" flow.
 * Opens the popover form for the student to provide a reason.
 */
function handleLostId() {
    if (DOM.lostPopover) {
        DOM.lostPopover.showPopover();
        DOM.lostReason.value = '';
    }
}

function closeLostForm() {
    if (DOM.lostPopover) DOM.lostPopover.hidePopover();
}

async function handleLostFormSubmit(e) {
    e.preventDefault();
    const reason = DOM.lostReason.value.trim();
    if (!reason) return;

    try {
        const stuId = getCurrentStudentId();
        await apiFetch(`/id-application/${stuId}/report-lost`, {
            method: 'POST',
            body: JSON.stringify({ reason })
        });
        closeLostForm();
        showToast('Replacement request submitted. Awaiting admin approval.');
        await renderIdPage();
    } catch (err) {
        console.error('Failed to report lost ID:', err);
        alert('Failed to submit request: ' + err.message);
    }
}

/* ──────────────────────────────────────────────
 *  ID Photo
 * ────────────────────────────────────────────── */

/** The photo shown in the crop control, or null while none is chosen */
let _idPhoto = null;
let _idPhotoCrop = null;

/** Switches between the empty upload box and the crop control. */
function showIdPhotoCrop(visible) {
    DOM.formPhotoPreview.classList.toggle('hidden', visible);
    DOM.formPhotoCrop.classList.toggle('hidden', !visible);
    DOM.formPhotoChange.classList.toggle('hidden', !visible);
}

function clearIdPhoto() {
    _idPhoto = null;
    _idPhotoCrop.clear();
    DOM.formPhoto.value = '';
    showIdPhotoCrop(false);
}

async function handlePhotoChange() {
    const file = DOM.formPhoto.files[0];
    if (!file) return; // A cancelled file dialog keeps the current photo

    try {
        if (!await _idPhotoCrop.load(file)) return;
        _idPhoto = file;
        showIdPhotoCrop(true);
        _idPhotoCrop.focus();
    } catch (err) {
        clearIdPhoto();
        DOM.formPhotoPreview.focus();
        showToast(err.message, true);
    }
}

/* ──────────────────────────────────────────────
 *  COR Upload
 * ────────────────────────────────────────────── */

/** Counts COR choices, so a slow decode cannot replace a newer choice or undo a clear */
let _corRequest = 0;

function formatFileSize(bytes) {
    return bytes < 1024 * 1024
        ? `${Math.max(1, Math.round(bytes / 1024))} KB`
        : `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

/** Removes the chosen COR and shows the empty upload box again. */
function clearCor() {
    _corRequest += 1;
    const url = DOM.formCorImage.getAttribute('src');
    if (url) URL.revokeObjectURL(url);
    DOM.formCorImage.removeAttribute('src');
    DOM.formCor.value = '';
    DOM.formCorDrop.classList.remove('hidden', 'dragging');
    DOM.formCorPreview.classList.add('hidden');
}

async function handleCorChange() {
    const file = DOM.formCor.files[0];
    if (!file) {
        clearCor();
        return;
    }

    const request = ++_corRequest;
    try {
        const { url } = await loadImageFile(file);
        if (request !== _corRequest) {
            URL.revokeObjectURL(url);
            return;
        }
        DOM.formCorImage.src = url;
        DOM.formCorName.textContent = file.name;
        DOM.formCorName.title = file.name;
        DOM.formCorSize.textContent = formatFileSize(file.size);
        DOM.formCorDrop.classList.add('hidden');
        DOM.formCorPreview.classList.remove('hidden');
        DOM.formCorRemove.focus();
    } catch (err) {
        if (request !== _corRequest) return;
        clearCor();
        DOM.formCor.focus();
        showToast(err.message, true);
    }
}

/* ──────────────────────────────────────────────
 *  Fullscreen ID Card Popover
 * ────────────────────────────────────────────── */

/** Holds the current completed app data for fullscreen rendering */
let _currentApp = null;

/**
 * Opens the fullscreen popover and renders the SVG card at large scale.
 */
async function openFullscreenCard() {
    if (!_currentApp || !DOM.fullscreenPopover) return;

    DOM.fullscreenSvgTarget.innerHTML = generateIdCardSVG(await buildCardData(_currentApp));
    DOM.fullscreenPopover.showPopover();
}

function closeFullscreenCard() {
    if (DOM.fullscreenPopover) DOM.fullscreenPopover.hidePopover();
}

/* ──────────────────────────────────────────────
 *  Event Binding & Initialization
 * ────────────────────────────────────────────── */

async function initIdProduction() {
    cacheDom();

    // Auth guard — stop initialization if not logged in
    if (!checkAuth()) return;

    // Load course→college mapping from DB (cached for session)
    await loadCourseMap();

    // Buttons
    DOM.applyBtn.addEventListener('click', openApplicationForm);
    DOM.lostBtn.addEventListener('click', handleLostId);
    DOM.formClose.addEventListener('click', closeApplicationForm);
    DOM.formCancel.addEventListener('click', closeApplicationForm);
    DOM.form.addEventListener('submit', handleFormSubmit);

    // ID photo upload and crop
    _idPhotoCrop = createImageCrop(DOM.formPhotoCrop);
    DOM.formPhoto.addEventListener('change', handlePhotoChange);
    DOM.formPhotoPreview.addEventListener('click', () => DOM.formPhoto.click());
    DOM.formPhotoChange.addEventListener('click', () => DOM.formPhoto.click());

    // COR upload and preview
    DOM.formCor.addEventListener('change', handleCorChange);
    DOM.formCor.addEventListener('dragenter', () => DOM.formCorDrop.classList.add('dragging'));
    ['dragleave', 'drop'].forEach((type) => {
        DOM.formCor.addEventListener(type, () => DOM.formCorDrop.classList.remove('dragging'));
    });
    DOM.formCorRemove.addEventListener('click', () => {
        clearCor();
        DOM.formCor.focus();
    });

    // Lost ID form binding
    if (DOM.lostClose) DOM.lostClose.addEventListener('click', closeLostForm);
    if (DOM.lostCancel) DOM.lostCancel.addEventListener('click', closeLostForm);
    if (DOM.lostForm) DOM.lostForm.addEventListener('submit', handleLostFormSubmit);

    // Library ID input mask: auto-format to LID#: XX-XX-XXX
    DOM.formLib.addEventListener('input', (e) => {
        let raw = e.target.value.replace(/[^0-9]/g, ''); // digits only
        if (raw.length > 7) raw = raw.slice(0, 7);
        let formatted = 'LID#: ';
        if (raw.length > 0) formatted += raw.slice(0, 2);
        if (raw.length > 2) formatted += '-' + raw.slice(2, 4);
        if (raw.length > 4) formatted += '-' + raw.slice(4, 7);
        e.target.value = formatted;
    });

    // Render initial state
    renderIdPage();

    // Fullscreen card popover
    DOM.svgTarget.addEventListener('click', openFullscreenCard);
    DOM.fullscreenClose.addEventListener('click', closeFullscreenCard);
}

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', initIdProduction);
} else {
    initIdProduction();
}

// Listen for real-time WebSocket updates
document.addEventListener('idStatusUpdated', (e) => {
    renderIdPage();
});
