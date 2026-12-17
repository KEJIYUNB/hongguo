import hashlib
import json
from pathlib import Path
import zipfile

from androguard.core.dex import DEX
from loguru import logger

logger.remove()
ROOT = Path(__file__).resolve().parents[2]
SERIES = 'Lcom/dragon/read/component/biz/impl/seriesmall/SeriesMallFragment;'
LEGACY = 'Lcom/dragon/read/component/biz/impl/NewVideoMallFragment;'
TAB = 'Lcom/dragon/read/model/BookMallDefaultTabData;'
LANDING = 'Lcom/dragon/read/component/shortvideo/model/VideoFeedLandingCacheTabData;'
VIDEO = 'Lcom/dragon/read/component/shortvideo/data/saas/video/SaasVideoData;'
WRAPPER = 'Lcom/dragon/read/component/shortvideo/data/saas/video/SaasVideoDataWrapper;'
RPC = 'Lcom/dragon/read/component/shortvideo/data/saas/rpcmodel/'
TYPE = 'Lseriessdk/com/dragon/read/saas/rpc/model/VideoContentType;'
DETAIL = 'Lcom/dragon/read/component/shortvideo/data/saas/video/SaasVideoDetailModel;'
SECONDARY = 'Lseriessdk/com/dragon/read/saas/rpc/model/SecondaryInfo;'
SECONDARY_TYPE = 'Lseriessdk/com/dragon/read/saas/rpc/model/SecondaryInfoDataType;'
CATALOG = 'Lcom/dragon/read/component/shortvideo/impl/bottombar/view/BottomRelateSeriesView;'
HELPERS = ['Lcom/dragon/read/component/shortvideo/impl/landingcache/' + name + ';'
           for name in ['VideoFeedLandingCacheHelperV2', 'a', 'b', 'e']]


def instructions(method):
    return [item.get_name() + ' ' + item.get_output() for item in method.get_instructions()]


def verify(target):
    source = Path(target['sourcePath'])
    assert hashlib.sha256(source.read_bytes()).hexdigest() == target['sourceSha256']
    wanted = {SERIES, LEGACY, TAB, LANDING, VIDEO, WRAPPER, TYPE, DETAIL, SECONDARY, SECONDARY_TYPE, CATALOG,
              RPC + 'SaasCategorySchema;', RPC + 'SaasLongPressAction;',
              RPC + 'SaasLongPressAction$SaasLongPressActionCard;',
              RPC + 'SaasLongPressAction$SaasLongPressActionSelection;',
              'Lcom/dragon/read/rpc/model/BookstoreTabType;'}
    helpers = HELPERS + ['Li55/l2;', 'Ll75/j;'] if target['edition'] == 'cn' else ['Lvu4/k2;', 'Lww4/a;', 'Lww4/b;', 'Lww4/t;', 'Lww4/u;']
    wanted.update(helpers)
    found = {}
    with zipfile.ZipFile(source) as archive:
        for entry in archive.namelist():
            if not entry.endswith('.dex'):
                continue
            raw = archive.read(entry)
            if not any(name.encode() in raw for name in wanted):
                continue
            dex = DEX(raw)
            for owner in dex.get_classes():
                name = owner.get_name()
                if name in wanted or name.startswith(RPC + 'SaasLongPressAction$'):
                    found[name] = owner
    required = wanted - {RPC + 'SaasLongPressAction$SaasLongPressActionSelection;'}
    assert required <= found.keys(), sorted(required - found.keys())
    oversea = target['edition'] == 'oversea'
    for name, method_name in [(SERIES, 'Mh' if oversea else 'wj'), (LEGACY, 'Kh' if oversea else 'pj')]:
        methods = [method for method in found[name].get_methods()
                   if method.get_name() == method_name and method.get_descriptor() == '(' + TAB + ')V'
                   and not method.get_access_flags() & 8]
        assert len(methods) == 1, (name, method_name)
        body = instructions(methods[0])
        assert any('bookMallTabDataList' in line for line in body)
        assert any('tabName' in line for line in body)
        assert any('->setCurrentTab' in line for line in body)
        print('OK builder', target['edition'], name, method_name)
    table = {field.get_name(): field.get_descriptor() for field in found[TAB].get_fields()}
    assert table['bookMallTabDataList'] == 'Ljava/util/List;' and table['selectIndex'] == 'I'
    assert any(method.get_name() == '<init>' and method.get_descriptor() == '()V'
               for method in found[TAB].get_methods())
    fields = {field.get_name(): field.get_descriptor() for field in found[VIDEO].get_fields()}
    assert fields['contentType'] == TYPE
    assert fields['categorySchema'] == 'Ljava/util/List;'
    assert fields['longPressAction'] == RPC + 'SaasLongPressAction;'
    assert fields['videoCategoryType'] == 'Ljava/lang/String;'
    for field in ['subTitleList', 'secondaryInfoList']:
        assert fields[field] == 'Ljava/util/List;'
    detail_fields = {field.get_name(): field.get_descriptor() for field in found[DETAIL].get_fields()}
    for field in ['subTitleList', 'secondaryInfoList', 'seriesSubTitleList']:
        assert detail_fields[field] == 'Ljava/util/List;'
    assert detail_fields['episodesId'] == 'Ljava/lang/String;'
    wrapper_fields = {field.get_name(): field.get_descriptor() for field in found[WRAPPER].get_fields()}
    assert wrapper_fields['mDetailModel'] == DETAIL
    secondary_fields = {field.get_name(): field.get_descriptor() for field in found[SECONDARY].get_fields()}
    assert secondary_fields['content'] == 'Ljava/lang/String;'
    assert secondary_fields['dataType'] == SECONDARY_TYPE
    assert secondary_fields['subSecInfos'] == 'Ljava/util/List;'
    secondary_types = {field.get_name() for field in found[SECONDARY_TYPE].get_fields()}
    assert {'CategoryV2', 'Tags', 'Genre', 'PlotTag'} <= secondary_types
    catalog_parameter = 'Laq4/b;' if oversea else 'Ls05/b;'
    bindings = [method for method in found[CATALOG].get_methods()
                if method.get_name() == ('d' if oversea else 'f')
                and method.get_descriptor() == '(' + catalog_parameter + ')V']
    assert len(bindings) == 1
    assert any('bind relate series bar title' in line for line in instructions(bindings[0]))
    assert any(method.get_name() == 'getBottomBarLogInfo' and method.get_descriptor() == '()Ljava/lang/String;'
               for method in found[CATALOG].get_methods())
    print('PASS', target['edition'], 'native display-tag fields, same-series detail identity and read-only catalog binding contracts', flush=True)
    assert any(method.get_name() == 'getVideoData' and method.get_descriptor() == '()' + VIDEO
               for method in found[WRAPPER].get_methods())
    assert any(method.get_name() == 'getValue' and method.get_descriptor() == '()I'
               for method in found[TYPE].get_methods())
    category = {field.get_name(): field.get_descriptor() for field in found[RPC + 'SaasCategorySchema;'].get_fields()}
    assert category['name'] == 'Ljava/lang/String;' and category['categoryId'] == 'J'
    selections = [owner for name, owner in found.items() if name.startswith(RPC + 'SaasLongPressAction$')
                  and 'Selection' in name]
    assert selections
    assert any(any(field.get_name() == 'selectionText' for field in owner.get_fields()) for owner in selections)
    for owner in selections:
        fields = {field.get_name(): field.get_descriptor() for field in owner.get_fields()}
        if 'selectionText' in fields:
            assert fields['selectionText'] == 'Ljava/lang/String;'
            assert fields['selectionDislikeReportExtra'] == 'Ljava/util/Map;'
    constructors = [method.get_descriptor().replace(' ', '') for method in found[LANDING].get_methods()
                    if method.get_name() == '<init>']
    assert '(Ljava/util/List;Ljava/util/List;ILjava/util/List;Ljava/lang/String;)V' in constructors
    for helper in helpers:
        getters = [method for method in found[helper].get_methods()
                   if method.get_descriptor() == '()' + LANDING and not method.get_access_flags() & 8]
        assert len(getters) == 1 and getters[0].get_name() == ('u' if oversea else 't')
    structured = [owner for name, owner in found.items()
                  if name.startswith(RPC + 'SaasLongPressAction$') and any(
                      field.get_name() == 'selectionDislikeReportExtra' for field in owner.get_fields())]
    assert structured
    for owner in structured:
        members = {field.get_name(): field.get_descriptor() for field in owner.get_fields()}
        assert members['selectionDislikeReportExtra'] == 'Ljava/util/Map;'
        assert members['selectionText'] == 'Ljava/lang/String;'
    enum = found['Lcom/dragon/read/rpc/model/BookstoreTabType;']
    enum_fields = {field.get_name() for field in enum.get_fields()}
    assert {'real_person_series', 'real_person_feed'} <= enum_fields
    types = {field.get_name() for field in found[TYPE].get_fields()}
    assert {'ShortSeriesPlay', 'ShortPlay', 'MotionComic', 'UnrealMotionComic'} <= types
    assert not any('realperson' in name.lower() or 'real_person' in name.lower() for name in types)
    print('PASS', target['edition'], 'real-person channel identifiers are separate from per-card contentType; official-label rule requires matching structured metadata')
    print('PASS', target['edition'], 'current APK channel builders, native video metadata and landing-cache contracts')


if __name__ == '__main__':
    for target in json.loads((ROOT / 'analysis-targets.json').read_text())['targets']:
        verify(target)
