# UI design system and user requirements

## Latest user requirement (overrides older speculative style directions)
Linux controls must look like terminal commands/widgets: compact, utilitarian, command-first. They must not resemble generic AI-generated rounded pills or gradient cards.

## Current Linux Workspace implementation
- Flat dark surface, muted edge border, restrained terminal green for primary action; no gradients.
- Monospace labels, compact square geometry, left-aligned actions and shell prompt `›_` marker.
- Minimum 48 dp row hit target retained for touch; responsive FlowRow layout for narrow portrait / Galaxy S24 Ultra / landscape.
- Existing action labels and click behavior remain localized and unchanged; decorative prompt is not presented as an executable command.
- The user also requested compact Linux widgets, intuitive navigation and fixing the blank page after right-swipe. Ordinary empty Home pages expose real add actions; horizontal pager/hidden offset bug is covered by regression tests.

## Acceptance still needed
Review portrait and landscape on Galaxy S24 Ultra, text scaling, keyboard/IME, contrast, talkback, scroll versus horizontal swipes, and empty-page navigation. Ensure command rows remain legible and controls do not shrink below touch target. No screenshot/evidence of final restyle on device exists yet.

## Shared tools and settings

The handoff's Omalauncher reference sets the geometry for CRAKA panels. Shared assistant, setup, AURA and engineering screens use flat surfaces, thin outlines, panel corners up to 6 dp and controls with 4 dp corners. Align actions to the leading edge and keep a 48 dp touch target. Use monospace for commands and system values. Keep saved data, labels and action handlers through the visual changes.

## Live scenes and AURA optics

Borealis uses slow northern lights, a gentle glow over the lake, soft reflections, drifting mist and wind. Winter scenes may add fine snow and sparse particles at different depths. Keep the sky and foreground quiet around text, widgets and terminal controls.

Glass panels use the same scene coordinates and phase as the wallpaper. Bright regions color the rim and shape the highlights. Refraction and glow should stay legible through swipes, widget redraws and desktop resizing.

AURA Studio must offer Off, Minimal, Standard and Enhanced AURA profiles. Give independent control of aurora motion, snow, particles, glow, glass refraction and motion intensity. Preserve the selected settings through restart and let device limits reduce the effective quality temporarily.

This is a CRAKA OS 1.0 release criterion. Test sustained rendering and input responsiveness in portrait, landscape and DeX on Galaxy S24 Ultra, including battery saver, thermal pressure, app launches, Linux workloads, local AI and widgets. See [AURA rendering and acceptance](AURA_EFFECTS.md).
