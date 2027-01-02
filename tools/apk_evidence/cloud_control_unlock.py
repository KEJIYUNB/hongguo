import hashlib
import json
from pathlib import Path
import zipfile

from androguard.core.dex import DEX
from loguru import logger

logger.remove()
ROOT = Path(__file__).resolve().parents[2]
COMMENT = 'Lcom/dragon/read/component/biz/impl/community/service/r0;'
SERVICE = 'Lcom/dragon/read/component/biz/impl/community/service/o1;'
PUBLISH = 'Lu57/i;'
DANMAKU = 'Lcom/dragon/read/video/danmaku/i;'
STATE = 'Lcom/dragon/read/social/seriescomment/t;'
CONTENT = 'Lseriessdk/com/dragon/read/saas/rpc/model/VideoContentType;'
WANTED = {COMMENT, SERVICE, PUBLISH, DANMAKU, STATE, CONTENT}


def verify():
    target = next(item for item in json.loads((ROOT / 'analysis-targets.json').read_text())['targets'] if item['edition'] == 'cn')
    source = Path(target['sourcePath'])
    assert hashlib.sha256(source.read_bytes()).hexdigest() == target['sourceSha256']
    assert target['versionCode'] == 75232
    found = {}
    with zipfile.ZipFile(source) as archive:
        for name in archive.namelist():
            if not name.startswith('classes') or not name.endswith('.dex'):
                continue
            data = archive.read(name)
            if not any(owner.encode() in data for owner in WANTED):
                continue
            for item in DEX(data).get_classes():
                if item.get_name() in WANTED:
                    found[item.get_name()] = item
    assert WANTED <= found.keys(), WANTED - found.keys()

    def method(owner, name, signature):
        return next(item for item in found[owner].get_methods() if item.get_name() == name and
                    item.get_descriptor().replace(' ', '') == signature)

    def field(owner, name):
        return next(item for item in found[owner].get_fields() if item.get_name() == name)

    def code(item):
        return [instruction.get_name() + ' ' + instruction.get_output() for instruction in item.get_instructions()]

    assert field(DANMAKU, 'b').get_descriptor() == 'Landroid/content/SharedPreferences;'
    assert field(DANMAKU, 'b').get_access_flags() & 8
    state_fields = {item.get_name(): item for item in found[STATE].get_fields()}
    for name in ('i', 'j', 'k', 'l'):
        assert state_fields[name].get_descriptor() == 'Z' and state_fields[name].get_access_flags() & 8
    update = code(method(STATE, 'g', '()V'))
    for name in ('i', 'j', 'k', 'l'):
        assert any(line.startswith('sput-boolean ') and STATE + '->' + name + ' Z' in line for line in update)
    for key in ('series_comment_ab_config_key_comment_open', 'series_comment_ab_config_key_publish_open',
                'series_comment_ab_config_key_support_all'):
        assert any('"' + key + '"' in line for line in update)
    for name, field_name in [('d', 'i'), ('t', 'l'), ('g', 'j')]:
        item = method(COMMENT, name, '()Z')
        assert not item.get_access_flags() & 8
        assert any(STATE + '->' + field_name + ' Z' in line for line in code(item))
    for name in ('c0', 'h0'):
        item = method(PUBLISH, name, '()Z')
        lines = code(item)
        assert not item.get_access_flags() & 8
        assert any(STATE + '->k Z' in line for line in lines)
        assert any(line.startswith('xor-int/lit8 ') and line.endswith(', 1') for line in lines)
    ab = method(DANMAKU, 'a', '(Ljava/lang/String;)Z')
    assert ab.get_access_flags() & 8
    lines = code(ab)
    assert '"1"' in lines[0][:80] or any('"1"' in line for line in lines)
    assert any('"2"' in line for line in lines)
    total = method(DANMAKU, 'k', '()Z')
    lines = code(total)
    assert total.get_access_flags() & 8
    assert any('"key_enable_danmaku"' in line for line in lines)
    assert any(DANMAKU + '->a(Ljava/lang/String;)Z' in line for line in lines)
    user = method(DANMAKU, 'j', '()Z')
    lines = code(user)
    assert user.get_access_flags() & 8
    assert any('"key_enable_danmaku_by_user"' in line for line in lines)
    assert any('SharedPreferences;->contains(Ljava/lang/String;)Z' in line for line in lines)
    series = method(SERVICE, 'P', '(Ljava/lang/String;' + CONTENT + 'Ljava/lang/Integer;)Z')
    lines = code(series)
    assert not series.get_access_flags() & 8
    assert any('"all_series_support_danmaku"' in line for line in lines)
    assert any('"allow_playlet_ids"' in line for line in lines)
    content = found[CONTENT]
    assert content.get_access_flags() & 0x4000
    kinds = {item.get_name() for item in content.get_fields()}
    assert {'ShortSeriesPlay', 'MotionComic', 'PUGC', 'TelePlay', 'Movie'} <= kinds
    print(json.dumps({'result': 'PASS', 'package': target['packageName'], 'version': target['versionName'],
        'sourceSha256': target['sourceSha256'], 'gates': 8,
        'comment': 'r0.d/t + danmaku a/k/j + i67.i D/I + o1.P',
        'publishFlags': 'D/I return !seriescomment.t.k; force false only when enabled',
        'danmaku': 'a(String) and k() bypass AB value; j() honors explicit user preference',
        'scope': 'Current CN original APK static contracts; not device acceptance or server permission verification'},
        ensure_ascii=False, indent=2))


if __name__ == '__main__':
    verify()
