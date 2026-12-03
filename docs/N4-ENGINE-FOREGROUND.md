# Engine foreground service for the personal build

Android 15 budgets `dataSync` foreground services to six background hours per 24 hours. Q2 observed both the timeout and a subsequent start denied after reopening the app. Torrent Harbor's user-started engine keeps peer connections open and may seed for hours without a finite transfer endpoint. Its ongoing notification exposes Stop.

Use `specialUse` from Android 14 (API 34) for this personal build, with a manifest subtype describing peer-to-peer download and seeding. Use `dataSync` on older Android versions. Declare both types and select only one at runtime. Keep the timeout callback and bounded graceful shutdown for platform timeouts. Show an actionable failure when Android denies foreground startup. Export retains its own foreground classification.

Validate the merged manifest and the active service type on API 35. A long-running phone soak remains the check for device-specific background behavior. Any future Play distribution requires a separate review of the declared use case.

[Android foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types) · [Foreground service timeouts](https://developer.android.com/develop/background-work/services/fgs/timeout)
