import argparse
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / 'app/src/main'
ANDROID = '{http://schemas.android.com/apk/res/android}'
REMOVED = ('VideoSaveActivity', 'VideoSaveTransfer', 'VideoSavePlan', 'VideoSource', 'video_save_title')
MANUAL_TEXT = ('选择 MP4', '填写直链', '载入链接清单', '读取分享的')


def verify_source():
    for path in SOURCE.rglob('*'):
        if path.suffix not in ('.kt', '.java', '.xml'):
            continue
        text = path.read_text()
        for token in REMOVED + MANUAL_TEXT:
            assert token not in text, (str(path.relative_to(ROOT)), token)
    manifest = ET.fromstring((SOURCE / 'AndroidManifest.xml').read_text())
    activities = manifest.findall('./application/activity')
    assert {item.attrib[ANDROID + 'name'] for item in activities} == {
        '.MainActivity', '.TributeActivity', '.DexRestartActivity',
    }
    for item in activities:
        for action in item.findall('./intent-filter/action'):
            assert action.attrib[ANDROID + 'name'] not in {
                'android.intent.action.SEND', 'android.intent.action.SEND_MULTIPLE',
            }
    hooks = SOURCE / 'kotlin/xyz/kejiyu/hongguo/hooks'
    entry = (hooks / 'ShareVideoEntry.kt').read_text()
    flow = (hooks / 'ShareDownloadFlow.kt').read_text()
    setup = (hooks / 'install/BusinessSetup.kt').read_text()
    assert 'ShareVideoEntry.install(module, classLoader)' in setup
    assert 'ShareDownloadFlow.open(' in entry and 'ShareDownloadFlow.onActivityResult(' in entry
    assert 'ShareDownloadPlan.episodes(' in flow and flow.count('ShareDownloadPlan.safeTitle(') == 2
    for token in ('v2.view.adapter.AbsDataAdapter', '"V0"', '"cng"', 'getDeclaredMethod("b")'):
        assert token in entry, ('missing 75117 share entry mapping', token)
    for token in ('"n95.f0"', '"cz4.f\\$a"', '"b85.v"'):
        assert token in flow, ('missing share download data mapping', token)
    for token in ('保存到相册', '保存位置', '当前集', '全集', 'CencVideo.decrypt(',
                  'MediaStore.Video.Media.getContentUri(', 'ACTION_OPEN_DOCUMENT_TREE', 'saveIntoTree('):
        assert token in flow, token
    assert 'ShareDownloadPlan.kt' in (ROOT / 'tools/run_panel_ui_regression.py').read_text()
    print('PASS source: manual page, importer, link list and external MP4 receiver removed')
    print('PASS source: share entry, episodes, title, quality, folder, transfer and album flow retained')


def verify_apk(path, aapt2):
    with zipfile.ZipFile(path) as archive:
        assert archive.testzip() is None, 'APK ZIP CRC failed'
        dex = b''.join(archive.read(name) for name in archive.namelist()
                       if name.startswith('classes') and name.endswith('.dex'))
        assert dex, 'No module DEX'
        for token in REMOVED + MANUAL_TEXT:
            assert token.encode('utf-8') not in dex, ('residual DEX marker', token)
        for token in ('下载视频', '保存到相册', '保存位置', '当前集', '全集', '正在保存到相册'):
            assert token.encode('utf-8') in dex, ('missing share download marker', token)
    manifest = subprocess.run([aapt2, 'dump', 'xmltree', str(path), '--file', 'AndroidManifest.xml'],
                              check=True, capture_output=True, text=True).stdout
    for token in REMOVED + ('android.intent.action.SEND', 'android.intent.action.SEND_MULTIPLE'):
        assert token not in manifest, ('residual manifest marker', token)
    for token in ('MainActivity', 'TributeActivity', 'DexRestartActivity', 'LauncherAlias'):
        assert token in manifest, ('missing application entry', token)
    print('PASS APK: no manual activity, importer, pasted-link UI or external MP4 receiver')
    print('PASS APK: ZIP CRC and retained share download labels / application entries')


def main():
    parser = argparse.ArgumentParser(description='Verify removal of manual video saving and retention of share download')
    parser.add_argument('--apk', type=Path)
    parser.add_argument('--aapt2', default='/tmp/aapt2')
    args = parser.parse_args()
    verify_source()
    if args.apk is not None:
        verify_apk(args.apk, args.aapt2)


if __name__ == '__main__':
    main()
