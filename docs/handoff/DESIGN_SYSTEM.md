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
