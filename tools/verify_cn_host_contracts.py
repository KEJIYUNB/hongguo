import argparse
from collections import defaultdict
import hashlib
import json
import re
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
VIDEO = 'Lcom/dragon/read/component/shortvideo/'
DATA = VIDEO + 'data/saas/video/SaasVideoData;'
ADAPTER = VIDEO + 'impl/v2/view/adapter/AbsDataAdapter;'
SPEED = VIDEO + 'api/controller/PlaybackSpeedChangeSource;'
MAIN = 'Lcom/dragon/read/pages/main/MainFragmentActivity;'
TAB = 'Lcom/dragon/read/rpc/model/BottomTabBarItemType;'
MALL = 'Lcom/dragon/read/model/BookMallDefaultTabData;'
LANDING = VIDEO + 'model/VideoFeedLandingCacheTabData;'


def main():
    parser = argparse.ArgumentParser(description='从已核验国版原包重新读取DEX，核对75117入口，不安装应用')
    parser.add_argument('--dexlib-jar', type=Path, required=True)
    parser.add_argument('--report', type=Path)
    parser.add_argument('--aapt2', default='/tmp/aapt2')
    args = parser.parse_args()
    target = next(t for t in json.loads((ROOT / 'analysis-targets.json').read_text())['targets'] if t['edition'] == 'cn')
    source = Path(target['sourcePath'])
    with source.open('rb') as stream:
        digest = hashlib.file_digest(stream, 'sha256').hexdigest()
    assert digest == target['sourceSha256']
    assert target['versionCode'] == 75117
    owners = {MAIN, ADAPTER, VIDEO + 'impl/v2/view/adapter/a;',
              VIDEO + 'impl/AbsSeriesFragment;', VIDEO + 'impl/v2/view/holder/a;',
              VIDEO + 'impl/v2/view/holder/b;', VIDEO + 'impl/v2/view/holder/CommonShortVideoHolder;',
              VIDEO + 'impl/fullscreen/s1;', VIDEO + 'impl/fullscreen/u0;', VIDEO + 'impl/fullscreen/u0$a;',
              VIDEO + 'impl/feedtab/VideoFeedTabFragmentImpl;', VIDEO + 'impl/feedtab/FeedTabDataStrategyAgency;',
              VIDEO + 'impl/inject/view/b2;',
              'Lcom/dragon/read/component/biz/impl/seriesmall/SeriesMallFragment;',
              'Lcom/dragon/read/component/biz/impl/NewVideoMallFragment;',
              'Lcom/dragon/read/component/biz/impl/bookmall/zc;',
              'Lcom/dragon/read/feed/bookmall/subtab/BaseBookMallFragment;',
              'Lu65/l2;', 'Lw85/j;', 'Lnn4/d3;', 'Lpc5/m0;', 'Lpv4/a;', 'Lkv4/b;',
              'Lcom/dragon/community/kmp_video_comment/VideoCommentListViewModel;',
              'Le76/f;', 'Le76/f$a;', 'Lj44/b;',
              'Lcom/dragon/read/base/ssconfig/settings/template/SeriesLaunchOptV709;',
              'Lcom/dragon/read/widget/BottomTabBarLayout;', 'Lz08/h;', 'Lz08/t;',
              'Lz08/a0;', 'Lcom/dragon/read/kmp/mainbar/z0;'}
    registry = 'Lcom/dragon/read/pages/main/u5;'
    binding = 'Lcom/dragon/read/pages/main/y0;'
    dispatch = 'Lcom/dragon/read/pages/main/h1;'
    catalog = VIDEO + 'impl/bottombar/view/BottomRelateSeriesView;'
    controller = VIDEO + 'impl/inject/view/w0;'
    owners.update({registry, binding, dispatch, catalog, controller, 'Lpv4/c;', 'Lj65/d;', 'Lj65/e;', 'Luv2/c;'})
    danmaku = 'Lcom/dragon/community/kmp_video_danmaku/publish/a;'
    input_base = 'Lcom/dragon/community/kmp/publish/ui/l3;'
    messages = 'Lrp2/a;'
    owners.update({danmaku, input_base, messages, 'Lgx2/d1;', 'Lgx2/f0;', 'Lgx2/e0;',
                   'Ldh2/w$a;', 'Lgx2/p$a;'})
    cloud_comment = 'Lcom/dragon/read/component/biz/impl/community/service/r0;'
    cloud_publish = 'Lb67/i;'
    cloud_service = 'Lcom/dragon/read/component/biz/impl/community/service/o1;'
    cloud_danmaku = 'Lcom/dragon/read/video/danmaku/i;'
    cloud_state = 'Lcom/dragon/read/social/seriescomment/t;'
    content_kind = 'Lseriessdk/com/dragon/read/saas/rpc/model/VideoContentType;'
    owners.update({cloud_comment, cloud_publish, cloud_service, cloud_danmaku, cloud_state, content_kind})
    methods = defaultdict(list)
    fields = defaultdict(list)
    parents = {}
    with tempfile.TemporaryDirectory(prefix='hongguo-75117-contracts-') as temp:
        work = Path(temp)
        subprocess.run(['javac', '-cp', str(args.dexlib_jar), '-d', str(work),
                        str(ROOT / 'tools/apk_evidence/HostContractInventory.java')], check=True)
        table = work / 'inventory.tsv'
        subprocess.run(['java', '-Xmx1100m', '-cp', str(args.dexlib_jar) + ':' + str(work),
                        'HostContractInventory', str(source), str(table), *sorted(owners)], check=True)
        for line in table.open():
            row = line.rstrip('\n').split('\t')
            if row[0] == 'M':
                methods[row[1]].append(row)
            elif row[0] == 'F':
                fields[row[1]].append(row)
            elif row[0] == 'C':
                parents[row[1]] = row[2]
    checks = []

    def method(owner, name, proto):
        hits = [m for m in methods[owner] if m[2:4] == [name, proto]]
        assert len(hits) == 1, (owner, name, proto, len(hits))
        checks.append(owner + '->' + name + proto)
        return hits[0]

    def field(owner, name, kind):
        assert len([f for f in fields[owner] if f[2:4] == [name, kind]]) == 1, (owner, name, kind)
        checks.append(owner + '->' + name + ':' + kind)

    def calls(row, expected):
        assert expected in row[7].split(' | '), (row[1:4], expected)
        checks.append('calls ' + expected)

    bar = 'Lcom/dragon/read/widget/BottomTabBarLayout;'
    button = 'Lz08/t;'
    renderer = 'Lz08/a0;'
    readback = 'Lcom/dragon/read/kmp/mainbar/z0;'
    method(bar, 'getMainTabKmpUiEnabled', '()Z')
    method(bar, 'getTabButtonList', '()Ljava/util/List;')
    calls(method(bar, 'r3', '(Lz08/h;)V'), 'Lz08/h;->getView()Landroid/view/View;')
    method('Lz08/h;', 'getTabType', '()' + TAB)
    method('Lz08/h;', 'e', '()Lcom/dragon/read/base/basescale/ScaleTextView;')
    method(button, 'B', '()' + renderer)
    method(button, 'e', '()Lcom/dragon/read/base/basescale/ScaleTextView;')
    calls(method(button, 'getView', '()Landroid/view/View;'), button + '->B()' + renderer)
    calls(method(button, 'setText', '(Ljava/lang/String;)V'), renderer + '->d(Lcom/dragon/read/kmp/mainbar/y0;)V')
    method(renderer, 'f', '()' + readback)
    field(readback, 'a', 'Ljava/lang/String;')
    field(readback, 'd', 'Ljava/lang/String;')
    method(readback, '<init>', '(Ljava/lang/String;ZZLjava/lang/String;)V')

    assert any(f[3] == SPEED for f in fields[ADAPTER])
    assert not any(f[3] == SPEED for f in fields[VIDEO + 'impl/v2/view/adapter/a;'])
    calls(method(ADAPTER, 'A2', '(ZFZ)V'), ADAPTER + '->v5(FZZ' + SPEED + ')V')
    method(ADAPTER, 'R1', '(Ljava/lang/String;)F')
    calls(method(ADAPTER, 'M', '()Ljava/lang/String;'), ADAPTER + '->U3(I)Ljava/lang/String;')
    method(ADAPTER, 'O4', '(FZ)V')
    method(ADAPTER, 'R5', '(' + SPEED + 'Lkotlin/jvm/functions/Function0;)V')
    method(ADAPTER, 'X2', '(I' + SPEED + ')V')
    entry = method(ADAPTER, 's1', '(' + DATA + 'Ljava/lang/String;I)V')
    assert 'transformToLand scrollState:' in entry[6]
    method(ADAPTER, 'V0', '()Lcom/dragon/read/recyler/AbsRecyclerViewHolder;')
    method(VIDEO + 'impl/AbsSeriesFragment;', 'Ji', '()' + ADAPTER)
    def uses_field(row, opcode, reference):
        expected = opcode + ' ' + reference
        assert expected in row[5].split(' | '), (row[1:4], expected)
        checks.append(row[1] + '->' + row[2] + ' ' + expected)

    field(MAIN, 's', bar)
    field(MAIN, 'Q', 'Lcom/dragon/read/widget/BottomTabFrameLayout;')
    field(MAIN, 'd', TAB)
    field(registry, 'e', 'Ljava/util/ArrayList;')
    assert any(f[2] == 'e' and int(f[4]) & 8 for f in fields[registry])
    bind = method(MAIN, 'k2', '(' + bar + 'Z)V')
    init = method(MAIN, 'L1', '(Landroid/os/Bundle;)V')
    choose = method(MAIN, 'f2', '()' + TAB)
    navigate = method(MAIN, 'G2', '(' + TAB + 'ZZLjava/lang/String;ZZ)V')
    method(MAIN, 'S1', '()Lcom/dragon/read/base/AbsFragment;')
    for row in [choose, bind, navigate]:
        uses_field(row, 'SGET_OBJECT', registry + '->e:Ljava/util/ArrayList;')
    uses_field(init, 'IPUT_OBJECT', MAIN + '->s:' + bar)
    uses_field(init, 'IPUT_OBJECT', MAIN + '->Q:Lcom/dragon/read/widget/BottomTabFrameLayout;')
    uses_field(navigate, 'IPUT_OBJECT', MAIN + '->d:' + TAB)
    for row in [bind, init]:
        calls(row, MAIN + '->f2()' + TAB)
    calls(method(binding, 'run', '()V'), MAIN + '->k2(' + bar + 'Z)V')
    calls(method(dispatch, 'run', '()V'), MAIN + '->G2(' + TAB + 'ZZLjava/lang/String;ZZ)V')
    click = method('Lj65/e;', 'b', '(Lj65/e;Landroid/view/View;)V')
    assert int(click[4]) & 8
    calls(method('Lj65/d;', 'onClick', '(Landroid/view/View;)V'), 'Lj65/e;->b(Lj65/e;Landroid/view/View;)V')
    calls(click, 'Lj65/e;->getCommentDialogHelper()' + VIDEO + 'impl/rightview/comment/ICommentDialogHelperApi;')
    field('Luv2/c;', 'a', 'Ljava/lang/String;')
    field('Luv2/c;', 'b', 'Ljava/lang/String;')
    title = method(catalog, 'd', '(Ly15/b;)V')
    assert 'bind relate series bar title' in title[6]
    method(catalog, 'getBottomBarLogInfo', '()Ljava/lang/String;')
    hide = method(controller, 'T0', '()V')
    assert 'hide:missing_detail_model' in hide[6].split(' | ')
    calls(hide, controller + '->W0(Ljava/lang/String;)V')
    assert not int(method(controller, 'W0', '(Ljava/lang/String;)V')[4]) & 8
    assert parents[controller] == 'Lpv4/d;' and parents['Lpv4/d;'] == 'Lpv4/c;'
    field('Lpv4/c;', 'e', DATA)
    series = 'Lcom/dragon/read/component/biz/impl/seriesmall/SeriesMallFragment;'
    method(series, 'Hj', '(' + MALL + ')V')
    method(series, 'Si', '(Lcom/dragon/read/component/biz/impl/seriesmall/pagecomponent/action/SeriesMallTopTabCommitSource;Ljava/util/List;ILjava/lang/String;Ljava/lang/String;Ljava/lang/String;' + MALL + ')V')
    method('Lcom/dragon/read/component/biz/impl/NewVideoMallFragment;', 'lj', '(' + MALL + ')V')
    method('Lcom/dragon/read/feed/bookmall/subtab/BaseBookMallFragment;', 'hj', '(Z)V')
    for owner in ['Lu65/l2;', 'Lw85/j;']:
        method(owner, 'u', '()' + LANDING)
    method('Lj44/b;', 'a', '(Lbo5/a;Lcom/dragon/read/feed/bookmall/subtab/model/BookMallTabData;Lcom/dragon/read/rpc/model/BookstoreTabData;ZLjava/util/List;Ljava/util/Map;)Lcom/dragon/read/feed/bookmall/subtab/BaseBookMallFragment;')
    method('Lcom/dragon/read/base/ssconfig/settings/template/SeriesLaunchOptV709;', 'b', '(Ljava/lang/String;)Z')
    method('Lnn4/d3;', 'onChanged', '(Ljava/lang/Object;)V')
    method('Lcom/dragon/read/component/biz/impl/bookmall/zc;', 'Bb', '()I')
    agency = VIDEO + 'impl/feedtab/FeedTabDataStrategyAgency;'
    method(VIDEO + 'impl/feedtab/VideoFeedTabFragmentImpl;', 'Vi', '(Ljava/util/List;)V')
    method(agency, 'M4', '(Z)V')
    method(agency, 'O4', '()V')
    calls(method(agency, 'R3', '()I'), 'Lrx4/i;->getDataListSize()I')
    for name in ['V3', 'b4', 'X3']:
        method(agency, name, '()Ljava/lang/String;')
    comment = method('Lpc5/m0;', 'q', '(Z)V')
    assert 'loadCommentViewData:' in comment[6]
    fullscreen = VIDEO + 'impl/fullscreen/s1;'
    assert parents[fullscreen] == VIDEO + 'impl/v2/view/holder/b;'
    for name, proto in [('onBind', '(Ljava/lang/Object;I)V'), ('onAppear', '()V'), ('release', '()V')]:
        method(fullscreen, name, proto)
    field(VIDEO + 'impl/v2/view/holder/a;', 'i', 'Lfy4/a;')
    field('Lpv4/a;', 'g', 'Lo05/d;')
    method('Lkv4/b;', 'w', '(Ljava/lang/Class;)Llv4/a;')
    calls(method(VIDEO + 'impl/v2/view/holder/b;', 'F3', '()Z'), 'Lhy4/a;->isShowing()Z')
    lock = VIDEO + 'impl/fullscreen/u0;'
    method(VIDEO + 'impl/fullscreen/u0$a;', 'a', '()' + lock)
    field(lock, 'a', 'Z')
    field('Lcom/dragon/community/kmp_video_comment/VideoCommentListViewModel;', 'a', 'Luv2/c;')
    method('Lcom/dragon/community/kmp_video_comment/VideoCommentListViewModel;', 'k2', '()V')
    model = 'Le76/f;'
    assert [(f[2], f[3]) for f in fields[model] if not int(f[4]) & 8] == [
        ('a', 'I'), ('b', 'I'), ('c', 'I'), ('d', 'Ljava/lang/Integer;'), ('e', 'Ljava/lang/Integer;')]
    method(model, '<init>', '(IIIILjava/lang/Integer;Ljava/lang/Integer;)V')
    descriptor = method('Le76/f$a;', '<clinit>', '()V')
    for key in ['one_day_max_episode_limit', 'one_day_max_series_limit', 'total_max_series_limit',
                'vip_one_day_max_episode_limit', 'vip_one_day_max_series_limit']:
        assert key in descriptor[6].split(' | ')
    assert parents[danmaku] == input_base
    constructor = method(danmaku, '<init>', '(Lrh2/c;Ljava/lang/String;Ljava/lang/String;ZLjava/lang/String;Ljava/lang/String;Ljava/util/List;Ljava/util/List;JLkotlin/jvm/functions/Function0;ZLcom/dragon/community/kmp_video_danmaku/publish/k;Lkotlin/jvm/functions/Function0;Lng2/l;)V')
    assert len([m for m in methods[danmaku] if m[2] == '<init>']) == 1
    calls(constructor, 'Lgx2/d1;->k()I')
    calls(constructor, 'Lgx2/d1;->l()I')
    for owner, name in [(danmaku, 'N'), (input_base, 'b')]:
        field(owner, name, 'I')
        assert 'IPUT ' + owner + '->' + name + ':I' in constructor[5].split(' | ')
    maximum = method('Lgx2/d1;', 'k', '()I')
    assert int(maximum[4]) & 8
    assert 'SGET_OBJECT Lgx2/d1;->F:Lkotlin/Lazy;' in maximum[5].split(' | ')
    calls(method(messages, 'a', '()Lcom/dragon/community/kmp_video_danmaku/publish/k;'), 'Lgx2/d1;->k()I')
    assert int(next(m for m in methods[messages] if m[2] == 'a')[4]) & 8
    getter = method(danmaku, 'g', '()I')
    assert 'IGET ' + danmaku + '->N:I' in getter[5].split(' | ')
    for owner, expected in [('Lgx2/f0;', ['IGET_OBJECT Ldh2/w;->h:Ljava/lang/Integer;', 'IGET Lgx2/p;->e:I']),
                            ('Lgx2/e0;', ['IGET_OBJECT Ldh2/w;->g:Ljava/lang/Integer;', 'IGET Lgx2/p;->d:I'])]:
        row = method(owner, 'invoke', '()Ljava/lang/Object;')
        assert all(ref in row[5].split(' | ') for ref in expected)
    for owner in ['Ldh2/w$a;', 'Lgx2/p$a;']:
        keys = method(owner, '<clinit>', '()V')[6].split(' | ')
        assert 'danmaku_text_max_length' in keys and 'danmaku_text_min_length' in keys

    resource_dump = subprocess.check_output([args.aapt2, 'dump', 'resources', str(source)], text=True)
    resource_ids = {name: int(value, 16) for value, name in re.findall(r'resource (0x\w+) id/(\S+)', resource_dump)}
    for owner, name, proto, entry in [
        (VIDEO + 'impl/inject/view/b2;', 'b0', '(ILdy4/h;Z)V', 'i_3'),
        (VIDEO + 'impl/v2/view/holder/CommonShortVideoHolder;', 'J4', '()V', 'jux'),
    ]:
        row = method(owner, name, proto)
        assert str(resource_ids[entry]) in row[8].split(',')
        assert any('->setId(I)V' in call for call in row[7].split(' | '))
        checks.append('dynamic id ' + entry)
    cloud_fields = {f[2] for f in fields[content_kind]}
    assert {'ShortSeriesPlay', 'MotionComic', 'PUGC', 'TelePlay', 'Movie'} <= cloud_fields
    for name in ['i', 'j', 'k', 'l']:
        row = field(cloud_state, name, 'Z')
        assert int(next(f for f in fields[cloud_state] if f[2] == name and f[3] == 'Z')[4]) & 8
    state_update = method(cloud_state, 'g', '()V')
    assert {'series_comment_ab_config_key_comment_open', 'series_comment_ab_config_key_publish_open',
            'series_comment_ab_config_key_support_all'} <= set(state_update[6].split(' | '))
    for name in ['i', 'j', 'k', 'l']:
        assert 'SPUT_BOOLEAN ' + cloud_state + '->' + name + ':Z' in state_update[5].split(' | ')
    for name, state_field in [('f', 'i'), ('s', 'l'), ('h', 'j')]:
        row = method(cloud_comment, name, '()Z')
        assert not int(row[4]) & 8
        uses_field(row, 'SGET_BOOLEAN', cloud_state + '->' + state_field + ':Z')
    for name in ['C', 'H']:
        row = method(cloud_publish, name, '()Z')
        assert not int(row[4]) & 8
        uses_field(row, 'SGET_BOOLEAN', cloud_state + '->k:Z')
    prefs = next(f for f in fields[cloud_danmaku] if f[2] == 'b')
    assert prefs[3] == 'Landroid/content/SharedPreferences;' and int(prefs[4]) & 8
    ab = method(cloud_danmaku, 'a', '(Ljava/lang/String;)Z')
    assert int(ab[4]) & 8 and {'1', '2'} <= set(ab[6].split(' | '))
    total = method(cloud_danmaku, 'k', '()Z')
    assert int(total[4]) & 8
    assert 'key_enable_danmaku' in total[6].split(' | ')
    calls(total, cloud_danmaku + '->a(Ljava/lang/String;)Z')
    user = method(cloud_danmaku, 'j', '()Z')
    assert int(user[4]) & 8
    assert 'key_enable_danmaku_by_user' in user[6].split(' | ')
    calls(user, 'Landroid/content/SharedPreferences;->contains(Ljava/lang/String;)Z')
    series_gate = method(cloud_service, 'P', '(Ljava/lang/String;' + content_kind + 'Ljava/lang/Integer;)Z')
    assert not int(series_gate[4]) & 8
    assert {'all_series_support_danmaku', 'allow_playlet_ids'} <= set(series_gate[6].split(' | '))
    assert 'Lqv3/d0;->N()Z' in series_gate[7].split(' | ')
    report = dict(target=target, sha256=digest, classCount=len(parents), checks=checks,
                  boundary='静态原包契约，不代表手机运行时查询命中或全功能验收')
    if args.report:
        args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
    print('PASS', len(checks), '条国版75117 DEX契约；类数', len(parents))
    print(report['boundary'])


if __name__ == '__main__':
    main()
