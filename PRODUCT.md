# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users
Students, data analysts, and Python developers on Android phones and tablets who want to write, run, and inspect `.ipynb` Jupyter notebooks and scientific Python scripts offline on their device without paywalls or terminal setup.

## Product Purpose
**py-nb** is a 100% self-contained, offline-first Android Jupyter notebook and Python IDE running CPython 3.13 (`numpy`, `pandas`, `matplotlib`, `pillow`, `jedi`, plus pure-Python `%pip`) directly on-device inside a native Jetpack Compose Material 3 interface.

## Positioning
Everything essential for mobile data science—`pandas` DataFrames, `matplotlib` figures, coding symbol keyboard bar, live Jedi autocomplete, AST diagnostics, shared-namespace Python REPL console, and workspace file management—ships free and offline in a single APK with native Android Material 3 ergonomics (Light/Dark + Material You dynamic color, adaptive phone/tablet navigation, predictive system Back).

## Operating Context
- Runs standalone on Android `arm64-v8a` (minSdk 24, targetSdk 35) via embedded Chaquopy Python 3.13—no Termux or remote server required.
- Standard `.ipynb` (nbformat 4.5) notebooks plus per-workspace `data/` (CSV/JSON/text inputs) and `outputs/` (saved plots).
- Designed for portrait phone one-handed use with soft keyboard open, as well as tablet/foldable multi-pane or rail layouts (`WindowSizeClass`).

## Capabilities and Constraints
- **Bundled Python 3.13 stack:** `numpy==1.26.2`, `pandas==2.1.3`, `matplotlib==3.8.4`, `pillow==11.0.0`, and pure-Python `jedi` (no `scipy` in current scope), plus stdlib runtime `%pip` for pure-Python PyPI wheels.
- **Navigation structure:** 3-tab root shell (`Files`, `Console`, `Settings`) with `NavigationBar` on compact phones and `NavigationRail` on expanded widths; opening a notebook pushes the full-screen Notebook editor with predictive Back return.
- **Execution model:** Persistent in-process Chaquopy kernel shared between Notebook cells and the Console REPL, with `KeyboardInterrupt` cancellation, live RSS memory + elapsed timer telemetry, and safe working-directory isolation.
- **UI architecture:** Native Kotlin + Jetpack Compose Material 3 (`1.5.0`), strict MVI (`UiState`/`UiEvent`/`UiEffect`), Clean Architecture (`ui/` → `domain/` → `data/`), Hilt DI, zero WebView UI chrome.
- **Known limits:** Interactive `input()` in cells is unsupported; runtime `%pip` supports pure-Python wheels only (`py3-none-any`).

## Brand Commitments
- **App Name:** `py-nb`
- **Visual Language:** Android Material Design 3 with Light and Dark modes, Material You Dynamic Color (Android 12+) with curated static fallback, and monospace code surfaces.

## Evidence on Hand
- Working Chaquopy Python 3.13 kernel & `%pip` pure-Python wheel installer in `app/src/main/python/`.
- Starter scientific notebook `app/src/main/python/assets/welcome.ipynb`.
- Verified `cp313` `android_24_arm64_v8a` wheels (`numpy`, `pandas`, `matplotlib`, `pillow`) on `https://chaquo.com/pypi-13.1/`.

## Product Principles
1. **Zero-setup offline power:** Open the app and run `numpy`/`pandas`/`matplotlib` immediately with no terminal or subscription.
2. **Respect mobile viewport & keyboard:** Full-screen notebook canvas when editing, sticky IME-aware Python symbol bar, and horizontally scrollable DataFrames/zoomable plots.
3. **Live feedback without clutter:** Surface running cell progress, RSS memory usage, and clean `<cell>`-only tracebacks right where the user is working.
4. **Native Android trust:** Authentic Material 3 Light/Dark surfaces, `48dp` minimum touch targets, adaptive layouts, and predictive system Back.

## Accessibility & Inclusion
- Support system font scaling (`sp` units), Light & Dark themes, `48dp` minimum touch targets with `8dp` spacing, and high-contrast syntax/output colors in both themes.
