'use strict';

/**
 * @fileoverview Account settings logic for the iUEP portal.
 * Handles profile image upload, username changes (persisted to DB),
 * password changes (with email verification gate), and preference persistence.
 */

/* ──────────────────────────────────────────────
 *  DOM References
 * ────────────────────────────────────────────── */

let settingsDOM = {};

/** Unsaved picture change: undefined = none, null = remove, string = new image as a data URL. */
let _pendingProfilePic;

function cacheSettingsDom() {
    settingsDOM = {
        profileImg: document.querySelector('#profile-image-container img'),
        uploadBtn: document.getElementById('upload-photo-btn'),
        removeBtn: document.getElementById('remove-photo-btn'),
        fileInput: document.getElementById('profile-photo-input'),
        cropPopover: document.getElementById('photo-crop-popover'),
        cropUseBtn: document.getElementById('photo-crop-use'),
        username: document.getElementById('settings-username'),
        stuId: document.getElementById('settings-stu-id'),
        firstName: document.getElementById('settings-first-name'),
        lastName: document.getElementById('settings-last-name'),
        middleName: document.getElementById('settings-middle-name'),
        darkModeToggle: document.getElementById('dark-mode-toggle'),
        saveBtn: document.getElementById('save-settings-btn'),
        savePopover: document.getElementById('save-confirmation'),

        // Password change
        pwEmailDisplay: document.getElementById('pw-email-display'),
        pwSendCodeBtn: document.getElementById('pw-send-code-btn'),
        pwOtpInput: document.getElementById('pw-otp-input'),
        pwVerifyOtpBtn: document.getElementById('pw-verify-otp-btn'),
        pwVerifyMessage: document.getElementById('pw-verify-message'),
        pwVerifyGate: document.getElementById('pw-verify-gate'),
        pwChangeForm: document.getElementById('pw-change-form'),
        pwCurrent: document.getElementById('pw-current'),
        pwNew: document.getElementById('pw-new'),
        pwConfirm: document.getElementById('pw-confirm'),
        pwSaveBtn: document.getElementById('pw-save-btn'),
        pwChangeMessage: document.getElementById('pw-change-message'),
    };
}

/* ──────────────────────────────────────────────
 *  Inline Message Helpers
 * ────────────────────────────────────────────── */

function showInlineMsg(el, text, type = 'error') {
    el.textContent = text;
    el.className = `settings-inline-message show ${type}`;
}

function hideInlineMsg(el) {
    el.className = 'settings-inline-message';
    el.textContent = '';
}

/* ──────────────────────────────────────────────
 *  Unsaved Changes
 * ────────────────────────────────────────────── */

/** Enables Save Changes only while the username or picture differs from what is saved. */
function updateSaveButton() {
    const user = getSessionUser();
    const usernameChanged = !!user && settingsDOM.username.value.trim() !== (user.username || '');
    // Removing a picture that was never there changes nothing
    const pictureChanged = !!user && _pendingProfilePic !== undefined
        && (_pendingProfilePic !== null || !!user.profile_pic);
    settingsDOM.saveBtn.disabled = !usernameChanged && !pictureChanged;
}

/* ──────────────────────────────────────────────
 *  Load Settings
 * ────────────────────────────────────────────── */

async function loadSettings() {
    const currentUser = (typeof getSessionUser === 'function') ? getSessionUser() : null;
    const savedSettings = getStorage('iUEP_settings', {});

    // Pre-fill from session immediately (prevents flash of empty fields)
    settingsDOM.stuId.value = currentUser?.stu_id || '';
    settingsDOM.firstName.value = currentUser?.first_name || '';
    settingsDOM.middleName.value = currentUser?.middle_name || '';
    settingsDOM.lastName.value = currentUser?.last_name || '';
    settingsDOM.username.value = currentUser?.username || '';

    // Fetch latest user data from DB to ensure username is current
    if (currentUser?.stu_id) {
        try {
            const freshUser = await apiFetch(`/users/${currentUser.stu_id}`);
            if (freshUser) {
                settingsDOM.username.value = freshUser.username || '';
                settingsDOM.firstName.value = freshUser.first_name || '';
                settingsDOM.middleName.value = freshUser.middle_name || '';
                settingsDOM.lastName.value = freshUser.last_name || '';

                // Sync session with fresh DB data
                currentUser.username = freshUser.username;
                currentUser.first_name = freshUser.first_name;
                currentUser.last_name = freshUser.last_name;
                currentUser.profile_pic = freshUser.profile_pic || null;
                setSessionUser(currentUser);

                // Profile image from DB (unless the user has already picked another)
                if (_pendingProfilePic === undefined) {
                    settingsDOM.profileImg.src = freshUser.profile_pic || PLACEHOLDER_IMG;
                }
            }
        } catch (err) {
            console.warn('[Settings] Could not fetch fresh user data:', err.message);
        }
    }

    // Fallback profile image from session if API didn't load
    if (!settingsDOM.profileImg.src || settingsDOM.profileImg.src.endsWith('R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7')) {
        settingsDOM.profileImg.src = currentUser?.profile_pic || PLACEHOLDER_IMG;
    }

    updateSaveButton();

    // Dark mode toggle
    const theme = localStorage.getItem('theme') || 'light';
    settingsDOM.darkModeToggle.checked = theme === 'dark';

    // Email display (masked)
    if (currentUser?.stu_id) {
        loadMaskedEmail(currentUser.stu_id);
    }
}

/** Cached full email for OTP sending */
let _settingsUserEmail = null;

async function loadMaskedEmail(stuId) {
    try {
        const user = await apiFetch(`/users/${stuId}`);
        if (user?.email) {
            _settingsUserEmail = user.email;
            const [local, domain] = user.email.split('@');
            settingsDOM.pwEmailDisplay.value = local.charAt(0) + '***@' + domain;
        } else {
            settingsDOM.pwEmailDisplay.value = 'No email on file';
            settingsDOM.pwSendCodeBtn.disabled = true;
        }
    } catch {
        settingsDOM.pwEmailDisplay.value = 'Unable to load';
        settingsDOM.pwSendCodeBtn.disabled = true;
    }
}

/* ──────────────────────────────────────────────
 *  Profile Image
 * ────────────────────────────────────────────── */

/** Crop control inside the "Position your photo" popup. */
let _profileCrop;

function handleProfileUpload() {
    settingsDOM.fileInput.click();
}

/** Opens the crop popup on the chosen file. */
async function handleProfileFileChange() {
    const file = settingsDOM.fileInput.files[0];
    if (!file) return;

    try {
        if (!await _profileCrop.load(file)) return;
    } catch (err) {
        settingsDOM.fileInput.value = '';
        alert(err.message);
        return;
    }
    settingsDOM.cropPopover.showPopover();
    _profileCrop.focus();
}

/** Takes the framed square as the new, still unsaved, picture. */
async function handleProfileCropUse() {
    const file = settingsDOM.fileInput.files[0];
    const crop = _profileCrop.getCrop();
    if (!file || !crop) return;

    const picture = await toUploadDataUrl(file, IMAGE_UPLOADS.profilePicture, crop);
    // The popup was closed while the picture was converting
    if (settingsDOM.fileInput.files[0] !== file) return;

    settingsDOM.profileImg.src = picture;
    _pendingProfilePic = picture;
    updateSaveButton();
    settingsDOM.cropPopover.hidePopover();
}

/** Runs however the popup closes, and lets the same file be chosen again. */
function handleCropPopupToggle(event) {
    if (event.newState !== 'closed') return;
    _profileCrop.clear();
    settingsDOM.fileInput.value = '';
}

function handleProfileRemove() {
    settingsDOM.profileImg.src = PLACEHOLDER_IMG;
    settingsDOM.fileInput.value = '';
    _pendingProfilePic = null;
    updateSaveButton();
}

/* ──────────────────────────────────────────────
 *  Dark Mode Toggle
 * ────────────────────────────────────────────── */

function handleDarkModeToggle() {
    const isDark = settingsDOM.darkModeToggle.checked;
    const theme = isDark ? 'dark' : 'light';
    document.documentElement.setAttribute('data-theme', theme);
    localStorage.setItem('theme', theme);

    if (typeof updateThemeIcons === 'function') {
        updateThemeIcons(theme);
    }
}

/* ──────────────────────────────────────────────
 *  Save (Username + Profile Pic → DB + session)
 * ────────────────────────────────────────────── */

async function saveSettings() {
    const currentUser = (typeof getSessionUser === 'function') ? getSessionUser() : null;
    if (!currentUser) return;

    const newUsername = settingsDOM.username.value.trim();

    // Validate
    if (!newUsername || newUsername.length < 3) {
        alert('Username must be at least 3 characters.');
        settingsDOM.username.focus();
        return;
    }

    settingsDOM.saveBtn.disabled = true;
    settingsDOM.saveBtn.textContent = 'Saving...';

    try {
        // Update username in DB if changed
        if (newUsername !== currentUser.username) {
            await apiFetch(`/users/${currentUser.stu_id}/username`, {
                method: 'PATCH',
                body: JSON.stringify({ username: newUsername }),
            });
        }

        // Upload or remove the profile picture, only if it was changed.
        // The server stores the file and answers with its link.
        if (_pendingProfilePic !== undefined) {
            const saved = await apiFetch(`/users/${currentUser.stu_id}/profile-pic`, {
                method: 'PATCH',
                body: JSON.stringify({ profilePic: _pendingProfilePic }),
            });
            currentUser.profile_pic = saved.profile_pic || null;
            _pendingProfilePic = undefined;
        }

        // Update session
        currentUser.username = newUsername;
        setSessionUser(currentUser);

        // Show toast
        settingsDOM.savePopover.showPopover();
        setTimeout(() => {
            try { settingsDOM.savePopover.hidePopover(); } catch (_) {}
        }, 2500);

        // Refresh header
        if (typeof updateUserInfo === 'function') {
            updateUserInfo();
        }

    } catch (err) {
        alert(err.message || 'Failed to save settings.');
    } finally {
        settingsDOM.saveBtn.textContent = 'Save Changes';
        updateSaveButton();
    }
}

/* ──────────────────────────────────────────────
 *  Password Change — Email Verification Gate
 * ────────────────────────────────────────────── */

async function handleSendCode() {
    hideInlineMsg(settingsDOM.pwVerifyMessage);

    if (!_settingsUserEmail) {
        showInlineMsg(settingsDOM.pwVerifyMessage, 'No email on file. Contact an administrator.');
        return;
    }

    settingsDOM.pwSendCodeBtn.disabled = true;
    settingsDOM.pwSendCodeBtn.textContent = 'Sending...';

    try {
        await apiFetch('/auth/send-otp', {
            method: 'POST',
            body: JSON.stringify({ email: _settingsUserEmail, purpose: 'password_change' }),
        });

        showInlineMsg(settingsDOM.pwVerifyMessage, 'Verification code sent to your email!', 'info');
        settingsDOM.pwOtpInput.disabled = false;
        settingsDOM.pwVerifyOtpBtn.disabled = false;
        settingsDOM.pwSendCodeBtn.textContent = 'Resend';
        settingsDOM.pwSendCodeBtn.disabled = false;
        settingsDOM.pwOtpInput.focus();
    } catch (err) {
        showInlineMsg(settingsDOM.pwVerifyMessage, err.message || 'Failed to send code.');
        settingsDOM.pwSendCodeBtn.disabled = false;
        settingsDOM.pwSendCodeBtn.textContent = 'Send Code';
    }
}

async function handleVerifyOtp() {
    hideInlineMsg(settingsDOM.pwVerifyMessage);
    const code = settingsDOM.pwOtpInput.value.trim();

    if (!/^\d{6}$/.test(code)) {
        showInlineMsg(settingsDOM.pwVerifyMessage, 'Please enter a 6-digit code.');
        settingsDOM.pwOtpInput.focus();
        return;
    }

    settingsDOM.pwVerifyOtpBtn.disabled = true;
    settingsDOM.pwVerifyOtpBtn.textContent = 'Verifying...';

    try {
        await apiFetch('/auth/verify-otp', {
            method: 'POST',
            body: JSON.stringify({ email: _settingsUserEmail, code, purpose: 'password_change' }),
        });

        settingsDOM.pwOtpInput.disabled = true;
        settingsDOM.pwVerifyOtpBtn.disabled = true;
        settingsDOM.pwSendCodeBtn.disabled = true;
        showInlineMsg(settingsDOM.pwVerifyMessage, 'Identity verified! You can now change your password.', 'success');

        // Show password form
        settingsDOM.pwVerifyGate.style.display = 'none';
        settingsDOM.pwChangeForm.style.display = '';
        settingsDOM.pwCurrent.focus();
    } catch (err) {
        showInlineMsg(settingsDOM.pwVerifyMessage, err.message || 'Invalid or expired code.');
        settingsDOM.pwVerifyOtpBtn.disabled = false;
        settingsDOM.pwVerifyOtpBtn.textContent = 'Verify';
    }
}

async function handlePasswordSave() {
    hideInlineMsg(settingsDOM.pwChangeMessage);
    const currentUser = (typeof getSessionUser === 'function') ? getSessionUser() : null;
    if (!currentUser) return;

    const currentPw = settingsDOM.pwCurrent.value;
    const newPw = settingsDOM.pwNew.value;
    const confirmPw = settingsDOM.pwConfirm.value;

    if (!currentPw) {
        showInlineMsg(settingsDOM.pwChangeMessage, 'Please enter your current password.');
        settingsDOM.pwCurrent.focus();
        return;
    }
    if (newPw.length < 8) {
        showInlineMsg(settingsDOM.pwChangeMessage, 'New password must be at least 8 characters.');
        settingsDOM.pwNew.focus();
        return;
    }
    if (newPw !== confirmPw) {
        showInlineMsg(settingsDOM.pwChangeMessage, 'Passwords do not match.');
        settingsDOM.pwConfirm.focus();
        return;
    }

    settingsDOM.pwSaveBtn.disabled = true;
    settingsDOM.pwSaveBtn.textContent = 'Updating...';

    try {
        await apiFetch(`/users/${currentUser.stu_id}/password`, {
            method: 'PATCH',
            body: JSON.stringify({ currentPassword: currentPw, newPassword: newPw }),
        });

        showInlineMsg(settingsDOM.pwChangeMessage, 'Password updated successfully!', 'success');
        settingsDOM.pwCurrent.value = '';
        settingsDOM.pwNew.value = '';
        settingsDOM.pwConfirm.value = '';

    } catch (err) {
        showInlineMsg(settingsDOM.pwChangeMessage, err.message || 'Failed to update password.');
    } finally {
        settingsDOM.pwSaveBtn.disabled = false;
        settingsDOM.pwSaveBtn.textContent = 'Update Password';
    }
}

/* ──────────────────────────────────────────────
 *  Initialization
 * ────────────────────────────────────────────── */

function initSettings() {
    cacheSettingsDom();

    // Profile events
    settingsDOM.uploadBtn.addEventListener('click', handleProfileUpload);
    settingsDOM.fileInput.addEventListener('change', handleProfileFileChange);
    _profileCrop = createImageCrop(document.getElementById('photo-crop'), { circle: true });
    settingsDOM.cropUseBtn.addEventListener('click', handleProfileCropUse);
    settingsDOM.cropPopover.addEventListener('beforetoggle', handleCropPopupToggle);
    settingsDOM.removeBtn.addEventListener('click', handleProfileRemove);
    settingsDOM.darkModeToggle.addEventListener('change', handleDarkModeToggle);
    settingsDOM.saveBtn.addEventListener('click', saveSettings);
    settingsDOM.username.addEventListener('input', updateSaveButton);

    // Password change events
    settingsDOM.pwSendCodeBtn.addEventListener('click', handleSendCode);
    settingsDOM.pwOtpInput.addEventListener('input', () => {
        settingsDOM.pwOtpInput.value = settingsDOM.pwOtpInput.value.replace(/\D/g, '').slice(0, 6);
    });
    settingsDOM.pwVerifyOtpBtn.addEventListener('click', handleVerifyOtp);
    settingsDOM.pwSaveBtn.addEventListener('click', handlePasswordSave);

    loadSettings();
}

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', initSettings);
} else {
    initSettings();
}
