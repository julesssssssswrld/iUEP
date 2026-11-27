'use strict';

/**
 * @fileoverview Faculty account page: profile summary, password change and logout.
 */

const FacultyAccount = (() => {
    const $ = (id) => document.getElementById(id);

    async function loadProfile() {
        try {
            const me = await apiFetch('/faculty/me');
            $('a-name').textContent = [me.firstName, me.lastName].filter(Boolean).join(' ') || '—';
            $('a-username').textContent = me.username || '—';
            $('a-department').textContent = me.department || '—';
            $('a-email').textContent = me.email || '—';
        } catch (err) {
            Staff.showMsg($('password-message'), `Could not load your profile: ${err.message}`);
        }
    }

    async function changePassword(e) {
        e.preventDefault();
        const msg = $('password-message');
        Staff.clearMsg(msg);

        const currentPassword = $('current-password').value;
        const newPassword = $('new-password').value;
        const confirm = $('confirm-password').value;

        if (!currentPassword) return Staff.showMsg(msg, 'Enter your current password.');
        if (newPassword.length < 8 || newPassword.length > 72) return Staff.showMsg(msg, 'New password must be 8-72 characters.');
        if (newPassword !== confirm) return Staff.showMsg(msg, 'The new passwords do not match.');
        if (newPassword === currentPassword) return Staff.showMsg(msg, 'The new password must be different.');

        const btn = $('password-submit');
        btn.disabled = true;
        try {
            await apiFetch('/faculty/me/password', {
                method: 'PATCH',
                body: Staff.jsonBody({ currentPassword, newPassword }),
            });
            e.target.reset();
            Staff.showMsg(msg, 'Password updated.', 'success');
        } catch (err) {
            Staff.showMsg(msg, err.message);
        } finally {
            btn.disabled = false;
        }
    }

    function init() {
        if (!getFacultySession()) return; // admin-layout.js redirects to login
        $('password-form').addEventListener('submit', changePassword);
        $('logout-btn').addEventListener('click', () => adminLogout());
        loadProfile();
    }

    return { init };
})();

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', FacultyAccount.init);
} else {
    FacultyAccount.init();
}
