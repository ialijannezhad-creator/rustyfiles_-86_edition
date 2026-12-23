# RustyFiles for Android — full-parity port

This is a native Android port, not a desktop binary wrapper. The Android UI is being adapted for touch while preserving the desktop product's information architecture, terminology, settings model, and feature set wherever Android exposes an equivalent capability.

## Non-negotiable parity rule

Do not silently drop desktop features. Each desktop capability must be:
1. implemented using Android APIs,
2. adapted to an Android-equivalent workflow, or
3. explicitly documented as unavailable because Android's sandbox or public APIs prevent an equivalent implementation.

The desktop UI is the reference. Keep its visual language, navigation concepts, command names, context actions, tabs, dual-pane workflows, preview model, settings categories, and keyboard shortcuts (for hardware keyboards). Reflow controls for touch and compact screens; do not replace the product with a generic file browser.

## Architecture

- Android shell: Kotlin + Jetpack Compose, minSdk 23.
- Shared engine: Rust crates compiled for Android ABIs and exposed through JNI.
- Platform adapter: Android Storage Access Framework (SAF), MediaStore, ContentResolver, Android share sheet, document providers, notifications, and app-specific storage.
- UI state/settings: retain the existing Rust data model where portable; add migrations for Android-specific permissions and URI-backed locations.
- Initial target ABIs: arm64-v8a and armeabi-v7a. Add x86_64 for emulator/testing.

## Portability boundaries found in the current Rust workspace

- `rf-core` is a strong candidate for direct reuse.
- Archive, hashing, parsing, and other platform-neutral crates should be reused after Android-target compilation tests.
- `rf-win` must not be compiled on Android. Its Win32 shell, recycle-bin, taskbar, registry, OCR, capture, and other OS integrations need Android adapters or a clearly documented platform limitation.
- `rf-app` currently uses GPUI and desktop window assumptions. The Android UI is a separate native shell; do not attempt to force the desktop windowing layer onto Android.
- The current Linux platform layer is not an Android platform layer. Android requires SAF-aware URI operations; raw filesystem paths are not universally available.

## Feature parity workstreams

- File operations: copy, move, rename, delete, undo, conflict handling, progress, cancellation, bulk operations.
- Navigation: tabs, dual panes, breadcrumbs, back/forward history, bookmarks, places, recent items, pinned locations.
- Search and organization: indexed/name search, filters, sorting, bulk rename, duplicate finder, disk usage, tags, aliases.
- Preview and media: quick preview, image thumbnails, document/text previews, media playback, metadata, supported conversions.
- Archives: browse archives as folders, create/extract supported formats, password-protected archives where libraries support them.
- Connections: SFTP and nearby/network workflows where Android permissions and connectivity allow.
- Customization: themes, appearance, layouts, toolbar, keyboard mappings, settings import/export, language/localization.
- System integrations: Android share sheet, open-with, document providers, notifications, SAF trash support when provider supports it, app shortcuts where appropriate.
- Desktop-only capabilities: Windows shell replacement, taskbar/dock integration, registry and Windows-specific controls are not portable as-is. Provide Android-native equivalents only where meaningful.

## Current implementation status

### Preview foundation
- [x] Android Gradle project and Compose launcher.
- [x] Touch-oriented file list shell, search field, navigation rail, tab header, overflow menu, action shelf.
- [x] SAF folder picker and basic directory listing.
- [ ] Connect shared Rust crates through JNI.
- [ ] Implement real copy/move/rename/delete with progress and cancellation.
- [ ] Rebuild the desktop command/menu/settings surface for touch.
- [ ] Implement remaining feature workstreams and parity tests.

The current preview is a UI and SAF browsing foundation only. It is not feature-complete and must not be presented as a full RustyFiles replacement until the parity checklist is implemented and tested.
