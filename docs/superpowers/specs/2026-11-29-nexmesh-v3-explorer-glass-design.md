# NexMesh v3.0.0 — Integrated In-App Shared Storage Explorer, Glassmorphism Icon Pack, Animated Server Icon & Glass Card Overhaul

**Date:** 2026-11-29  
**Target Project:** NexMesh (`com.rikodev.sync.nexmesh.android`)  
**Selected Architecture:** Approach C + A Stack (Separate `:feature:explorer` Gradle module + Lightweight Native Compose + Zero unnecessary dependencies)

---

## 1. Intent & Why

NexMesh turns unused Android phones into live encrypted network storage for a Main Phone without duplicating files locally. Previously, users could only browse a flat remote list or jump out to Android's external Files app. Users now need a cohesive, integrated **In-App Shared Storage Explorer, Viewer & Editor** directly inside NexMesh, paired with a unified visual upgrade: the new puzzle-server app icon with a subtle 4-layer server loading animation, the 16 frosted dual-layer Glassmorphism icons (`glass-icon-set.html`), and refined Liquid Glass card proportions matching the reference design.

## 2. Goals, Non-Goals & Anti-Goals

### Goals
1. **Integrated In-App Explorer (`:feature:explorer`)**: Launched from a dedicated `"In-App Explorer"` button on `Shared Storage` (positioned right beside `"Back"` and `"Open in Android Files"` per `1000395717.png`). Browses **Shared Storage only**:
   - Connected Remote Storage Phone's live shared folder tree (via existing NexMesh E2EE session, zero whole-directory downloads).
   - This phone's own SAF-authorized Shared Folders & Shared Files (`SafVaultMountManager`).
2. **Real File & Folder Operations (Local SAF + Remote E2EE)**:
   - New Folder, New File (text/code/scripts: `.txt`, `.json`, `.xml`, `.html`, `.css`, `.js`, `.py`, `.sh`, `.bat`, `.java`, `.kt`, `.md`, `.yaml`, `.toml`, `.ini`, `.sql`, `.c`, `.cpp`, `.cs`, `.php`, `.ps1`, etc.), Rename, Delete, Copy, Move, Collision detection, Details sheet, Share / Open With.
   - Multi-selection with Select All / Deselect and contextual bottom action bar (`Open`, `Edit`, `Share`, `Delete`, `More`).
   - Grid/List view toggle, Breadcrumb bar, Back navigation, Sort (Name, Type, Size, Date Modified), Live Search/Filter, Refresh, and honest Empty / Loading / Permission / Read-Only / Error states.
3. **Built-in Viewers & Code/Text Editor**:
   - **Image Viewer**: Full-screen PNG/JPG/JPEG/WEBP/GIF viewing with pinch-to-zoom, pan, 90° rotate, and metadata sheet.
   - **Video Viewer**: Embedded Android `VideoView` playback with Play/Pause, Seek bar, Duration, Full-screen toggle, and clear error + `"Open With"` fallback for unsupported codecs.
   - **PDF Viewer**: Native Android `PdfRenderer` (API 21+) with page navigation, zoom, fit-width/fit-page toggle, smooth scroll, and clear error handling.
   - **Code & Text Editor**: Line numbers, regex/token-based syntax highlighting by file extension, Find/Search within file, Select All, Copy/Paste, Undo/Redo history stack, Save with unsaved-changes confirmation dialog, UTF-8 encoding display, Read-Only mode when write permission is unavailable, and safe large-file size cap (e.g., 2 MB preview guard to prevent OOM on ARMv7).
   - **Unknown / Binary Files**: Magic-byte binary detection (never forces binary garbage as text); offers metadata + `"Open With"` action.
4. **New App Icon + 4-Layer Staggered Server Loading Animation**:
   - Replace launcher & adaptive icons with `1000395618.jpg` across all mipmap densities + `ic_nexmesh_logo`.
   - Build `NexMeshAnimatedLogo` (pure Jetpack Compose Vector/Canvas): animates ONLY the 4 left horizontal server bars in a smooth staggered Lottie-style cycle (subtle horizontal slide + gentle opacity/pulse), while keeping the right purple-blue puzzle connector completely static. Integrate into NexMesh's actual loading states (Explorer loading, Remote Storage loading, Pairing/Reconnect loading).
5. **16 Native Glassmorphism Icons**:
   - Port all 16 icons from `glass-icon-set.html` (`home`, `settings`, `share`, `cloud`, `file`, `server`, `devices`, `shield`, `link`, `qr`, `file-code`, `folder`, `image`, `video`, `warning`, `success`) to native Jetpack Compose `GlassIcon` Canvas composables with matching dual-layer color palettes, frosted refraction tint, crisp white rim highlight, and damped spring tap animation.
   - Use across `FloatingGlassDock`, `HomeScreen`, `StorageScreen`, `DevicesScreen`, `SettingsScreen`, and `:feature:explorer`.
6. **Glass Card Sizing & Design Overhaul**:
   - Upgrade `GlassCard` & `liquidGlassSurface` proportions, frosted translucency, luminous specular white rim, and subtle purple-blue ambient glow matching `1000395705.jpg`, `1000395729.jpg`, and `1000395717.png`, preserving both Light and Dark themes and existing **auto role detection** (no manual Main/Storage switch).

### Non-Goals
- No standalone File Manager app or separate Android `Activity`.
- No raw `/storage/emulated/0` browsing or `MANAGE_EXTERNAL_STORAGE` permission (strictly Shared Storage + SAF).
- No heavy third-party libraries (Media3, Lottie-Compose, PDFium) in v3.0.0; architecture stays open to swap them in later if desired.

### Anti-Goals
- Never show fake success when a folder is read-only, a file collision occurs, or a remote Storage Phone is offline.
- Never copy entire remote directories or duplicate files permanently to browse or view them (temporary stream buffers for PDF/Video/Image use scoped `cacheDir` and are cleaned up on viewer close).
- Zero Bengali text anywhere in the app UI (100% English UI).
- Zero regressions to `NexMeshDocumentsProvider`, QR/Link pairing, Trusted Reconnect, or ARMv7/ARM64 GitHub Actions CI (`compileSdk = 37`, `compileSdkMinor = 1`, `testReleaseUnitTest`, debug `signingConfig`).

---

## 3. Approaches Considered

| Approach | Summary | Trade-offs | Decision |
|---|---|---|---|
| **A — Single `:feature:ui` + Native Compose** | Everything inside `:feature:ui` with `PdfRenderer`, `VideoView`, Compose Canvas icons. | Lightest APK & fast CI, but `:feature:ui` grows large. | Base stack adopted |
| **B — Heavy Third-Party Libraries** | Media3 ExoPlayer + Lottie-Compose + PDFium AAR. | +18–25 MB APK bloat, higher R8/ARMv7 CI risk. | Rejected for v3.0.0 |
| **C + A — Separate `:feature:explorer` + Native Compose** | New 9th Gradle module `:feature:explorer` using lightweight native Android/Compose stack and zero extra third-party dependencies. | Clean modular boundary, tiny APK, fast ARMv7 performance, easy to swap Media3/PDFium later. | **Selected by user** |

---

## 4. Technical Design & Module Architecture

### 4.1 Module Graph (9 Modules)
- **New Module `:feature:explorer`** (`com.rikodev.sync.nexmesh.feature.explorer`):
  - Depends on `:core:protocol`, `:core:network`, `:core:vdfs`, `:feature:ui` (for `GlassCard`, `GlassIcon`, `NexMeshAnimatedLogo`, `LocalNexMeshPalette`).
  - Contains:
    - `backend/SharedExplorerBackend.kt`: Unified interface for `list(source, parentId)`, `createFolder`, `createFile`, `readBytes`, `writeBytes`, `rename`, `delete`, `copy`, `move`, `openLocalTempForViewer` (with automatic cache cleanup).
    - `backend/LocalSafExplorerBackend.kt`: Operates directly on `SafVaultMountManager`'s authorized SAF entries using `DocumentFile` with strict `canWrite()` checks.
    - `backend/RemoteSwarmExplorerBackend.kt`: Calls `SwarmControllerClient` E2EE endpoints for connected Storage Phone.
    - `ui/ExplorerScreen.kt`: Integrated Compose screen matching `1000395717.png` (top bar with NexMesh icon, Search, More menu; sub-header with Back, `"File Viewer & Editor"`, Grid/List toggle; Source switcher chip between Remote Storage & Local Shared Folders; Breadcrumb bar; 5-action pill bar `New Folder`, `New File`, `Sort`, `Search`, `More`; File list/grid with selection checkboxes & GlassIcons; contextual bottom dock `Open`, `Edit`, `Share`, `Delete`, `More`).
    - `ui/ImageViewerScreen.kt`: Full-screen Compose `Image` decoded safely with `BitmapFactory` downsampling guard, `detectTransformGestures` (zoom/pan), rotate button, and metadata dialog.
    - `ui/VideoViewerScreen.kt`: Embedded `AndroidView(VideoView)` + custom overlay controls (Play/Pause, Seek slider, duration, fullscreen toggle) + `"Open With"` fallback on `OnErrorListener`.
    - `ui/PdfViewerScreen.kt`: Native `PdfRenderer` rendering pages lazily into Compose `LazyColumn` with zoom slider, Fit Width / Fit Page toggle, page counter, and clean error banner.
    - `ui/CodeTextEditorScreen.kt`: Clean mobile editor with synchronized line numbers, `VisualTransformation` syntax highlighter (Kotlin, Java, Python, JS/TS, HTML, CSS, JSON, XML, Shell/Bash, C/C++, SQL, YAML/INI), Find bar with match count, Undo/Redo stack, Save button with unsaved-changes confirm dialog, UTF-8 badge, and Read-Only banner when `canWrite == false`.

### 4.2 E2EE Remote Write/CRUD Endpoints (`:core:protocol` + `:core:vdfs` + `:core:network`)
Extend `SwarmNodeServer` & `SwarmControllerClient` (all authenticated by `X-NexMesh-Session` and verified against `SafVaultMountManager` authorized roots):
- `POST /v1/vault/mkdir` — Create subfolder inside an authorized writable SAF folder (checks collision & `canWrite()`).
- `POST /v1/vault/create-file` — Create new empty or initial-content file with collision check.
- `PUT /v1/vault/write/{fileId}` — AES-256-GCM encrypted overwrite of an editable file (checks `canWrite()`).
- `POST /v1/vault/rename` — Rename file or folder inside authorized SAF tree.
- `DELETE /v1/vault/delete/{fileId}` — Delete file or folder inside authorized SAF tree.
- `POST /v1/vault/transfer-op` — Copy or Move item between two authorized SAF folders on the Storage Phone.
All responses return structured `RemoteFileOpResponse(success, message, item?)` so errors (permission denied, read-only SAF tree, name collision, offline peer) are surfaced accurately and never faked.

### 4.3 New App Icon & `NexMeshAnimatedLogo`
- Generate `mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/{ic_launcher,ic_launcher_round,ic_launcher_foreground}.png` and `drawable/ic_nexmesh_logo.png` directly from `1000395618.jpg` (cleanly cropped & scaled).
- Create `feature/ui/.../components/NexMeshAnimatedLogo.kt`:
  - Draws the exact 4 left horizontal rounded server bars (cyan → blue → indigo → violet gradient + circular LED indicator dots) and the static right purple-blue puzzle/connector block.
  - Uses `rememberInfiniteTransition` with smooth cubic easing and staggered phase offsets (`0ms`, `160ms`, `320ms`, `480ms`) for subtle horizontal slide (`±2.5dp`) + soft alpha pulse (`0.78f..1.0f`) on ONLY the 4 server layers.
  - Replaces static loading text/spinners in `StorageScreen`, `ExplorerScreen`, and `DevicesScreen` when loading.

### 4.4 16 Native Glassmorphism Icons & Glass Card Overhaul
- Create `feature/ui/.../components/GlassIcon.kt` implementing all 16 `GlassIconType` entries (`HOME`, `SETTINGS`, `SHARE`, `CLOUD`, `FILE`, `SERVER`, `DEVICES`, `SHIELD`, `LINK`, `QR`, `FILE_CODE`, `FOLDER`, `IMAGE`, `VIDEO`, `WARNING`, `SUCCESS`) using the exact color palettes (`orange`, `purple`, `coral`, `cobalt`, `green`, `emerald`, `yellow`, `amber`), dual-layer back+frosted-front geometry, white specular overlap rim, crisp white interior glyphs, and damped spring press feedback from `glass-icon-set.html`.
- Refine `GlassCard.kt` & `GlassModifier.kt` + `Color.kt` to match `1000395705.jpg` and `1000395729.jpg`: cleaner card corner radii (`22–26dp`), brighter frosted specular top rim, subtle lavender-blue inner ambient wash in Light mode (and deep frosted obsidian-violet in Dark mode), tighter balanced padding and typography hierarchy, and `GlassIcon` inside `FloatingGlassDock` and cards.

### 4.5 Navigation Integration (`MainActivity.kt` & `StorageScreen.kt`)
- Add `"In-App Explorer"` prominent rounded glass card/button inside `StorageScreen` directly below `"Back"` and `"Open in Android Files"` (matching `1000395717.png`).
- Manage Explorer overlay state (`ExplorerRoute`: `Closed`, `Browser`, `ImageViewer`, `VideoViewer`, `PdfViewer`, `CodeEditor`) cleanly inside `MainActivity`'s existing Compose back stack so Android Back button steps out cleanly (`Editor/Viewer -> Explorer Browser -> Shared Storage`) without losing connection state or breaking the 4-tab bottom dock.

---

## 5. Builder Decisions (Confirmed Defaults)
- **Large Text/Code File Guard**: Files over `2 MB` open in Read-Only preview mode (first 256 KB) with a clear notice to prevent OOM on older ARMv7 devices.
- **Temporary Viewer Cache**: Remote Image/Video/PDF files stream into `context.cacheDir/nexmesh_viewer_tmp/` on demand and are deleted immediately when leaving the viewer (never copied to permanent storage).
- **Version Bump**: `versionCode = 8`, `versionName = "3.0.0"` in `app/build.gradle.kts`.
