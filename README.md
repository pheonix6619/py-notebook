# py-nb — Standalone Android Python Notebook APK

Build a **standalone Android APK** (no Termux or remote server required) containing:
- Native **Kotlin + Jetpack Compose Material 3** UI (Light & Dark modes, Material You Dynamic Color, adaptive phone/tablet navigation)
- Strict **MVI + Clean Architecture (`ui/` → `domain/` → `data/`) + Hilt DI**
- Embedded **Python 3.13** runtime via [Chaquopy 17.2.0](https://chaquo.com/chaquopy/) (`arm64-v8a`)
- Prebuilt **`numpy==1.26.2`**, **`pandas==2.1.3`**, **`matplotlib==3.8.4`**, **`pillow==11.0.0`**, and **`jedi==0.20.2`**
- Shared-namespace interactive **Console REPL**, **Jedi live autocomplete**, **AST diagnostics**, scrollable DataFrame tables, zoomable plots, and **`%pip install`** for pure-Python packages

## Build the APK with GitHub Actions

1. Push the contents of `mobilenb-apk/` to a GitHub repository (`main` or `master`).
2. Open **Actions → Build py-nb APK** (auto-runs on push, or use **Run workflow** with `bundle_sci_libs=true|false`).
3. Download the **`pynb-debug-apk`** artifact zip and install `app-debug.apk` on your `arm64-v8a` Android device.

## Project Layout

- `PRODUCT.md` / `DESIGN.md` — Product specification & Stitch Material 3 design system tokens
- `.github/workflows/build-apk.yml` — CI workflow (JDK 17, Python 3.13, Gradle 8.11.1, unit tests + APK build)
- `app/build.gradle.kts` — Compose Material 3, Hilt + KSP, Adaptive WindowSizeClass, Chaquopy 17.2.0 (`cp313`)
- `app/src/main/java/com/pynb/app/domain/` — Models, repository interfaces, and UseCases
- `app/src/main/java/com/pynb/app/data/` — Chaquopy Python bridge, nbformat v4.5 `IpynbCodec`, Hilt bindings
- `app/src/main/java/com/pynb/app/ui/` — Material 3 theme, adaptive navigation, `Files`, `Notebook`, `Console`, and `Settings` MVI screens
- `app/src/main/python/pynb_kernel.py` — Shared-namespace CPython kernel, DataFrame extractor, Matplotlib capture, Jedi completion, AST diagnostics, and `%pip` wheel installer
