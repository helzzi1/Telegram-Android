#!/usr/bin/env python3
"""Expose useful build failure details as GitHub Actions annotations."""
from pathlib import Path
import re

for filename in ('gradle-build.log', 'sdk-install.log'):
    path = Path(filename)
    if not path.is_file():
        continue
    text = path.read_text(encoding='utf-8', errors='replace')
    lines = text.splitlines()
    # Javac lists its actual error separately from Gradle's generic task failure.
    indices = [i for i, line in enumerate(lines) if re.search(r'\berror:|^\* What went wrong:|BUILD FAILED|\bKilled\b', line, re.I)]
    if indices:
        selected = sorted({n for i in indices[-20:] for n in range(max(0, i - 1), min(len(lines), i + 7))})
        excerpt = '\n'.join(lines[n] for n in selected)
    else:
        excerpt = '\n'.join(lines[-50:])
    excerpt = excerpt[-10000:].replace('%', '%25').replace('\r', '%0D').replace('\n', '%0A')
    print(f'::error title={filename}::{excerpt}')
    break
