import re
from textwrap import indent


def logic_members(folder, name):
    source = (folder / 'logic' / (name + '.kt')).read_text(encoding='utf-8')
    body = re.sub(r'^(?:package|import) [^\n]*\n', '', source, flags=re.M).strip('\n')
    members, count = re.subn(r'^((?:private|internal) (?:inline )?fun (?:<[^>]+> )?)Hooks\.',
                             r'\1', body, flags=re.M)
    if not count:
        raise ValueError(f'No Hooks extensions in {name}.kt')
    return indent(members, '    ') + '\n'


def read_hooks(folder):
    core = (folder / 'Hooks.kt').read_text(encoding='utf-8')
    if 'internal fun Hooks.installBusinessHooksInternal(' in core and not (folder / 'logic').exists():
        return core
    paths = [folder / name for name in ('HookModels.kt', 'ProfileInspector.kt', 'TargetNames.kt')]
    installers = sorted((folder / 'install').glob('*.kt'))
    logic = sorted((folder / 'logic').glob('*.kt'))
    if not installers or not logic:
        raise FileNotFoundError(f'Incomplete hook sources in {folder}')
    parts = [core] + [p.read_text(encoding='utf-8') for p in paths + installers]
    parts.extend(logic_members(folder, p.stem) for p in logic)
    return '\n'.join(parts)
