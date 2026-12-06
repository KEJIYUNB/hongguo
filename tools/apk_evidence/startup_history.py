import hashlib
import json
from pathlib import Path
import zipfile

from loguru import logger
from androguard.core.dex import DEX

logger.remove()
ROOT = Path(__file__).resolve().parents[2]
MANAGER = 'Lcom/dragon/read/component/shortvideo/impl/videorecod/RecordDataManager;'
API = 'Lcom/dragon/read/NsUtilsDepend;'
DATA = 'Lcom/dragon/read/component/shortvideo/data/saas/video/SaasVideoData;'


def verify(target):
    source = Path(target['sourcePath'])
    assert hashlib.sha256(source.read_bytes()).hexdigest() == target['sourceSha256']
    locations = {'cn': ('classes5.dex', 'classes27.dex', 'classes2.dex', 'Lxv4/h;', 'Liy4/d;', 'Lqs4/m0;'),
                 'oversea': ('classes12.dex', 'classes7.dex', 'classes10.dex', 'Lom4/h;', 'Luo4/d;', 'Luj4/k0;')}
    manager_dex, api_dex, utils_dex, arg, provider, manager_api = locations[target['edition']]
    with zipfile.ZipFile(source) as archive:
        found = {}
        def load(name):
            if name not in found:
                found[name] = DEX(archive.read(name))
            return found[name]
        def owner(dex_name, name):
            return next(item for item in load(dex_name).get_classes() if item.get_name() == name)
        signatures = {'insertVideoRecordOnPlay': '(' + arg + 'ZZ)V', 'insertVideoRecordOnPause': '(' + arg + ')V'}
        manager = owner(manager_dex, MANAGER)
        utility = owner(utils_dex, 'Lcom/dragon/read/component/NsUtilsDependImpl;')
        interface = owner(api_dex, API)
        entries = []
        for name, descriptor in signatures.items():
            methods = [m for m in manager.get_methods() if m.get_name() == name and m.get_descriptor().replace(' ', '') == descriptor]
            assert len(methods) == 1 and not methods[0].get_access_flags() & 8
            code = [i.get_name() + ' ' + i.get_output() for i in methods[0].get_instructions()]
            assert any('getDataProvider()' + provider in line for line in code)
            assert any('getVideoData()' + DATA in line for line in code)
            assert any(m.get_name() == name and m.get_descriptor().replace(' ', '') == descriptor for m in interface.get_methods())
            consumer = next(m for m in utility.get_methods() if m.get_name() == name)
            calls = [i.get_output() for i in consumer.get_instructions()]
            assert any('recordDataManager()' + manager_api in line for line in calls)
            assert any('->' + name + '(' + arg in line for line in calls)
            entries.append(name + descriptor)
        play = next(m for m in manager.get_methods() if m.get_name() == 'insertVideoRecordOnPlay')
        assert any('postInBackground' in i.get_output() for i in play.get_instructions())
        print('PASS', target['edition'], target['versionName'], target['sourceSha256'], manager_dex, MANAGER, entries)
        print('CONFIRMED play insertion queues work before pause; suppress both entries before queuing, do not delete saved history')


if __name__ == '__main__':
    for target in json.loads((ROOT / 'analysis-targets.json').read_text())['targets']:
        verify(target)
