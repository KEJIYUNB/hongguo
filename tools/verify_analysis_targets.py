import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile


def sha256(path):
    digest = hashlib.sha256()
    with path.open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            digest.update(block)
    return digest.hexdigest()


def require(condition, message):
    if not condition:
        raise ValueError(message)


def verify_apk(path, target, aapt2):
    result = subprocess.run([aapt2, 'dump', 'badging', str(path)], capture_output=True, text=True, check=True)
    line = next((line for line in result.stdout.splitlines() if line.startswith('package:')), '')
    attrs = dict(re.findall(r"(\w+)='([^']*)'", line))
    actual = {'packageName': attrs.get('name', ''), 'versionName': attrs.get('versionName', ''),
              'versionCode': int(attrs.get('versionCode', '-1')), 'split': attrs.get('split', '')}
    for key, value in actual.items():
        require(value == target.get(key, ''), f'{path.name}: {key} 不匹配，实际 {value!r}，预期 {target.get(key, "")!r}')
    if 'sha256' in target:
        require(sha256(path) == target['sha256'], f'{path.name}: 分包 SHA-256 不匹配')
    print(f'  OK {path.name}: {actual["packageName"]} / {actual["versionName"]} / {actual["versionCode"]} / {actual["split"]}')


def main():
    parser = argparse.ArgumentParser(description='只读核验当前红果原包，不读取签名密码，不修改项目，不安装 APK')
    parser.add_argument('--manifest', type=Path, default=Path(__file__).resolve().parents[1] / 'analysis-targets.json')
    parser.add_argument('--aapt2', default=os.environ.get('AAPT2') or shutil.which('aapt2') or '/tmp/aapt2')
    args = parser.parse_args()
    data = json.loads(args.manifest.read_text(encoding='utf-8'))
    require(data['schemaVersion'] == 1, '不支持的白名单格式')
    require(bool(data['targets']), '原包白名单为空')
    for target in data['targets']:
        source = Path(target['sourcePath'])
        require(source.is_file(), f'原包不存在：{source}；禁止自动使用其他缓存')
        require(sha256(source) == target['sourceSha256'], f'原包 SHA-256 不匹配：{source}；请确认来源，禁止自动刷新白名单')
        print(f'OK 原包 SHA-256：{source}')
        if target['sourceType'] == 'apk':
            verify_apk(source, target, args.aapt2)
        elif target['sourceType'] == 'apks':
            entries = target['entries']
            expected = [entry['entry'] for entry in entries]
            require(len(expected) == len(set(expected)), '白名单分包条目重复')
            base = [entry for entry in entries if entry['entry'] == target['baseEntry']]
            require(len(base) == 1, '缺少唯一 base.apk 条目')
            require(all(base[0][key] == target[key] for key in ['packageName', 'versionName', 'versionCode']), '主包与目标版本声明不一致')
            with zipfile.ZipFile(source) as archive, tempfile.TemporaryDirectory(prefix='hongguo-target-verify-') as temp:
                members = [entry.filename for entry in archive.infolist() if entry.filename.endswith('.apk')]
                require(sorted(members) == sorted(expected), 'APKS 分包清单发生变化')
                for index, entry in enumerate(entries):
                    require(entry['packageName'] == target['packageName'] and entry['versionCode'] == target['versionCode'], '分包与主包不属于同一版本')
                    path = Path(temp) / f'{index}-{Path(entry["entry"]).name}'
                    with archive.open(entry['entry']) as reader, path.open('wb') as writer:
                        shutil.copyfileobj(reader, writer)
                    verify_apk(path, entry, args.aapt2)
        else:
            raise ValueError(f'不支持的原包格式：{target["sourceType"]}')
    print('PASS：所有目标原包的路径、Manifest 版本、SHA-256 和分包信息校验通过。')


if __name__ == '__main__':
    try:
        main()
    except (OSError, ValueError, KeyError, TypeError, zipfile.BadZipFile, subprocess.CalledProcessError) as error:
        print(f'FAIL：{error}', file=sys.stderr)
        sys.exit(1)
