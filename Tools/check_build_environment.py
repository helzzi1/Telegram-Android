#!/usr/bin/env python3
"""Check local prerequisites without downloading dependencies or changing the checkout."""
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parent.parent
os.chdir(ROOT)
errors = []


def check(ok, message):
    print(('OK: ' if ok else 'MISSING: ') + message)
    if not ok:
        errors.append(message)


java_home = os.environ.get('JAVA_HOME')
java = str(Path(java_home) / 'bin' / ('java.exe' if os.name == 'nt' else 'java')) if java_home else shutil.which('java')
if java and Path(java).is_file():
    result = subprocess.run([java, '-version'], capture_output=True, text=True)
    version = re.search(r'version "(?:1\.)?(\d+)', result.stderr + result.stdout)
    check(result.returncode == 0 and bool(version) and int(version.group(1)) >= 17,
          'Java 17 or newer (Gradle runtime)')
else:
    check(False, 'Java 17 or newer (Gradle runtime)')

sdk = None
properties = ROOT / 'local.properties'
if properties.is_file():
    for line in properties.read_text(encoding='utf-8').splitlines():
        match = re.match(r'^\s*sdk\.dir\s*[=:]\s*(.*?)\s*$', line)
        if match:
            sdk = match.group(1).replace('\\:', ':').replace('\\\\', '\\')
            break
sdk = sdk or os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
if sdk:
    sdk = Path(sdk).expanduser()
    for name, relative in [('Android SDK platform 36', 'platforms/android-36/android.jar'),
                           ('Android SDK build tools 36.0.0', 'build-tools/36.0.0'),
                           ('Android NDK 27.2.12479018', 'ndk/27.2.12479018'),
                           ('Android CMake 3.22.1', 'cmake/3.22.1')]:
        check((sdk / relative).exists(), name)
else:
    check(False, 'Android SDK location (local.properties sdk.dir or ANDROID_HOME)')

if shutil.which('git'):
    result = subprocess.run(['git', 'submodule', 'status', '--recursive'], capture_output=True, text=True)
    if result.returncode:
        check(False, 'Git submodule status: ' + result.stderr.strip())
    else:
        missing = [line for line in result.stdout.splitlines() if line.startswith(('-', '+', 'U'))]
        check(not missing, 'Git submodules initialized at recorded revisions')
        for line in missing:
            print('  ' + line)
else:
    check(False, 'Git')

check((ROOT / 'gradle/wrapper/gradle-wrapper.jar').is_file(), 'Gradle wrapper JAR')
print('\nThis check cannot verify dependency downloads, compilation, login, or device behavior.')
if errors:
    print('Fix the missing prerequisites and run this check again.')
    sys.exit(1)
print('Prerequisites found; proceed with a Gradle build and device testing.')
