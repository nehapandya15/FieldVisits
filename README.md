# Field Visits

## What this is

An offline-first Android app for recording shop visits. It has a visit form and a list of today's visits, with local storage and a fake sync endpoint.

## How to run

- Requirements: JDK 17 or newer, Android SDK (API 35), and an emulator or Android device.
- Build and install: start an emulator or connect a device, then run `./gradlew installDebug`.
- Run tests: `./gradlew test`.

## How it works

Saving writes the visit to Room first with status `PENDING`. The app then syncs it to an in-memory fake endpoint. A failed attempt is marked `FAILED`, with an attempt count and last error; `PENDING` means it has not yet failed. The endpoint uses the visit UUID as an idempotency key, so retrying an accepted visit does not add it again. A `Mutex` serializes sync runs. Retries use exponential delays from 2 seconds up to 60 seconds and reset to 2 seconds after a new save or Sync now. If the process is killed mid-sync, visits not marked `SYNCED` remain in Room and are retried on the next app start; if the endpoint accepted one before the app was killed, the ID makes that retry safe.

## Demo offline behavior

Turn on **Offline mode**, add one or more visits, force stop the app, then reopen it. Turn Offline mode off and watch the visits sync.

## What I verified

The manual offline and restart steps above were checked on an emulator. Five unit tests cover offline failure, retry success, duplicate prevention, backoff and stopping after sync, and the local today boundary.

## Known gaps

The endpoint is fake and in-memory; there is no authentication, photo capture, or visit editing or deletion. Retries run only while the app process is alive. “Today” uses the device's local timezone, so visits near midnight or a timezone change can shift to a different day.

## What I'd do next

Use WorkManager with a network constraint, connect a real API, detect connectivity, and add a sync status banner.

## One thing I'd change

Retry only runs while the app process is alive. If the agent closes the app with unsynced visits, nothing syncs until they reopen it. I'd move sync to WorkManager with a network constraint.

## Notes on process

Built with Codex. The plan was revised to drop WorkManager for in-process retries, replace the sync boolean with a status enum, and make uploads idempotent. Gradle initially failed to start in the sandbox because of a native library/cache access issue; the wrapper build was later run with local cache access. Room was upgraded to 2.7.2 after Room 2.6.1's processor rejected Kotlin 2.1 metadata. `./gradlew assembleDebug` and `./gradlew test` completed successfully.
