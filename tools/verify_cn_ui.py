import argparse
import json
import re
import subprocess
import zipfile
from pathlib import Path

from androguard.core.axml import AXMLParser
from loguru import logger
from verify_analysis_targets import require, sha256, verify_apk


ROOT = Path(__file__).resolve().parents[1]
GROUPS = {
    'header': {'ja1': 'ja2', 'i6a': 'ja1', 'i0d': 'ja1', 'ew1': 'ja1'},
    'feed': {'l23': 'jdb', 'l0': 'l23'},
    'series': {'j6p': 'root_view'},
    'right': {'ckg': 'g8h', 'frw': 'g8h', 'i8k': 'g8h', 'fid': 'i_e', 'hga': 'hgb', 'gdl': 'hgb'},
    'player': {'acu': '', 'hmv': '', 'book_container': '', 'i2g': '', 'i_s': '', 'c99': ''},
    'watch': {'cys': '', 'fqm': ''},
    'progress': {'htw': ''},
}
TYPES = {
    'ja2': 'FrameLayout', 'ja1': 'ConstraintLayout', 'i6a': 'SlidingTabLayout', 'i0d': 'FrameLayout',
    'ew1': 'ScaleImageView', 'l23': 'SingleViewPager2Container', 'jdb': 'ContainerTouchListenView',
    'l0': 'ViewPager2', 'j6p': 'FrameLayout', 'ckg': 'ShortVideoCommentPreloadSlot',
    'i8k': 'ShortVideoSharePreloadSlot', 'frw': 'ShortVideoLikePreloadSlot', 'fid': 'ShortVideoCollectPreloadSlot',
    'hga': 'RelateWorksEntranceView', 'gdl': 'RelateWorksEntranceView', 'hmv': 'FrameLayout', 'i2g': 'View',
    'i_s': 'View', 'cys': 'ShortSeriesScaleTextView', 'fqm': 'ShortSeriesScaleImageView', 'htw': 'SSSeekBarFixed',
}


def decode(data, names):
    parser = AXMLParser(data)
    parents = []
    nodes = set()
    while parser.is_valid():
        event = next(parser)
        if event == 1:
            break
        if event == 3:
            parents.pop()
        elif event == 2:
            entry = next((names.get(parser.getAttributeValueData(i), '') for i in range(parser.getAttributeCount())
                          if parser.getAttributeName(i) == 'id'), '')
            kind = parser.name.rsplit('.', 1)[-1]
            if entry and TYPES.get(entry, kind) == kind:
                nodes.add((entry, parents[-1] if parents else None))
            parents.append(entry)
    require(not parents and parser.is_valid(), '布局解析不完整')
    return nodes


def main():
    args = argparse.ArgumentParser()
    args.add_argument('--aapt2', default='/tmp/aapt2')
    opts = args.parse_args()
    logger.remove()
    target = next(item for item in json.loads((ROOT / 'analysis-targets.json').read_text())['targets'] if item['edition'] == 'cn')
    source = Path(target['sourcePath'])
    require(sha256(source) == target['sourceSha256'], '原包哈希不一致')
    verify_apk(source, target, opts.aapt2)
    hooks = ROOT / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    version = (hooks / 'CnHost.kt').read_text()
    require(f'CODE = {target["versionCode"]}L' in version and f'VERSION = "{target["versionName"]}"' in version, '源码版本不一致')
    resources = subprocess.check_output([opts.aapt2, 'dump', 'resources', str(source)], text=True)
    names = {int(i, 16): n for i, n in re.findall(r'resource (0x\w+) id/(\S+)', resources)}
    paths = set(re.findall(r' layout/[^\n]+\n[^\n]*\(file\) (\S+)', resources))
    hits = dict.fromkeys(GROUPS, 0)
    with zipfile.ZipFile(source) as archive:
        for path in sorted(paths):
            nodes = decode(archive.read(path), names)
            for key, group in GROUPS.items():
                if group.items() <= nodes:
                    hits[key] += 1
    print(f'布局文件 {len(paths)}；符合结构的布局数 {hits}')
    require(all(hits.values()), '存在已失配的界面结构')
    for mode in ('light', 'dark'):
        require('drawable/icon_mine_icon_setting_new_' + mode in resources, '侧栏图标缺失')
    print('PASS 国版原包布局及侧栏图标，不代表运行时 Hook 成功')


if __name__ == '__main__':
    main()
