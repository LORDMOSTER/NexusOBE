---
# ╔══════════════════════════════════════════════════════════════╗
# ║          NEXUS — DESIGN SYSTEM SPECIFICATION v2.0           ║
# ║          Precision · Clarity · Engineering-Grade UI         ║
# ╚══════════════════════════════════════════════════════════════╝

name: Nexus Design System
version: "2.0"

# ─────────────────────────────────────────────
# PALETTE REFERENCE (from design spec)
# ─────────────────────────────────────────────
# Primary   → Royal Blue   #2563EB
# Secondary → Indigo       #6366F1
# Tertiary  → Cyan Blue    #068BD4
# Neutral   → Slate Dark   #0F172A
# ─────────────────────────────────────────────

colors:

  # ── Primary Scale (Royal Blue) ───────────────
  primary-50:   '#eff6ff'
  primary-100:  '#dbeafe'
  primary-200:  '#bfdbfe'
  primary-300:  '#93c5fd'
  primary-400:  '#60a5fa'
  primary-500:  '#3b82f6'
  primary-600:  '#2563eb'   # ← Brand primary
  primary-700:  '#1d4ed8'
  primary-800:  '#1e40af'
  primary-900:  '#1e3a8a'
  primary-950:  '#172554'

  # ── Secondary Scale (Indigo) ─────────────────
  secondary-50:   '#eef2ff'
  secondary-100:  '#e0e7ff'
  secondary-200:  '#c7d2fe'
  secondary-300:  '#a5b4fc'
  secondary-400:  '#818cf8'
  secondary-500:  '#6366f1'   # ← Brand secondary
  secondary-600:  '#4f46e5'
  secondary-700:  '#4338ca'
  secondary-800:  '#3730a3'
  secondary-900:  '#312e81'
  secondary-950:  '#1e1b4b'

  # ── Tertiary Scale (Cyan Blue) ───────────────
  tertiary-50:   '#ecfeff'
  tertiary-100:  '#cffafe'
  tertiary-200:  '#a5f3fc'
  tertiary-300:  '#67e8f9'
  tertiary-400:  '#22d3ee'
  tertiary-500:  '#06b6d4'
  tertiary-600:  '#068bd4'    # ← Brand tertiary
  tertiary-700:  '#0369a1'
  tertiary-800:  '#075985'
  tertiary-900:  '#0c4a6e'
  tertiary-950:  '#082f49'

  # ── Neutral Scale (Slate) ────────────────────
  neutral-0:    '#ffffff'
  neutral-50:   '#f8fafc'
  neutral-100:  '#f1f5f9'
  neutral-200:  '#e2e8f0'
  neutral-300:  '#cbd5e1'
  neutral-400:  '#94a3b8'
  neutral-500:  '#64748b'
  neutral-600:  '#475569'
  neutral-700:  '#334155'
  neutral-800:  '#1e293b'
  neutral-900:  '#0f172a'     # ← Brand neutral
  neutral-950:  '#020617'

  # ── Semantic Surfaces ────────────────────────
  surface:                  '#faf8ff'
  surface-card:             '#ffffff'
  surface-card-subtle:      '#f8fafc'
  surface-code:             '#0f172a'
  surface-container-low:    '#f2f3ff'
  surface-container:        '#eaedff'
  surface-container-high:   '#e2e7ff'
  surface-dim:              '#d2d9f4'

  # ── On-Surface ───────────────────────────────
  on-surface:               '#131b2e'
  on-surface-variant:       '#434655'
  on-surface-muted:         '#64748b'
  inverse-surface:          '#283044'
  inverse-on-surface:       '#eef0ff'

  # ── Borders ──────────────────────────────────
  border-subtle:   '#e2e8f0'
  border-default:  '#cbd5e1'
  border-strong:   '#94a3b8'
  border-focus:    '#2563eb'

  # ── Semantic States ──────────────────────────
  success:           '#059669'
  success-surface:   '#ecfdf5'
  success-border:    '#a7f3d0'
  success-text:      '#047857'

  warning:           '#d97706'
  warning-surface:   '#fffbeb'
  warning-border:    '#fde68a'
  warning-text:      '#92400e'

  error:             '#dc2626'
  error-surface:     '#fef2f2'
  error-border:      '#fecaca'
  error-text:        '#b91c1c'

  info:              '#068bd4'
  info-surface:      '#ecfeff'
  info-border:       '#a5f3fc'
  info-text:         '#0e7490'

# ─────────────────────────────────────────────
# TYPOGRAPHY
# ─────────────────────────────────────────────
typography:

  # ── Headline — Space Grotesk ─────────────────
  headline-2xl:
    fontFamily: 'Space Grotesk'
    fontSize:   '48px'
    fontWeight: '700'
    lineHeight: '56px'
    letterSpacing: '-0.03em'

  headline-xl:
    fontFamily: 'Space Grotesk'
    fontSize:   '36px'
    fontWeight: '700'
    lineHeight: '44px'
    letterSpacing: '-0.02em'

  headline-xl-mobile:
    fontFamily: 'Space Grotesk'
    fontSize:   '28px'
    fontWeight: '700'
    lineHeight: '36px'
    letterSpacing: '-0.02em'

  headline-lg:
    fontFamily: 'Space Grotesk'
    fontSize:   '28px'
    fontWeight: '600'
    lineHeight: '36px'
    letterSpacing: '-0.015em'

  headline-lg-mobile:
    fontFamily: 'Space Grotesk'
    fontSize:   '24px'
    fontWeight: '600'
    lineHeight: '32px'
    letterSpacing: '-0.015em'

  headline-md:
    fontFamily: 'Space Grotesk'
    fontSize:   '22px'
    fontWeight: '600'
    lineHeight: '28px'
    letterSpacing: '-0.01em'

  headline-sm:
    fontFamily: 'Space Grotesk'
    fontSize:   '18px'
    fontWeight: '600'
    lineHeight: '24px'
    letterSpacing: '0'

  # ── Body — Inter ─────────────────────────────
  body-lg:
    fontFamily: 'Inter'
    fontSize:   '16px'
    fontWeight: '400'
    lineHeight: '24px'
    letterSpacing: '-0.005em'

  body-md:
    fontFamily: 'Inter'
    fontSize:   '14px'
    fontWeight: '400'
    lineHeight: '20px'
    letterSpacing: '0'

  body-sm:
    fontFamily: 'Inter'
    fontSize:   '12px'
    fontWeight: '400'
    lineHeight: '16px'
    letterSpacing: '0'

  # ── Label — Inter (medium weight) ────────────
  label-lg:
    fontFamily: 'Inter'
    fontSize:   '14px'
    fontWeight: '500'
    lineHeight: '20px'
    letterSpacing: '0.01em'

  label-md:
    fontFamily: 'Inter'
    fontSize:   '13px'
    fontWeight: '500'
    lineHeight: '18px'
    letterSpacing: '0'

  label-sm:
    fontFamily: 'Inter'
    fontSize:   '11px'
    fontWeight: '500'
    lineHeight: '14px'
    letterSpacing: '0.02em'

  # ── Code / Mono — JetBrains Mono ─────────────
  code-lg:
    fontFamily: 'JetBrains Mono'
    fontSize:   '14px'
    fontWeight: '400'
    lineHeight: '22px'
    letterSpacing: '0'

  code-md:
    fontFamily: 'JetBrains Mono'
    fontSize:   '13px'
    fontWeight: '400'
    lineHeight: '20px'
    letterSpacing: '0'

  code-sm:
    fontFamily: 'JetBrains Mono'
    fontSize:   '11px'
    fontWeight: '500'
    lineHeight: '14px'
    letterSpacing: '0.02em'

# ─────────────────────────────────────────────
# SPACING (4px base grid)
# ─────────────────────────────────────────────
spacing:
  space-0:   '0px'
  space-px:  '1px'
  space-xs:  '0.25rem'   # 4px
  space-sm:  '0.5rem'    # 8px
  space-md:  '1rem'      # 16px
  space-lg:  '1.5rem'    # 24px
  space-xl:  '2rem'      # 32px
  space-2xl: '3rem'      # 48px
  space-3xl: '4rem'      # 64px

  gutter:    '1rem'      # Mobile  — 16px
  gutter-md: '1.5rem'    # Tablet  — 24px
  gutter-lg: '2rem'      # Desktop — 32px

  margin:    '1rem'
  margin-md: '1.5rem'
  margin-lg: '2rem'

# ─────────────────────────────────────────────
# BORDER RADIUS
# ─────────────────────────────────────────────
rounded:
  none:    '0px'
  xs:      '0.125rem'   # 2px  — tight badges
  sm:      '0.25rem'    # 4px  — buttons, inputs, tabs
  md:      '0.375rem'   # 6px  — small cards
  lg:      '0.5rem'     # 8px  — cards, panels
  xl:      '0.75rem'    # 12px — modals, dialogs
  2xl:     '1rem'       # 16px — large overlays
  full:    '9999px'     # pill — status indicators only

# ─────────────────────────────────────────────
# ELEVATION / SHADOWS
# ─────────────────────────────────────────────
elevation:
  0: 'none'
  1: '0 1px 3px rgba(15,23,42,0.08), 0 1px 2px rgba(15,23,42,0.04)'
  2: '0 4px 6px -1px rgba(15,23,42,0.08), 0 2px 4px -2px rgba(15,23,42,0.04)'
  3: '0 10px 15px -3px rgba(15,23,42,0.10), 0 4px 6px -4px rgba(15,23,42,0.05)'
  4: '0 20px 25px -5px rgba(15,23,42,0.12), 0 8px 10px -6px rgba(15,23,42,0.05)'
  focus-ring: '0 0 0 2px rgba(37,99,235,0.20)'
  focus-ring-secondary: '0 0 0 2px rgba(99,102,241,0.20)'
---

# Nexus Design System

> **Version 2.0** · Precision · Clarity · Engineering-Grade UI

---

## 1. Brand & Philosophy

Nexus is a **high-precision engineering platform** built for systems architects, DevOps engineers, and technical leadership. Every design decision prioritises:

- **Legibility first** — zero visual ambiguity across dense data surfaces
- **Immediate scanability** — clear hierarchy at every zoom level
- **Surgical precision** — the UI evokes an aerospace flight deck or elite developer workspace

### Style Pillars

| Pillar | Description |
|--------|-------------|
| **Technical Precision** | Crisp 1px borders, directional shadows, high-contrast layered planes |
| **Chromatic Discipline** | Four-family palette, purposeful accent usage, no decorative color |
| **Typographic Hierarchy** | Three distinct font roles — never mixed arbitrarily |
| **Spatial Rhythm** | Strict 4px/8px grid — all spacing is intentional and composable |

---

## 2. Color Palette

### 2.1 Brand Colors

Four primary families anchor the entire interface. Each family has a full tonal scale (50–950).

```
┌─────────────────────────────────────────────────────────────────┐
│  PRIMARY      Royal Blue  #2563EB   → Actions, focus, CTAs       │
│  SECONDARY    Indigo      #6366F1   → Highlights, charts, nodes   │
│  TERTIARY     Cyan Blue   #068BD4   → Live data, info, streams    │
│  NEUTRAL      Slate Dark  #0F172A   → Text, backgrounds, code     │
└─────────────────────────────────────────────────────────────────┘
```

### 2.2 Primary — Royal Blue

| Token | Hex | Usage |
|-------|-----|-------|
| `primary-50`  | `#eff6ff` | Hover tint backgrounds |
| `primary-100` | `#dbeafe` | Active surface backgrounds |
| `primary-200` | `#bfdbfe` | Subtle borders, focus rings |
| `primary-300` | `#93c5fd` | Decorative lines |
| `primary-400` | `#60a5fa` | Secondary icons |
| `primary-500` | `#3b82f6` | Default icon color |
| **`primary-600`** | **`#2563eb`** | **Brand primary — buttons, links, active state** |
| `primary-700` | `#1d4ed8` | Hover state on primary-600 |
| `primary-800` | `#1e40af` | Pressed / active state |
| `primary-900` | `#1e3a8a` | High-emphasis text on light |
| `primary-950` | `#172554` | Deep emphasis |

### 2.3 Secondary — Indigo

| Token | Hex | Usage |
|-------|-----|-------|
| `secondary-50`  | `#eef2ff` | Chip backgrounds |
| `secondary-100` | `#e0e7ff` | Selected row surfaces |
| `secondary-200` | `#c7d2fe` | Chip borders |
| `secondary-300` | `#a5b4fc` | Decorative dividers |
| `secondary-400` | `#818cf8` | Secondary chart series |
| **`secondary-500`** | **`#6366f1`** | **Brand secondary — structural highlights** |
| `secondary-600` | `#4f46e5` | Hover on secondary |
| `secondary-700` | `#4338ca` | Pressed secondary |
| `secondary-800` | `#3730a3` | High-emphasis secondary text |
| `secondary-900` | `#312e81` | Deep secondary |
| `secondary-950` | `#1e1b4b` | Darkest secondary |

### 2.4 Tertiary — Cyan Blue

| Token | Hex | Usage |
|-------|-----|-------|
| `tertiary-50`  | `#ecfeff` | Info callout backgrounds |
| `tertiary-100` | `#cffafe` | Active stream surfaces |
| `tertiary-200` | `#a5f3fc` | Info chip borders |
| `tertiary-300` | `#67e8f9` | Chart grid lines |
| `tertiary-400` | `#22d3ee` | Secondary telemetry |
| `tertiary-500` | `#06b6d4` | Live indicators |
| **`tertiary-600`** | **`#068bd4`** | **Brand tertiary — realtime data, info** |
| `tertiary-700` | `#0369a1` | Hover on tertiary |
| `tertiary-800` | `#075985` | Pressed tertiary |
| `tertiary-900` | `#0c4a6e` | High-emphasis tertiary text |
| `tertiary-950` | `#082f49` | Darkest tertiary |

### 2.5 Neutral — Slate

| Token | Hex | Usage |
|-------|-----|-------|
| `neutral-0`   | `#ffffff` | Card surfaces, modal backgrounds |
| `neutral-50`  | `#f8fafc` | Subtle card backgrounds |
| `neutral-100` | `#f1f5f9` | Table row hover |
| `neutral-200` | `#e2e8f0` | Subtle borders, dividers |
| `neutral-300` | `#cbd5e1` | Default borders |
| `neutral-400` | `#94a3b8` | Strong borders, placeholder text |
| `neutral-500` | `#64748b` | Muted text, icons |
| `neutral-600` | `#475569` | Secondary text |
| `neutral-700` | `#334155` | Primary text on light |
| `neutral-800` | `#1e293b` | High-emphasis text |
| **`neutral-900`** | **`#0f172a`** | **Brand neutral — code bg, dark surfaces** |
| `neutral-950` | `#020617` | Absolute darkest |

### 2.6 Surface Architecture

```
Level 0 — App Canvas         #faf8ff   (cool-tinted off-white)
Level 1 — Cards & Panels     #ffffff   (pure white containers)
Level 2 — Subtle Sub-panels  #f8fafc   (secondary drawers, inspectors)
Level 3 — Code Wells         #0f172a   (terminal / diff blocks)
```

### 2.7 Semantic State Colors

| State | Background | Border | Text |
|-------|-----------|--------|------|
| **Success** | `#ecfdf5` | `#a7f3d0` | `#047857` |
| **Warning** | `#fffbeb` | `#fde68a` | `#92400e` |
| **Error** | `#fef2f2` | `#fecaca` | `#b91c1c` |
| **Info** | `#ecfeff` | `#a5f3fc` | `#0e7490` |

---

## 3. Typography

Three typefaces. Three purposes. Never mixed arbitrarily.

### 3.1 Font Stack

| Family | Role | Import |
|--------|------|--------|
| **Space Grotesk** | Headlines, metric displays, section titles | `google/fonts` |
| **Inter** | Body copy, UI labels, form fields, tables | `google/fonts` |
| **JetBrains Mono** | Code, badges, IDs, timestamps, logs | `jetbrains/fonts` |

```css
/* Google Fonts import */
@import url('https://fonts.googleapis.com/css2?family=Space+Grotesk:wght@400;500;600;700&family=Inter:wght@400;500;600&family=JetBrains+Mono:wght@400;500&display=swap');

/* CSS Custom Properties */
--font-headline: 'Space Grotesk', system-ui, sans-serif;
--font-body:     'Inter', system-ui, sans-serif;
--font-mono:     'JetBrains Mono', 'Fira Code', monospace;
```

### 3.2 Type Scale

#### Headlines — Space Grotesk

| Token | Size | Weight | Line Height | Letter Spacing | Usage |
|-------|------|--------|-------------|----------------|-------|
| `headline-2xl` | 48px | 700 | 56px | −0.03em | Hero / landing titles |
| `headline-xl` | 36px | 700 | 44px | −0.02em | Page titles |
| `headline-xl-mobile` | 28px | 700 | 36px | −0.02em | Page titles (mobile) |
| `headline-lg` | 28px | 600 | 36px | −0.015em | Section headers |
| `headline-lg-mobile` | 24px | 600 | 32px | −0.015em | Section headers (mobile) |
| `headline-md` | 22px | 600 | 28px | −0.01em | Card headers, dialog titles |
| `headline-sm` | 18px | 600 | 24px | 0 | Sub-section titles |

#### Body — Inter

| Token | Size | Weight | Line Height | Letter Spacing | Usage |
|-------|------|--------|-------------|----------------|-------|
| `body-lg` | 16px | 400 | 24px | −0.005em | Primary body text, descriptions |
| `body-md` | 14px | 400 | 20px | 0 | Table text, secondary copy |
| `body-sm` | 12px | 400 | 16px | 0 | Captions, helper text |

#### Labels — Inter (Medium)

| Token | Size | Weight | Line Height | Letter Spacing | Usage |
|-------|------|--------|-------------|----------------|-------|
| `label-lg` | 14px | 500 | 20px | +0.01em | Button labels, nav items |
| `label-md` | 13px | 500 | 18px | 0 | Form labels, table headers |
| `label-sm` | 11px | 500 | 14px | +0.02em | Uppercase section labels |

#### Code — JetBrains Mono

| Token | Size | Weight | Line Height | Letter Spacing | Usage |
|-------|------|--------|-------------|----------------|-------|
| `code-lg` | 14px | 400 | 22px | 0 | Inline code, primary log view |
| `code-md` | 13px | 400 | 20px | 0 | Badges, IDs, timestamps |
| `code-sm` | 11px | 500 | 14px | +0.02em | Status tags, compact metadata |

### 3.3 Legibility Rules

- **Tabular numbers** — always use `font-variant-numeric: tabular-nums` in tables and metric displays
- **No faux italic** on numeric readouts or monospaced tokens
- **High-density tables** default to `body-md` text + `code-md` for ID/numeric cells
- **Mobile** breakpoints always apply the `-mobile` headline variant

---

## 4. Layout & Spacing

### 4.1 Grid System

| Breakpoint | Columns | Gutter | Margin | Key Layouts |
|------------|---------|--------|--------|-------------|
| **Mobile** `< 768px` | 4 | 16px | 16px | Single-column stack |
| **Tablet** `768–1279px` | 8 | 24px | 24px | Collapsed sidebar + content |
| **Desktop** `≥ 1280px` | 12 | 32px | 32px | Left rail + canvas + inspector |

**Desktop reference layout:**
```
┌──────────┬─────────────────────────┬────────────────┐
│  Left    │                         │    Telemetry   │
│  Rail    │      Main Canvas        │    Inspector   │
│  280px   │      (8 col)            │    (4 col)     │
└──────────┴─────────────────────────┴────────────────┘
```

### 4.2 Spacing Scale (4px base)

| Token | Value | Pixels | Usage |
|-------|-------|--------|-------|
| `space-xs` | 0.25rem | 4px | Icon gaps, badge vertical padding |
| `space-sm` | 0.5rem | 8px | Button groups, field-to-label gaps |
| `space-md` | 1rem | 16px | Card padding, form gutters |
| `space-lg` | 1.5rem | 24px | Inter-card spacing |
| `space-xl` | 2rem | 32px | Section breaks |
| `space-2xl` | 3rem | 48px | Page-level metric row separation |
| `space-3xl` | 4rem | 64px | Major layout divisions |

---

## 5. Elevation & Depth

Visual depth is established through **crisp borders and directional shadows only** — no neumorphism, no blur rings.

### 5.1 Elevation Levels

| Level | Background | Border | Shadow | Used For |
|-------|-----------|--------|--------|---------|
| **L0 — Canvas** | `#faf8ff` | — | none | Root app background |
| **L1 — Panels** | `#ffffff` | `1px solid #cbd5e1` | `elevation-1` | Cards, sidebars, log panels |
| **L2 — Interactive** | `#ffffff` | `1px solid #94a3b8` | `elevation-2` | Card hover, toolbar popovers |
| **L3 — Overlays** | `#ffffff` | `1px solid #94a3b8` | `elevation-3` | Modals, drawers, menus |
| **L4 — Peak** | `#ffffff` | `1px solid #64748b` | `elevation-4` | Command palette, top sheets |
| **Inset — Code** | `#0f172a` | `1px solid #1e293b` | none | Terminal, diff, log inspector |

### 5.2 Shadow Tokens

```css
--elevation-1: 0 1px 3px rgba(15,23,42,0.08), 0 1px 2px rgba(15,23,42,0.04);
--elevation-2: 0 4px 6px -1px rgba(15,23,42,0.08), 0 2px 4px -2px rgba(15,23,42,0.04);
--elevation-3: 0 10px 15px -3px rgba(15,23,42,0.10), 0 4px 6px -4px rgba(15,23,42,0.05);
--elevation-4: 0 20px 25px -5px rgba(15,23,42,0.12), 0 8px 10px -6px rgba(15,23,42,0.05);
--focus-ring:  0 0 0 2px rgba(37,99,235,0.20);
--focus-ring-secondary: 0 0 0 2px rgba(99,102,241,0.20);
```

---

## 6. Shape & Border Radius

Restrained radius scale supports an enterprise, engineering-grade aesthetic.

| Token | Value | Usage |
|-------|-------|-------|
| `rounded-none` | 0px | Flush table cells, full-bleed panels |
| `rounded-xs` | 2px | Tight inline badges |
| `rounded-sm` | 4px | **Buttons, inputs, tabs, chips** |
| `rounded-md` | 6px | Small card sub-elements |
| `rounded-lg` | 8px | **Cards, drawers, panels** |
| `rounded-xl` | 12px | **Modals, dialog overlays** |
| `rounded-2xl` | 16px | Large overlay sheets |
| `rounded-full` | 9999px | Status pills only — not cards or buttons |

> **Rule:** Pill rounding (`rounded-full`) is **strictly forbidden** on cards and standard action buttons.

---

## 7. Components

### 7.1 Buttons

#### Primary Button
```
Background:  #2563eb (primary-600)
Text:        #ffffff
Border:      1px solid #1d4ed8 (primary-700)
Shadow:      0 1px 2px rgba(0,0,0,0.05)
Radius:      rounded-sm (4px)
Padding:     8px 16px
Font:        label-lg (Inter 14px/500)

Hover   → background: #1d4ed8
Active  → background: #1e40af, translateY(1px)
Disabled → opacity: 0.5, cursor: not-allowed
```

#### Secondary / Outlined Button
```
Background:  #ffffff
Text:        #0f172a
Border:      1px solid #cbd5e1
Radius:      rounded-sm (4px)
Font:        label-lg

Hover   → background: #f8fafc, border: #94a3b8
Active  → background: #f1f5f9
```

#### Ghost / Tertiary Button
```
Background:  transparent
Text:        #475569
Border:      none
Font:        label-lg

Hover   → background: rgba(203,213,225,0.4), text: #0f172a
```

#### Destructive Button
```
Background:  #dc2626
Text:        #ffffff
Border:      1px solid #b91c1c
Font:        label-lg

Hover   → background: #b91c1c
```

#### Inverted Button
```
Background:  #0f172a
Text:        #ffffff
Border:      1px solid #1e293b
Font:        label-lg

Hover   → background: #1e293b
```

---

### 7.2 Cards & Panels

```
Surface:     #ffffff
Border:      1px solid #cbd5e1
Shadow:      elevation-1
Radius:      rounded-lg (8px)
Padding:     space-md (16px)

Header area:
  Divider:   1px solid #e2e8f0 (below header)
  Title:     headline-sm / Space Grotesk 18px 600
  Actions:   top-right aligned, icon buttons

Hover state (interactive cards):
  Border:    1px solid #94a3b8
  Shadow:    elevation-2
  Transition: border 150ms ease, box-shadow 150ms ease
```

---

### 7.3 Chips & Badges

> All badges use **JetBrains Mono** at `code-sm` (11px), with uppercase + `letter-spacing: 0.02em`.

| Variant | Background | Border | Text Color |
|---------|-----------|--------|------------|
| **Active / Info** | `#ecfeff` | `1px solid #a5f3fc` | `#0e7490` |
| **Building / Secondary** | `#eef2ff` | `1px solid #c7d2fe` | `#4338ca` |
| **Success / Healthy** | `#ecfdf5` | `1px solid #a7f3d0` | `#047857` |
| **Warning** | `#fffbeb` | `1px solid #fde68a` | `#92400e` |
| **Error** | `#fef2f2` | `1px solid #fecaca` | `#b91c1c` |
| **Neutral** | `#f1f5f9` | `1px solid #cbd5e1` | `#475569` |

```
Radius:   rounded-xs (2px) to rounded-sm (4px)
Padding:  2px 6px (xs) or 4px 8px (sm)
```

---

### 7.4 Form Inputs & Search

```
Surface:      #ffffff
Border:       1px solid #cbd5e1
Radius:       rounded-sm (4px)
Padding:      8px 12px
Font:         body-md (Inter 14px/400)
Placeholder:  #94a3b8

Focus state:
  Border:     1px solid #2563eb
  Ring:       0 0 0 2px rgba(37,99,235,0.20)   (no blur)

Error state:
  Border:     1px solid #dc2626
  Ring:       0 0 0 2px rgba(220,38,38,0.15)

Prefix/suffix icons:  #64748b
Label:               label-md (Inter 13px/500), color: #334155
Helper text:         body-sm (12px), color: #64748b
```

**Search Field specific:**
```
Prefix:  magnifier icon at #94a3b8
Radius:  rounded-sm (4px)
Width:   min 240px, max 480px
```

---

### 7.5 Checkboxes & Radio Buttons

```
Checkbox:
  Size:      16×16px
  Border:    1px solid #cbd5e1
  Radius:    rounded-xs (2px)
  Surface:   #ffffff

  Checked:
    Fill:    #2563eb
    Check:   1.5px white geometric tick
    No neumorphic bevel

Radio:
  Size:      16×16px
  Border:    1px solid #cbd5e1
  Radius:    rounded-full
  Surface:   #ffffff

  Checked:
    Ring:    #2563eb
    Pip:     6×6px #2563eb circle centered
```

---

### 7.6 Navigation

#### Left Sidebar Rail
```
Background:    #0f172a (neutral-900)
Width:         280px (expanded) / 64px (icon-rail collapsed)
Border-right:  1px solid #1e293b

Nav item (default):
  Text:        #94a3b8 (neutral-400)
  Icon:        #64748b
  Padding:     10px 16px
  Font:        label-lg (Inter 14px/500)
  Radius:      rounded-sm (4px)

Nav item (hover):
  Background:  rgba(255,255,255,0.06)
  Text:        #e2e8f0

Nav item (active):
  Background:  rgba(37,99,235,0.20)
  Text:        #ffffff
  Icon:        #2563eb
  Left accent: 3px solid #2563eb
```

#### Top Bar
```
Background:    #ffffff
Border-bottom: 1px solid #e2e8f0
Height:        56px
Shadow:        elevation-1
```

---

### 7.7 Data Tables

```
Container:
  Surface:  #ffffff
  Border:   1px solid #cbd5e1
  Radius:   rounded-lg (8px)
  Shadow:   elevation-1

Header row:
  Background:      #f8fafc
  Text:            label-sm uppercase, color: #64748b
  Font:            JetBrains Mono 11px/500, letter-spacing: 0.02em
  Border-bottom:   1px solid #cbd5e1
  Padding:         10px 16px

Body rows:
  Default:         #ffffff
  Hover:           #f1f5f9
  Selected:        #eff6ff, left border: 2px solid #2563eb
  Padding:         12px 16px
  Border-bottom:   1px solid #e2e8f0

Numeric / ID cells:
  Font:            JetBrains Mono (code-md)
  font-variant-numeric: tabular-nums
  Text-align:      right (numeric) / left (ID)
```

---

### 7.8 Code Blocks & Terminal

```
Container:
  Background:  #0f172a
  Border:      1px solid #1e293b
  Radius:      rounded-lg (8px)
  Padding:     space-md (16px)
  Font:        JetBrains Mono (code-md)
  Color:       #e2e8f0

Syntax highlighting:
  Keywords:    #818cf8  (secondary-400 / indigo)
  Strings:     #34d399  (emerald)
  Comments:    #475569  (neutral-600)
  Numbers:     #fb923c  (orange)
  Functions:   #22d3ee  (tertiary-400 / cyan)
  Variables:   #e2e8f0  (neutral-200)
  Operators:   #94a3b8  (neutral-400)

Prompt / output prefix:
  Color:       #068bd4  (tertiary-600)

Selection:
  Background:  rgba(37,99,235,0.25)
```

---

## 8. Interaction States

| State | Visual Treatment |
|-------|-----------------|
| **Default** | Elevation L1, `border-default` border |
| **Hover** | Elevation L2, `border-strong` border, 150ms ease transition |
| **Focus** | `border-focus` (#2563eb), 2px focus ring, no blur |
| **Active / Pressed** | Elevation L0, translateY(1px), slight background darken |
| **Disabled** | opacity: 0.5, cursor: not-allowed, no shadow |
| **Loading** | Skeleton shimmer `#e2e8f0 → #f1f5f9 → #e2e8f0` |
| **Error** | `error` border (#dc2626), error focus ring |
| **Success** | `success` border (#059669), brief check animation |

### Transition Defaults
```css
--transition-fast:   100ms ease;
--transition-base:   150ms ease;
--transition-slow:   250ms ease;
--transition-spring: 300ms cubic-bezier(0.34, 1.56, 0.64, 1);
```

---

## 9. Accessibility

- **Contrast ratio** — All text meets WCAG AA (4.5:1 for body, 3:1 for large text/UI)
- **Primary `#2563EB` on white** → 5.03:1 ✓ AA
- **`neutral-600` on white** → 4.97:1 ✓ AA
- **Focus rings** — Every interactive element must have a visible 2px focus ring using `rgba(37,99,235,0.20)` with `border-focus` (#2563eb)
- **Touch targets** — Minimum 44×44px on mobile for all interactive elements
- **Color alone** — Never rely on color alone to convey state; always pair with icon or label
- **Motion** — Respect `prefers-reduced-motion: reduce` — disable all non-essential animations

---

## 10. Design Do's & Don'ts

| ✅ Do | ❌ Don't |
|-------|---------|
| Use `rounded-sm` (4px) for buttons and inputs | Use `rounded-full` on buttons or cards |
| Use `border-default` (#cbd5e1) for card borders | Use no border at all on cards |
| Use JetBrains Mono for IDs, timestamps, hashes | Mix fonts arbitrarily within a component |
| Add a 2px focus ring on every interactive element | Use blur-ring or neumorphic inner shadow for focus |
| Use tabular-nums on numeric table columns | Left-align currency / numeric data columns |
| Use semantic colors for state (error, success) | Use arbitrary custom colors for state feedback |
| Downscale headlines to `-mobile` variant on phones | Scale down font size with `transform: scale()` |
| Group spacing to nearest 4px multiple | Use arbitrary pixel values outside the spacing scale |
| Use elevation shadows for depth hierarchy | Use opacity reduction as the only depth cue |
| Keep status pills (`rounded-full`) to tiny indicators | Apply pill shape to navigation items or action buttons |