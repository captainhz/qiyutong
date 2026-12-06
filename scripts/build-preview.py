#!/usr/bin/env python3
"""Build an offline, self-contained HTML preview without changing the APK."""
from pathlib import Path
import base64
import json

root = Path(__file__).resolve().parent.parent
assets = {}
for name in ('main-demo', 'settings-empty', 'settings-qwen', 'settings-doubao', 'settings-uninstall', 'settings-test', 'main-tablet-1920x2560'):
    content = (root / 'docs/previews' / (name + '.png')).read_bytes()
    assets[name] = 'data:image/png;base64,' + base64.b64encode(content).decode('ascii')
html = (root / 'preview/index.template.html').read_text(encoding='utf-8')
for marker, replacement in (
    ('/*__STYLES__*/', (root / 'preview/style.css').read_text(encoding='utf-8') + '\n' + (root / 'preview/upgrade.css').read_text(encoding='utf-8')),
    ('/*__ASSETS__*/', json.dumps(assets, ensure_ascii=False)),
    ('/*__SCRIPT__*/', (root / 'preview/app.js').read_text(encoding='utf-8')),
):
    assert html.count(marker) == 1, marker
    html = html.replace(marker, replacement)
output = root / 'dist/祺语通-0.3.0-互动预览.html'
output.parent.mkdir(exist_ok=True)
output.write_text(html, encoding='utf-8')
print(f'{output.relative_to(root)}: {output.stat().st_size:,} bytes; {len(assets)} images embedded; no external dependencies')
