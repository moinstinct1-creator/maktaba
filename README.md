# المكتبة

An Arabic-first EPUB reader for Android. Native Kotlin + Jetpack Compose around a
vendored copy of [foliate-js](https://github.com/johnfactotum/foliate-js) (MIT) for
pagination, so the app owns the interface and the engine stays the proven one.

- arm64 only, minSdk 26, targetSdk 36
- reads EPUB 2 and 3, paginated, direction taken from the book with a manual switch
- Amiri bundled as the reading font, line height floored so tashkeel is never clipped
- day, sepia and night; full screen; position saved per book
- library with real covers, continue-reading row, progress per book

Builds run on GitHub Actions and publish a signed APK to Releases.
