---
name: "testing-setup"
description: >-
  Project testing strategy and setup guide adapted from android/skills testing/testing-setup
  for CoreMetric (100% Jetpack Compose, Room, DataStore, Constructor-DI MVVM, Robolectric JVM E2E).
---

# CoreMetric Testing Setup & Strategy

## Architecture Audit
- **UI**: 100% Jetpack Compose + Material 3 with explicit `Modifier.testTag(...)` anchors.
- **DI**: Manual Constructor Injection (no Hilt/Koin test runner overhead).
- **Persistence**: Room (`CoreMetricDatabase` v5) + Preferences DataStore (`UserPreferencesRepository`) + Android Keystore Encrypted AI Vault (`AiVaultRepository`).
- **Execution Target**: Fast local JVM + Robolectric (`@Config(sdk = [36])`, `isIncludeAndroidResources = true`) so unit, feature, Room integration, security, and full Compose E2E CUJ tests execute reliably via `./gradlew :app:testDebugUnitTest` without needing an emulator.

## 5-Layer Test Strategy
1. **Unit Layer**: Pure domain math (`CoreMetricDomain`, `YukaHealthScorer`, `WeeklySplitScheduleCodec`, `UnitFormatters`, `AiUrlValidator`, `PinHashHelper`).
2. **Data & Security Layer**: In-memory Room database CRUD + transactions, `CoreMetricRepository` flows, `BackupRestoreManager` full JSON + PBKDF2-SHA256/AES-256-GCM encrypted backup round-trips, `CsvExportHelper`, `FamilyGroupPack` import/export.
3. **Feature & ViewModel Layer**: `WorkoutViewModel` (live session, progressive overload, warm-ups, supersets, RPE, PRs, draft auto-save/restore), `NutritionViewModel` (diary, editing servings, copy yesterday, fasting, recipes, grocery deduplication, supplement habits), `WellnessViewModel` (steps, habits, composite 0-100 readiness verdict, weekly consistency), `ProgressViewModel` (1RM PRs, 90-day heatmap, weekly muscle volume landmarks, weight rate ETA), `FamilyViewModel` (groups, members, meal plans, grocery sync).
4. **AI & Agent Layer**: `AgentApprovalCoordinator` (human-in-the-loop read vs write gating, audit trail, tomorrow meal plan + grocery commit), `LocalMcpRestBridgeServer` (JSON-RPC MCP + REST bearer-token auth + approval enforcement), `AiCoachOrchestrator` JSON parsing & tool loops.
5. **Application E2E UI Layer (Compose + Robolectric)**: Full `MainActivity` onboarding -> tab navigation (Today, Train, Fuel, Stats, Family) -> Quick Log FAB -> Settings -> AI Hub -> Live Workout & Meal logging CUJs using `createAndroidComposeRule<MainActivity>()` and `createComposeRule()`.

## Running Tests
```bash
./gradlew :app:testDebugUnitTest
```
