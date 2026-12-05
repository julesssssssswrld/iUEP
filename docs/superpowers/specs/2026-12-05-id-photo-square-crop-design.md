# Shared image upload pipeline and square photo crop

## Intent

The admin's Review Application popup shows the ID photo in a tall box (5.4:8.56), so wider
photos get empty bars above and below. The ID card shows the photo as a square. Every image a
user uploads should go through the same convert-and-compress steps in the browser and again on
the server, and ID photos and profile pictures should also be cropped square.

## Goals

- One browser function and one server class handle all image uploads: ID photo, COR and profile
  picture.
- The user chooses the square crop of the ID photo and the profile picture.
- Transparent areas of a PNG become white.
- The server produces the same kind of file even if a request skips the browser form.
- The review popup and the upload form show the ID photo as a square with no bars.

Not included: cropping the COR, changing the ID card layout, rewriting files already uploaded.
The faculty import takes spreadsheets, not images.

## Approaches

For the square crop:

- **Adjustable crop (picked):** the user drags and zooms inside a square. Faces that are off
  center can be kept in frame. Needs a small crop control.
- **Automatic center crop:** least code, but can cut off a head with no way to fix it.

A crop library was not considered necessary: one fixed square with pan and zoom is small enough
to write with a canvas and pointer events, and the pages use no build step.

For the pipeline, each side gets one shared implementation with per-upload settings. Compressing
only on the server would send full-size files over the network, and compressing only in the
browser would not cover requests made without it.

## Pipeline settings

| Upload          | Shape                  | Longest side | JPEG quality |
|-----------------|------------------------|--------------|--------------|
| ID photo        | cropped square         | 800 px       | 0.8          |
| COR             | original               | 1600 px      | 0.8          |
| Profile picture | cropped square         | 256 px       | 0.85         |

Images are never enlarged.

## Browser (`image-upload.js`)

One function takes a file, an upload's settings and an optional crop rectangle. It draws the
image onto a white canvas, scales it to the limit and returns a JPEG data URL. `id-production.js`
(ID photo and COR) and `settings.js` (profile picture) both use it, replacing their own canvas
code. A file the browser cannot decode shows an error and clears the selection.

This also fixes transparent PNG profile pictures, which currently get a black background.

## Server (`ImageStorage`)

One component takes a data URL and an upload's settings and returns the stored file's link. It
replaces `ProfilePictureStorage` and `IdApplicationService.compressAndSave`. For every upload it:

- accepts only JPG or PNG data URLs,
- rejects data over 4 MB or a source side over 4096 px before decoding,
- flattens transparency onto white,
- center-crops when the upload is square, scales to the limit and writes a JPEG.

Bad input returns a 400 with the upload's name in the message. Today a damaged ID photo or COR
returns a 500, and neither has a size limit. Folders and file naming stay as they are.

## Crop control (`image-crop.js`)

Used by the ID application form and account settings.

- A square showing the photo, starting centered and zoomed to fill it.
- Drag to move. The photo cannot be moved so far that the square shows empty space.
- Zoom slider, 1x to 3x, labelled.
- Without dragging: clicking or tapping a spot centers it, and arrow keys move the photo when
  the square has focus.
- The framed square is passed to the shared function as the crop rectangle.

**ID application form:** before a file is chosen, a square dashed box, "Click to upload photo".
After, a 12rem crop square with a "Change photo" button. Reopening the form clears it.

**Account settings:** choosing a file opens a popup with the crop square, shaded outside the
circle the avatar is shown in, and "Use photo" and "Cancel" buttons. "Use photo" updates the
preview; the picture is saved with "Save", as before. "Cancel" keeps the previous picture.

## Review popup (`admin-id.html`)

The photo box becomes a square (10rem, 7rem on narrow screens) with `object-fit: cover`. Older
non-square photos appear center-cropped, which matches how the ID card already shows them.

## Verification

- Server tests for each upload: wide, tall and transparent PNG inputs are stored as JPEGs with
  the expected shape and size limit; oversized and damaged input returns 400.
- Existing tests pass.
- In the running app: submit an application with a non-square photo after dragging and zooming,
  compare the stored file and the admin popup with the framed square, check the COR is readable,
  and crop, save, cancel and remove a profile picture, including a transparent PNG. Check
  keyboard use and a phone-width screen.

## Left to the builder

Control styling, following the existing form styles and color tokens.
