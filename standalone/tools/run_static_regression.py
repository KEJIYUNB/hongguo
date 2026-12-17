import argparse
import os
import subprocess
import tempfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
API = ROOT / 'libs/libxposed-api-102.jar'
ANDROID = Path('/home/android-sdk/platforms/android-36/android.jar')
D8 = '/home/android-sdk/build-tools/35.0.0/d8'


def run(command, **options):
    subprocess.run(list(map(str, command)), check=True, **options)


def art_env():
    env = dict(os.environ)
    allowed = {'ANDROID_ROOT', 'ANDROID_DATA', 'ANDROID_ART_ROOT', 'ANDROID_I18N_ROOT',
               'ANDROID_TZDATA_ROOT', 'BOOTCLASSPATH', 'DEX2OATBOOTCLASSPATH'}
    for process in Path('/proc').glob('[0-9]*'):
        try:
            if not (process / 'cmdline').read_bytes().startswith(b'zygote64\0'):
                continue
            for item in (process / 'environ').read_bytes().split(b'\0'):
                if b'=' not in item:
                    continue
                key, value = item.split(b'=', 1)
                if key.decode() in allowed:
                    env[key.decode()] = value.decode()
            env['ANDROID_LOG_TAGS'] = '*:e'
            return env
        except OSError:
            continue
    raise RuntimeError('未找到可读取的zygote64运行环境')


def art(path, main, *args):
    run(['/system/bin/linker64', '/apex/com.android.art/bin/dalvikvm64',
         '-Ximage:/system/framework/boot.art', '-Xmx512m', '-cp', path, main, *args], env=art_env())


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--smali-libs', type=Path, default=Path('/tmp/smali-lib'))
    parser.add_argument('--host-apk', type=Path)
    parser.add_argument('--targets', type=Path)
    parser.add_argument('--module-dex', type=Path)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix='hongguo-static-check-') as directory:
        work = Path(directory)
        for name in ['fixture', 'fixture-dex', 'runner', 'runner-dex', 'patcher', 'patched', 'stub', 'module-runner', 'module-runner-dex']:
            (work / name).mkdir()
        run(['javac', '--release', '8', '-d', work / 'fixture', ROOT / 'tests/Fixture.java'])
        run([D8, '--min-api', '29', '--output', work / 'fixture-dex',
             work / 'fixture/fixture/Fixture.class'])
        with zipfile.ZipFile(work / 'input.apk', 'w') as archive:
            archive.write(work / 'fixture-dex/classes.dex', 'classes.dex')
        (work / 'targets.txt').write_text('Lfixture/Fixture;\n')
        cp = str(args.smali_libs / '*')
        run(['javac', '-cp', cp, '-d', work / 'patcher', ROOT / 'tools/java/StaticPatcher.java'])
        run(['java', '-cp', str(work / 'patcher') + os.pathsep + cp, 'StaticPatcher',
             work / 'input.apk', work / 'targets.txt', work / 'patched'])
        run(['javac', '--release', '8', '-cp', os.pathsep.join(map(str, [API, ANDROID, work / 'fixture', ROOT / 'stub'])),
             '-d', work / 'runner', *sorted((ROOT / 'src').rglob('*.java')),
             ROOT / 'tests/BridgeTest.java', ROOT / 'tests/FixtureMain.java', ROOT / 'tests/HostVerifyMain.java'])
        run(['java', '-cp', str(work / 'runner') + os.pathsep + str(API), 'BridgeTest'])
        run([D8, '--min-api', '29', '--lib', ANDROID, '--output', work / 'runner-dex', API,
             *sorted((work / 'runner').rglob('*.class'))])
        with zipfile.ZipFile(work / 'test.apk', 'w') as archive:
            archive.write(work / 'runner-dex/classes.dex', 'classes.dex')
            for index, dex in enumerate(sorted((work / 'patched').glob('classes*.dex')), 2):
                archive.write(dex, 'classes%d.dex' % index)
        art(work / 'test.apk', 'BridgeTest')
        art(work / 'test.apk', 'FixtureMain')
        if args.host_apk:
            if not args.targets:
                parser.error('--host-apk requires --targets')
            art(work / 'test.apk', 'HostVerifyMain', args.host_apk.resolve(), args.targets.resolve(), work)
        if args.module_dex:
            run(['javac', '--release', '8', '-cp', ANDROID, '-d', work / 'stub',
                 *sorted((ROOT / 'stub').rglob('*.java'))])
            run(['javac', '--release', '8', '-cp', os.pathsep.join(map(str, [API, ANDROID, work / 'stub'])),
                 '-d', work / 'module-runner', *sorted((ROOT / 'src').rglob('*.java')),
                 ROOT / 'tests/ModuleLoadMain.java'])
            run([D8, '--release', '--min-api', '29', '--lib', ANDROID, '--classpath', work / 'stub',
                 '--output', work / 'module-runner-dex', API,
                 *sorted((work / 'module-runner').rglob('*.class'))])
            module = work / 'module.dex'
            module.write_bytes(args.module_dex.read_bytes())
            art(work / 'module-runner-dex/classes.dex', 'xyz.kejiyu.hongguo.standalone.ModuleLoadMain',
                module, work)



if __name__ == '__main__':
    main()
