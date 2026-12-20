import argparse
import hashlib
import json
from pathlib import Path
import re
import zipfile

from androguard.core.dex import DEX
from loguru import logger

logger.remove()
ROOT = Path(__file__).resolve().parents[2]
MAIN = 'Lcom/dragon/read/pages/main/MainFragmentActivity;'
BAR = 'Lcom/dragon/read/widget/BottomTabBarLayout;'
TYPE = 'Lcom/dragon/read/rpc/model/BottomTabBarItemType;'
MODEL = 'Lcom/dragon/read/model/BookMallDefaultTabData;'
LANDING = 'Lcom/dragon/read/component/shortvideo/model/VideoFeedLandingCacheTabData;'
SERIES = 'Lcom/dragon/read/component/biz/impl/seriesmall/SeriesMallFragment;'
LEGACY = 'Lcom/dragon/read/component/biz/impl/NewVideoMallFragment;'
TAB = 'Lcom/dragon/read/widget/tab/SlidingTabLayout;'


def body(method):
    return '\n'.join(item.get_name() + ' ' + item.get_output() for item in method.get_instructions())


def method(owner, name, signature):
    matches = [m for m in owner.get_methods() if m.get_name() == name and
               m.get_descriptor().replace(' ', '') == signature and not m.get_access_flags() & 8]
    assert len(matches) == 1, (owner.get_name(), name, signature)
    return matches[0]


def verify(target):
    path = Path(target['sourcePath'])
    assert hashlib.sha256(path.read_bytes()).hexdigest() == target['sourceSha256']
    overseas = target['edition'] == 'oversea'
    interface = 'Lzh7/g;' if overseas else 'Lty7/h;'
    registry = 'Lcom/dragon/read/pages/main/' + ('q4' if overseas else 'w5') + ';'
    observer = 'Led4/q2;' if overseas else 'Lqm4/y2;'
    response = 'Led4/f1;' if overseas else 'Lqm4/z0;'
    gate = 'Ld73/n;' if overseas else 'Lhe3/n;'
    options = 'Lcom/dragon/read/base/ssconfig/settings/template/SeriesLaunchOptV709;'
    common = 'Lcom/dragon/read/component/NsCommonDependImpl;'
    base = 'Lcom/dragon/read/feed/bookmall/subtab/BaseBookMallFragment;'
    factory = 'Lav3/b;' if overseas else 'Ln34/b;'
    provider = 'Lcom/dragon/read/component/biz/impl/bookmall/service/init/tabprovider/ComicTabProvider;'
    comic = 'Lcom/dragon/read/component/biz/impl/bookmall/ComicTabFragment;'
    host = 'Lfa5/a;' if overseas else 'Lnm5/a;'
    tab_data = 'Lcom/dragon/read/feed/bookmall/subtab/model/BookMallTabData;'
    store_data = 'Lcom/dragon/read/rpc/model/BookstoreTabData;'
    factory_args = '(' + host + tab_data + store_data + 'ZLjava/util/List;Ljava/util/Map;)'

    wanted = {MAIN, BAR, TYPE, MODEL, LANDING, SERIES, LEGACY, TAB, interface, registry,
              observer, response, gate, options, common, base, factory, provider, comic}
    found = {}
    with zipfile.ZipFile(path) as archive:
        for entry in archive.namelist():
            if not re.fullmatch(r'classes\d*\.dex', entry):
                continue
            data = archive.read(entry)
            if not any(name.encode() in data for name in wanted):
                continue
            dex = DEX(data)
            for owner in dex.get_classes():
                if owner.get_name() in wanted:
                    found[owner.get_name()] = owner
    assert wanted <= found.keys(), wanted - found.keys()
    initialize = 'z1' if overseas else 'C1'
    chooser = 'S1' if overseas else 'W1'
    navigation = 's2' if overseas else 'C2'
    bind = 'X1' if overseas else 'b2'
    bar_field = 'p' if overseas else 'r'
    main = found[MAIN]
    chooser_body = body(method(main, chooser, '()' + TYPE))
    assert '"tabName"' in chooser_body and '"key_default_tab"' in chooser_body
    assert 'getStringExtra' in chooser_body and 'getIntExtra' in chooser_body
    assert registry + '->e Ljava/util/ArrayList;' in chooser_body
    registry_fields = {f.get_name(): f for f in found[registry].get_fields()}
    assert registry_fields['e'].get_descriptor() == 'Ljava/util/ArrayList;'
    assert registry_fields['e'].get_access_flags() & 8
    fields = {f.get_name(): f.get_descriptor() for f in main.get_fields()}
    assert fields[bar_field] == BAR
    init_body = body(method(main, initialize, '(Landroid/os/Bundle;)V'))
    assert '->' + chooser + '()' + TYPE in init_body
    assert 'initBottomTabButton' in init_body
    assert '->' + initialize + '(Landroid/os/Bundle;)V' in body(method(main, 'onCreate', '(Landroid/os/Bundle;)V'))
    bind_body = body(method(main, bind, '(' + BAR + 'Z)V'))
    assert '->' + chooser + '()' + TYPE in bind_body
    assert interface in bind_body and ('->J1(' if overseas else '->y3(') in bind_body
    sig = '(' + TYPE + 'ZZLjava/lang/String;' + ('Z' if overseas else 'ZZ') + ')V'
    native = body(method(main, navigation, sig))
    assert 'FragmentTransaction' in native and 'BottomTabBarLayout;' in native
    assert '"default"' in native
    handoff = body(method(main, 'onNewIntent', '(Landroid/content/Intent;)V'))
    assert 'start_main_form_splash' in handoff and 'start_main_form_splash_new_user' in handoff
    assert '->' + initialize + '(Landroid/os/Bundle;)V' in handoff
    method(main, 'onPause', '()V')
    buttons = found[interface]
    method(buttons, 'getView', '()Landroid/view/View;')
    assert len([m for m in buttons.get_methods() if m.get_descriptor() == '()' + TYPE]) == 1
    method(found[BAR], 'getTabButtonList', '()Ljava/util/List;')
    for owner, name in [(SERIES, 'Mh' if overseas else 'wj'), (LEGACY, 'Kh' if overseas else 'pj')]:
        online = body(method(found[owner], name, '(' + MODEL + ')V'))
        assert '->selectIndex I' in online and '->setCurrentTab(I)V' in online
        assert '->bookMallTabDataList Ljava/util/List;' in online
    table = {f.get_name(): f.get_descriptor() for f in found[MODEL].get_fields()}
    assert table['selectIndex'] == 'I' and table['bookMallTabDataList'] == 'Ljava/util/List;'
    assert table['defaultTabType'] == 'I' and table['defaultTabDataList'] == 'Ljava/util/List;'
    factory_method = next(m for m in found[factory].get_methods() if m.get_name() == 'a' and
                          m.get_descriptor().replace(' ', '') == factory_args + base and m.get_access_flags() & 8)
    assert '->provideFragment(' in body(factory_method)
    flag = 'th' if overseas else 'Yi'
    flag_code = body(method(found[base], flag, '(Z)V'))
    assert '->c Z' in flag_code and '->d Z' in flag_code
    method(found[base], 'w' if overseas else 'A', '()I')
    provider_code = body(method(found[provider], 'provideFragment', factory_args + 'Landroidx/fragment/app/Fragment;'))
    assert '->c Z' in provider_code and '->d Z' in provider_code
    assert '->' + ('sh' if overseas else 'Xi') + '(Ljava/util/List;)V' in provider_code
    assert any('default tab, but hava empty default data list' in body(m) and
               '->c Z' in body(m) for m in found[comic].get_methods())
    print('PASS', target['edition'], 'provider default-data flag skips independent loading; preserve payload ownership when remapping selection')
    fields = {f.get_name(): f.get_descriptor() for f in found[SERIES].get_fields()}
    assert fields['h'] == TAB
    assert fields['t'] == 'Lcom/dragon/read/widget/viewpager/CustomScrollViewPager;'
    commit_type = 'Lcom/dragon/read/component/biz/impl/seriesmall/pagecomponent/action/SeriesMallTopTabCommitSource;'
    commit_sig = '(' + commit_type + 'Ljava/util/List;ILjava/lang/String;Ljava/lang/String;Ljava/lang/String;' + MODEL + ')V'
    commit_name = 'bh' if overseas else 'Ii'
    commit = body(method(found[SERIES], commit_name, commit_sig))
    assert '->get(I)Ljava/lang/Object;' in commit and 'pageredux/a;->f(' in commit
    for entry_name in ['onCreateContent', 'Mh' if overseas else 'wj']:
        entry = next(m for m in found[SERIES].get_methods() if m.get_name() == entry_name)
        text = body(entry)
        assert '->setCurrentTab(I)V' in text
        assert '->' + commit_name + '(' + commit_type in text
    observer_fields = {f.get_name(): f.get_descriptor() for f in found[observer].get_fields()}
    assert observer_fields['a'] == SERIES
    changed = body(method(found[observer], 'onChanged', '(Ljava/lang/Object;)V'))
    assert options + '->b(Ljava/lang/String;)Z' in changed and '"onFeedDataReady"' in changed
    deferred = 'h' if overseas else 'k'
    assert gate + '->' + deferred + '(Ljava/lang/Runnable;)V' in changed
    assert response + '->run()V' in changed
    ready = body(method(found[response], 'run', '()V'))
    assert '->onFeedDataReady()V' in ready and '->' + ('Mh' if overseas else 'wj') + '(' + MODEL in ready
    dispatch = body(next(m for m in found[gate].get_methods() if m.get_name() == deferred and
                         m.get_descriptor().replace(' ', '') == '(Ljava/lang/Runnable;)V' and m.get_access_flags() & 8))
    assert re.search(r'const(?:/\d+)? v\d+, 9', dispatch) and '->' + ('d' if overseas else 'e') + '(I Ljava/lang/Runnable;)V' in dispatch
    draw_callbacks = [body(m) for m in found[common].get_methods() if 'onFirstPageDraw' in m.get_name()]
    assert any(re.search(r'const(?:/\d+)? v\d+, 9', text) and
               gate + '->' + ('i' if overseas else 'l') + '(I)V' in text for text in draw_callbacks)
    method(found[options], 'b', '(Ljava/lang/String;)Z')
    print('PASS', target['edition'], 'online response can wait on first-page-draw event 9;',
          observer, 'scoped optimization flag must be disabled before queueing, not after builder entry')
    native_tab = body(method(found[TAB], 'u', '(IZZLcom/dragon/read/widget/tab/CallType;)V'))
    assert '->setCurrentItem(I Z)V' in native_tab
    method(found[TAB], 'setCurrentTab', '(I)V')
    print('PASS', target['edition'], target['versionName'], 'init=' + initialize,
          'chooser=' + chooser, 'navigate=' + navigation, 'bind=' + bind,
          'native button identity, original online selection and pager contracts')


def verify_module(path):
    strings = set()
    hooks = []
    with zipfile.ZipFile(path) as archive:
        for entry in archive.namelist():
            if not re.fullmatch(r'classes\d*\.dex', entry):
                continue
            dex = DEX(archive.read(entry))
            strings.update(dex.get_strings())
            for owner in dex.get_classes():
                for member in owner.get_methods():
                    text = body(member)
                    if 'startupDestinationNavigate' in text:
                        hooks.append(text)
    expected = {'首页与导航', '启动时打开底部页面', '启动时打开顶部频道',
                'startup_destination_mode', 'startup_destination_bottom_key', 'startup_destination_channel_key',
                'startupDestinationMainCreate', 'startupDestinationInitialize', 'startupDestinationChooser', 'startupDestinationNavigate',
                'startupDestinationBottomBinding', 'startupDestinationUserNavigation', 'startupDestinationBackground',
                'startupChannelNativeSelect', 'startupChannelNativeCommit', 'startupChannelCacheScope',
                'startupChannelResponseGate', 'startupChannelResponseScope',
                'homeChannelDefaultDataProvider', 'homeChannelDefaultDataFlag'}
    assert expected <= strings, expected - strings
    assert len(hooks) == 1 and '->hook(' in hooks[0]
    assert 'com.dragon.read.pages.main.MainFragmentActivity' in strings
    print('PASS built APK contains both settings, persistent mode and native startup hook registrations', path)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--apk', type=Path)
    args = parser.parse_args()
    for target in json.loads((ROOT / 'analysis-targets.json').read_text())['targets']:
        verify(target)
    hooks = ROOT / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    entry = (hooks.parent / 'MainHook.kt').read_text()
    assert entry.index('StartupNavigation.install(') < entry.index('Hooks.installBusinessHooks(')
    assert 'StartupDestinationStore.load(gPrefs!!)' in (hooks / 'Hooks.kt').read_text()
    panel = (hooks / 'logic/SettingsPanel.kt').read_text()
    assert 'addSection("启动默认界面")' not in panel
    navigation = panel[panel.index('addSection("首页与导航")'):panel.index('addSection("评论与弹幕")')]
    assert all(label in navigation for label in ['启动时打开底部页面', '启动时打开顶部频道', '隐藏首页频道'])
    store = (hooks / 'StartupDestinationStore.kt').read_text()
    assert 'Hooks.gHiddenHomeChannels - key - "title:${title.trim()}"' in store
    assert 'if (enabled) when (mode)' in store
    assert 'revealBottom(editor, value.bottomKey, value.bottomTitle)' in store
    assert 'StartupDestinationStore.ensureDestinationVisible()' in (hooks / 'StartupNavigation.kt').read_text()
    assert 'StartupDestinationStore.ensureChannelVisible()' in (hooks / 'logic/HomeHeader.kt').read_text()
    assert 'putString(Hooks.HOME_CHANNEL_BLOCKED_PREF, HomeChannelPolicy.encode(visible))' in store
    source = (hooks / 'StartupNavigation.kt').read_text()
    assert 'performClick' not in source and 'postDelayed' not in source
    assert 'startupDestinationMainCreate' in source and 'module.deoptimize(caller)' in source
    assert 'chain.args.getOrNull(3) != "default"' not in source
    assert 'incoming(it, chain.args.firstOrNull() as? Intent)' in source
    assert 'channelPending = false' in source
    channel_source = (hooks / 'HomeChannelSource.kt').read_text()
    assert 'StartupNavigation.built(' not in channel_source
    assert 'StartupNavigation.confirmChannel(' in channel_source
    assert 'scope.committed = true' in channel_source
    print('PASS early navigation installer, settings persistence, no delayed simulated clicks')
    if args.apk:
        verify_module(args.apk)


if __name__ == '__main__':
    main()
