import hashlib
import json
from pathlib import Path
import zipfile

from androguard.core.dex import DEX
from loguru import logger

logger.remove()
ROOT = Path(__file__).resolve().parents[2]
PREFIX = 'Lcom/dragon/read/kmp/mine/sidebar/'
COMPOSER = 'Landroidx/compose/runtime/Composer;'
FUNCTION0 = 'Lkotlin/jvm/functions/Function0;'
FUNCTION2 = 'Lkotlin/jvm/functions/Function2;'
LIST = 'Ljava/util/List;'
MODIFIER = 'Landroidx/compose/ui/Modifier;'


def parts(method):
    return method.get_descriptor().split(')')[0][1:].split()


def code(method):
    return [instruction.get_name() + ' ' + instruction.get_output() for instruction in method.get_instructions()]


def verify(target):
    path = Path(target['sourcePath'])
    assert hashlib.sha256(path.read_bytes()).hexdigest() == target['sourceSha256']
    with zipfile.ZipFile(path) as archive:
        candidates = []
        models = {}
        serializers = {}
        list_builders = []
        sidebar_calls = {}
        for entry in archive.namelist():
            if not entry.endswith('.dex'):
                continue
            raw = archive.read(entry)
            if b'com/dragon/read/kmp/mine/sidebar/' not in raw:
                continue
            dex = DEX(raw)
            for owner in dex.get_classes():
                name = owner.get_name()
                if name == 'Lcom/dragon/read/kmp/mine/model/n;':
                    models[name] = owner
                if name == 'Lcom/dragon/read/kmp/mine/model/n$a;':
                    serializers[name] = owner
                if not name.startswith(PREFIX):
                    continue
                sidebar_calls[name] = [line for method in owner.get_methods() for line in code(method)]
                if '$' not in name:
                    for method in owner.get_methods():
                        parameters = parts(method)
                        if method.get_access_flags() & 8 and method.get_descriptor().endswith(')V') and len(parameters) in (5, 6):
                            required = [LIST, FUNCTION0, FUNCTION2, COMPOSER, 'I']
                            if all(parameters.count(item) == 1 for item in required) and all(
                                    item in required + [MODIFIER] for item in parameters):
                                rows = [member for member in owner.get_methods() if member.get_access_flags() & 8
                                        and member.get_descriptor().endswith(')V') and len(parts(member)) == 6
                                        and parts(member)[1:] == ['I', FUNCTION2, FUNCTION0, COMPOSER, 'I']]
                                assert len(rows) == 1, (name, rows)
                                candidates.append((entry, name, method, rows[0]))
                for method in owner.get_methods():
                    lines = code(method)
                    if any(LIST + '->size()I' in line for line in lines) and any(
                            'FunctionItemGroup' in line or name.endswith(('/x;', '/l;')) for line in lines):
                        list_builders.append((name, lines))
        assert len(candidates) == 1, candidates
        entry, owner, group, row = candidates[0]
        assert parts(row)[0] in models
        model = models[parts(row)[0]]
        fields = [field for field in model.get_fields() if not field.get_access_flags() & 8]
        assert len(fields) == 6
        assert sum(field.get_descriptor() == 'Ljava/lang/String;' for field in fields) == 4
        assert sum(field.get_descriptor() == 'Ljava/lang/Integer;' for field in fields) == 1
        assert sum(field.get_descriptor() == 'Ljava/lang/Boolean;' for field in fields) == 1
        serializer = serializers[model.get_name()[:-1] + '$a;']
        initializer = code(next(method for method in serializer.get_methods() if method.get_name() == '<clinit>'))
        for key in ['cell_type', 'cell_name', 'jump_url', 'icon', 'dark_icon', 'red_dot_id']:
            assert any('"' + key + '"' in line for line in initializer), key
        assert any('com.dragon.read.kmp.mine.model.SidebarFunctionItemModel' in line for line in initializer)
        deserialize = code(next(method for method in serializer.get_methods() if method.get_name() == 'deserialize'))
        assert any('->decodeSequentially()Z' in line for line in deserialize)
        assert sum('->decodeNullableSerializableElement(' in line for line in deserialize) >= 6
        group_lines = code(group)
        assert any('->startRestartGroup(I)' in line for line in group_lines)
        assert any('->endRestartGroup()' in line for line in group_lines)
        assert any('SideBarFunctionItemGroup' in line for line in group_lines)
        assert any('and-int/lit8' in line and ', 1' in line for line in group_lines)
        assert list_builders
        parent_calls = sidebar_calls[owner[:-1] + '$b;']
        group_call = owner + '->' + group.get_name() + '('
        footer_call = owner + '->a(Z '
        assert any(group_call in line for line in parent_calls)
        assert any(footer_call in line for line in parent_calls)
        assert next(index for index, line in enumerate(parent_calls) if group_call in line) < next(
            index for index, line in enumerate(parent_calls) if footer_call in line)
        print('PASS', target['edition'], target['versionName'], target['sourceSha256'])
        print('GROUP', entry, owner + '->' + group.get_name() + group.get_descriptor())
        print('PARAMETERS list=', parts(group).index(LIST), 'composer=', parts(group).index(COMPOSER),
              'flags=', parts(group).index('I'))
        print('MODEL', model.get_name(), 'six serialized fields verified; no title or position whitelist')
        print('NATIVE', 'full functional list enters restartable group before lazy rows; privacy footer is separate')


if __name__ == '__main__':
    for item in json.loads((ROOT / 'analysis-targets.json').read_text())['targets']:
        verify(item)
