import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

from axml import set_application_name
from select_targets import select

ROOT = Path(__file__).resolve().parents[1]
PROJECT = ROOT.parent
BUILD = ROOT / 'build'
ANDROID_JAR = Path('/home/android-sdk/platforms/android-36/android.jar')
D8 = '/home/android-sdk/build-tools/35.0.0/d8'
APKSIGNER = '/home/android-sdk/build-tools/35.0.0/apksigner'
API_JAR = ROOT / 'libs/libxposed-api-102.jar'
KEYSTORE = ROOT / 'standalone.keystore'
ASSET_ROOT = 'assets/k_standalone/'


def run(command, **options):
    command = list(map(str, command))
    print('+', ' '.join(command), flush=True)
    subprocess.run(command, check=True, **options)


def digest(path):
    with Path(path).open('rb') as source:
        return hashlib.file_digest(source, 'sha256').hexdigest()


def compile_runtime():
    stub = BUILD / 'stub_classes'
    classes = BUILD / 'classes'
    output = BUILD / 'dex'
    for directory in (stub, classes, output):
        if directory.exists():
            shutil.rmtree(directory)
        directory.mkdir(parents=True)
    run(['javac', '-encoding', 'UTF-8', '--release', '8',
         '-cp', ANDROID_JAR, '-nowarn', '-d', stub,
         *sorted((ROOT / 'stub').rglob('*.java'))])
    run(['javac', '-encoding', 'UTF-8', '--release', '8',
         '-nowarn', '-cp',
         os.pathsep.join(map(str, (ANDROID_JAR, stub, API_JAR))), '-d', classes,
         *sorted((ROOT / 'src').rglob('*.java'))])
    run([D8, '--release', '--min-api', '29', '--lib', ANDROID_JAR,
         '--classpath', stub, '--output', output,
         *sorted(classes.rglob('*.class')), API_JAR])
    return output / 'classes.dex'


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--module-apk', type=Path, required=True)
    parser.add_argument('--out', type=Path, required=True)
    parser.add_argument('--smali-libs', type=Path, default=Path('/tmp/smali-lib'))
    args = parser.parse_args()
    whitelist = json.loads((PROJECT / 'analysis-targets.json').read_text())
    target = next(item for item in whitelist['targets'] if item['edition'] == 'cn')
    apk = Path(target['sourcePath'])
    if digest(apk) != target['sourceSha256']:
        raise ValueError('国版原包SHA-256不符')
    if not KEYSTORE.exists():
        raise ValueError('缺少原standalone签名，停止以免破坏覆盖安装')
    BUILD.mkdir(exist_ok=True)
    runtime = compile_runtime()
    patcher_classes = BUILD / 'patcher_classes'
    patcher_classes.mkdir(exist_ok=True)
    cp = str(args.smali_libs / '*')
    run(['javac', '-cp', cp, '-d', patcher_classes, ROOT / 'tools/java/StaticPatcher.java'])
    patcher_cp = str(patcher_classes) + os.pathsep + cp
    targets = BUILD / 'targets.txt'
    select(apk, PROJECT / 'app/src/main/kotlin', targets)
    patched_dir = BUILD / 'patched'
    if patched_dir.exists():
        shutil.rmtree(patched_dir)
    patched_dir.mkdir()
    run(['java', '-Xmx1600m', '-cp', patcher_cp, 'StaticPatcher', apk, targets, patched_dir])
    original_module = BUILD / 'module-original.dex'
    module_dex = BUILD / 'module.dex'
    native = BUILD / 'libdexkit.so'
    with zipfile.ZipFile(args.module_apk) as module:
        original_module.write_bytes(module.read('classes.dex'))
        native.write_bytes(module.read('lib/arm64-v8a/libdexkit.so'))
    run(['java', '-Xmx512m', '-cp', patcher_cp, 'StaticPatcher', '--module', original_module, module_dex])
    scan = BUILD / 'scan.apk'
    with zipfile.ZipFile(apk) as source, zipfile.ZipFile(scan, 'w', compression=zipfile.ZIP_DEFLATED) as output:
        for entry in source.infolist():
            if re.fullmatch(r'classes\d*\.dex', entry.filename):
                output.writestr(entry.filename, source.read(entry))
    provenance = {
        'hostSha256': digest(apk),
        'moduleSha256': digest(args.module_apk),
        'runtimeDexSha256': digest(runtime),
        'moduleDexSha256': digest(module_dex),
        'nativeSha256': digest(native),
        'targetHintsSha256': digest(ROOT / 'target-class-hints-74964.txt'),
        'scanApkSha256': digest(scan),
        'targetCount': len(targets.read_text().splitlines()),
        'supportedCount': len((patched_dir / 'hooks.txt').read_text().splitlines()),
        'constructorHooks': 'after-success-only',
        'systemHooks': 'rewritten-calls-and-lifecycle-adapter-only',
        'allFeaturesVerified': False,
    }
    provenance_file = BUILD / 'provenance.json'
    provenance_file.write_text(json.dumps(provenance, ensure_ascii=False, indent=2) + '\n')
    additions = {
        ASSET_ROOT + 'module.dex': module_dex,
        ASSET_ROOT + 'module.apk': args.module_apk,
        ASSET_ROOT + 'scan.apk': scan,
        ASSET_ROOT + 'hooks.txt': patched_dir / 'hooks.txt',
        ASSET_ROOT + 'provenance.json': provenance_file,
        'lib/arm64-v8a/libdexkit.so': native,
    }
    replacements = {path.name: path for path in patched_dir.glob('classes*.dex')}
    unsigned = BUILD / 'unsigned.apk'
    with zipfile.ZipFile(apk) as source, zipfile.ZipFile(unsigned, 'w') as output:
        dex_count = sum(bool(re.fullmatch(r'classes\d*\.dex', entry.filename)) for entry in source.infolist())
        additions['classes%d.dex' % (dex_count + 1)] = runtime
        for entry in source.infolist():
            name = entry.filename
            if re.fullmatch(r'META-INF/[^/]+\.(SF|RSA|DSA|EC|MF)', name, re.I):
                continue
            data = replacements.pop(name).read_bytes() if name in replacements else source.read(entry)
            if name == 'AndroidManifest.xml':
                data, _, count = set_application_name(data, 'xyz.kejiyu.hongguo.standalone.HostApp')
                if count != 1:
                    raise ValueError('Application入口修改不唯一')
            output.writestr(entry, data)
        for name, path in sorted({**replacements, **additions}.items()):
            if name in source.namelist():
                raise ValueError('新增项冲突: ' + name)
            output.writestr(name, path.read_bytes(), compress_type=zipfile.ZIP_DEFLATED)
    aligned = BUILD / 'aligned.apk'
    run(['/usr/bin/zipalign', '-f', '-p', '4', unsigned, aligned])
    args.out.parent.mkdir(parents=True, exist_ok=True)
    password_env = 'HONGGUO_STANDALONE_KEY_PASSWORD'
    if not os.environ.get(password_env):
        raise ValueError('请通过环境变量HONGGUO_STANDALONE_KEY_PASSWORD提供standalone现有签名密码')
    run([APKSIGNER, 'sign', '--ks', KEYSTORE, '--ks-key-alias', 'standalone',
         '--ks-pass', 'env:' + password_env, '--key-pass', 'env:' + password_env,
         '--out', args.out, aligned])
    run([APKSIGNER, 'verify', '--verbose', '--print-certs', args.out])
    run([sys.executable, '-B', ROOT / 'tools/verify_standalone.py', args.out])
    run([sys.executable, '-B', ROOT / 'tools/run_static_regression.py',
         '--smali-libs', args.smali_libs, '--host-apk', args.out,
         '--targets', targets, '--module-dex', module_dex])
    sha = digest(args.out)
    args.out.with_suffix('.apk.sha256').write_text(sha + '  ' + args.out.name + '\n')
    print(json.dumps({'output': str(args.out), 'bytes': args.out.stat().st_size, 'sha256': sha, **provenance}, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
