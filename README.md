# Eartide

Podcasts and audiobooks in one place. Native Android app (Kotlin, Jetpack Compose). iPhone and iPad come later.

## Build
Every push to `main` builds `Eartide.apk` with GitHub Actions and puts it under Releases > latest.
The `screenshots` job opens the app in an emulator and saves pictures of the main screens.

## Sources
Anyone can bring podcasts and audiobooks into the app with a JSON file: Settings > Sources. See [docs/SOURCES.md](docs/SOURCES.md) and `examples/`.

## Connect the catalog (Supabase, optional)
1. Create a new project at supabase.com.
2. SQL Editor > New query > paste `supabase/setup.sql` > Run.
3. Authentication > Users > Add user. Tick Auto Confirm User.
4. Put your email in `supabase/make-me-admin.sql` and run it.
5. Copy Project URL and the publishable key into `Config` in `android/app/src/main/java/com/danielape/eartide/Models.kt`.

Without a database the app still works with sources and the top charts.

## Signing
`eartide-test.keystore` is only a test key so that new builds install on top of old ones. Make a private key before publishing to Google Play.

Font: Inter (SIL Open Font License, see `licenses/`).
