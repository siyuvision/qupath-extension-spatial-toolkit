# -*- coding: utf-8 -*-
"""
Build the portable Python runtime for Spatial Figures -> Cluster (scimap).

Students unzip it into their QuPath user folder (next to extensions/) and the
Cluster tab finds it on its own: no Python install, no pip, no network.

  python tools/build_python_runtime.py --base <python-build-standalone CPython 3.10 folder>

--base is a relocatable CPython, e.g. the one uv manages:
  %APPDATA%/uv/python/cpython-3.10.20-windows-x86_64-none
Packages come from tools/python-runtime/requirements.txt (frozen from a tested
environment) and are installed with uv, exactly, without resolving again.

Output in releases/python-runtime/:
  spatial-toolkit-python/                      the runtime, for local testing
  spatial-toolkit-python-win64-<date>.zip      what students get
"""
import argparse, datetime, hashlib, os, shutil, subprocess, sys, zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
REQ = os.path.join(HERE, 'python-runtime', 'requirements.txt')
NAME = 'spatial-toolkit-python'
CHECK = ('import sys, scimap, scanpy, anndata, umap, leidenalg, numba, matplotlib; '
         'print("python", sys.version.split()[0], "| scimap", scimap.__version__, '
         '"| scanpy", scanpy.__version__, "| numba", numba.__version__)')

README = """Spatial Toolkit portable Python runtime
=======================================

Only needed for Spatial figures -> Cluster (scimap). Everything else in the
Spatial Toolkit runs without Python.

Install: unzip so that this folder sits in your QuPath user folder, next to
"extensions", e.g.

    C:\\Users\\<you>\\QuPath\\v0.7\\spatial-toolkit-python\\python.exe

Then open Spatial figures -> Cluster (scimap): the runtime is selected
automatically. Nothing is installed elsewhere; delete the folder to remove it.

{versions}
Built {date} from tools/python-runtime/requirements.txt.
"""


def run(cmd, env=None):
    print('>', ' '.join(cmd))
    subprocess.run(cmd, check=True, env=env)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--base', required=True, help='relocatable CPython 3.10 folder (python-build-standalone)')
    ap.add_argument('--out', default=os.path.join(ROOT, 'releases', 'python-runtime'))
    ap.add_argument('--force', action='store_true', help='replace an existing build')
    a = ap.parse_args()

    if not os.path.isfile(os.path.join(a.base, 'python.exe')):
        raise SystemExit('no python.exe in %s' % a.base)
    stage = os.path.join(a.out, NAME)
    if os.path.exists(stage):
        if not a.force:
            raise SystemExit('%s exists; use --force to rebuild' % stage)
        shutil.rmtree(stage)
    os.makedirs(a.out, exist_ok=True)

    shutil.copytree(a.base, stage)
    # uv marks its interpreters as externally managed; this copy is ours
    marker = os.path.join(stage, 'Lib', 'EXTERNALLY-MANAGED')
    if os.path.exists(marker):
        os.remove(marker)
    py = os.path.join(stage, 'python.exe')

    # Exactly the frozen set: no resolution, no surprise upgrades. Copy, not
    # hard-link, so the runtime does not depend on the uv cache.
    # PYTHONUTF8: a few sdists (combat) read their README with the default
    # encoding, which is GBK on Chinese Windows, and fail to build.
    run(['uv', 'pip', 'install', '--python', py, '--no-deps', '--link-mode', 'copy', '-r', REQ],
        env=dict(os.environ, PYTHONUTF8='1'))

    env = dict(os.environ, NUMBA_DISABLE_INTEL_SVML='1', PYTHONIOENCODING='utf-8')
    versions = subprocess.run([py, '-c', CHECK], check=True, env=env,
                              capture_output=True, text=True, encoding='utf-8').stdout.strip()
    print(versions)

    date = datetime.date.today().isoformat()
    with open(os.path.join(stage, 'README-spatial-toolkit.txt'), 'w', encoding='utf-8') as f:
        f.write(README.format(versions=versions, date=date))

    zpath = os.path.join(a.out, '%s-win64-%s.zip' % (NAME, date))
    if os.path.exists(zpath):
        os.remove(zpath)
    with zipfile.ZipFile(zpath, 'w', zipfile.ZIP_DEFLATED, compresslevel=6) as z:
        for folder, dirs, files in os.walk(stage):
            dirs[:] = [d for d in dirs if d != '__pycache__']
            for name in files:
                full = os.path.join(folder, name)
                z.write(full, os.path.join(NAME, os.path.relpath(full, stage)))
    digest = hashlib.sha256(open(zpath, 'rb').read()).hexdigest()
    with open(zpath + '.sha256', 'w', encoding='ascii') as f:
        f.write('%s  %s\n' % (digest, os.path.basename(zpath)))
    print('runtime %s' % stage)
    print('zip     %s  %.0f MB  sha256 %s' % (zpath, os.path.getsize(zpath) / 1e6, digest))


if __name__ == '__main__':
    main()
