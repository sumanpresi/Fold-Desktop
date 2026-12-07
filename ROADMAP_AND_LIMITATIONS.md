# FoldDesk OS v1.2 — Known Limitations & Scope Boundaries

1. **Physical Profiling Pending:** The project now compiles, passes its JVM unit tests, runs Lint and builds a debug APK in GitHub Actions (v1.2.1). Z Fold 8 on-device testing and Profiler benchmarks are still pending.
2. **Android & Samsung One UI Platform Boundaries:** Third-party Android app windows remain controlled by Samsung One UI (FoldDesk launches them via public APIs—standard, adjacent split-screen, and freeform bounds attempt—without claiming to embed or resize arbitrary third-party apps). Embedded `WebView` shares a single process-wide `CookieManager` (third-party cookies blocked; OAuth redirects automatically to Chrome Custom Tabs).
3. **HTML Design Preview Separation:** `design-preview/FoldDesk-v1.2.html` is a standalone interactive browser prototype for rapid UI/UX design validation and is NOT a screenshot or substitute for the native Kotlin Android build.
