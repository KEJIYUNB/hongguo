import hashlib
import json
from pathlib import Path
import zipfile

from loguru import logger
from androguard.core.dex import DEX

logger.remove()
ROOT = Path(__file__).resolve().parents[2]
ARGS = 'Lcom/dragon/read/component/shortvideo/api/model/ShortSeriesLaunchArgs;'
SERVICE = 'Lcom/dragon/read/component/shortvideo/impl/NsShortVideoImpl;'
RECORDER = 'Lcom/dragon/read/report/PageRecorder;'


def verify(target):
    source = Path(target['sourcePath'])
    assert hashlib.sha256(source.read_bytes()).hexdigest() == target['sourceSha256']
    edition = target['edition']
    entries = ('classes18.dex', 'classes5.dex', 'classes2.dex', 'z2', 'y2') if edition == 'cn' else (
        'classes24.dex', 'classes11.dex', 'classes17.dex', 'r2', 'q2')
    with zipfile.ZipFile(source) as archive:
        cache = {}

        def owner(dex_name, name):
            if dex_name not in cache:
                cache[dex_name] = DEX(archive.read(dex_name))
            return next(item for item in cache[dex_name].get_classes() if item.get_name() == name)

        def code(method):
            return [item.get_name() + ' ' + item.get_output() for item in method.get_instructions()]

        argument = owner(entries[1], ARGS)
        fields = {item.get_name(): item.get_descriptor() for item in argument.get_fields()}
        assert all(fields[name] == kind for name, kind in {
            'context': 'Landroid/content/Context;', 'seriesId': 'Ljava/lang/String;',
            'isAutoEnter': 'Z', 'pageRecorder': RECORDER}.items())
        recorder = owner(entries[2], RECORDER)
        assert any(item.get_name() == 'getParam' and item.get_descriptor().replace(' ', '') ==
                   '(Ljava/lang/String;)Ljava/io/Serializable;' for item in recorder.get_methods())
        service = owner('classes18.dex' if edition == 'cn' else 'classes12.dex', SERVICE)
        launch = next(item for item in service.get_methods() if item.get_name() == 'openShortSeriesActivity')
        assert launch.get_descriptor().replace(' ', '') == '(' + ARGS + ')V'
        assert any('launchShortSeriesPlayer' in line for line in code(launch))
        verified = []
        for suffix, method_name in [('d;', entries[3]), ('e;', entries[4])]:
            holder = owner(entries[0], 'Lcom/dragon/read/component/biz/impl/record/recordtab/' + suffix)
            click = next(item for item in holder.get_methods() if item.get_name() == method_name)
            instructions = code(click)
            assert click.get_descriptor() == '(Landroid/view/View;)V'
            assert any('"play_type"' in line for line in instructions)
            assert any('"click"' in line for line in instructions)
            assert any(RECORDER + '->addParam(Ljava/lang/String; Ljava/io/Serializable;)' in line for line in instructions)
            assert any(ARGS + '->pageRecorder ' + RECORDER in line for line in instructions)
            assert any('->openShortSeriesActivity(' + ARGS + ')V' in line for line in instructions)
            verified.append(holder.get_name() + '->' + method_name)
        print('PASS', edition, target['versionName'], target['sourceSha256'], verified)
        print('CONFIRMED history click sets pageRecorder play_type=click before native short-series launch')


if __name__ == '__main__':
    for target in json.loads((ROOT / 'analysis-targets.json').read_text())['targets']:
        verify(target)
