# UniScan – Android document scanner

A native Kotlin + Jetpack Compose starter project for Android Studio.

## Included
- Google ML Kit Document Scanner integration (camera capture, crop and enhancement UI supplied by Google Play services)
- Multi-page scan output as PDF and JPEG
- Local private app storage organised into folders
- Recent document list
- Create folders, rename and delete documents
- Share PDF or scanned page images using Android's share sheet
- Back up all folders and scans into a user-selected ZIP file
- Restore a ZIP backup into app storage (merges folders; same-path files are replaced)

## Open in Android Studio
1. Extract the ZIP.
2. Open the `UniScan` folder in Android Studio.
3. Allow Gradle sync to finish.
4. Use JDK 17 and Android SDK Platform 35.
5. Run on a physical Android device with Google Play services.

## Notes
- The scanner is provided by Google ML Kit Document Scanner through Google Play services. A compatible device and internet access may be needed the first time it is used.
- Scans are stored in the app's private internal storage. They are not automatically visible in the phone's public Downloads or Documents folder.
- This is a starter implementation. Test scanning, sharing, folder operations and device compatibility before relying on it for important records.
- The app does not upload scans to a server.


## Backup and restore
Open the top-right menu:
- **Back up documents** opens Android's Save dialog. Choose a location such as Downloads, Drive or another document provider. UniScan writes a ZIP containing the full folder structure, PDFs and JPEG page images.
- **Restore backup** lets you select a UniScan ZIP backup. Its contents are merged into the app's scans folder. If a restored file has exactly the same path as an existing file, it replaces that file.

The archive is written and read through Android's Storage Access Framework; UniScan does not need broad storage permission. Keep backup ZIP files somewhere safe and test a restore with sample documents before relying on them.


## Added in v1.2
- App PIN gate: first launch requires creation of a 4–8 digit PIN. PIN verifier is stored using salted PBKDF2-HMAC-SHA256, not as plain text.
- Optional fingerprint unlock: enable it from the top-right menu after enrolling a fingerprint/strong biometric in Android settings. Device biometric authentication is handled by AndroidX BiometricPrompt.
- Manual Lock UniScan menu action.
- Dark mode toggle in the top-right menu; preference persists across launches.
- Automatic scan names (`Scan_yyyyMMdd_HHmmss`) and date-based folders (`Category/YYYY/MM_Month`).

Security note: this is an app-level access gate, not full-file encryption. Android device security and exported ZIP backups remain important. Anyone with access to an exported backup can read its contents unless the archive is separately encrypted. If you forget the app PIN, clearing app data or reinstalling resets the gate but can remove locally stored scans; restore from a backup.


## Added in v1.3 – in-app document preview and editing
- Tap a document in the list to open a page-by-page preview.
- Navigate through scanned pages.
- Rotate a page in 90-degree increments.
- Manually crop using adjustable left, top, right and bottom margins, then apply.
- Applying an edit updates the JPEG page and regenerates the document PDF from all saved page images.
- Share PDF or page images directly from the preview.


## Added in v1.4 – advanced editor and append pages
- Drag the crop edges directly over the page preview, or fine tune crop margins with sliders.
- Perspective correction with a top-edge keystone adjustment.
- Brightness and contrast adjustment, plus grayscale conversion.
- Page manager: move pages up/down and delete pages; the PDF is regenerated in the selected order.
- Add pages to an existing document: open a document, choose **Add pages**, then scan or import additional pages. New pages are appended to its PDF.
- Applying edits updates the page JPEG and rebuilds the PDF from the edited page images.

## Added in v1.5 – refined document screens
- Redesigned the document preview with a cleaner header, compact page navigation, consistent action spacing and larger touch targets.
- Reworked editing actions into evenly sized icon-and-label controls to prevent awkward text wrapping on narrow phone screens.
- Redesigned document actions as a compact, rounded panel with clear PDF/image sharing, rename and destructive delete actions.
- Existing scan, edit, page management, append, sharing, backup and restore workflows are retained.

## v1.5.2 – Preview action layout refinement
- Reduced the preview sheet height and tightened vertical spacing to preserve space for the Android system navigation area.
- Replaced the three-column PDF / Images / Apply row with two equal-width, single-line Share PDF and Share images actions.
- Apply changes now appears as a separate full-width primary action only when edits are pending.
- Kept the editor controls and document preview workflow intact.


## Added in v1.5.3 – UniScan launcher identity
- Added the approved UniScan navy-blue and cyan document-scanning launcher icon.
- Added density-specific legacy launcher images and Android adaptive/round launcher icon resources.
- App label remains **UniScan**.



## Launcher icon update (v1.5.4)
- Replaced the previous text-bearing launcher artwork with the approved symbol-only document scanning icon.
- Regenerated legacy launcher icons for mdpi through xxxhdpi, including round variants.
- Updated Android adaptive icon foreground and background resources with additional safe-area padding to reduce cropping on launchers such as Samsung One UI.


## Launcher icon update (v1.5.4)
- Replaced the previous text-bearing launcher artwork with the approved symbol-only document scanning icon.
- Regenerated legacy launcher icons for mdpi through xxxhdpi, including round variants.
- Updated Android adaptive icon foreground and background resources with additional safe-area padding to reduce cropping on launchers such as Samsung One UI.


## Launcher icon update (v1.5.4)
- Replaced the previous text-bearing launcher artwork with the approved symbol-only document scanning icon.
- Regenerated legacy launcher icons for mdpi through xxxhdpi, including round variants.
- Updated Android adaptive icon foreground and background resources with additional safe-area padding to reduce cropping on launchers such as Samsung One UI.


## v1.5.5 launcher icon refresh
The launcher icon now uses only a centered document with a cyan scanning beam on a deep blue background. Decorative corner brackets and all lettering have been removed. Adaptive icon foreground is inset to remain within Android launcher safe zones.


## v1.5.7 – Import documents from other apps
- Added **Import documents** to the top-right app menu. It opens Android's system document picker and accepts PDF, JPEG and PNG files; multiple files can be selected.
- UniScan can receive PDF and image files from other apps through Android's Share menu (**Share → UniScan**).
- Shared image files selected together are imported as one multi-page document. Shared PDFs are imported as individual documents.
- Imported PDFs are retained as PDFs and rendered into page JPEG previews for the in-app page viewer. Imported images are converted into a multi-page PDF and saved as page JPEGs.
- Imports are copied into UniScan's private storage and placed in the currently selected folder (or Unsorted on first launch).
- No broad storage permission is requested; Android's content URI grants and system picker are used.


## v1.5.8 – Document library visual refresh
- Document cards now show a thumbnail of the first scanned page beside the document name.
- Updated document rows with softer slate typography, lighter metadata, quieter page-count chips, rounded thumbnail surfaces and more restrained card elevation.
- Long document names are limited to two lines with ellipsis to keep the list tidy.
- Existing document opening and overflow actions are retained.


## v1.5.9 – Folder move and edit undo
- Added **Move to folder** to the document options sheet. Select any existing UniScan folder; the document directory, PDF and page images are moved together.
- Removed the share icon from the document preview header to reduce visual clutter. PDF and image sharing remain available through the clearly labelled actions at the bottom of the preview.
- Added per-page **Undo edits**. Before the first edit to a page, UniScan stores an original copy in the document's private `edit_originals` folder. Undo restores that original page and regenerates the PDF. This restores the page to its state before editing began; it is not a multi-step undo history.


## v1.6.0 – Multi-step undo and redo
- Replaced the one-time original-page restore with per-page **Undo** and **Redo** history.
- Every successful page edit snapshots the prior page state. Undo restores the previous state; Redo reapplies the reverted state.
- Applying a new edit after undo clears that page's redo branch, as expected in standard editing workflows.
- History is stored in the document's private `edit_history` directory and is retained across app restarts and document moves.
- Each page retains up to 20 undo snapshots and 20 redo snapshots to limit storage growth.
- Existing v1.5.9 `edit_originals` backups are supported as a one-step legacy undo; the restored state can then be redone.
- Undo/Redo controls appear in the document preview when history is available. The controls update after each action.


## v1.7.0 – Modern redesign and themes
**New look**
- Clean, modern Material 3 interface drawn edge-to-edge, with softer surfaces, rounded cards, consistent spacing and refined typography.
- New bottom navigation: **Documents**, **Folders** and **Settings**.
- Documents screen: search bar, library summary card, folder filter chips (with a quick *New* folder chip), and a line showing which folder new scans and imports will go to.
- Switch between **list** and **grid** (large thumbnail) layouts from the top bar; sort by newest, oldest, name A–Z / Z–A or most pages.
- Scan button collapses while scrolling to keep the list clear.
- Lock screen redesigned with an on-screen PIN keypad; fingerprint unlock is offered automatically when enabled.
- Full-screen document viewer with live preview of rotation, crop, brightness, contrast and black & white before you apply. Undo/Redo sit next to the page counter, and edits can be discarded or applied.
- Page manager now shows page thumbnails, scrolls for long documents and lets you tap a page to jump to it.
- Document actions moved into a bottom sheet: Share PDF, Share images, Open, Add pages, Rename, Move to folder, Delete.

**Themes** (Settings → Appearance, saved across launches)
- Theme mode: System, Light or Dark. The old dark-mode preference is migrated automatically.
- Seven accent palettes: Ocean, Aqua, Emerald, Violet, Sunset, Rose and Graphite.
- *Match wallpaper colours* (Material You) on Android 12 and later.
- *Pure black dark theme* for OLED screens.

**New options**
- Rename and delete folders (long-press a folder, or use its ⋮ menu). *Unsorted* is protected.
- *Scan into this folder* shortcut from the folder menu.
- *Confirm before deleting* documents and pages (on by default).
- *Lock when leaving the app* (off by default). Opening the scanner, file pickers or share sheet does not trigger the lock.
- *Change PIN* (requires the current PIN).
- Settings also gathers Import, Back up, Restore, fingerprint unlock and Lock now.

**Fixes**
- Editing a page after reordering or deleting pages now rebuilds the PDF from the current page order.
- The preview refreshes immediately after Undo/Redo and other page changes.
- Rename now tells you if a document with that name already exists; scanner errors and save results are shown as messages.

All existing features (scanning, append pages, import/share-in, PDF/JPEG sharing, backup/restore, folder moves, PIN and fingerprint lock, and per-page multi-step undo/redo history) are retained. Stored data format is unchanged, so v1.6.0 libraries, settings and edit history carry over.


## v1.7.1 – Crop fixes and one-step restore
- **Restore original** button (circular arrow next to Undo/Redo) brings a page back to how it was scanned or imported in a single tap, however many times it was cropped or edited. It is recorded as an edit, so Undo reverses it.
- UniScan now keeps a permanent copy of each page before its first edit (`edit_history/<page>/original.jpg`), so the original is still available after more than 20 edits. Pages edited in v1.6–v1.7.0 fall back to their oldest saved version.
- Crop dragging now only starts on a corner, an edge or inside the crop box. Previously any swipe on the page moved the nearest edge, which could silently shave content off.
- Corner handles move two edges together, edge handles move one, and dragging inside the box moves the whole crop. A rule-of-thirds grid and edge handles are shown.
- The crop box can no longer shrink below 15% of the page in either direction. **Reset crop** clears the crop before applying.
- Edit history now moves with its page when pages are reordered, and is removed when a page is deleted. Before this, undo or restore could act on the wrong page after a reorder.
- The full-screen viewer now keeps its buttons above the Android navigation bar.


## v1.7.2 – Simpler viewer
- Removed the Crop left / top / right / bottom sliders. Crop by dragging the corners or edges of the crop box on the page. Keystone, Brightness and Contrast sliders remain under **Crop & adjust**.
- Removed the Share PDF / Share images buttons from the viewer. Sharing stays in the document menu (⋮ or long-press a document).
- The viewer now opens as a full-screen layer inside the app instead of a separate dialog window. It always stays clear of the status and navigation bars, so the bottom buttons (Discard / Apply) are fully visible. The Back gesture closes it.


## v1.8.0 – Save documents to your phone
Open a document's menu (⋮ or long-press a document). Below Share PDF / Share images there are two new buttons:
- **Save PDF** opens Android's save screen with the document name filled in. Pick Downloads, any folder, an SD card or a cloud drive such as Google Drive, and UniScan writes a copy of the PDF there.
- **Save images** saves every page as a JPEG to the phone's gallery, in `Pictures/UniScan/<document name>` (Android 10 and later). Pages are named `<document>_page_01.jpg`, `_page_02.jpg` and so on. On Android 9 and older, UniScan asks you to pick a folder instead, and creates a `<document name>` folder inside it.

Notes
- No new permissions are needed. Saving uses Android's system file picker and the MediaStore gallery, so UniScan never gets broad access to your storage.
- Saved files are copies. Your documents stay in UniScan; editing a document later does not change files you already saved, so save again after editing.
- Choosing a save location does not trigger *Lock when leaving the app*.
- A message confirms how many pages were saved, or explains what went wrong.

Version code 6, version name 1.8.0. Stored data format is unchanged, so v1.7.x libraries, settings and edit history carry over.


## v1.8.1 – Swipe between pages, PDF shares keep the document name
- **Swipe through pages.** In the document viewer, slide left or right to move to the next or previous page. The ‹ › arrows and the page list still work and stay in step with the swipe. Swiping pauses while Crop & adjust is open or a page has edits you have not applied yet, so a stray swipe cannot throw away your changes; press Apply or Discard to swipe again.
- **Shared PDFs use the document's name.** Share PDF now sends `<document name>.pdf` (for example `Electricity bill.pdf`) instead of `document.pdf`, and fills in the subject for email apps. Characters that are not allowed in file names are replaced with `_`.
- **PDFs are as sharp as the scan.** Earlier versions rebuilt the PDF after any page edit, reorder, delete or added page with every page shrunk to 595 pixels wide, which made text blurry. The PDF now embeds the page JPEGs exactly as they are (full resolution, no re-compression), so shared and saved PDFs match what you see in the app. Older documents whose PDF has smaller images than their pages are rebuilt at full quality automatically the next time you share or save them.

Version code 7, version name 1.8.1. Stored data format is unchanged.
