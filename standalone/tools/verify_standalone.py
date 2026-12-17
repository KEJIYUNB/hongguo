import hashlib
import json
import re
import sys
import zipfile
from pathlib import Path


def verify(path):
    required = {'module.dex', 'module.apk', 'scan.apk', 'hooks.txt', 'provenance.json'}
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        if len(names) != len(set(names)):
            raise ValueError('APK含重复ZIP条目')
        root = 'assets/k_standalone/'
        for name in required:
            if root + name not in names:
                raise ValueError('缺少可被AssetManager读取的资源: ' + root + name)
        if any(name.startswith('k_standalone/') for name in names):
            raise ValueError('资源误写到assets以外')
        provenance = json.loads(archive.read(root + 'provenance.json'))
        for name, field in [('module.apk', 'moduleSha256'), ('scan.apk', 'scanApkSha256')]:
            with archive.open(root + name) as source:
                actual = hashlib.file_digest(source, 'sha256').hexdigest()
            if actual != provenance[field]:
                raise ValueError(name + '摘要不符')
        native = archive.read('lib/arm64-v8a/libdexkit.so')
        if hashlib.sha256(native).hexdigest() != provenance['nativeSha256']:
            raise ValueError('DexKit库摘要不符')
        module = archive.read(root + 'module.dex')
        if not module.startswith(b'dex\n') or hashlib.sha256(module).hexdigest() != provenance['moduleDexSha256']:
            raise ValueError('模块DEX摘要不符')
        hooks = archive.read(root + 'hooks.txt').decode().splitlines()
        if len(hooks) != provenance['supportedCount'] or len(hooks) < 1:
            raise ValueError('方法改写清单为空或不符')
        dex = sorted(name for name in names if re.fullmatch(r'classes\d*\.dex', name))
        if len(dex) <= 29:
            raise ValueError('没有生成静态改写DEX')
        numbers = sorted(1 if name == 'classes.dex' else int(name[7:-4]) for name in dex)
        if numbers != list(range(1, len(numbers) + 1)):
            raise ValueError('DEX编号不连续')
        bridge = b'Lxyz/kejiyu/hongguo/standalone/StaticBridge;'
        entry = archive.read('classes29.dex')
        if bridge not in entry or b'hasHooks' not in entry or b'PROTECTIVE' not in entry:
            raise ValueError('转发实现未编入入口DEX')
        if hashlib.sha256(entry).hexdigest() != provenance['runtimeDexSha256']:
            raise ValueError('入口DEX摘要不符')
        invalid = [name for name in names if name.startswith('assets/npatch/') or name.startswith('assets/lspatch/')]
        if invalid:
            raise ValueError('发现框架打包内容')
        for info in archive.infolist():
            with archive.open(info) as source:
                while source.read(1024 * 1024):
                    pass
        print(json.dumps({'status': 'PASS', 'dexFiles': len(dex), 'supportedMethods': len(hooks),
                          'assetPathsVerified': True, 'zipCrcVerified': True,
                          'featureRuntimeVerified': False}, ensure_ascii=False))


if __name__ == '__main__':
    verify(Path(sys.argv[1]))
