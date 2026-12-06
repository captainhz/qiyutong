#!/usr/bin/env python3
"""Package the signed local-upgrade APK, Mac setup tool and sources."""
from pathlib import Path
import hashlib
import re
import shutil
import zipfile

root = Path(__file__).resolve().parent.parent
version = re.search(r"versionName '([^']+)'", (root / "app/build.gradle").read_text()).group(1)
dist = root / "dist"
dist.mkdir(exist_ok=True)
apk = root / "app/build/outputs/apk/release/app-release.apk"
jar = root / "app/build/mac-setup/Qiyutong-Key-Setup.jar"
launcher = root / "desktop/在Mac上配置Key.command"
if not apk.is_file() or not jar.is_file():
    raise SystemExit("Run assembleRelease -PlocalUpgradeSigning macSetupJar first.")
outputs = [
    dist / f"祺语通-{version}-X3-X5升级.apk",
    dist / f"祺语通-{version}-source.zip",
    dist / jar.name,
    dist / launcher.name,
]
shutil.copyfile(apk, outputs[0])
shutil.copyfile(jar, outputs[2])
shutil.copy2(launcher, outputs[3])
files = [root / name for name in (
    ".gitignore", "README.md", "VALIDATION.md", "settings.gradle", "build.gradle",
    "gradle.properties", "gradlew", "gradlew.bat", "app/build.gradle"
)]
for directory in ("app/src", "gradle/wrapper", "notes", "scripts", "docs/previews", f"docs/releases/{version}", "preview", "desktop"):
    files.extend(p for p in (root / directory).rglob("*") if p.is_file())
with zipfile.ZipFile(outputs[1], "w", zipfile.ZIP_DEFLATED) as archive:
    for path in sorted(files):
        if path.suffix in (".pyc", ".keystore", ".jks") or "__pycache__" in path.parts:
            continue
        if path.relative_to(root).parts[:2] == ("notes", "reference"):
            continue  # Official archives stay in the workspace; necessary schemas ship under app/src/main/proto.
        archive.write(path, Path("祺语通") / path.relative_to(root))
checksum = "".join(f"{hashlib.sha256(p.read_bytes()).hexdigest()}  {p.name}\n" for p in outputs)
(dist / f"祺语通-{version}-SHA256SUMS.txt").write_text(checksum, encoding="utf-8")
for path in outputs:
    print(f"{path.relative_to(root)}  {path.stat().st_size:,} bytes")
print(checksum)
