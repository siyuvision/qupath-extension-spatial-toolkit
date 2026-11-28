"""Package an explicit student-facing allowlist, never the workspace tree.

Run after gradlew shadowJar. Does not install or overwrite existing releases.
"""
import datetime
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parent.parent


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def git(*args):
    return subprocess.check_output(['git', *args], cwd=ROOT).decode('utf-8').strip()


def main():
    version = re.search(r'version\s*=\s*"([^"]+)"',
                        (ROOT / 'build.gradle.kts').read_text(encoding='utf-8')).group(1)
    jar = ROOT / 'build/libs' / f'qupath-extension-spatial-toolkit-{version}-all.jar'
    with zipfile.ZipFile(jar) as archive:
        assert archive.testzip() is None, 'JAR integrity failure'
        manifest = archive.read('META-INF/MANIFEST.MF').decode()
        assert f'Implementation-Version: {version}' in manifest
    folder = ROOT / 'releases' / version
    if folder.exists():
        raise SystemExit(f'Release already exists; do not overwrite: {folder}')
    folder.mkdir(parents=True)
    target = folder / f'qupath-extension-spatial-toolkit-{version}.jar'
    shutil.copy2(jar, target)
    for source, name in [('dist/使用说明.md', '使用说明.md'),
                         ('CHANGELOG.md', '更新记录.md'),
                         ('RELEASE_VALIDATION.md', '验证记录.md')]:
        shutil.copy2(ROOT / source, folder / name)
    source_paths = sorted(list((ROOT / 'src').rglob('*')) +
                          [ROOT / 'build.gradle.kts', ROOT / 'settings.gradle.kts'] +
                          list((ROOT / 'libs').glob('*.jar')) +
                          list((ROOT / 'gradle').rglob('*')) +
                          list((ROOT / 'tools').glob('*.py')) +
                          list((ROOT / 'tools').glob('*.groovy')) +
                          list((ROOT / 'tools/panel_hooks').glob('*.groovy')))
    info = {
        'version': version, 'qupath': '0.7.0',
        'packaged_at_utc': datetime.datetime.now(datetime.timezone.utc).isoformat(),
        'git_base_commit': git('rev-parse', 'HEAD'),
        'git_worktree_dirty': bool(git('status', '--porcelain')),
        'source_sha256': {p.relative_to(ROOT).as_posix(): digest(p)
                          for p in source_paths if p.is_file()},
        'jar': target.name, 'jar_bytes': target.stat().st_size,
        'jar_sha256': digest(target),
        'baseline_jar_sha256': 'eb2909dc7f6e5b26cd073cf3ebe9b77a1a964a710648c454c845e21da0cededd',
        'note': 'Working tree snapshot, not a clean tagged commit. Source hashes identify this build.'
    }
    (folder / 'build-info.json').write_text(json.dumps(info, ensure_ascii=False, indent=2), encoding='utf-8')
    sums = [f'{digest(p)}  {p.name}' for p in sorted(folder.iterdir()) if p.is_file()]
    (folder / 'SHA256SUMS.txt').write_text('\n'.join(sums) + '\n', encoding='utf-8')
    bundle = folder / f'QuPath空间分析工具集-{version}.zip'
    with zipfile.ZipFile(bundle, 'x', zipfile.ZIP_DEFLATED) as archive:
        for path in sorted(folder.iterdir()):
            if path != bundle:
                archive.write(path, f'QuPath空间分析工具集-{version}/{path.name}')
    with zipfile.ZipFile(bundle) as archive:
        assert archive.testzip() is None
    print(json.dumps({'folder': str(folder), 'zip': str(bundle),
                      'jar_bytes': target.stat().st_size, 'jar_sha256': digest(target),
                      'zip_bytes': bundle.stat().st_size, 'zip_sha256': digest(bundle)}, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
