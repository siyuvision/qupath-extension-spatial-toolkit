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
import hashlib
import os
import shutil
import subprocess
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
JAR = os.path.join(ROOT, 'build', 'libs',
                   'qupath-extension-spatial-toolkit-0.1.0-all.jar')
DEST_DIR = os.path.join(os.path.expanduser('~'), 'QuPath', 'v0.7', 'extensions')
DEST = os.path.join(DEST_DIR, 'qupath-extension-spatial-toolkit-0.1.0.jar')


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
    shutil.copy2(JAR, DEST)

    digest = hashlib.sha256(open(DEST, 'rb').read()).hexdigest()[:16]
    verify(DEST)
    print('installed %s' % DEST)
    print('  %d bytes, %d entries, sha256 %s' %
          (os.path.getsize(DEST), entries, digest))
    print('  restart QuPath to pick it up')


if __name__ == '__main__':
    main()
