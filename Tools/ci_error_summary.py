#!/usr/bin/env python3
"""Expose useful build failure details as a GitHub Actions annotation."""
from pathlib import Path

for filename in ('gradle-build.log', 'sdk-install.log'):
    path = Path(filename)
    if not path.is_file():
        continue
    text = path.read_text(encoding='utf-8', errors='replace')
    if '* What went wrong:' in text:
        excerpt = text.split('* What went wrong:', 1)[1].split('* Try:', 1)[0]
    else:
        excerpt = '\n'.join(text.splitlines()[-30:])
    excerpt = excerpt[-10000:].replace('%', '%25').replace('\r', '%0D').replace('\n', '%0A')
    print(f'::error title={filename}::{excerpt}')
    break
