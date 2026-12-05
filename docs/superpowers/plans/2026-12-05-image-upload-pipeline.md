# Shared Image Upload Pipeline and Square Crop Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Every image a user uploads is converted and compressed the same way, ID photos and profile pictures are cropped square by the user, and the review popup shows the ID photo without bars.

**Architecture:** One server component (`ImageStorage`) replaces both existing save paths and enforces the rules for any request. One browser script (`image-upload.js`) prepares files before sending, and one crop control (`image-crop.js`) is shared by the ID application form and account settings.

**Tech Stack:** Java Spring Boot, Thumbnailator, ImageIO, JUnit 5, AssertJ, MockMvc; vanilla HTML/CSS/JS with canvas and pointer events, no build step.

**Spec:** `docs/superpowers/specs/2026-12-05-id-photo-square-crop-design.md`

## Global Constraints

| Upload          | Shape          | Longest side | JPEG quality | Folder             |
|-----------------|----------------|--------------|--------------|--------------------|
| ID photo        | cropped square | 800 px       | 0.8          | `id-applications`  |
| COR             | original       | 1600 px      | 0.8          | `id-applications`  |
| Profile picture | cropped square | 256 px       | 0.85         | `profile-pictures` |

- Images are never enlarged. Transparent areas become white.
- The server accepts only JPG or PNG data URLs and rejects data over 4 MB or a source side over 4096 px before decoding. Bad input is a 400 naming the upload.
- File naming stays: `<studentId>_photo_<millis>.jpg`, `<studentId>_cor_<millis>.jpg`, random UUID for profile pictures.
- No new libraries, no build step. Not in scope: cropping the COR, changing the ID card layout, rewriting stored files.
- Tasks 3 to 5 are UI work: use `ui-ux-pro-max:ui-ux-pro-max`, follow the existing form styles and color tokens, keep targets at least 24 px, and give every drag action a click and keyboard alternative.
- Commit messages carry no Claude co-author trailer or "Generated with" line.
- Commands run from the repository root unless a step says otherwise. Maven is `.\mvnw.cmd` inside `backend`. The database server must be running.

## Running the app for browser checks

Use a throwaway database, port and upload folder so local data is untouched.

**The upload cleanup deletes every file the running database does not mention, 30 seconds after startup.** Against a throwaway database that means all of `uploads/` unless the folder is overridden. So first copy `uploads/` into `$scratch`, and put a dummy file in `$scratch\uploads\id-applications`. After 30 seconds the dummy must be gone and `uploads/` unchanged; stop the server otherwise.

In PowerShell, with `$scratch` set to the session scratch folder, run in the background:

```powershell
cd backend
$env:DB_URL = 'jdbc:mariadb://127.0.0.1:3306/iuep_test?createDatabaseIfNotExist=true'
$env:PORT = '3100'
$env:SPRING_APPLICATION_JSON = '{"app":{"upload-dir":"' + ($scratch -replace '\\','/') + '/uploads"}}'
.\mvnw.cmd spring-boot:run
```

Open `http://localhost:3100` in the built-in browser. Staff logins are in the README. Sign up student `240475` (birthday June 8, 2006) with a made-up email; the code is printed in the server log. Restart after editing static files. Choose files from script (`DataTransfer` on the file input, then dispatch `change`); generate test images with a canvas or with Pillow in `$scratch`. Run `.\mvnw.cmd test` only while this server is stopped. After the last check, stop the server, make sure `iuep_test` is dropped and delete `$scratch\uploads` and the backup.

## Review Focus

- A phone photo stored sideways with an EXIF rotation shows upright in the crop square, and the saved file matches what was framed (Task 3).
- Pressing Submit with no ID photo, or after an unreadable one, says to choose a photo. Today the hidden required input blocks submission silently (Task 4).
- Pressing "Change photo" and then closing the file dialog keeps the framed photo, and it still submits (Task 4).
- A good ID photo with a damaged COR gives a 400 naming the COR, saves no application and leaves no photo file behind (Task 2).
- Choosing another file, or reopening the form, while an image is still loading never leaves the older image showing (Task 3).

---

### Task 1: One server image store, used by profile pictures

**Files:**
- Create: `backend/src/main/java/com/iuep/service/ImageStorage.java`
- Create: `backend/src/test/java/com/iuep/ImageStorageTests.java`
- Modify: `backend/src/main/java/com/iuep/service/UserService.java`
- Modify: `backend/src/main/java/com/iuep/service/UploadCleanupService.java:33,65`
- Modify: `backend/src/test/java/com/iuep/ProfilePictureTests.java:84`
- Delete: `backend/src/main/java/com/iuep/service/ProfilePictureStorage.java`

**Interfaces:**
- Produces: `ImageStorage(String uploadDir)` (`@Value("${app.upload-dir}")`), `String save(String dataUrl, ImageStorage.Upload upload, String fileName)` returning `/uploads/<folder>/<fileName>`; nested `enum Upload { ID_PHOTO, COR, PROFILE_PICTURE }` with `String label()` (`"ID Photo"`, `"COR"`, `"Profile picture"`) and `String folder()`.

- [ ] **Step 1: Write the failing tests** in `ImageStorageTests`, a plain JUnit class (no Spring, no database) using `new ImageStorage(tempDir.toString())` with `@TempDir`. Helpers build PNG data URLs and read the stored file back.

| Test | Assertions |
|---|---|
| `idPhotoIsCroppedSquareAndLimitedTo800` | 1200×900 and 900×1200 are stored 800×800; 300×200 is stored 200×200 |
| `squareCropKeepsTheMiddle` | a 900×300 image in red, green, blue thirds saved as `ID_PHOTO` is 300×300 and green at (10,150) and (290,150) |
| `corKeepsItsShapeUpTo1600` | 3200×1000 → 1600×500; 1000×3200 → 500×1600; 400×300 stays 400×300 |
| `profilePictureIsSquareAndLimitedTo256` | 600×400 → 256×256; 40×40 stays 40×40 |
| `transparentPngBecomesWhiteJpeg` (each `Upload`) | file starts with bytes `FF D8`; every channel of pixel (0,0) is ≥ 250 |
| `badInputIsRejectedNamingTheUpload` (each `Upload`) | `ApiException` messages: `data:text/html;base64,AAAA` → `<label> must be a JPG or PNG image.`; `data:image/png;base64,AAAA` and `…,%%%` → `<label> could not be read.`; a 5000×10 PNG and a data URL over 4 MB → `<label> is too large.`; the temp folder holds no files |

- [ ] **Step 2: Run** `cd backend; .\mvnw.cmd test "-Dtest=ImageStorageTests"`. Expected: compile failure, `ImageStorage` not found.
- [ ] **Step 3: Implement `ImageStorage`**, moving `decode` and `onWhite` from `ProfilePictureStorage`. Square uploads take the centered `min(width, height)` square before flattening and scaling; the scale is `min(1, maxSide / longestSide)`. Write failures throw `UncheckedIOException`.
- [ ] **Step 4: Switch callers.** `UserService.updateProfilePic` calls `images.save(image, Upload.PROFILE_PICTURE, UUID.randomUUID() + ".jpg")`, keeping the note that names are random because `/uploads` is readable by link. `UploadCleanupService` takes both folder names from `Upload`. Delete `ProfilePictureStorage`. In `ProfilePictureTests` the 600×400 upload now expects height 256.
- [ ] **Step 5: Run** `.\mvnw.cmd test`. Expected: all tests pass. `rg ProfilePictureStorage backend/src` finds nothing.
- [ ] **Step 6: Commit** `feat: add one server image pipeline and crop profile pictures square`

### Task 2: ID applications use the image store

**Files:**
- Modify: `backend/src/main/java/com/iuep/service/IdApplicationService.java:66-134`
- Create: `backend/src/test/java/com/iuep/IdApplicationUploadTests.java`

**Interfaces:**
- Consumes: `ImageStorage.save`, `Upload.ID_PHOTO`, `Upload.COR`, `UploadCleanupService.deleteUploads(Collection<String>)`.
- Produces: `submit(...)` keeps its signature and response.

- [ ] **Step 1: Write the failing tests**, set up like `ProfilePictureTests` (`@SpringBootTest`, MockMvc, student created through the faculty API, `POST /api/id-application` as that student; student IDs 990601 onward).

| Test | Assertions |
|---|---|
| `photoIsStoredSquareAndCorKeepsItsShape` | transparent 1200×900 photo and 3000×2000 COR → 201; stored files are 800×800 and 1600×1067 (±1); photo pixel (0,0) is white |
| `badImagesAreRejectedAndLeaveNothingBehind` | for a damaged photo, a damaged COR with a good photo, a 5000×10 COR and `data:text/html` COR → 400 whose `error` names `ID Photo` or `COR`; no `id_applications` row and no file starting with `<studentId>_` in the upload folder |

- [ ] **Step 2: Run** `.\mvnw.cmd test "-Dtest=IdApplicationUploadTests"` in `backend`. Expected: FAIL (photo stored 800×600 and COR 1200×800, 500 for damaged input).
- [ ] **Step 3: Replace `compressAndSave`** with two `ImageStorage.save` calls. If saving the COR throws, delete the photo link and rethrow. Remove the two format regex checks, the `uploadDir` field and unused imports.
- [ ] **Step 4: Run** `.\mvnw.cmd test`. Expected: all pass.
- [ ] **Step 5: Commit** `feat: process ID photo and COR through the shared image pipeline`

### Task 3: Browser pipeline and crop control

**Files:**
- Create: `backend/src/main/resources/static/image-upload.js`
- Create: `backend/src/main/resources/static/image-crop.js`
- Modify: `backend/src/main/resources/static/style.css` (new "Image crop" block after the ID form styles)

**Interfaces:**
- Produces, as globals:
  - `IMAGE_UPLOADS = { idPhoto, cor, profilePicture }`, each `{ maxSide, quality, square }` with the table values.
  - `loadImageFile(file) -> Promise<{ img: HTMLImageElement, url: string }>`; rejects with `Error('Could not load image. Please try a different file.')` and revokes the URL. The caller revokes a successful one.
  - `toUploadDataUrl(file, upload, crop?) -> Promise<string>` JPEG data URL; `crop` is `{ x, y, width, height }` in the image's own (upright) pixels. Square uploads without a crop use the centered square.
  - `createImageCrop(container, { circle = false } = {}) -> { load(file), getCrop(), clear(), focus() }`. `load` resolves `true` once shown, `false` if a later `load` or `clear` superseded it, and rejects with the error above after clearing. `getCrop` returns the rectangle or `null`.

**Control:** adds class `image-crop` to the container and builds `.image-crop-view` (`tabindex="0"`, `role="group"`, `aria-label="Photo position. Use the arrow keys to move the photo."`, `.image-crop-circle` when `circle`) and a range input labelled "Zoom", min 1, max 3, step 0.01. State is zoom plus a center in image pixels; crop side is `min(W, H) / zoom` and the center is clamped so the square stays inside the image. Position the `<img>` with percentages so it works while hidden. `load` resets to zoom 1, centered. Drag moves the photo; a press that moves under 4 px centers the pressed spot; each arrow key moves the photo 5% of the crop side in that direction. The view uses `touch-action: none` and a visible focus ring.

- [ ] **Step 1: Write the checks first** and run them in the running app by injecting the two scripts into `id-production.html` from the browser console (they fail to load until written). For a 1600×800 canvas image in a control appended to the page:

| Action | Expected `getCrop()` |
|---|---|
| `load` | `{x:400, y:0, width:800, height:800}` |
| `ArrowLeft` | `x: 440` |
| drag right by a quarter of the view width | `x` drops by 200 |
| drag far left | `x: 800` (clamped) |
| zoom 2 | width and height 400, same center |
| click the view's left edge, middle height | center moves 200 px left of before |

  And for `toUploadDataUrl`: 1600×800 `idPhoto` → 800×800 JPEG; 3200×1000 `cor` → 1600×500; 600×400 `profilePicture` → 256×256; 100×100 transparent PNG → white pixel; a text file named `x.jpg` rejects with the message above.
- [ ] **Step 2: Add the Review Focus checks.** A Pillow JPEG of 400×200 pixels with EXIF orientation 6, left half red: after `load` the crop is `{x:0, y:100, width:200, height:200}` and the output is red at the top. Calling `load(big)` then `load(small)` without awaiting resolves `false`, `true` and shows `small`; `load` then `clear` leaves `getCrop()` null.
- [ ] **Step 3: Implement both scripts and the styles.** `.image-crop` is 12rem wide; `.image-crop-view` is square with `--hover-bg` behind it; `.image-crop-circle` shades outside the inscribed circle without blocking pointer events.
- [ ] **Step 4: Re-run every check from Steps 1 and 2** after a restart. Expected: all values match, no console errors.
- [ ] **Step 5: Commit** `feat: add shared browser image conversion and square crop control`

### Task 4: ID application form and review popup

**Files:**
- Modify: `backend/src/main/resources/static/id-production.html:151-159,262`
- Modify: `backend/src/main/resources/static/id-production.js` (DOM cache, `openApplicationForm`, `handleFormSubmit`, photo preview section, `fileToBase64`, event bindings)
- Modify: `backend/src/main/resources/static/style.css:1707-1748,2343-2358,2445-2447`

**Interfaces:**
- Consumes: `IMAGE_UPLOADS`, `toUploadDataUrl`, `createImageCrop` from Task 3.

**Markup:** `#id-form-photo-preview` becomes a `type="button"` 12rem square dashed box containing only "Click to upload photo". Add `#id-form-photo-crop` and a `#id-form-photo-change` button "Change photo" (`btn-secondary`), both hidden until a photo loads. `#id-form-photo` loses `required`. Load `image-upload.js` and `image-crop.js` before `id-production.js`.

**Behavior:**
- The chosen file is kept in a variable, set only when `load` resolves `true`. A `change` with no file keeps the current one.
- An unreadable photo shows the error toast, clears the input and the variable, and shows the dashed box again.
- Submit without a photo shows the toast `Please choose an ID photo.` and focuses the dashed box.
- Submit sends `toUploadDataUrl(photo, IMAGE_UPLOADS.idPhoto, crop.getCrop())` and `toUploadDataUrl(corFile, IMAGE_UPLOADS.cor)`. An unreadable COR clears that input and toasts the image error.
- Opening the form clears the crop, the variable and the box state.
- `fileToBase64`, `handlePhotoPreview`, `setPhotoCaption` and the `#id-form-preview-img` and caption styles are removed.

**Review popup:** `#admin-review-photo-container` is 10rem wide with `aspect-ratio: 1 / 1` (no `max-height`), 7rem in the `max-width: 768px` block; `#admin-review-photo` uses `object-fit: cover`.

- [ ] **Step 1: Check the current failure** in the running app: submitting with no photo does nothing, and the admin popup shows bars around a wide photo.
- [ ] **Step 2: Make the markup, script and style changes above.**
- [ ] **Step 3: Verify the student side.** With a wide photo that has distinct colored regions: drag, zoom, submit. The stored `_photo_` file is square, at most 800 px, and shows the framed region; the stored `_cor_` file keeps its shape and its text is readable.
- [ ] **Step 4: Verify the Review Focus cases.** Submit with no photo and after an unreadable photo shows the toast; "Change photo" followed by an empty `change` keeps the photo and submits; reopening the form shows the empty box; the whole form works with keyboard only.
- [ ] **Step 5: Verify the admin popup** at desktop and 375 px widths: square photo, no bars, matches the framed square, also for an application whose stored photo is not square. No horizontal scroll, light and dark theme.
- [ ] **Step 6: Run** `rg "fileToBase64|id-form-preview-img|setPhotoCaption|handlePhotoPreview" backend/src` (no matches) and `.\mvnw.cmd test` with the server stopped.
- [ ] **Step 7: Commit** `feat: crop the ID photo square and show it without bars in review`

### Task 5: Profile picture crop in account settings

**Files:**
- Modify: `backend/src/main/resources/static/account-settings.html`
- Modify: `backend/src/main/resources/static/settings.js:18-47,148-195,initSettings`
- Modify: `backend/src/main/resources/static/style.css` (popup layout beside `#profile-image-actions`)

**Interfaces:**
- Consumes: `IMAGE_UPLOADS.profilePicture`, `toUploadDataUrl`, `createImageCrop(container, { circle: true })`.

**Markup:** `#photo-crop-popover.id-form-popover` with `popover` (Escape and outside clicks cancel), a heading "Position your photo", `#photo-crop`, and buttons `#photo-crop-cancel` "Cancel" and `#photo-crop-use` "Use photo". Load `image-upload.js` and `image-crop.js` before `settings.js`.

**Behavior:** choosing a file loads it into the control, opens the popup and focuses the crop view; an unreadable file alerts the image error and opens nothing. "Use photo" converts with the framed crop, sets the preview and `_pendingProfilePic`, then closes. Closing the popup by any route clears the control and the file input, so the same file can be chosen again. "Save Changes" and "Remove" behave as before. The old canvas code in `handleProfileFileChange` is removed.

- [ ] **Step 1: Check the current failure** in the running app: a transparent PNG previews with a black background.
- [ ] **Step 2: Make the changes above.**
- [ ] **Step 3: Verify.** Transparent PNG previews white; frame, "Use photo", "Save Changes" stores a 256×256 file matching the frame and the header avatar updates; "Cancel" and Escape keep the previous picture; the same file can be chosen twice; "Remove" then "Save" removes it.
- [ ] **Step 4: Verify** keyboard-only use and a 375 px width, light and dark theme, no console errors.
- [ ] **Step 5: Run** `.\mvnw.cmd test` with the server stopped. Expected: all pass. Finish the cleanup in "Running the app for browser checks".
- [ ] **Step 6: Commit** `feat: let students crop their profile picture`
