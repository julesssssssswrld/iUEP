'use strict';

/**
 * @fileoverview Converts a chosen image into the compressed JPEG data URL sent to the server.
 */

/** Matches the limits ImageStorage applies on the server. */
const IMAGE_UPLOADS = {
    idPhoto: { maxSide: 800, quality: 0.8, square: true },
    cor: { maxSide: 1600, quality: 0.8, square: false },
    profilePicture: { maxSide: 256, quality: 0.85, square: true },
};

/**
 * Decodes an image file. The caller revokes the returned object URL when done with the image.
 * @param {File} file
 * @returns {Promise<{img: HTMLImageElement, url: string}>}
 */
function loadImageFile(file) {
    return new Promise((resolve, reject) => {
        const img = new Image();
        const url = URL.createObjectURL(file);
        img.onload = () => resolve({ img, url });
        img.onerror = () => {
            URL.revokeObjectURL(url);
            reject(new Error('Could not load image. Please try a different file.'));
        };
        img.src = url;
    });
}

/**
 * Crops, shrinks and re-encodes an image. Transparent areas become white.
 * @param {File} file
 * @param {{maxSide: number, quality: number, square: boolean}} upload - One of IMAGE_UPLOADS.
 * @param {{x: number, y: number, width: number, height: number}} [crop] - In pixels of the upright image.
 * @returns {Promise<string>} JPEG data URL.
 */
async function toUploadDataUrl(file, upload, crop) {
    const { img, url } = await loadImageFile(file);
    try {
        const { naturalWidth: width, naturalHeight: height } = img;
        const side = Math.min(width, height);
        const area = crop || (upload.square
            ? { x: (width - side) / 2, y: (height - side) / 2, width: side, height: side }
            : { x: 0, y: 0, width, height });
        const scale = Math.min(1, upload.maxSide / Math.max(area.width, area.height));

        const canvas = document.createElement('canvas');
        canvas.width = Math.max(1, Math.round(area.width * scale));
        canvas.height = Math.max(1, Math.round(area.height * scale));
        const ctx = canvas.getContext('2d');
        ctx.fillStyle = '#FFFFFF';
        ctx.fillRect(0, 0, canvas.width, canvas.height);
        ctx.imageSmoothingQuality = 'high';
        ctx.drawImage(img, area.x, area.y, area.width, area.height, 0, 0, canvas.width, canvas.height);
        return canvas.toDataURL('image/jpeg', upload.quality);
    } finally {
        URL.revokeObjectURL(url);
    }
}
