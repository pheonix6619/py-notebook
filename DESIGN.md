---
name: py-nb
colors:
  surface: '#111319'
  surface-dim: '#111319'
  surface-bright: '#373940'
  surface-container-lowest: '#0c0e14'
  surface-container-low: '#191b22'
  surface-container: '#1d1f26'
  surface-container-high: '#282a30'
  surface-container-highest: '#33343b'
  on-surface: '#e2e2eb'
  on-surface-variant: '#bbcac0'
  inverse-surface: '#e2e2eb'
  inverse-on-surface: '#2e3037'
  outline: '#86948a'
  outline-variant: '#3c4a42'
  surface-tint: '#4edea3'
  primary: '#6ffbbe'
  on-primary: '#003824'
  primary-container: '#4edea3'
  on-primary-container: '#005f40'
  inverse-primary: '#006c4a'
  secondary: '#c1c7d4'
  on-secondary: '#2a313b'
  secondary-container: '#434954'
  on-secondary-container: '#b3b8c6'
  tertiary: '#ffdcbe'
  on-tertiary: '#4b2800'
  tertiary-container: '#ffb772'
  on-tertiary-container: '#794608'
  error: '#ffb4ab'
  on-error: '#690005'
  error-container: '#93000a'
  on-error-container: '#ffdad6'
  primary-fixed: '#6ffbbe'
  primary-fixed-dim: '#4edea3'
  on-primary-fixed: '#002114'
  on-primary-fixed-variant: '#005236'
  secondary-fixed: '#dde2f0'
  secondary-fixed-dim: '#c1c7d4'
  on-secondary-fixed: '#161c26'
  on-secondary-fixed-variant: '#414752'
  tertiary-fixed: '#ffdcbf'
  tertiary-fixed-dim: '#ffb874'
  on-tertiary-fixed: '#2d1600'
  on-tertiary-fixed-variant: '#6a3b00'
  background: '#111319'
  on-background: '#e2e2eb'
  surface-variant: '#33343b'
typography:
  headline-lg:
    fontFamily: Inter
    fontSize: 24px
    fontWeight: '600'
    lineHeight: 32px
    letterSpacing: -0.02em
  headline-md:
    fontFamily: Inter
    fontSize: 20px
    fontWeight: '600'
    lineHeight: 28px
    letterSpacing: -0.01em
  headline-sm:
    fontFamily: Inter
    fontSize: 18px
    fontWeight: '600'
    lineHeight: 24px
  body-lg:
    fontFamily: Inter
    fontSize: 16px
    fontWeight: '400'
    lineHeight: 24px
  body-md:
    fontFamily: Inter
    fontSize: 14px
    fontWeight: '400'
    lineHeight: 20px
  body-sm:
    fontFamily: Inter
    fontSize: 12px
    fontWeight: '400'
    lineHeight: 16px
  code-md:
    fontFamily: JetBrains Mono
    fontSize: 13px
    fontWeight: '400'
    lineHeight: 20px
  code-sm:
    fontFamily: JetBrains Mono
    fontSize: 12px
    fontWeight: '400'
    lineHeight: 18px
  label-lg:
    fontFamily: Inter
    fontSize: 14px
    fontWeight: '500'
    lineHeight: 20px
    letterSpacing: 0.01em
  label-md:
    fontFamily: JetBrains Mono
    fontSize: 12px
    fontWeight: '500'
    lineHeight: 16px
    letterSpacing: 0.02em
  label-sm:
    fontFamily: JetBrains Mono
    fontSize: 11px
    fontWeight: '500'
    lineHeight: 14px
    letterSpacing: 0.03em
rounded:
  sm: 0.25rem
  DEFAULT: 0.5rem
  md: 0.75rem
  lg: 1rem
  xl: 1.5rem
  full: 9999px
spacing:
  gutter: 0.75rem
  margin: 1rem
  space-xs: 0.25rem
  space-sm: 0.5rem
  space-md: 0.75rem
  space-lg: 1rem
  space-xl: 1.5rem
---

## Brand & Style

This design system supports an offline Python and Jupyter (`.ipynb`) mobile notebook IDE built for developers, data scientists, and students who need to read, edit, and execute code on Android devices without network dependency. The interface evokes focus, precision, and technical confidence—eliminating visual clutter so code, outputs, and execution state remain the primary focus.

The visual language blends **Material Design 3** with **Corporate / Modern** clarity, adapted for a dark-first developer tool. Surfaces rely on disciplined tonal layering rather than heavy shadows, while high-contrast syntax and telemetry accents guide the eye through dense notebook cells. Every interactive element is sized for comfortable thumb-driven mobile ergonomics without sacrificing the information density expected of an IDE.

## Colors

The palette is dark-mode first, engineered to reduce eye strain during extended mobile coding sessions while maintaining crisp legibility.

- **Background & Surfaces:** `#111319` serves as the base canvas. Elevated notebook cells and cards use `#1D2025`, while higher-elevation containers—such as bottom sheets, floating toolbars, and active dialogs—step up to `#272B33`.
- **Primary Accent:** `#4EDEA3` (vibrant teal-emerald) is reserved for primary actions (Run Cell, Execute All), active tab indicators, and kernel-ready states.
- **Typography & Borders:** Primary text and code foregrounds use `#E2E5EC`. Secondary labels, line numbers, and metadata use `#9BA1AE`. Structural dividers and subtle cell outlines use `#2E333D`.
- **Semantic States:** Use standard Material 3 dark-mode semantic tones for execution feedback—emerald `#4EDEA3` for success, amber `#F5B851` for warnings/interrupts, and coral `#F26B6B` for tracebacks and syntax errors.

## Typography

This design system pairs **Inter** for all UI chrome, navigation, and markdown prose with **JetBrains Mono** for code cells, line numbers, execution counts (`[1]`), and kernel telemetry.

- **UI Hierarchy:** `headline-lg` (24px) is used for notebook titles and empty-state headers, staying compact for mobile viewports. `body-md` (14px) is the default for settings, menus, and rendered markdown.
- **Code & Telemetry:** `code-md` (13px) balances readability with horizontal code density on narrow phone screens. `code-sm` (12px) is used for stack traces, stdout/stderr logs, and inline code snippets. `label-md` and `label-sm` in JetBrains Mono render execution badges, memory usage, and keyboard-accessory keys.

## Layout & Spacing

The layout uses a **Fluid grid** tailored for Android mobile viewports, maximizing horizontal space for code editors while preserving comfortable touch targets.

- **Mobile (Default, < 600dp):** Single-column vertical stream of notebook cells with `1rem` (16dp) outer margins and `0.75rem` (12dp) vertical gaps between cells. Minimum interactive touch targets are strictly `48dp` × `48dp`.
- **Tablet / Foldable (> 600dp):** Expands to a two-pane layout—a collapsible file/outline drawer on the left and the fluid notebook canvas on the right—with `1.5rem` (24dp) outer margins.
- **Component Rhythm:** Internal cell padding uses `space-md` (12dp) horizontally and `space-sm` (8dp) vertically. Toolbar icon groups use `space-xs` (4dp) between related actions and `space-lg` (16dp) between distinct functional groups.

## Elevation & Depth

Visual hierarchy is established through **tonal layers** paired with **low-contrast outlines**, avoiding heavy drop shadows that muddy dark interfaces.

- **Surface Tiers:** The `#111319` canvas sits at the lowest level. Notebook cells and cards elevate to `#1D2025`, while modal bottom sheets, autocomplete popups, and floating action bars step up to `#272B33`.
- **Ghost Borders:** Active or focused code cells use a `1px` border in `#4EDEA3` at 40% opacity to indicate selection. Inactive cells and structural dividers use `#2E333D` to separate content cleanly without visual noise.
- **Floating Elements:** Only primary floating action buttons (FABs) and transient snackbars use subtle ambient shadows (`0 4px 12px rgba(0, 0, 0, 0.45)`) to separate them from scrolling code.

## Shapes

The shape language follows **Material Design 3** rounded geometry, softening the technical rigidity of a code IDE.

- **Cards & Cells:** Notebook cells, output containers, and modal sheets use `12dp` to `16dp` (`rounded-lg`) corner radii.
- **Buttons & Inputs:** Standard action buttons, search bars, and text fields use `8dp` (`0.5rem`) corners.
- **Badges & Pills:** Kernel status indicators, execution-count badges (`[12]`), and filter chips use full pill-shaped rounding (`9999px` / `rounded-xl`).

## Components

- **Buttons:** Primary actions (e.g., *Run*, *Save*) use `#4EDEA3` fill with `#111319` dark text (`label-lg`), `8dp` corners, and a minimum `48dp` height. Secondary actions use `#272B33` fill with `#E2E5EC` text and a `1px` `#2E333D` border. Icon-only cell actions (Play, Move Up/Down, Delete) maintain a `48dp × 48dp` touch target.
- **Chips & Telemetry Badges:** Kernel state (*Python 3.11 • Idle*), execution time, and memory pills use `#272B33` backgrounds, pill-shaped corners, and `JetBrains Mono` (`label-sm`) text. Active filter chips tint with `#4EDEA3` at 15% opacity and `#4EDEA3` text.
- **Notebook Cells (Cards):** Each cell is a `#1D2025` card with `12dp`–`16dp` corners and a `1px` `#2E333D` border. Code cells include a left gutter in `#111319` or subtle tint for line numbers (`#9BA1AE`, `code-sm`) and a top-right compact action bar.
- **Input Fields:** Search and command-palette inputs use `#272B33` backgrounds, `8dp` corners, `#E2E5EC` text, and `#4EDEA3` focus rings.
- **Lists & File Browser:** File items use `48dp` minimum row height, `16dp` horizontal padding, file-type icons in `#9BA1AE` (or `#4EDEA3` for `.ipynb`), and `1px` `#2E333D` dividers.
- **Checkboxes & Radio Buttons:** Use `#4EDEA3` for checked states with `#111319` checkmarks, and `#9BA1AE` outlines for unchecked states, wrapped in `48dp` touch targets.
- **Keyboard Accessory Bar:** A sticky horizontal bar above the soft keyboard (`#272B33` surface) featuring `JetBrains Mono` keys (`Tab`, `()`, `[]`, `{}`, `:`, `#`, `=`) sized at `40dp × 44dp` with `8dp` corners for rapid mobile Python entry.