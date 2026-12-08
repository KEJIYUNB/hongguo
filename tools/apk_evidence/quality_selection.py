import hashlib
import json
from pathlib import Path
import zipfile

from androguard.core.dex import DEX
from loguru import logger

logger.remove()
ROOT = Path(__file__).resolve().parents[2]
MODEL = 'Lcom/ss/ttvideoengine/model/VideoModel;'
ENGINE = 'Lcom/ss/ttvideoengine/TTVideoEngine;'
RESOLUTION = 'Lcom/ss/ttvideoengine/Resolution;'


def verify(target):
    source = Path(target['sourcePath'])
    assert hashlib.sha256(source.read_bytes()).hexdigest() == target['sourceSha256']
    if target['edition'] == 'cn':
        entry, owner, before, switch, preference_entry, preference = (
            'classes19.dex', 'Lsc5/y;', 'M', 'Y', 'classes18.dex', 'Li15/q$a;')
        preload, configured, switching = 'P', 'u', 'w'
    else:
        entry, owner, before, switch, preference_entry, preference = (
            'classes12.dex', 'Li35/x;', 'O', 'S', 'classes12.dex', 'Lxr4/q$a;')
        preload, configured, switching = 'R', 's', 'u'
    with zipfile.ZipFile(source) as archive:
        classes = {}

        def load(dex_entry, class_name):
            if dex_entry not in classes:
                classes[dex_entry] = {c.get_name(): c for c in DEX(archive.read(dex_entry)).get_classes()}
            return classes[dex_entry][class_name]

        def method(dex_entry, class_name, member, signature):
            candidates = [m for m in load(dex_entry, class_name).get_methods()
                          if m.get_name() == member and m.get_descriptor().replace(' ', '') == signature]
            assert len(candidates) == 1, (member, candidates)
            return candidates[0]

        def code(value):
            return [i.get_name() + ' ' + i.get_output() for i in value.get_instructions()]

        def at(lines, text):
            return next(index for index, line in enumerate(lines) if text in line)

        model = method(entry, owner, before, '(' + MODEL + ')V')
        assert not model.get_access_flags() & 8
        before_lines = code(model)
        assert any(MODEL + '->getSupportResolutions()' in line for line in before_lines)
        assert any(ENGINE + '->configResolution(' in line for line in before_lines)
        assert any(owner + '->' + configured + ' ' + RESOLUTION in line for line in before_lines)
        assert any('has configured, user not config resolution, so ignore' in line for line in before_lines)
        selector_signature = '(' + MODEL + '[' + RESOLUTION + 'Ljava/lang/String;I)' + RESOLUTION
        selector = method(preference_entry, preference, 'a', selector_signature)
        assert selector.get_access_flags() & 8
        selector_lines = code(selector)
        preference_call = preference + '->d(Ljava/lang/String;)' + RESOLUTION
        offline_index = at(selector_lines, '->getOfflineResolution(')
        read_index = at(selector_lines, preference_call)
        assert offline_index < read_index
        assert any('ArraysKt;->contains(' in line for line in selector_lines)
        assert any('Ljava/util/List;->contains(' in line for line in selector_lines)
        assert any(preference + '->a(' in line for line in before_lines)
        read = method(preference_entry, preference, 'd', '(Ljava/lang/String;)' + RESOLUTION)
        assert read.get_access_flags() & 8
        read_lines = code(read)
        assert any('"definition_cache"' in line for line in read_lines)
        assert any('SharedPreferences;->getString(' in line for line in read_lines)
        assert not any(token in line for line in read_lines for token in (
            'configResolution(', 'SharedPreferences;->edit(', '->putString(', '->play()', '->prepare()'))
        manual = code(method(entry, owner, switch, '(' + RESOLUTION + ')V'))
        assert any(owner + '->' + switching + ' Z' in line and line.startswith('iput-boolean ') for line in manual)
        assert any(ENGINE + '->configResolution(' in line for line in manual)
        assert any('SharedPreferences$Editor;->putString(' in line for line in manual)
        assert any('SharedPreferences$Editor;->apply()' in line for line in manual)
        preload_method = next(m for m in load(entry, owner).get_methods() if m.get_name() == preload)
        preload_lines = code(preload_method)
        assert at(preload_lines, owner + '->' + before + '(') < at(preload_lines, ENGINE + '->setVideoModel(')
        assert at(preload_lines, ENGINE + '->setVideoModel(') < at(preload_lines, ENGINE + '->prepare()')
        callbacks = code(next(m for m in load(entry, owner).get_methods() if m.get_name() == 'onRenderStart'))
        assert any(ENGINE + '->configResolution(' in line for line in callbacks)
        assert any(owner + '->' + configured + ' ' + RESOLUTION in line for line in callbacks)
        print('PASS', target['edition'], target['versionName'], target['sourceSha256'])
        print('BEFORE', entry, owner + '->' + before, 'used before setVideoModel and prepare')
        print('PREFERENCE', preference_entry, preference + '->d', 'read-only, called after native offline choice')
        print('MANUAL', owner + '->' + switch, 'sets switching flag and persists definition_cache; removed from automatic path')
        print('NATIVE', 'supported-definition checks, offline selection, configured/prepared guards and render-start handling retained')


if __name__ == '__main__':
    for item in json.loads((ROOT / 'analysis-targets.json').read_text())['targets']:
        verify(item)
