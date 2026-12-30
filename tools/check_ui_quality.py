#!/usr/bin/env python3
"""Rynpace UI/UX, Android 14+ Health Connect, Accessibility & UI Quality Gate."""

from __future__ import annotations

import codecs
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent

ALLOWED_3D_SUBSTRINGS = (
    "TalktoFit 3D Exercises",
    "Pause 3D animation",
    "Play 3D animation",
)

_BLOCKED_OWNER_TOKENS = codecs.decode("fhgune|qunezva|quneezva|quneezvanfhgune", "rot_13")
PERSONAL_NAME_RE = re.compile(rf"\b({_BLOCKED_OWNER_TOKENS})\b", re.IGNORECASE)
MARKETING_3D_RE = re.compile(r"\b3[dD]\+?\b")
XML_STRING_RE = re.compile(r'<string\s+name="([^"]+)"[^>]*>(.*?)</string>', re.DOTALL)
SUB_48DP_RE = re.compile(
    r"heightIn\(\s*min\s*=\s*(3[0-9]|4[0-4])\.dp\s*\)|\.height\(\s*(3[0-4])\.dp\s*\)"
)

INK_AUDIT_FILES = (
    "app/src/main/java/app/rynpace/github/ui/wellness/VitalsAndRadarCard.kt",
    "app/src/main/java/app/rynpace/github/ui/nutrition/DailyDietQualityAndMicrosCard.kt",
    "app/src/main/java/app/rynpace/github/ui/progress/ScaleVsTrendWeightCard.kt",
    "app/src/main/java/app/rynpace/github/ui/nutrition/ZeroFrictionFuelComponents.kt",
    "app/src/main/java/app/rynpace/github/ui/workout/WorkoutProTools.kt",
    "app/src/main/java/app/rynpace/github/ui/progress/MotivationAndStories.kt",
)


def is_allowed_3d_line(line: str) -> bool:
    return any(allowed in line for allowed in ALLOWED_3D_SUBSTRINGS)


def collect_violations(repo_root: pathlib.Path = ROOT) -> list[str]:
    errors: list[str] = []

    # 1. Android 14+ Health Connect contract & settings intent checks
    hc_manager = repo_root / "app/src/main/java/app/rynpace/github/data/platform/HealthConnectManager.kt"
    if hc_manager.is_file():
        hc_text = hc_manager.read_text(encoding="utf-8")
        if "ACTION_REQUEST_PERMISSIONS" not in hc_text:
            errors.append(
                "HealthConnectManager.kt: SafeHealthConnectPermissionContract must accept "
                "ActivityResultContracts.RequestMultiplePermissions.ACTION_REQUEST_PERMISSIONS on Android 14+"
            )
        if "getHealthConnectManageDataIntent" not in hc_text:
            errors.append(
                "HealthConnectManager.kt: must expose createManageSettingsIntent using "
                "HealthConnectClient.getHealthConnectManageDataIntent(context)"
            )

    manifest = repo_root / "app/src/main/AndroidManifest.xml"
    if manifest.is_file():
        m_text = manifest.read_text(encoding="utf-8")
        if "android.health.connect.action.HEALTH_HOME_SETTINGS" not in m_text:
            errors.append(
                "AndroidManifest.xml: <queries> must include android.health.connect.action.HEALTH_HOME_SETTINGS"
            )

    for kt_file in (repo_root / "app/src/main/java").rglob("*.kt"):
        rel = kt_file.relative_to(repo_root).as_posix()
        text = kt_file.read_text(encoding="utf-8")
        if (
            'Intent("androidx.health.ACTION_HEALTH_CONNECT_SETTINGS")' in text
            and not rel.endswith("HealthConnectManager.kt")
        ):
            errors.append(
                f"{rel}: raw Android 13 ACTION_HEALTH_CONNECT_SETTINGS intent breaks on Android 14+; "
                "use HealthConnectManager.createManageSettingsIntent(context)"
            )

    # 2. Personal name purge across app/
    app_dir = repo_root / "app/src"
    if app_dir.is_dir():
        for src_file in app_dir.rglob("*"):
            if src_file.is_file() and src_file.suffix in {".kt", ".xml"}:
                rel = src_file.relative_to(repo_root).as_posix()
                for lineno, line in enumerate(src_file.read_text(encoding="utf-8").splitlines(), 1):
                    if PERSONAL_NAME_RE.search(line):
                        errors.append(f"{rel}:{lineno}: personal name/handle found in app source: {line.strip()}")

    # 3. Zero "3D" marketing spam in XML strings & Kotlin UI literals
    values_dir = repo_root / "app/src/main/res/values"
    if values_dir.is_dir():
        for xml_file in sorted(values_dir.glob("*.xml")):
            rel = xml_file.relative_to(repo_root).as_posix()
            xml_text = xml_file.read_text(encoding="utf-8")
            for match in XML_STRING_RE.finditer(xml_text):
                key, val = match.group(1), match.group(2)
                if key.startswith("a11y_"):
                    continue
                if MARKETING_3D_RE.search(val) and not is_allowed_3d_line(val):
                    errors.append(f'{rel} ({key}): 3D marketing copy found: "{val.strip()}"')

    quote_re = re.compile(r'"([^"\\]*(?:\\.[^"\\]*)*)"')
    for kt_root in ("app/src/main/java/app/rynpace/github/ui", "app/src/main/java/app/rynpace/github/data/preferences"):
        base = repo_root / kt_root
        if not base.is_dir():
            continue
        for kt_file in sorted(base.rglob("*.kt")):
            rel = kt_file.relative_to(repo_root).as_posix()
            for lineno, line in enumerate(kt_file.read_text(encoding="utf-8").splitlines(), 1):
                stripped = line.strip()
                if stripped.startswith("//") or stripped.startswith("*") or "contentDescription" in stripped or "contentDesc" in stripped:
                    continue
                if "1-3d" in stripped or "3-5d" in stripped or "6-7d" in stripped or '"3d"' in stripped:
                    continue
                for qm in quote_re.finditer(stripped):
                    lit = qm.group(1)
                    if MARKETING_3D_RE.search(lit) and not is_allowed_3d_line(stripped):
                        errors.append(f'{rel}:{lineno}: 3D UI string literal found: "{lit}"')

    # 4. Bottom dock equal slot alignment & NavigationRail Light-mode safety
    main_act = repo_root / "app/src/main/java/app/rynpace/github/MainActivity.kt"
    if main_act.is_file():
        ma_text = main_act.read_text(encoding="utf-8")
        if "NavigationRail(\n                        containerColor = ObsidianDockBg" in ma_text or "containerColor = ObsidianDockBg" in ma_text:
            errors.append("MainActivity.kt: NavigationRail must not hardcode pitch-black ObsidianDockBg in Light mode")
        if "if (i == 2 && !scroll && showQuickLog) add()" in ma_text:
            errors.append("MainActivity.kt: RynpaceDock must wrap + button in an equal-weight slot and center it dynamically")

    # 5. Onboarding & Upgrade permissions guarantee
    prefs_repo = repo_root / "app/src/main/java/app/rynpace/github/data/preferences/UserPreferencesRepository.kt"
    if prefs_repo.is_file():
        pr_text = prefs_repo.read_text(encoding="utf-8")
        if "hasSeenDevicePermissionsPrompt" not in pr_text:
            errors.append("UserPreferencesRepository.kt: must persist hasSeenDevicePermissionsPrompt for upgrade & quick-start users")

    onboarding_file = repo_root / "app/src/main/java/app/rynpace/github/ui/settings/OnboardingPermissionsScreen.kt"
    if onboarding_file.is_file():
        ob_text = onboarding_file.read_text(encoding="utf-8")
        if "onboarding_allow_and_finish_button" not in ob_text:
            errors.append("OnboardingPermissionsScreen.kt: Step 4 primary CTA must trigger permission prompt (onboarding_allow_and_finish_button)")
        perm_pos = ob_text.find("onboarding_jit_permissions_note")
        summary_pos = ob_text.find("onboarding_launch_summary_card")
        if perm_pos == -1 or summary_pos == -1 or perm_pos > summary_pos:
            errors.append("OnboardingPermissionsScreen.kt: Permissions card must appear ABOVE onboarding_launch_summary_card on Step 4")
        step3_start = ob_text.find("private fun StarterPlanBuilderStep(")
        if step3_start != -1:
            inline_pos = ob_text.find("InlineAppearanceSelector(", step3_start)
            config_pos = ob_text.find("UnifiedPlanConfigurator(", step3_start)
            if inline_pos == -1 or config_pos == -1 or inline_pos > config_pos:
                errors.append("OnboardingPermissionsScreen.kt: InlineAppearanceSelector must appear ABOVE UnifiedPlanConfigurator on Step 3 so onboarding_theme_preview is visible above the fold")

    # 6. Theme baby-cyan clash & Light-mode WCAG AA contrast inks
    theme_file = repo_root / "app/src/main/java/app/rynpace/github/ui/theme/Theme.kt"
    if theme_file.is_file():
        t_text = theme_file.read_text(encoding="utf-8")
        if "secondaryContainer = PlasmaIceContainer" in t_text:
            errors.append("Theme.kt: RynpaceLightColors.secondaryContainer must use neutral slate/chalk surface, not baby-cyan PlasmaIceContainer")

    raw_neon_re = re.compile(r"\b(ProteinEmerald|CarbsAmber|HydrationSky|FatRose)\b|0xFFF59E0B")
    for rel in INK_AUDIT_FILES:
        f = repo_root / rel
        if f.is_file():
            txt = f.read_text(encoding="utf-8")
            if "RynpaceTheme.colors" not in txt:
                errors.append(f"{rel}: must use RynpaceTheme.colors.*Ink for Light/Dark WCAG AA >= 4.5:1 contrast")
            if not rel.endswith("MotivationAndStories.kt"):
                for lineno, line in enumerate(txt.splitlines(), 1):
                    if raw_neon_re.search(line):
                        errors.append(f"{rel}:{lineno}: raw dark-mode neon token breaks Light-mode WCAG AA contrast: {line.strip()}")

    # 7. Active Workout 200%-font FlowRow input collapse & >= 48dp touch targets
    set_editor = repo_root / "app/src/main/java/app/rynpace/github/ui/workout/WorkoutSetEditor.kt"
    if set_editor.is_file():
        se_text = set_editor.read_text(encoding="utf-8")
        # Check for FlowRow wrapping OutlinedTextField with fillMaxWidth
        if re.search(r"FlowRow\([\s\S]{0,3000}?OutlinedTextField\([\s\S]{0,1200}?\.fillMaxWidth\(\)", se_text):
            errors.append("WorkoutSetEditor.kt: OutlinedTextField(Modifier.fillMaxWidth()) inside FlowRow collapses to 0px at 200% font")

    for scan_rel in ("app/src/main/java/app/rynpace/github/ui", "app/src/main/java/app/rynpace/github/QuickLog.kt"):
        target = repo_root / scan_rel
        files = [target] if target.is_file() else sorted(target.rglob("*.kt")) if target.is_dir() else []
        for kt_file in files:
            rel = kt_file.relative_to(repo_root).as_posix()
            for lineno, line in enumerate(kt_file.read_text(encoding="utf-8").splitlines(), 1):
                if SUB_48DP_RE.search(line):
                    errors.append(f"{rel}:{lineno}: sub-48dp interactive height found: {line.strip()}")

    # 8. Today duplication & Stats filter order
    wellness_screen = repo_root / "app/src/main/java/app/rynpace/github/ui/wellness/WellnessScreen.kt"
    if wellness_screen.is_file():
        ws_text = wellness_screen.read_text(encoding="utf-8")
        if "TodayActivityRingsCard(" in ws_text and "TodayDashboard(" in ws_text:
            errors.append("WellnessScreen.kt: TodayActivityRingsCard and TodayDashboard must be unified, not stacked back-to-back")

    progress_screen = repo_root / "app/src/main/java/app/rynpace/github/ui/progress/ProgressScreen.kt"
    if progress_screen.is_file():
        ps_text = progress_screen.read_text(encoding="utf-8")
        lead_idx = ps_text.find('item("overview_lead")')
        period_idx = ps_text.find('"stats_period"')
        if lead_idx != -1 and period_idx != -1 and period_idx > lead_idx:
            errors.append("ProgressScreen.kt: stats_period filter must render ABOVE overview_lead")
        if "listOf(StatsPage.STRENGTH, StatsPage.RECOVERY, StatsPage.BODY)" in ps_text:
            errors.append("ProgressScreen.kt: stats_exercise picker belongs only on StatsPage.STRENGTH, not BODY or RECOVERY")

    return errors


def main() -> int:
    violations = collect_violations(ROOT)
    if violations:
        print(f"Found {len(violations)} UI/UX quality violation(s):", file=sys.stderr)
        for v in violations:
            print(f"  - {v}", file=sys.stderr)
        return 1
    print("Rynpace UI & platform quality gate: 0 violations.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
