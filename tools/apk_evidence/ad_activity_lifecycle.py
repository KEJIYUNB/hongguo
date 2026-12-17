import argparse
import hashlib
import json
from pathlib import Path
import re
import zipfile

from androguard.core.dex import DEX
from loguru import logger

from feed_startup import defines

logger.remove()
ROOT = Path(__file__).resolve().parents[2]
ACTIVITY = 'Lcom/dragon/read/ad/openingscreenad/OpeningScreenADActivity;'


def body(owner, name, signature):
    methods = [m for m in owner.get_methods() if m.get_name() == name and
               m.get_descriptor().replace(' ', '') == signature]
    assert len(methods) == 1, (owner.get_name(), name, signature)
    return [i.get_name() + ' ' + i.get_output() for i in methods[0].get_instructions()]


def verify(target):
    source = Path(target['sourcePath'])
    assert hashlib.sha256(source.read_bytes()).hexdigest() == target['sourceSha256']
    with zipfile.ZipFile(source) as archive:
        found = []
        for entry in archive.namelist():
            if not re.fullmatch(r'classes(?:[0-9]+)?\.dex', entry):
                continue
            raw = archive.read(entry)
            if defines(raw, ACTIVITY):
                found.append((entry, raw))
        assert len(found) == 1, [entry for entry, _ in found]
        entry, raw = found[0]
        owner = next(c for c in DEX(raw).get_classes() if c.get_name() == ACTIVITY)
        create = body(owner, 'onCreate', '(Landroid/os/Bundle;)V')
        destroy = body(owner, 'onDestroy', '()V')
        assert owner.get_superclassname() == 'Lcom/dragon/read/base/AbsActivity;'
        assert any(line.startswith('invoke-super') and '->onCreate(' in line for line in create)
        initialized = {line.split('->', 1)[1] for line in create if line.startswith('iput-object')}
        destroyed = {line.split('->', 1)[1] for line in destroy if line.startswith('iget-object')}
        shared = sorted(initialized & destroyed)
        assert any('Lcom/dragon/read/base/util/AdLog;' in field for field in shared)
        print('PASS', target['edition'], target['versionName'], target['sourceSha256'])
        print('LIFECYCLE', entry, 'onCreate invokes parent; onDestroy reads initialized fields:', shared)


def wiring():
    source = (ROOT / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks/AdSlotBlock.kt').read_text()
    block = source[source.index('    private fun blockActivity('):source.index('    private fun hookReplace(')]
    callback = block[block.index('.intercept('):block.index('            log.add(')]
    assert 'if (!active(key)) return@Hooker chain.proceed()' in callback
    enabled = callback.split('if (!active(key)) return@Hooker chain.proceed()', 1)[1]
    assert enabled.count('chain.proceed()') == 1
    assert enabled.index('chain.proceed()') < enabled.index('?.finish()')
    assert 'val result = chain.proceed()' in enabled
    assert enabled.rstrip().endswith('result\n                })')
    print('PASS enabled ad Activity calls original onCreate exactly once before finish')
    print('PASS disabled ad Activity continues original lifecycle')


def verify_apk(path):
    checked = 0
    with zipfile.ZipFile(path) as archive:
        for entry in archive.namelist():
            if not re.fullmatch(r'classes(?:[0-9]+)?\.dex', entry):
                continue
            for owner in DEX(archive.read(entry)).get_classes():
                for method in owner.get_methods():
                    instructions = [i.get_name() + ' ' + i.get_output() for i in method.get_instructions()]
                    finishes = [i for i, line in enumerate(instructions)
                                if 'Landroid/app/Activity;->finish()V' in line]
                    proceeds = [i for i, line in enumerate(instructions)
                                if 'Lio/github/libxposed/api/XposedInterface$Chain;->proceed()' in line]
                    if method.get_name() != 'intercept' or not finishes or not proceeds:
                        continue
                    assert all(any(0 < end - start < 20 for start in proceeds) for end in finishes)
                    checked += 1
                    print('COMPILED CALLBACK', entry, owner.get_name(), method.get_name())
                    for end in finishes:
                        print('\n'.join(instructions[max(0, end - 10):end + 2]))
    assert checked > 0, 'No Activity finish hook with original lifecycle call found'
    print('PASS compiled APK contains original call before Activity finish')
    print('APK SHA-256', hashlib.sha256(path.read_bytes()).hexdigest())


def main():
    parser = argparse.ArgumentParser(description='核对原包开屏生命周期、源码挂接和可选成品 DEX')
    parser.add_argument('--apk', type=Path)
    args = parser.parse_args()
    targets = json.loads((ROOT / 'analysis-targets.json').read_text())['targets']
    for target in targets:
        verify(target)
    wiring()
    if args.apk:
        verify_apk(args.apk)


if __name__ == '__main__':
    main()
