import hashlib
import json
from pathlib import Path
import struct
import zipfile

from androguard.core.dex import DEX
from loguru import logger

logger.remove()
ROOT = Path(__file__).resolve().parents[2]
FRAGMENT = 'Lcom/dragon/read/component/shortvideo/impl/feedtab/VideoFeedTabFragmentImpl;'
AGENCY = 'Lcom/dragon/read/component/shortvideo/impl/feedtab/FeedTabDataStrategyAgency;'


def defines(raw, descriptor):
    strings = struct.unpack_from('<I', raw, 60)[0]
    types = struct.unpack_from('<I', raw, 68)[0]
    count, classes = struct.unpack_from('<II', raw, 96)
    for index in range(count):
        type_index = struct.unpack_from('<I', raw, classes + index * 32)[0]
        string_index = struct.unpack_from('<I', raw, types + type_index * 4)[0]
        offset = struct.unpack_from('<I', raw, strings + string_index * 4)[0]
        while raw[offset] & 128:
            offset += 1
        offset += 1
        if raw[offset:raw.index(0, offset)].decode('utf-8', 'replace') == descriptor:
            return True
    return False


def code(method):
    return [item.get_name() + ' ' + item.get_output() for item in method.get_instructions()]


def method(owner, name, signature):
    candidates = [item for item in owner.get_methods() if item.get_name() == name and
                  item.get_descriptor().replace(' ', '') == signature and not item.get_access_flags() & 8]
    assert len(candidates) == 1, (owner.get_name(), name, signature)
    return candidates[0]


def verify(target):
    source = Path(target['sourcePath'])
    assert hashlib.sha256(source.read_bytes()).hexdigest() == target['sourceSha256']
    domestic = target['edition'] == 'cn'
    entry = 'classes19.dex' if domestic else 'classes12.dex'
    with zipfile.ZipFile(source) as archive:
        dex = DEX(archive.read(entry))
        classes = {owner.get_name(): owner for owner in dex.get_classes()}
        fragment = classes[FRAGMENT]
        agency = classes[AGENCY]
        first_name = 'Ri' if domestic else 'ih'
        first = method(fragment, first_name, '(Ljava/lang/Integer;Ljava/util/List;)V')
        signatures = [item for item in fragment.get_methods() if
                      item.get_descriptor().replace(' ', '') == '(Ljava/lang/Integer;Ljava/util/List;)V']
        assert signatures == [first]
        body = code(first)
        render = [index for index, line in enumerate(body) if
                  line.startswith('invoke-interface') and ('->k2(I Ljava/util/List; Z)V' if domestic else '->m2(I Ljava/util/List; Z)V') in line]
        assert len(render) == 1
        assert any('[onFirstDataLoaded]' in line for line in body[:render[0]])
        method(fragment, 'Mi' if domestic else 'eh', '(Ljava/util/List;)V')
        deep = [item for item in fragment.get_methods() if
                item.get_descriptor().replace(' ', '') == '(IZLjava/util/List;Ljava/util/List;)V']
        assert len(deep) == (1 if domestic else 0)
        if deep:
            assert any(FRAGMENT + '->' + first_name + '(' in line for line in code(deep[0]))
        refresh = method(agency, 'L3' if domestic else 'm3',
                         '(Ljava/util/List;Lcom/dragon/read/component/shortvideo/data/saas/rpcmodel/SaasClientReqType;ILkotlin/jvm/functions/Function0;)V')
        assert any('onRefreshDataLoaded:' in line for line in code(refresh))
        fragment_fields = {item.get_name(): item.get_descriptor() for item in fragment.get_fields()}
        assert len([value for value in fragment_fields.values() if value == AGENCY]) == 1
        assert any(item.get_name() == 'b' for item in agency.get_fields())
        assert any(item.get_descriptor().replace(' ', '') == '(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V'
                   for item in fragment.get_methods())
        for name, signature in [('a4' if domestic else 'B3', '(Z)V'),
                                ('c4' if domestic else 'D3', '()V'),
                                ('p3' if domestic else 'Q2', '()I')]:
            method(agency, name, signature)
        for name in ['s3', 'y3', 'u3'] if domestic else ['T2', 'Z2', 'V2']:
            method(agency, name, '()Ljava/lang/String;')
        parent = fragment.get_superclassname()
        for _ in range(8):
            owner = classes.get(parent)
            if owner is None:
                for item in archive.namelist():
                    if not item.endswith('.dex'):
                        continue
                    raw = archive.read(item)
                    if defines(raw, parent):
                        owner = next(candidate for candidate in DEX(raw).get_classes() if candidate.get_name() == parent)
                        break
            assert owner is not None, parent
            context = [item for item in owner.get_methods() if item.get_name() == 'getContext' and
                       item.get_descriptor() == '()Landroid/content/Context;' and item.get_access_flags() & 1]
            if context:
                break
            parent = owner.get_superclassname()
        else:
            raise AssertionError('Fragment public context accessor not found')
        print('PASS', target['edition'], target['versionName'], target['sourceSha256'])
        print('FIRST', entry, first_name, 'list and selected position reach native renderer synchronously')
        print('CONTEXT', parent, 'public getContext() allows saved rules before first list submission')
        print('PATHS', 'first/more/refresh/refill verified; deep entry present=' + str(bool(deep)))


def wiring():
    entry = (ROOT / 'app/src/main/kotlin/xyz/kejiyu/hongguo/MainHook.kt').read_text()
    ready = entry[entry.index('    override fun onPackageReady('):entry.index('    override fun onSystemServerStarting(')]
    assert ready.index('Hooks.gPkg = pkg') < ready.index('PugcFilter.install(this, param.classLoader, pkg)')
    assert ready.index('PugcFilter.install(this, param.classLoader, pkg)') < ready.index('Hooks.installBusinessHooks(')
    bootstrap = (ROOT / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks/DexBootstrap.kt').read_text()
    assert bootstrap.index('worker.execute') < bootstrap.index('Hooks.installBusinessHooksInternal(')
    production = (ROOT / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks/PugcFilter.kt').read_text()
    assert 'if (Hooks.gPrefs == null)' in production and 'Hooks.initPrefs(context.applicationContext ?: context)' in production
    assert 'if (target in installation.hooks) return' in production
    assert 'installation.hooks.add(target)' in production and 'val states = installation.states' in production
    first = production[production.index('hook(first,'):production.index('hook(more,')]
    assert first.index('enabled(host)') < first.index('val result = filter(input)') < first.index('chain.proceed(args)')
    assert 'args[1] = result.items' in first and 'args[0] = result.remapPosition(it)' in first
    print('PASS module early-install ordering, first-batch saved preference gate, immutable input and idempotent retry wiring')


if __name__ == '__main__':
    for target in json.loads((ROOT / 'analysis-targets.json').read_text())['targets']:
        verify(target)
    wiring()
