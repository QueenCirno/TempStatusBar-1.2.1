# Third-party notices

## Inconsolata

The bundled fallback font `app/src/main/assets/fonts/Inconsolata.ttf` is the
Inconsolata variable font (width and weight axes) from the Google Fonts
repository.

- Copyright: The Inconsolata Project Authors
- License: SIL Open Font License, Version 1.1
- Full license text: `app/src/main/assets/fonts/OFL.txt` (also packaged in the APK at `assets/fonts/OFL.txt`)

Consolas is **not** included in this project. It is a commercial font owned by
Microsoft; users may import their own licensed copy through the settings app.

## libxposed

- `io.github.libxposed:api:102.0.0` — compile-only dependency
  (<https://github.com/libxposed/api>)
- `io.github.libxposed:service:102.0.0` — used by the settings app to receive the
  LSPosed manager service and publish remote preferences
  (<https://github.com/libxposed/service>)
- License: Apache License 2.0

## AndroidX and Material Components

- `androidx.appcompat:appcompat:1.7.1`
- `com.google.android.material:material:1.12.0`
- Transitively included AndroidX libraries (core, activity, lifecycle, etc.)
- License: Apache License 2.0

## Gradle

The Gradle Wrapper scripts and JAR are part of Gradle and are licensed under
the Apache License 2.0. The wrapper distribution URL points to a mirror of the
official Gradle 9.6.0 distribution; its SHA-256 checksum is pinned to the
official value in `gradle/wrapper/gradle-wrapper.properties`.

## Material Symbols icon paths

The thermostat-style paths used in `ic_launcher_foreground.xml` and the small
preview status icons are based on Google's Material Icons (Apache License 2.0).
