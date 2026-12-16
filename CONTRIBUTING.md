# Contributing to Finnish

Thanks for your interest. Finnish is a small, opinionated app, so the best contributions are focused ones:
a clear bug fix, a small improvement, or a well-argued idea.

## Before you start

- **Bugs**: open a [bug report](https://github.com/creepyzzzz/Finnish/issues/new?template=bug_report.yml) with your
  device, Android version and app version (Settings, bottom line).
- **Ideas**: open a [feature request](https://github.com/creepyzzzz/Finnish/issues/new?template=feature_request.yml)
  first, so we can agree on it before you write code.
- **Security**: see [SECURITY.md](SECURITY.md). Do not report security issues in public.

## Build

See [Build from source](README.md#build-from-source) in the README. In short: JDK 17 or 21, the Android SDK
(platform 36), then `./gradlew assembleDebug`.

Run the unit tests before opening a pull request:

```bash
./gradlew :app:testDebugUnitTest
```

## Code guidelines

- Read [AGENTS.md](AGENTS.md) first. It explains the architecture, the libraries that are pinned on purpose, and
  the rules for UI code.
- Kotlin + Jetpack Compose on [Mochi](https://github.com/feice11/mochi-compose). Do not add Material 3, Material
  icons, Navigation Compose or Hilt.
- Keep changes small and on topic. One pull request, one change.
- Keep motion smooth: read animated values in the draw or layout phase, avoid allocating per frame.
- Never rename settings keys, Room columns or launcher `activity-alias` names: existing installs depend on them.
- Database changes need a Room migration and the exported schema in `app/schemas/`.
- Never commit keystores, signing properties, `local.properties`, APKs or any secret.

## Pull requests

1. Fork the repo and create a branch from `main`.
2. Make your change and test it on a device or emulator.
3. Fill in the pull request template, including what you tested.
4. CI must build. A maintainer reviews and merges.

By contributing, you agree that your contributions are licensed under the [Apache License 2.0](LICENSE) and that
you follow the [Code of Conduct](CODE_OF_CONDUCT.md).
