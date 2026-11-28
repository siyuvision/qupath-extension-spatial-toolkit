# -*- coding: utf-8 -*-
"""
Copy the built jar into QuPath's extensions folder.

Refuses while QuPath is running. Windows allows the write, but QuPath has
already read the jar's central directory, so afterwards it looks up classes at
offsets that no longer mean anything and every panel dies with

    ZipException: ZipFile invalid LOC header (bad signature)

which looks like a corrupt build rather than a file replaced underneath a
running process. The jar on disk is fine; only the running QuPath is confused.

Usage:  python tools/install.py [--force]
"""
import datetime
import hashlib
import os
import re
import shutil
import subprocess
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
with open(os.path.join(ROOT, 'build.gradle.kts'), encoding='utf-8') as config:
    VERSION = re.search(r'version\s*=\s*"([^"]+)"', config.read()).group(1)
JAR = os.path.join(ROOT, 'build', 'libs',
                   'qupath-extension-spatial-toolkit-%s-all.jar' % VERSION)
QUPATH_DIR = os.path.join(os.path.expanduser('~'), 'QuPath', 'v0.7')
DEST_DIR = os.path.join(QUPATH_DIR, 'extensions')
DEST = os.path.join(DEST_DIR, 'qupath-extension-spatial-toolkit-%s.jar' % VERSION)
BACKUP_DIR = os.path.join(QUPATH_DIR, 'extension-backups')


def backup_existing():
    """Copy the currently installed jar aside before it is overwritten, so a
    bad build can always be rolled back. Backups live outside extensions/ so
    QuPath never tries to load them as a second copy of the extension."""
    if not os.path.exists(DEST):
        return None
    os.makedirs(BACKUP_DIR, exist_ok=True)
    stamp = datetime.datetime.now().strftime('%Y%m%d-%H%M%S')
    name = 'qupath-extension-spatial-toolkit-%s.%s.jar' % (VERSION, stamp)
    path = os.path.join(BACKUP_DIR, name)
    shutil.copy2(DEST, path)
    return path


def qupath_running():
    try:
        out = subprocess.run(['tasklist'], capture_output=True, text=True,
                             errors='replace').stdout.lower()
    except Exception:
        return False
    return 'qupath' in out


def verify(path):
    """A jar that cannot be read is worse than no jar, so check before copying."""
    z = zipfile.ZipFile(path)
    broken = z.testzip()
    if broken:
        raise SystemExit('corrupt entry in %s: %s' % (path, broken))
    z.read('qupath/ext/spatialtoolkit/SpatialToolkitExtension.class')
    z.read('META-INF/services/qupath.lib.gui.extensions.QuPathExtension')
    return len(z.namelist())


def main():
    force = '--force' in sys.argv
    if not os.path.exists(JAR):
        raise SystemExit('no jar built yet: %s' % JAR)

    entries = verify(JAR)

    if qupath_running() and not force:
        raise SystemExit(
            'QuPath is running. Close it first, then run this again.\n'
            'Overwriting the jar now would leave the running QuPath reading\n'
            'stale offsets, and every panel would fail with a ZipException\n'
            'that looks like a broken build. Use --force only if you know\n'
            'QuPath is not holding this file.')

    os.makedirs(DEST_DIR, exist_ok=True)
    older = [name for name in os.listdir(DEST_DIR)
             if name.startswith('qupath-extension-spatial-toolkit-')
             and name.endswith('.jar') and name != os.path.basename(DEST)]
    if older:
        raise SystemExit('Other Toolkit jars found: %s\n'
                         'Close QuPath and move these outside extensions first. '
                         'Do not keep two versions installed.' % ', '.join(older))
    saved = backup_existing()
    if saved:
        print('backed up old jar to %s' % saved)
    shutil.copy2(JAR, DEST)

    digest = hashlib.sha256(open(DEST, 'rb').read()).hexdigest()[:16]
    verify(DEST)
    print('installed %s' % DEST)
    print('  %d bytes, %d entries, sha256 %s' %
          (os.path.getsize(DEST), entries, digest))
    print('  restart QuPath to pick it up')


if __name__ == '__main__':
    main()
