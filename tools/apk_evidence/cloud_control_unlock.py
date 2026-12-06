import hashlib
import json
from pathlib import Path
import zipfile

from androguard.core.dex import DEX
from loguru import logger

logger.remove()
ROOT = Path(__file__).resolve().parents[2]
COMMENT = 'Lcom/dragon/read/component/biz/impl/community/service/r0;'
SERVICE = 'Lcom/dragon/read/component/biz/impl/community/service/p1;'
DANMAKU = 'Lcom/dragon/read/video/danmaku/i;'
CONTENT = 'Lseriessdk/com/dragon/read/saas/rpc/model/VideoContentType;'


def verify():
    target = next(item for item in json.loads((ROOT / 'analysis-targets.json').read_text())['targets'] if item['edition'] == 'cn')
    source = Path(target['sourcePath'])
    assert hashlib.sha256(source.read_bytes()).hexdigest() == target['sourceSha256']
    with zipfile.ZipFile(source) as archive:
        cache = {}

        def owner(entry, name):
            if entry not in cache:
                cache[entry] = {item.get_name(): item for item in DEX(archive.read(entry)).get_classes()}
            return cache[entry][name]

        def method(entry, name, member, signature):
            return next(item for item in owner(entry, name).get_methods() if item.get_name() == member and
                        item.get_descriptor().replace(' ', '') == signature)

        def code(item):
            return [instruction.get_name() + ' ' + instruction.get_output() for instruction in item.get_instructions()]

        state = owner('classes11.dex', 'Lfd7/q;')
        assert all(any(field.get_name() == name and field.get_descriptor() == 'Z' and field.get_access_flags() & 8
                       for field in state.get_fields()) for name in ('i', 'j', 'k', 'l'))
        for name, field in [('f', 'i'), ('r', 'l')]:
            item = method('classes17.dex', COMMENT, name, '()Z')
            assert not item.get_access_flags() & 8
            assert any('Lfd7/q;->' + field + ' Z' in line for line in code(item))
        for name in ('C', 'I'):
            lines = code(method('classes11.dex', 'Lr27/i;', name, '()Z'))
            assert any('Lfd7/q;->k Z' in line for line in lines)
            assert any(line.startswith('xor-int/lit8 ') and line.endswith(', 1') for line in lines)
        for name, signature in [('i', '()Z'), ('b', '(Ljava/lang/String;)Z'), ('h', '()Z')]:
            assert method('classes13.dex', DANMAKU, name, signature).get_access_flags() & 8
        gate = code(method('classes13.dex', DANMAKU, 'i', '()Z'))
        assert any('"key_enable_danmaku"' in line for line in gate)
        assert any(DANMAKU + '->b(Ljava/lang/String;)Z' in line for line in gate)
        user = code(method('classes13.dex', DANMAKU, 'h', '()Z'))
        assert any('"key_enable_danmaku_by_user"' in line for line in user)
        assert any('SharedPreferences;->contains(Ljava/lang/String;)Z' in line for line in user)
        prefs = next(field for field in owner('classes13.dex', DANMAKU).get_fields() if field.get_name() == 'b')
        assert prefs.get_descriptor() == 'Landroid/content/SharedPreferences;' and prefs.get_access_flags() & 8
        for name in ('M', 'z'):
            lines = code(method('classes17.dex', SERVICE, name, '()Z'))
            assert any(DANMAKU + '->b(Ljava/lang/String;)Z' in line for line in lines)
        ab = code(method('classes13.dex', 'Lcom/dragon/read/video/danmaku/a;', 'invoke', '(Ljava/lang/Object;)Ljava/lang/Object;'))
        assert any(DANMAKU + '->b(Ljava/lang/String;)Z' in line for line in ab)
        assert any('NovelItemDanmakuConf' in line for line in ab)
        assert any('getUserConfigRxJava' in line for line in ab)
        assert any('BehaviorSubject;->onNext(Ljava/lang/Object;)V' in line for line in ab)
        support = code(method('classes17.dex', SERVICE, 'P', '(Ljava/lang/String;' + CONTENT + 'Ljava/lang/Integer;)Z'))
        assert any('"all_series_support_danmaku"' in line for line in support)
        assert any('"allow_playlet_ids"' in line for line in support)
        content = owner('classes16.dex', CONTENT)
        assert content.get_access_flags() & 0x4000
        kinds = {'ShortSeriesPlay', 'MotionComic', 'PUGC', 'TelePlay', 'Movie'}
        assert kinds.issubset({field.get_name() for field in content.get_fields()})
        comment = code(method('classes19.dex', 'Lw95/g0;', 'b', '(Lcom/dragon/read/component/shortvideo/data/saas/video/SaasVideoData;)Z'))
        assert any('ISeriesCommentService;->f()Z' in line for line in comment)
        assert any('ISeriesCommentService;->r()Z' in line for line in comment)
        assert any('Video1ColPushBookVideo' in line for line in comment)
        assert any('DropMaterial' in line for line in comment)
    print(json.dumps({'result': 'PASS', 'package': target['packageName'], 'version': target['versionName'],
        'sourceSha256': target['sourceSha256'], 'gates': 8, 'publishFlags': 'C/I return !q.k; force false',
        'danmaku': 'AB predicate shared by startup notification, total, horizontal and outflow gates',
        'scope': 'Current CN original APK static contracts; not device acceptance or server permission verification'},
        ensure_ascii=False, indent=2))


if __name__ == '__main__':
    verify()
