import argparse
import hashlib
import json
from pathlib import Path
import re
import zipfile
from androguard.core.dex import DEX
from loguru import logger

logger.remove()


def body(method):
    return '\n'.join(i.get_name() + ' ' + i.get_output() for i in method.get_instructions())


def signature(dex, owner, method):
    if not owner.get_annotations_off():
        return ''
    directory = dex.CM.get_annotations_directory_item(owner.get_annotations_off())
    for entry in directory.get_method_annotations():
        if entry.get_method_idx() != method.get_method_idx():
            continue
        items = dex.CM.get_annotation_set_item(entry.get_annotations_off())
        for offset in items.get_annotation_off_item():
            annotation = offset.get_annotation_item().get_annotation()
            if dex.CM.get_type(annotation.get_type_idx()) != 'Ldalvik/annotation/Signature;':
                continue
            for element in annotation.get_elements():
                value = element.get_value().get_value()
                values = value.get_values() if hasattr(value, 'get_values') else value
                return ''.join(str(v.get_value()) for v in values)
    return ''


def main():
    parser = argparse.ArgumentParser(description='只读核验新增功能查询的原包语义证据，不执行宿主或上传请求')
    parser.add_argument('--apk', type=Path, required=True)
    parser.add_argument('--report', type=Path, required=True)
    args = parser.parse_args()
    bar_name = 'Lcom/dragon/read/widget/BottomTabBarLayout;'
    activity_name = 'Lcom/dragon/read/pages/main/MainFragmentActivity;'
    frame_name = 'Lcom/dragon/read/widget/BottomTabFrameLayout;'
    tab_list = []
    navigation = []
    classes = {}
    with zipfile.ZipFile(args.apk) as archive:
        for entry in archive.namelist():
            if not re.fullmatch(r'classes\d*\.dex', entry):
                continue
            data = archive.read(entry)
            relevant = any(x.encode() in data for x in [bar_name, activity_name, frame_name])
            if not relevant:
                continue
            dex = DEX(data)
            for owner in dex.get_classes():
                classes[owner.get_name()] = owner
                for method in owner.get_methods():
                    sig = method.get_descriptor().replace(' ', '')
                    if owner.get_name() == bar_name and sig == '()Ljava/util/List;':
                        generic = signature(dex, owner, method)
                        if generic:
                            tab_list.append((method.get_name(), generic))
                    if owner.get_name() == activity_name and sig.endswith('ZZLjava/lang/String;ZZ)V'):
                        text = body(method)
                        enum = re.match(r'\((L[^;]+;)', sig).group(1)
                        reads = sorted(set(re.findall(r'iget-object[^\n]*' + re.escape(activity_name) + r'->(\w+) ' + re.escape(enum), text)))
                        writes = sorted(set(re.findall(r'iput-object[^\n]*' + re.escape(activity_name) + r'->(\w+) ' + re.escape(enum), text)))
                        navigation.append((method.get_name(), enum, sorted(set(reads) & set(writes))))
    assert frame_name in classes, 'frame class missing'
    assert len(tab_list) == 1, ('ambiguous tab list', tab_list)
    item = re.search(r'Ljava/util/List<\+?(L[^;]+;)>;', tab_list[0][1]).group(1)
    needed = {item} - classes.keys()
    if needed:
        with zipfile.ZipFile(args.apk) as archive:
            for entry in archive.namelist():
                if not re.fullmatch(r'classes\d*\.dex', entry):
                    continue
                data = archive.read(entry)
                if not any(n.encode() in data for n in needed):
                    continue
                for owner in DEX(data).get_classes():
                    if owner.get_name() in needed:
                        classes[owner.get_name()] = owner
    assert len(navigation) == 1 and len(navigation[0][2]) == 1, ('ambiguous navigation/current field', navigation)
    item_methods = [(m.get_name(), m.get_descriptor().replace(' ', '')) for m in classes[item].get_methods()]
    enum_getters = [n for n, s in item_methods if s == '()' + navigation[0][1]]
    assert len(enum_getters) == 1
    result = dict(apk=str(args.apk), sha256=hashlib.sha256(args.apk.read_bytes()).hexdigest(),
                  frame=frame_name, bar=bar_name, tabList=tab_list[0], item=item,
                  tabTypeGetter=enum_getters[0], navigation=navigation[0], 
                  verdict='APK_EVIDENCE_PASS',
                  limit='原包只读指令与泛型证据，不等同于真机DexKit查询或功能验收')
    args.report.write_text(json.dumps(result, ensure_ascii=False, indent=2))
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
