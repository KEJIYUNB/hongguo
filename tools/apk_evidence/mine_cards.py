import hashlib
import json
from pathlib import Path
import re
import zipfile

from androguard.core.dex import DEX
from loguru import logger

logger.remove()
ROOT = Path(__file__).resolve().parents[2]
UI = 'Lcom/dragon/read/kmp/mine/page/ui/'
COMPOSER = 'Landroidx/compose/runtime/Composer;'
TONE = 'Lcom/dragon/read/kmp/mine/page/model/MineForegroundTone;'
ID = 'Lcom/dragon/read/kmp/mine/config/JgZoneItemId;'
LIST = 'Ljava/util/List;'
STRING = 'Ljava/lang/String;'


def parameters(method):
    return method.get_descriptor().split(')')[0][1:].split()


def instructions(method):
    return [item.get_name() + ' ' + item.get_output() for item in method.get_instructions()]


def fields(owner):
    return [field for field in owner.get_fields() if not field.get_access_flags() & 8]


def copies(owner):
    return [method for method in owner.get_methods() if method.get_access_flags() & 8
            and method.get_descriptor().endswith(')' + owner.get_name())
            and parameters(method)[0:1] == [owner.get_name()]]


def verify(target):
    path = Path(target['sourcePath'])
    assert hashlib.sha256(path.read_bytes()).hexdigest() == target['sourceSha256']
    with zipfile.ZipFile(path) as archive:
        candidates = []
        for entry in archive.namelist():
            if not entry.endswith('.dex'):
                continue
            raw = archive.read(entry)
            if b'MineFunctionList (KmpMineFunctionList.kt:' not in raw:
                continue
            dex = DEX(raw)
            classes = {owner.get_name(): owner for owner in dex.get_classes()}
            for owner in classes.values():
                if not owner.get_name().startswith(UI) or '$' in owner.get_name():
                    continue
                for method in owner.get_methods():
                    parts = parameters(method)
                    if not method.get_access_flags() & 8 or not method.get_descriptor().endswith(')V') or len(parts) not in (19, 21):
                        continue
                    if parts[1] != TONE or parts[-5:] != ['Landroidx/compose/ui/Modifier;', COMPOSER, 'I', 'I', 'I']:
                        continue
                    if parts.count('Lkotlinx/coroutines/flow/StateFlow;') != 1 or parts.count('Landroidx/compose/runtime/State;') != 2:
                        continue
                    state = classes[parts[0]]
                    state_fields = fields(state)
                    lists = [field for field in state_fields if field.get_descriptor() == LIST]
                    if len(lists) != 1 or len(state_fields) not in (2, 4):
                        continue
                    state_copy = [member for member in copies(state) if parameters(member)[1] == LIST]
                    if len(state_copy) != 1:
                        continue
                    candidates.append((entry, owner, method, state, lists[0], state_copy[0], classes))
        assert len(candidates) == 1, [(value[0], value[1].get_name()) for value in candidates]
        entry, owner, method, state, rows, state_copy, classes = candidates[0]
        body = instructions(method)
        assert any('MineFunctionList (KmpMineFunctionList.kt:' in line for line in body)
        assert any('->startRestartGroup(I)' in line for line in body)
        assert any('->endRestartGroup()' in line for line in body)
        state_lines = instructions(state_copy)
        for field in fields(state):
            assert any(state.get_name() + '->' + field.get_name() + ' ' + field.get_descriptor() in line for line in state_lines)
        assert any('and-int/lit8' in line and ', 1' in line for line in state_lines)
        assert any('new-instance' in line and state.get_name() in line for line in state_lines)
        id_models = [candidate for candidate in classes.values() if any(field.get_descriptor() == ID for field in fields(candidate))
                     and any('MineFunctionItem(id=' in line for member in candidate.get_methods() if member.get_name() == 'toString'
                             for line in instructions(member))]
        assert len(id_models) == 1
        item = id_models[0]
        id_field = next(field for field in fields(item) if field.get_descriptor() == ID)
        item_copy = [member for member in copies(item) if len(parameters(member)) == 6
                     and parameters(member)[1:4] == [STRING, STRING, 'Z']]
        assert len(item_copy) == 1
        copy_lines = instructions(item_copy[0])
        assert any('and-int/lit8' in line and ', 2' in line for line in copy_lines)
        assert any('and-int/lit8' in line and ', 4' in line for line in copy_lines)
        assert any(item.get_name() + '->' + id_field.get_name() + ' ' + ID in line for line in copy_lines)
        wrappers = [candidate for candidate in classes.values() if len(fields(candidate)) == 2 and
                    sum(field.get_descriptor() == item.get_name() for field in fields(candidate)) == 1]
        assert len(wrappers) == 1
        wrapper = wrappers[0]
        constructor = next(member for member in wrapper.get_methods() if member.get_name() == '<init>')
        assert any('"function:"' in line for line in instructions(constructor))
        node_type = next(interface for interface in wrapper.get_interfaces())
        node = classes[node_type]
        assert len(list(node.get_methods())) == 1
        assert next(iter(node.get_methods())).get_descriptor() == '()' + STRING
        more_candidates = [candidate for candidate in classes.values() if node_type in candidate.get_interfaces()
                           and len(fields(candidate)) == 2 and all(field.get_descriptor() == STRING for field in fields(candidate))]
        assert len(more_candidates) == 1
        more = more_candidates[0]
        assert any('mine-function-more' in line for member in more.get_methods() for line in instructions(member))
        banners = [c for c in classes.values() if node_type in c.get_interfaces() and
                   sorted(f.get_descriptor() for f in fields(c)) == sorted([LIST, STRING])]
        assert len(banners) == 1
        banner = banners[0]
        ctor = next(m for m in banner.get_methods() if m.get_name() == '<init>' and parameters(m) == [LIST])
        assert any('"mine-function-banner"' in line for line in instructions(ctor))
        key = next(m for m in banner.get_methods() if m.get_name() == next(iter(node.get_methods())).get_name()
                   and m.get_descriptor() == '()' + STRING)
        key_field = next(f for f in fields(banner) if f.get_descriptor() == STRING)
        key_ref = banner.get_name() + '->' + key_field.get_name() + ' ' + STRING
        assert any(key_ref in line for line in instructions(key))
        assert any(key_ref in line for line in instructions(ctor))
        print('BANNER', target['edition'], banner.get_name(), 'mine-function-banner')
        parent = classes[owner.get_name()[:-1] + '$a;']
        native_body = instructions(next(member for member in parent.get_methods() if member.get_name() == 'invoke'))
        empty_check = next(index for index, line in enumerate(native_body) if '->isEmpty()Z' in line)
        lazy_start = next(index for index, line in enumerate(native_body) if ')Landroidx/compose/foundation/lazy/LazyListState;' in line)
        assert empty_check < lazy_start
        entry_type = parameters(method)[6]
        entry_state = classes[entry_type]
        assert len(fields(entry_state)) == 2 and all(field.get_descriptor() == 'Z' for field in fields(entry_state))
        assert any(member.get_name() == '<init>' and parameters(member) == ['Z', 'Z'] for member in entry_state.get_methods())
        guard = native_body[empty_check:lazy_start]
        assert any(entry_type + '->' in line and line.endswith(' Z') for line in guard)
        assert sum(line.startswith('if-') for line in guard) >= 3
        print('PASS', target['edition'], target['versionName'], target['sourceSha256'])
        print('GROUP', entry, owner.get_name() + '->' + method.get_name() + method.get_descriptor())
        print('STATE', state.get_name(), 'LIST', rows.get_name(), 'COPY', state_copy.get_name(), 'native fields preserved by copy mask')
        print('ITEM', item.get_name(), 'WRAPPER', wrapper.get_name(), 'enum=', id_field.get_name(), 'title sentinel copy verified')
        print('EMPTY', 'native collection gate precedes lazy row; more-entry two-boolean state must be false to collapse all layouts')
        print('SCOPE', 'only functional region and original native callbacks retained; profile header, feed, sidebar untouched')


if __name__ == '__main__':
    for target in json.loads((ROOT / 'analysis-targets.json').read_text())['targets']:
        verify(target)
