---
name: "ClinicCare — Healthcare Mobile Design System"
description: "An Arabic-first RTL Material Design 3 mobile design system for smart clinic discovery, live queue tracking, and single-doctor clinic management in Egypt."
---

## Overview

ClinicCare is a modern, trustworthy healthcare mobile application designed for Android (Jetpack Compose & Material Design 3) at a 393×852 dp reference viewport, built natively in **Arabic (RTL)** for Egypt (currency: **EGP / ج.م**).

- **Brand Personality:** Calm, clinically trustworthy, transparent, and effortless.
- **Visual Direction:** Clean light-first surfaces (`#F6F8FC` canvas, `#FFFFFF` cards) anchored by a crisp medical teal (`#0D9488` primary, `#14B8A6` secondary) and high-legibility slate typography (`#0F172A`).
- **Two Experiences, One Identity:**
  - **Patient App:** Warm, reassuring, discovery-focused, centered on live queue transparency and conversational AI assistance.
  - **Clinic App:** Structured, operational, scannable at a glance for a single-doctor clinic managing live queues, appointments, patients, and finances.

### Do's and Don'ts
- **Do** set `dir="rtl"` and `lang="ar"` on `<html>` on every screen.
- **Do** use Material Symbols Outlined (`material-symbols-outlined`) consistently across all icons.
- **Do** use `16px` (`rounded-lg`) corner radius on cards, `12px` (`rounded-md`) on buttons and inputs, and `16px` (`p-gutter-md`) standard screen padding.
- **Do** pair semantic status colors (success, warning, error) with clear Arabic text labels and icons.
- **Don't** use excessive gradients, glassmorphism (`backdrop-blur`), neon glows, or overly crowded layouts.
- **Don't** expose other patients' names or medical info in patient-facing live queue screens (anonymous queue numbers only).

## Colors

The color system preserves ClinicCare's exact healthcare teal and slate palette alongside accessible semantic status colors and soft container tints for badges, active states, and live queue indicators.

```yaml
colors:
  primary: "#0D9488"
  on-primary: "#1D1D1D"
  primary-container: "#CCFBF1"
  on-primary-container: "#0F766E"
  secondary: "#14B8A6"
  on-secondary: "#042F2E"
  secondary-container: "#E0F2FE"
  on-secondary-container: "#0369A1"
  background: "#F6F8FC"
  on-background: "#0F172A"
  surface: "#FFFFFF"
  on-surface: "#0F172A"
  surface-container-low: "#F8FAFC"
  surface-container: "#F1F5F9"
  surface-container-high: "#E2E8F0"
  on-surface-variant: "#64748B"
  outline: "#CBD5E1"
  outline-variant: "#E2E8F0"
  success: "#16A34A"
  on-success: "#272727"
  success-container: "#DCFCE7"
  on-success-container: "#166534"
  warning: "#F59E0B"
  on-warning: "#0F172A"
  warning-container: "#FEF3C7"
  on-warning-container: "#92400E"
  error: "#DC2626"
  on-error: "#FFFFFF"
  error-container: "#FEE2E2"
  on-error-container: "#991B1B"
```

## Typography

ClinicCare uses **Cairo** for headlines and display numerals (such as live queue numbers and financial metrics) paired with **Tajawal** for clean, highly legible Arabic body copy, form labels, and navigation items.

```yaml
typography:
  display-lg:
    fontFamily: "Cairo"
    fontSize: 40px
    fontWeight: 700
    lineHeight: 48px
    letterSpacing: 0px
  display-lg-mobile:
    fontFamily: "Cairo"
    fontSize: 32px
    fontWeight: 700
    lineHeight: 40px
    letterSpacing: 0px
  headline-lg:
    fontFamily: "Cairo"
    fontSize: 24px
    fontWeight: 700
    lineHeight: 32px
    letterSpacing: 0px
  headline-md:
    fontFamily: "Cairo"
    fontSize: 20px
    fontWeight: 700
    lineHeight: 28px
    letterSpacing: 0px
  title-lg:
    fontFamily: "Cairo"
    fontSize: 18px
    fontWeight: 700
    lineHeight: 26px
    letterSpacing: 0px
  title-md:
    fontFamily: "Cairo"
    fontSize: 16px
    fontWeight: 600
    lineHeight: 24px
    letterSpacing: 0px
  body-lg:
    fontFamily: "Tajawal"
    fontSize: 16px
    fontWeight: 400
    lineHeight: 24px
    letterSpacing: 0px
  body-md:
    fontFamily: "Tajawal"
    fontSize: 14px
    fontWeight: 400
    lineHeight: 21px
    letterSpacing: 0px
  body-sm:
    fontFamily: "Tajawal"
    fontSize: 12px
    fontWeight: 400
    lineHeight: 18px
    letterSpacing: 0px
  label-lg:
    fontFamily: "Cairo"
    fontSize: 14px
    fontWeight: 600
    lineHeight: 20px
    letterSpacing: 0px
  label-md:
    fontFamily: "Tajawal"
    fontSize: 12px
    fontWeight: 500
    lineHeight: 16px
    letterSpacing: 0px
  label-sm:
    fontFamily: "Tajawal"
    fontSize: 11px
    fontWeight: 500
    lineHeight: 14px
    letterSpacing: 0px
```

## Layout & Spacing

Designed for a **393 × 852 dp** Android mobile viewport with a **16px** standard horizontal screen padding (`gutter-md`), `12px` card/list item gaps, and a strict 4px/8px spacing rhythm. Persistent bottom navigation bars sit at `64px`–`72px` height with safe bottom padding on main content.

```yaml
spacing:
  gutter-xs: 4px
  gutter-sm: 8px
  gutter-md: 16px
  gutter-lg: 24px
  gutter-xl: 32px
  section: 24px
  page-margin: 16px
```

## Elevation & Depth

ClinicCare uses **subtle shadows paired with clean 1px borders** (`outline-variant` `#E2E8F0`) on `#FFFFFF` cards over the `#F6F8FC` background. Avoid heavy drop shadows or translucent blur layers. Active or highlighted cards (such as the live queue card or selected account card) use a crisp `1.5px` or `2px` `primary` border with a soft `primary-container` tint.

## Shapes

Consistent Material Design 3 rounded geometry: `16px` (`lg`) for cards and sheets, `12px` (`md`) for buttons and input fields, `8px` (`DEFAULT`) for inner chips and badges, and `9999px` (`full`) for avatars, pills, and live status dots.

```yaml
rounded:
  sm: 6px
  DEFAULT: 8px
  md: 12px
  lg: 16px
  xl: 24px
  full: 9999px
```

## Motion & Micro-interaction

Interactions are crisp, responsive, and understated, matching Material Design 3 Android motion curves.

```yaml
motion:
  state-change:
    duration: 120ms
    delay: 0ms
    timingFunction: ease-out
  surface-enter:
    duration: 250ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  surface-exit:
    duration: 150ms
    delay: 0ms
    timingFunction: cubic-bezier(0.3, 0, 1, 1)
```

## Voice & Content Strategy

- **Tone:** Warm, clear, Egyptian-friendly Modern Standard Arabic for UI labels and natural Egyptian Arabic for conversational AI prompts.
- **Numbers & Currency:** Use Western Arabic numerals (`0-9`) for readability in prices, queue numbers, and times (`300 ج.م`, `25 دقيقة`, `رقم 12`).
- **Action Labels:** Clear verb-first Arabic CTAs (`احجز الآن`, `تتبع دورك`, `استدعاء المريض التالي`, `تأكيد الحجز`).
- **Privacy:** On patient-facing live queue screens, display anonymous queue numbers only (`المريض رقم 8`, `دورك رقم 12`), never other patients' names.

## Components

Component implementations live as individual HTML sticker sheet files in
`components/`. Each file contains the canonical, styled HTML components with
`<!-- COMPONENT: name -->` comment markers. Read each file before use.

- **Badge** → `@components/badge.html` — `badge-numeric`, `badge-dot`
- **Button** → `@components/button.html` — `button-primary`, `button-icon`, `button-with-icon`
- **Card** → `@components/card.html` — `card-elevated`, `card-action`, `card-interactive`, `card-interactive-2`
- **Input Field** → `@components/input-field.html` — `input-field-text`, `input-field-icon`
- **Searchbar** → `@components/searchbar.html` — `searchbar-standard`, `searchbar-with-suggestions`
