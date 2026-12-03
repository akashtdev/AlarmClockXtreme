package com.sysadmindoc.alarmclock.ui.theme

import androidx.compose.ui.graphics.Color

// ─── Primary palette ────────────────────────────────────────────────────────
// Modelled on the iOS dark-mode system blue (accessible variant), so the
// fallback accent clears AA as text on cards.
val BluePrimary = Color(0xFF409CFF)
val BlueLight = Color(0xFF70B7FF)
val BlueDark = Color(0xFF0A3A75)

// ─── Surface ladder ─────────────────────────────────────────────────────────
// Neutral greys after the iOS "inset grouped" dark palette: a near-black page,
// grouped cards one step up, and controls nested in a card one step above
// that. No blue tint, so the accent is the only colour on screen.
val SurfaceDark = Color(0xFF0A0A0C)    // App background (systemBackground)
val SurfaceMedium = Color(0xFF151517)  // Sheets, tab bar, sticky regions
val SurfaceCard = Color(0xFF1C1C1E)    // Grouped cards (secondarySystemGroupedBackground)
val SurfaceLight = Color(0xFF2C2C2E)   // Fields, chips, tiles inside a card
// Tiles nested inside a card. Any SurfaceCard fill there, at any alpha,
// paints the card's own color and the tile vanishes.
val SurfaceInset = SurfaceLight

// ─── Hero accents ───────────────────────────────────────────────────────────
// Subtler hero gradient. The previous mix had three transitions in one band
// which fought the radial accent — now it's a single deep wash that lets the
// primary radial breathe.
val HeaderTop = Color(0xFF1F5FA0)
val HeaderBottom = SurfaceDark

// ─── Text ───────────────────────────────────────────────────────────────────
// TextPrimary stays just shy of pure white to soften AMOLED bloom. Secondary
// nudges cooler so the muted line-height between title and body reads cleanly
// in the dark surfaces.
val TextPrimary = Color(0xFFF5F5F7)
val TextSecondary = Color(0xFFAEAEB2)
// Muted helper/caption text. Brightened from the old 0xFF6A819F so it clears
// WCAG AA (>=4.5:1) for body copy on the elevated surfaces it actually renders
// on — card bodies (SurfaceCard) and chips/tiles/inputs (SurfaceLight), where
// the old value measured 4.11:1 and 3.77:1. Still a clear step below
// TextSecondary, preserving the title/body/caption hierarchy.
// Neutral now; measures about 4.8:1 on SurfaceLight and 5.8:1 on SurfaceCard.
val TextMuted = Color(0xFF98989F)

// ─── Semantic accents ───────────────────────────────────────────────────────
val AccentBlue = BluePrimary
val AccentRed = Color(0xFFFF6961)
val SnoozeYellow = Color(0xFFFFD60A)
val DismissGreen = Color(0xFF30D158)
// Severe weather banner fill (tornado warnings). Deep enough that TextPrimary
// reads on it at about 5.8:1.
val SevereAlertRed = Color(0xFFB7271A)

// ─── Toggle colors ──────────────────────────────────────────────────────────
val ToggleOn = AccentBlue
val ToggleOff = Color(0xFFF2F2F7)      // iOS-style white thumb
val ToggleTrackOff = Color(0xFF39393D)

// ─── Border / overlay tokens ────────────────────────────────────────────────
// Two stroke weights and one hover wash, used everywhere. Keeping them in
// one place stops cards, chips, and inputs from drifting apart over time.
val BorderSubtle = Color(0x1AFFFFFF)   // 10% white — hairline separators
val BorderStrong = Color(0x33FFFFFF)   // 20% white — focused / selected
val OverlayHover = Color(0x0FFFFFFF)   // 6% white — hover / pressed wash

// ─── Night Clock ────────────────────────────────────────────────────────────
// The bedside surface is its own palette: darker than the app's own ladder so
// it does not light a room, and deliberately low-contrast except for the one
// thing a person needs to read when they cannot find their way out of it.
val NightClockTop = Color(0xFF02060D)
val NightClockBottom = Color(0xFF000000)
// The wash behind the date pill and the exit hint. 4% white on near-black.
val NightClockPanel = Color(0x0AFFFFFF)
// The exit hint. TextMuted at 0.58 measured 2.8:1 on that panel, under the
// 3:1 WCAG asks of non-text and large text alike, which is a bad place to be
// for the only instruction on the screen. NightClockContrastTest pins it.
val NightClockHint = Color(0xB87E93AE)
