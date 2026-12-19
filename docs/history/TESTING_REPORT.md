# FoldDesk OS v1.2 — Regression Testing Report

## Honest Execution Boundary
This codebase was updated in an offline environment without `javac`, `kotlinc`, `gradle`, or the Android SDK. **No Gradle compilation, Android Lint run, JVM JUnit execution, or Android Emulator UI test has been executed in this sandbox.** Nothing unexecuted is claimed as passed.

### 1. Verification Checks Actually Executed in This Environment (PASSED)
- Static XML well-formedness check across `AndroidManifest.xml` and all 9 resource XML files: **0 errors**.
- Kotlin package-to-directory verification across all 47 `.kt` source and test files: **0 mismatches**.
- Lexical string/char/comment/delimiter (`{}`, `()`, `[]`) balance check across all Kotlin and Gradle KTS files: **0 errors**.
- Cross-file reference check verifying zero stale v1.1 symbols remain in main or test sources: **0 stale references**.
- Independent algorithmic verification of the B01/B02 region-based hinge & reflow logic across 70 posture/mode/window-count combinations (including `900×700 dp` 6-window vertical separating hinge `x=440..460` and horizontal separating hinge): **70/70 passed with 0 overlaps and 0 hinge intersections**.

### 2. Automated Regression Tests Written (Pending Execution via `gradle testDebugUnitTest` / GitHub Actions)

| # | Required Regression Scenario | Test File & Method | Status |
| :--- | :--- | :--- | :--- |
| 1 | 6-window grid with vertical separating hinge (`900×700`, `x=440..460`) | `WindowManagerEngineTest.regressionB01_sixWindowGridWithVerticalSeparatingHinge900x700NeverCrossesHinge` | Written (Pending Gradle) |
| 2 | Grid layouts with horizontal separating hinge | `WindowManagerEngineTest.regressionB01_gridWithHorizontalSeparatingHingeNeverCrossesHinge` | Written (Pending Gradle) |
| 3 | Restore after minimizing & rearranging other windows (B02) | `WindowManagerEngineTest.regressionB02_minimizeRearrangeAndRestoreNeverCausesOverlap` | Written (Pending Gradle) |
| 4 | Opening & closing windows across multiple pages | `WindowManagerEngineTest.openingAndClosingWindowsAcrossMultiplePagesMaintainsIntegrity` | Written (Pending Gradle) |
| 5 | Concurrent editing & simultaneous saves (B03) | `EditorConcurrencyAndDirtyTest.regressionB03_simultaneousSavesFromTwoWindowsProduceOneSuccessAndOneConflict` | Written (Pending Gradle) |
| 6 | Failed database writes keeping dirty state (B04) | `EditorConcurrencyAndDirtyTest.regressionB04_failedDatabaseWriteNeverClearsDirtyState` | Written (Pending Gradle) |
| 7 | Edits during an ongoing save staying dirty (B04) | `EditorConcurrencyAndDirtyTest.regressionB04_editsMadeDuringPendingSaveKeepDocumentDirty` | Written (Pending Gradle) |
| 8 | Process interruption during autosave (B04) | `EditorConcurrencyAndDirtyTest.regressionB04_processInterruptionCancelsAutosaveWithoutClearingDirtyFlag` | Written (Pending Gradle) |
| 9 | File copy SHA-256 verification failure (B05) | `FileTransferAndStreamingTest.regressionB05_checksumVerificationPassesOnIntactCopyAndFailsOnCorruptedDestination` | Written (Pending Gradle) |
| 10 | File move with unknown cloud source size (B05) | `FileTransferAndStreamingTest.regressionB05_moveWithUnknownCloudSourceSizeAndSourceModificationDetection` | Written (Pending Gradle) |
| 11 | Hidden window unmounting & accessibility isolation (B06/B07) | `WindowLifecycleAndUiPolicyTest.regressionB06AndB07_unmountsHiddenWindowsAndSuspendsExcessHeavyWindows` | Written (Pending Gradle) |
| 12 | Memory cap for multiple browser tabs & heavy windows (B06) | `WindowLifecycleAndUiPolicyTest.browserTabMemoryCapSuspendsInactiveTabsBeyondLimit` | Written (Pending Gradle) |
| 13 | Taskbar overflow & grouping at 6+ windows | `WindowLifecycleAndUiPolicyTest.taskbarOverflowPolicyGroupsWindowsCleanlyAtSixOrMoreAndOnCoverScreen` | Written (Pending Gradle) |
| 14 | Start menu on narrow screens & unified search | `WindowLifecycleAndUiPolicyTest.startMenuFitsNarrowCoverScreenAndSearchesUnifiedSources` | Written (Pending Gradle) |
| 15 | Fold/unfold transitions with active documents | `WindowManagerEngineTest.foldAndUnfoldTransitionsPreserveActiveDocuments` | Written (Pending Gradle) |
| 16 | Database migrations v1.0 & v1.1 -> v1.2 + NGDR workspace | `DatabaseMigrationTest.migrationSqlCoversAllV1ToV2AndV2ToV3SchemaColumns` & `seedsAllEightProfilesIncludingNgdrAndPersistsFullWorkspaceState` | Written (Pending Gradle) |
