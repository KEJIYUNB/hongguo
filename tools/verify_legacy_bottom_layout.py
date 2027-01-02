import argparse
import hashlib
import json
import re
import subprocess
import tempfile
import zipfile
from pathlib import Path

from androguard.core.axml import AXMLPrinter
from loguru import logger


ROOT = Path(__file__).resolve().parents[1]
ANDROID = '{http://schemas.android.com/apk/res/android}'
PREFIX = 'Lcom/dragon/read/component/'
HOLDER = PREFIX + 'shortvideo/impl/v2/view/holder/'


def verify(target, dexlib, work):
    source = Path(target['sourcePath'])
    with source.open('rb') as stream:
        assert hashlib.file_digest(stream, 'sha256').hexdigest() == target['sourceSha256']
    resources = subprocess.check_output(['/tmp/aapt2', 'dump', 'resources', str(source)], text=True)
    entries = {int(number, 16): (kind, name) for number, kind, name in
               re.findall(r'resource (0x\w+) (\w+)/(\S+)', resources)}
    paths = set(re.findall(r' layout/[^\n]+\n[^\n]*?\(file\) (\S+)', resources))
    paths.update(re.findall(r' layout/[^\n]+\n[^\n]*?"([^"]+\.xml)"', resources))
    legacy = target['edition'] == 'cn_legacy'
    ids = {name: value for value, (kind, name) in entries.items() if kind == 'id'}
    mask, panel = ('adv', 'f2p') if legacy else ('aso', 'i5c')
    found = {}

    def name(node):
        value = node.get(ANDROID + 'id', '')
        return entries.get(int(value[1:], 16), ('', ''))[1] if value.startswith('@7') else ''

    with zipfile.ZipFile(source) as archive:
        for path in sorted(paths):
            root = AXMLPrinter(archive.read(path)).get_xml_obj()
            if root is None:
                raise AssertionError('Unreadable layout ' + path)
            for node in root.iter():
                if name(node) == mask and node.tag == 'View' and node.getparent().tag.endswith('.PageEdgeOverTouchLayout'):
                    assert node.get(ANDROID + 'layout_gravity') in ('0x00000050', 'bottom')
                    found['mask'] = path
                if root.tag.endswith('.ExpandSeekBarDragFrameLayout') and name(node) == panel:
                    assert node.tag == ('RelativeLayout' if legacy else 'androidx.constraintlayout.widget.ConstraintLayout')
                    found['controls'] = path
                if legacy and name(node) == 'f5u' and node is root:
                    assert node.tag == 'androidx.constraintlayout.widget.ConstraintLayout' and len(node) == 0
                    bg = int(node.get(ANDROID + 'background')[1:], 16)
                    assert entries[bg][0] == 'drawable'
                    entry = re.search('resource ' + hex(bg) + r' drawable/\S+\n.*?"([^"]+\.xml)"', resources)
                    assert entry and AXMLPrinter(archive.read(entry[1])).get_xml_obj().find('gradient') is not None
                    found['playerGradient'] = path
                if legacy and name(node) == 'gyq':
                    assert node.tag == 'FrameLayout'
                    assert node.getparent().tag.endswith('.PullToRefreshDetectLayout')
                    assert any(name(child) == 'l9' and child.tag.endswith('.ViewPager2') for child in node)
                    found['pager'] = path
                if legacy and name(node) == 'gyr' and any(child.tag.endswith('.CustomScrollViewPager') for child in node):
                    found.setdefault('outer', []).append(path)
                    if name(node.getparent()) == 'ddm':
                        assert name(node.getparent().getparent()) == 'a4q'
                        found['coordinator'] = path
    assert 'mask' in found and 'controls' in found, found
    if legacy:
        assert {'pager', 'outer', 'coordinator'} <= found.keys(), found
        outer = PREFIX + 'biz/impl/bookmall/VideoFeedTabFragment;'
        series = PREFIX + 'shortvideo/impl/v2/SeriesBookMallTabFragment;'
        wrapper = PREFIX + 'shortvideo/impl/shortserieslayer/c/a;'
        owners = [outer, series, HOLDER + 'c;', HOLDER + 'i;', HOLDER + 'b;', wrapper,
                  HOLDER + 'RoundFrameLayout;', 'Landroidx/recyclerview/widget/RecyclerView;',
                  'Landroidx/viewpager2/widget/ViewPager2;']
        table = work / 'native.tsv'
        subprocess.run(['java', '-Xmx900m', '-cp', str(dexlib) + ':' + str(work),
                        'HostContractInventory', str(source), str(table), *owners], check=True)
        methods = [row.split('\t') for row in table.read_text().splitlines() if row.startswith('M\t')]
        bind = next(row for row in methods if row[1] == outer and row[2] == 'onCreateContent')
        assert str(ids[mask]) in bind[8].split(',') and '->getMainBottomHeight()I' in bind[7]
        assert '->updateLayout(Landroid/view/View;II)V' in bind[7]
        assert any(row[1] == series and str(ids['gyq']) in row[8].split(',') and
                   '->updateLayoutMargin(Landroid/view/View;IIII)V' in row[7] for row in methods)
        constructor = next(row for row in methods if row[1] == HOLDER + 'c;' and row[2] == '<init>')
        assert str(ids[panel]) in constructor[8].split(',')
        assert 'playerGradient' in found and '->u:' + wrapper in constructor[5]
        assert any(r[1] == wrapper and r[2] == '<init>' and str(ids['f5u']) in r[8].split(',') and
                   'short_series_player_mask' in r[6] for r in methods)
        assert any(r[1] == HOLDER + 'c;' and '->u:' + wrapper in r[5] and '->addView(' in r[7] and
                   '->bottomMargin:I' in r[5] and '12' in r[8].split(',') for r in methods)
        legacy_bind = '(Lcom/dragon/read/video/VideoData;' + PREFIX + 'shortvideo/api/model/m;Lcom/dragon/read/pages/video/a/a;)V'
        binds = [r for r in methods if r[1] == HOLDER + 'c;' and r[3] == legacy_bind and not int(r[4]) & 8]
        assert len(binds) == 1 and any(r[1] == HOLDER + 'b;' and HOLDER + 'c;->' + binds[0][2] + legacy_bind in r[7] for r in methods)
        assert any(r[1] == HOLDER + 'RoundFrameLayout;' and r[2:4] == ['onMeasure', '(II)V'] for r in methods)
        for owner, needed in [('Landroidx/recyclerview/widget/RecyclerView;', ['getScrollState()I', 'isComputingLayout()Z',
                'hasPendingAdapterUpdates()Z', 'getChildAdapterPosition(Landroid/view/View;)I', 'scrollBy(II)V']),
                ('Landroidx/viewpager2/widget/ViewPager2;', ['getOrientation()I', 'getCurrentItem()I', 'getScrollState()I'])]:
            assert set(needed) <= {r[2]+r[3] for r in methods if r[1] == owner and int(r[4]) & 1}
        progress = next(row for row in methods if row[1] == HOLDER + 'i;' and row[2] == 'l' and row[3] == '()Landroid/widget/RelativeLayout$LayoutParams;')
        assert '12' in progress[8].split(',') and '->addRule(II)V' in progress[7]
        assert '->bottomMargin:I' in progress[5]
    return dict(edition=target['edition'], versionCode=target['versionCode'],
                sha256=target['sourceSha256'], mask=mask, controls=panel, layouts=found)


def main():
    parser = argparse.ArgumentParser(description='Verify original APK bottom mask, native margins and progress constraints')
    parser.add_argument('--dexlib-jar', type=Path, required=True)
    parser.add_argument('--report', type=Path, required=True)
    args = parser.parse_args()
    logger.remove()
    targets = json.loads((ROOT / 'analysis-targets.json').read_text())['targets']
    with tempfile.TemporaryDirectory(prefix='hongguo-bottom-evidence-') as temp:
        work = Path(temp)
        subprocess.run(['javac', '-cp', str(args.dexlib_jar), '-d', str(work),
                        str(ROOT / 'tools/apk_evidence/HostContractInventory.java')], check=True)
        results = [verify(target, args.dexlib_jar, work) for target in targets if target['edition'] in ('cn', 'cn_legacy')]
    args.report.write_text(json.dumps(results, ensure_ascii=False, indent=2) + '\n')
    print('PASS original APK mask IDs, page ownership, native margin setters and progress constraints')
    print('Static contracts only, not device UI acceptance')


if __name__ == '__main__':
    main()
