# Vesutil Android

Native Android client built with Kotlin and Jetpack Compose. The app uses the existing Vesutil Next.js server; it never connects directly to PostgreSQL.

## Requirements

- Android Studio with Android Gradle Plugin 8.7.3 support
- JDK 17
- Android SDK 35
- Gradle 8.9

## Configure the server

Set the deployed Vesutil origin in `android/gradle.properties`:

```properties
VESUTIL_API_BASE_URL=https://your-vesutil-host.example/
```

The URL must end with `/`. The client sends an `Origin` header for the configured host and keeps the HttpOnly session cookie in an in-memory OkHttp CookieJar.

## Current app functionality

- Material and service catalog, search, city and category filters
- Registration, login, session lookup and logout
- Company profile creation and editing
- Branch creation and listing
- Company offer listing, creation as draft, editing title/description/price, publish/pause status changes
- Server-side membership and role checks; audit events for company, branch and offer changes

## Server requirements

1. Configure PostgreSQL using `DATABASE_URL`.
2. Review and apply migrations `database/migrations/0001_catalog_schema.sql` through `0005_local_auth.sql` in order. Test on a disposable database first; the repository README describes the current migration status.
3. Configure SMTP so registration can send email-verification messages.
4. Seed catalog reference data, including materials and service types, before creating offers.
5. Deploy the updated Next.js service, then set `VESUTIL_API_BASE_URL` to that deployment.

Company creation assigns the current user the owner role. All company/branch/offer reads and writes are authorized server-side against the user's active company membership. The app does not expose database credentials.

## Build

Open `android/` in Android Studio and sync Gradle. A GitHub Actions workflow also assembles a debug APK on changes to `android/**`:

```bash
gradle -p android :app:assembleDebug -PVESUTIL_API_BASE_URL=https://your-vesutil-host.example/
``

The project currently has no Gradle wrapper; the CI workflow installs Gradle 8.9 directly.
