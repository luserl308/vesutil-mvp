# Vesutil Android

Native Android client (Kotlin + Jetpack Compose) for the existing Vesutil Next.js service.

## Requirements
- Android Studio Ladybug or newer
- JDK 17
- Android SDK 35

## Configure API
Set the deployed Vesutil origin in `android/gradle.properties`:

```properties
VESUTIL_API_BASE_URL=https://your-vesutil-host.example/
```

The URL must end with `/`. The app sends the same-origin `Origin` header required by the existing login/register/logout CSRF checks and keeps the HttpOnly session cookie in an in-memory OkHttp CookieJar.

## Implemented in this first Android slice
- Native Compose shell and bottom navigation
- Material/service catalog, text search, city and category filters
- Demo-data warning
- Login, registration and email-verification message flow
- Session lookup and logout

## Backend work required for the complete company workflow
The current repository exposes catalog read endpoints and basic authentication. It does not yet expose mobile-ready, permission-checked endpoints for company profile/branches or offer create/update/publish/archive operations. Those must be implemented server-side before enabling management controls; the mobile app must never write directly to PostgreSQL.

## Build
Open the `android/` directory in Android Studio and sync Gradle, or run:

```bash
./gradlew :app:assembleDebug
``

A Gradle wrapper is not included yet; Android Studio can generate it for the selected Gradle distribution.
