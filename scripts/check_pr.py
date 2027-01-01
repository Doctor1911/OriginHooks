#!/usr/bin/env python3
"""OriginHooks PR & AI Hygiene Checker (zero external dependencies).

Runs locally or inside GitHub Actions CI to catch common multi-AI pitfalls:
1. Duplicate preference keys in HookPreferences.kt.
2. Dangerous root commands (`rm -rf` variants and `dd` raw-block writes) in root/su code and bundled TempRoot ZIP scripts.
3. New or modified `*Hook.kt` files missing `ExceptionMode.PROTECTIVE` or `cleanupForHotReload()`.
"""

from __future__ import annotations

import os
import re
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
HOOK_HANDLERS_PREFIX = "app/src/main/java/com/originhooks/app/xposed/handlers/"
TEMPROOT_ZIPS_PREFIX = "app/src/main/assets/temproot_modules/"
HOOK_PREFS_PATH = ROOT / "app/src/main/java/com/originhooks/app/data/HookPreferences.kt"

RM_RF_RE = re.compile(r"\brm\s+(?:-[a-zA-Z]*r[a-zA-Z]*f|-[a-zA-Z]*f[a-zA-Z]*r|-r\s+-f|-f\s+-r)\b")
DD_CMD_RE = re.compile(r"(?:^|[;&|(\s\"'`])dd\s+(?:if|of|bs|ibs|obs|count|skip|seek|conv)=")
PREF_KEY_RE = re.compile(r'const\s+val\s+(KEY_[A-Z0-9_]+)\s*=\s*"([^"]+)"')


def get_changed_files() -> list[str]:
    base_ref = os.environ.get("GITHUB_BASE_REF", "").strip()
    candidates = []
    if base_ref:
        candidates.append(f"origin/{base_ref}...HEAD")
    candidates.extend(["origin/dev...HEAD", "origin/main...HEAD", "HEAD~1...HEAD"])
    for diff_spec in candidates:
        res = subprocess.run(
            ["git", "diff", "--name-only", "--diff-filter=ACMR", diff_spec],
            cwd=ROOT,
            capture_output=True,
            text=True,
        )
        if res.returncode == 0:
            files = [line.strip() for line in res.stdout.splitlines() if line.strip()]
            if files:
                return files
    return []


def check_duplicate_pref_keys(errors: list[str]) -> None:
    if not HOOK_PREFS_PATH.is_file():
        return
    text = HOOK_PREFS_PATH.read_text(encoding="utf-8", errors="ignore")
    seen: dict[str, str] = {}
    for match in PREF_KEY_RE.finditer(text):
        const_name, key_val = match.group(1), match.group(2)
        prev = seen.get(key_val)
        if prev is not None and prev != const_name:
            errors.append(
                f"Duplicate HookPreferences key '{key_val}' used by both {prev} and {const_name}."
            )
        else:
            seen[key_val] = const_name


def _strip_shell_comments(text: str) -> str:
    return "\n".join(line.split("#", 1)[0] for line in text.splitlines())


def check_root_safety(changed: list[str], errors: list[str]) -> None:
    targets = changed if changed else []
    for rel in targets:
        if rel == "scripts/check_pr.py":
            continue
        path = ROOT / rel
        if not path.is_file():
            continue

        if rel.startswith(TEMPROOT_ZIPS_PREFIX) and rel.endswith(".zip"):
            try:
                with zipfile.ZipFile(path) as zf:
                    for info in zf.infolist():
                        if info.is_dir() or not info.filename.endswith(".sh"):
                            continue
                        code = _strip_shell_comments(
                            zf.read(info.filename).decode("utf-8", errors="ignore")
                        )
                        if RM_RF_RE.search(code):
                            errors.append(
                                f"{rel}::{info.filename}: contains `rm -rf` in a root/TempRoot module script — prohibited."
                            )
                        if DD_CMD_RE.search(code):
                            errors.append(
                                f"{rel}::{info.filename}: contains `dd` in a root/TempRoot module script — prohibited for TempRoot safety."
                            )
            except zipfile.BadZipFile:
                errors.append(f"{rel}: invalid/corrupted ZIP archive.")
            continue

        if not rel.endswith((".kt", ".java", ".sh", ".py")):
            continue
        text = path.read_text(encoding="utf-8", errors="ignore")
        is_shell = rel.endswith(".sh")
        has_root_ctx = is_shell or "su" in text or "RootShell" in text or "root" in text.lower()
        if not has_root_ctx:
            continue
        scan_text = _strip_shell_comments(text) if is_shell else text
        if RM_RF_RE.search(scan_text):
            errors.append(
                f"{rel}: contains recursive force-delete (`rm -rf` variant) alongside root/su logic — prohibited."
            )
        if DD_CMD_RE.search(scan_text):
            errors.append(
                f"{rel}: contains `dd` command alongside root/su logic — prohibited for TempRoot safety."
            )


def check_changed_hooks(changed: list[str], errors: list[str]) -> None:
    for rel in changed:
        if not rel.startswith(HOOK_HANDLERS_PREFIX) or not rel.endswith("Hook.kt"):
            continue
        path = ROOT / rel
        if not path.is_file():
            continue
        text = path.read_text(encoding="utf-8", errors="ignore")
        if "module.hook(" not in text:
            continue
        if "ExceptionMode.PROTECTIVE" not in text:
            errors.append(
                f"{rel}: calls `module.hook(...)` without `XposedInterface.ExceptionMode.PROTECTIVE`."
            )
        if "fun cleanupForHotReload(" not in text:
            errors.append(
                f"{rel}: missing `fun cleanupForHotReload()` required for LSPosed Hot Reload safety."
            )


def check_version_bump_warning(changed: list[str], warnings: list[str]) -> None:
    base_ref = os.environ.get("GITHUB_BASE_REF", "").strip()
    if base_ref != "dev" or "app/build.gradle.kts" not in changed:
        return
    res = subprocess.run(
        ["git", "diff", f"origin/{base_ref}...HEAD", "--", "app/build.gradle.kts"],
        cwd=ROOT,
        capture_output=True,
        text=True,
    )
    if res.returncode == 0 and re.search(r"^\+\s*version(?:Code|Name)\s*=", res.stdout, re.MULTILINE):
        warnings.append(
            "app/build.gradle.kts modifies versionCode/versionName in a PR to `dev` "
            "(normally reserved for maintainers preparing a release)."
        )


def main() -> int:
    changed = get_changed_files()
    errors: list[str] = []
    warnings: list[str] = []

    check_duplicate_pref_keys(errors)
    check_root_safety(changed, errors)
    check_changed_hooks(changed, errors)
    check_version_bump_warning(changed, warnings)

    for w in warnings:
        print(f"[WARN] {w}")
    if errors:
        for e in errors:
            print(f"[ERROR] {e}", file=sys.stderr)
        return 1

    print(f"[OK] OriginHooks PR hygiene check passed ({len(changed)} changed file(s) scanned).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
