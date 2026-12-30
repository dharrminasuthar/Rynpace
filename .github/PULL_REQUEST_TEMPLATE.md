## Summary
- Describe the user-facing change or bugfix and reference any related issue (`Closes #...`).

## Verification
- [ ] `./gradlew :app:compileDebugKotlin :app:compileDebugUnitTestKotlin`
- [ ] `python3 tools/check_ui_literals.py && python3 -m unittest discover -s tools`
- [ ] `bash tools/ci.sh quick` (or `regression` for broad changes)
- [ ] UI changes inspected via `bash tools/android_cli_qa.sh previews` (Light/Dark, `360dp`, `200%` font)
- [ ] Confirmed no real personal health records, photos, API keys, or signing keystores are included

## Contributor License Agreement (CLA)
- [ ] I have read and agree to the [Rynpace Contributor License Agreement (CLA.md)](CLA.md), and confirm my contribution is licensed under [AGPL-3.0](LICENSE) and the terms of `CLA.md`.
