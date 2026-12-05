'use strict';

/**
 * @fileoverview Square crop control for a chosen photo. The photo can be dragged, clicked to
 * center a spot, moved with the arrow keys and zoomed with a slider. Requires image-upload.js.
 */

/** Direction the crop area moves for each key, so that the photo moves the way the arrow points. */
const CROP_ARROW_STEPS = {
    ArrowLeft: [1, 0],
    ArrowRight: [-1, 0],
    ArrowUp: [0, 1],
    ArrowDown: [0, -1],
};

/**
 * Builds the control inside {@code container}.
 * @param {HTMLElement} container
 * @param {{circle?: boolean}} [options] - circle shades everything outside a round picture.
 */
function createImageCrop(container, { circle = false } = {}) {
    const view = document.createElement('div');
    view.className = circle ? 'image-crop-view image-crop-circle' : 'image-crop-view';
    view.tabIndex = 0;
    view.setAttribute('role', 'group');
    view.setAttribute('aria-label', 'Photo position. Use the arrow keys to move the photo.');

    const zoom = document.createElement('input');
    zoom.type = 'range';
    zoom.min = '1';
    zoom.max = '3';
    zoom.step = '0.01';
    zoom.value = '1';
    const zoomLabel = document.createElement('label');
    zoomLabel.className = 'image-crop-zoom';
    zoomLabel.append('Zoom', zoom);

    container.classList.add('image-crop');
    container.append(view, zoomLabel);

    let photo = null;
    let center = { x: 0, y: 0 };
    let press = null;
    let latestRequest = 0;

    /** Side of the cropped square, in image pixels. */
    const cropSide = () => Math.min(photo.img.naturalWidth, photo.img.naturalHeight) / Number(zoom.value);
    const clamp = (value, min, max) => Math.min(Math.max(value, min), max);

    function getCrop() {
        if (!photo) return null;
        const side = cropSide();
        return { x: center.x - side / 2, y: center.y - side / 2, width: side, height: side };
    }

    /** Centers the crop on the given image point, as far as the image edges allow. */
    function moveTo(x, y) {
        const half = cropSide() / 2;
        center = {
            x: clamp(x, half, photo.img.naturalWidth - half),
            y: clamp(y, half, photo.img.naturalHeight - half),
        };
        const crop = getCrop();
        // Percentages of the square view, so the position holds at any size and while hidden
        Object.assign(photo.img.style, {
            width: `${photo.img.naturalWidth / crop.width * 100}%`,
            height: `${photo.img.naturalHeight / crop.height * 100}%`,
            left: `${-crop.x / crop.width * 100}%`,
            top: `${-crop.y / crop.height * 100}%`,
        });
    }

    function clear() {
        latestRequest += 1;
        if (photo) URL.revokeObjectURL(photo.url);
        photo = null;
        press = null;
        zoom.value = '1';
        view.replaceChildren();
    }

    /**
     * Shows a new photo, centered and unzoomed.
     * @returns {Promise<boolean>} false if a later load or clear took over while decoding.
     */
    async function load(file) {
        const request = ++latestRequest;
        let loaded;
        try {
            loaded = await loadImageFile(file);
        } catch (error) {
            if (request !== latestRequest) return false;
            clear();
            throw error;
        }
        if (request !== latestRequest) {
            URL.revokeObjectURL(loaded.url);
            return false;
        }
        clear();
        photo = loaded;
        photo.img.alt = '';
        view.append(photo.img);
        moveTo(photo.img.naturalWidth / 2, photo.img.naturalHeight / 2);
        return true;
    }

    view.addEventListener('pointerdown', (event) => {
        if (!photo || !event.isPrimary || event.button !== 0) return;
        view.setPointerCapture(event.pointerId);
        press = { id: event.pointerId, x: event.clientX, y: event.clientY, center, moved: false };
    });

    view.addEventListener('pointermove', (event) => {
        if (press?.id !== event.pointerId) return;
        const dx = event.clientX - press.x;
        const dy = event.clientY - press.y;
        press.moved ||= Math.hypot(dx, dy) >= 4;
        if (!press.moved) return;
        const scale = cropSide() / view.clientWidth;
        moveTo(press.center.x - dx * scale, press.center.y - dy * scale);
    });

    view.addEventListener('pointerup', (event) => {
        if (press?.id !== event.pointerId) return;
        if (!press.moved) {
            const rect = view.getBoundingClientRect();
            const scale = cropSide() / rect.width;
            moveTo(center.x + (event.clientX - rect.left - rect.width / 2) * scale,
                center.y + (event.clientY - rect.top - rect.height / 2) * scale);
        }
        press = null;
    });

    view.addEventListener('pointercancel', () => { press = null; });

    view.addEventListener('keydown', (event) => {
        const step = CROP_ARROW_STEPS[event.key];
        if (!step || !photo) return;
        event.preventDefault();
        const distance = cropSide() * 0.05;
        moveTo(center.x + step[0] * distance, center.y + step[1] * distance);
    });

    zoom.addEventListener('input', () => {
        if (photo) moveTo(center.x, center.y);
    });

    return { load, getCrop, clear, focus: () => view.focus() };
}
