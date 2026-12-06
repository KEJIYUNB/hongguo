import hashlib
import json
from pathlib import Path
import struct
import zipfile

from loguru import logger
from androguard.core.dex import DEX

logger.remove()

ROOT = Path(__file__).resolve().parents[2]
KEYS = ('one_day_max_episode_limit', 'one_day_max_series_limit', 'total_max_series_limit')
HOME = 'Lcom/dragon/read/component/shortvideo/impl/v2/SeriesBookMallTabFragment;'


def strings(data):
    count, offset = struct.unpack_from('<II', data, 56)
    result = []
    for index in range(count):
        position = struct.unpack_from('<I', data, offset + index * 4)[0]
        while data[position] & 128:
            position += 1
        position += 1
        end = data.index(0, position)
        result.append(data[position:end].decode('utf-8', 'replace'))
    return result


def text(method):
    return [instruction.get_name() + ' ' + instruction.get_output() for instruction in method.get_instructions()]


def literal(method):
    return [instruction.get_output().split(', ', 1)[1].strip('"') for instruction in method.get_instructions()
            if instruction.get_name().startswith('const-string')]


def verify(target):
    source = Path(target['sourcePath'])
    assert hashlib.sha256(source.read_bytes()).hexdigest() == target['sourceSha256']
    models = []
    home = []
    old_anchors = []
    consumers = []
    with zipfile.ZipFile(source) as archive:
        for name in archive.namelist():
            if not name.startswith('classes') or not name.endswith('.dex'):
                continue
            data = archive.read(name)
            pool = strings(data)
            if not all(key in pool for key in KEYS) and HOME not in pool and not any('video_download_limit_expansion' in value for value in pool):
                continue
            dex = DEX(data)
            classes = {item.get_name(): item for item in dex.get_classes()}
            for owner in classes.values():
                methods = list(owner.get_methods())
                for method in methods:
                    if not method.get_code():
                        continue
                    values = literal(method)
                    if all(key in values for key in KEYS):
                        assert '$' in owner.get_name()
                        model_name = owner.get_name().split('$', 1)[0] + ';'
                        model = classes[model_name]
                        instance = [field for field in model.get_fields() if not field.get_access_flags() & 8]
                        assert len(instance) == 3 and all(field.get_descriptor() == 'I' for field in instance)
                        assert len(list(model.get_fields())) == 4
                        constructors = [item.get_descriptor().replace(' ', '') for item in model.get_methods() if item.get_name() == '<init>']
                        assert '(IIII)V' in constructors
                        companions = [field for field in model.get_fields() if field.get_access_flags() & 8]
                        assert len(companions) == 1
                        companion = classes[companions[0].get_descriptor()]
                        assert any(item.get_name() == 'serializer' and item.get_descriptor().startswith('()') for item in companion.get_methods())
                        deserialize = [item for item in methods if item.get_name() == 'deserialize']
                        assert len(deserialize) == 1
                        code = text(deserialize[0])
                        assert any('new-instance' in line and model_name in line for line in code)
                        models.append({'dex': name, 'model': model_name, 'serializer': owner.get_name(),
                                       'fields': [field.get_name() for field in instance], 'descriptorKeys': list(KEYS),
                                       'serialName': next(value for value in values if 'VideoDownloadLimit' in value)})
                    if any('video_download_limit_expansion' in value for value in values):
                        code = text(method)
                        refs = sorted(set(line.split(', ')[-1] for line in code if 'iget ' in line and line.endswith(' I')))
                        old_anchors.append({'dex': name, 'owner': owner.get_name(), 'method': method.get_name(),
                                            'fields': [(field.get_name(), field.get_descriptor()) for field in owner.get_fields()]})
                        consumers.append({'dex': name, 'owner': owner.get_name(), 'method': method.get_name(), 'integerReads': refs})
                if owner.get_name() == HOME:
                    masks = [method for method in methods if method.get_descriptor().replace(' ', '') == '(Z)V' and
                             any('changeMaskViewBg' in value for value in literal(method))]
                    assert len(masks) == 1
                    method = masks[0]
                    code = text(method)
                    assert any('Landroid/view/View;->setVisibility(I)V' in line for line in code)
                    view_fields = [field.get_name() for field in owner.get_fields() if field.get_descriptor() == 'Landroid/view/View;' and
                                   any(HOME + '->' + field.get_name() + ' Landroid/view/View;' in line for line in code)]
                    assert len(view_fields) == 1
                    home.append({'dex': name, 'method': method.get_name(), 'field': view_fields[0]})
    assert len(models) == 1, models
    assert len(home) == 1, home
    if target['edition'] == 'oversea':
        assert models[0]['model'] == 'Ltr5/f;'
        assert home[0]['method'] == 'z1' and home[0]['field'] == 'e'
        reads = set(item for consumer in consumers for item in consumer['integerReads'])
        assert all(any('Ltr5/f;->' + field + ' I' in item for item in reads) for field in ('a', 'b', 'c'))
        assert all(anchor['owner'] != models[0]['model'] for anchor in old_anchors)
    return {'edition': target['edition'], 'package': target['packageName'], 'version': target['versionName'],
            'versionCode': target['versionCode'], 'sha256': target['sourceSha256'],
            'download': models, 'oldAnchorOwners': old_anchors, 'consumer': consumers, 'homeMask': home,
            'scope': 'Verified original APK static evidence; not an on-device DexKit or feature acceptance test'}


if __name__ == '__main__':
    targets = json.loads((ROOT / 'analysis-targets.json').read_text())['targets']
    result = [verify(target) for target in targets]
    print(json.dumps(result, ensure_ascii=False, indent=2))
