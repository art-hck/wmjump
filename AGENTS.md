# WMJump Project Instructions

## Product And Platform

- WMJump is a native Android sports utility built with Kotlin, Jetpack Compose, and Material 3.
- Treat the current app architecture, behavior, navigation, and tests as the source of truth.
- Preserve existing workflows unless the user explicitly requests a behavioral or structural change.
- Do not introduce web, React Native, Flutter, iOS, landing-page, or marketing-site patterns.

## UI/UX Direction

- Use `ui-ux-pro-max` as an advisory source for UI/UX reviews and design decisions.
- When using it, query and apply the `jetpack-compose` stack only.
- Prefer Android Material 3 components, platform conventions, semantic theme tokens, and existing project patterns.
- Design for a focused, utilitarian sports measurement app: fast scanning, clear hierarchy, reliable states, and efficient repeated use.
- Prioritize jump results, training controls, sensor status, and recovery from errors over decoration.
- Keep screens compact and calm. Avoid decorative gradients, glassmorphism, neumorphism, glow effects, oversized typography, excessive animation, and unnecessary cards.
- Do not redesign established navigation or workflows solely because the skill suggests a different generic pattern.
- Keep one clear primary action per screen and visually subordinate secondary or destructive actions.
- Use Material icons rather than emoji as interface icons.
- Support light and dark themes, system font scaling, sufficient contrast, screen readers, and touch targets of at least `48dp`.
- Use the Material spacing and typography systems; avoid raw colors and arbitrary dimensions inside components.
- Verify layouts on compact phone screens and ensure translated Russian text is not clipped or overlapped.

## Change Discipline

- Before changing UI, inspect the current Compose implementation and reuse existing components and conventions.
- Keep UI-only changes separate from BLE, recording, detector, and training-history behavior.
- Add or update focused tests when a UI change affects state, navigation, or user-visible behavior.
- Verify Android changes with:

```bash
docker compose run --rm android ./gradlew test assembleDebug lintDebug
```
