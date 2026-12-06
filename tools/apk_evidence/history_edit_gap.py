import hashlib
import json
from pathlib import Path
import zipfile

from androguard.core.axml import AXMLPrinter
from androguard.core.dex import DEX
from loguru import logger

logger.remove()
ROOT = Path(__file__).resolve().parents[2]
FRAGMENT = 'Lcom/dragon/read/component/biz/impl/bookshelf/minetab/BookshelfHistoryMineTabKMPFragment;'
PANEL = 'Lcom/dragon/read/component/biz/impl/mine/widget/HongguoMineMainLayout;'
COMPOSE = 'Lcom/dragon/read/compose/TreeLifecycleComposeContainer;'
EMITTER = FRAGMENT[:-1] + '$observeEditState$1$a;'


def code(method):
    return [instruction.get_name() + ' ' + instruction.get_output() for instruction in method.get_instructions()]


def verify(target):
    source = Path(target['sourcePath'])
    assert hashlib.sha256(source.read_bytes()).hexdigest() == target['sourceSha256']
    with zipfile.ZipFile(source) as archive:
        dex = DEX(archive.read('classes17.dex'))
        types = {owner.get_name(): owner for owner in dex.get_classes()}
        fragment = types[FRAGMENT]
        owners = [field for field in types[EMITTER].get_fields()
                  if field.get_descriptor() == FRAGMENT and not field.get_access_flags() & 8]
        assert len(owners) == 1
        methods = [method for method in types[EMITTER].get_methods() if method.get_name() == 'emit'
                   and method.get_descriptor().replace(' ', '') == '(Ljava/lang/Object;Lkotlin/coroutines/Continuation;)Ljava/lang/Object;']
        assert len(methods) == 1
        emit = code(methods[0])
        assert any('const v5, 2131822604' in line for line in emit)
        assert any('const/16 v6, 80' in line for line in emit)
        assert any(FRAGMENT + '->f ' + COMPOSE in line for line in emit)
        assert any('->addView(Landroid/view/View; I)V' in line for line in emit)
        assert any('->si(Landroid/view/View; J)V' in line for line in emit)
        assert any('->ui(' + COMPOSE in line for line in emit)
        container = next(method for method in fragment.get_methods() if method.get_name() == 'ti')
        assert any('FrameLayout$LayoutParams;-><init>(I I I)V' in line for line in code(container))
        bottom_fields = [field.get_name() for field in fragment.get_fields() if field.get_descriptor() == COMPOSE]
        assert len(bottom_fields) == 2
        content = next(method for method in fragment.get_methods() if method.get_name() == 'onCreateContent')
        assert any('ViewGroup$LayoutParams;-><init>(I I)V' in line for line in code(content))
        for name in ('onDestroyView', 'onInvisible'):
            assert any(method.get_name() == name and method.get_descriptor() == '()V' for method in fragment.get_methods())
        mine = DEX(archive.read('classes18.dex'))
        mine_types = {owner.get_name(): owner for owner in mine.get_classes()}
        movement = {}
        for owner, entry in [('Lcom/dragon/read/component/biz/impl/mine/HongguoMineFragmentV2;', 'Ui'),
                             ('Lcom/dragon/read/component/biz/impl/mine/KmpHongguoMineFragment;', 'si')]:
            method = next(method for method in mine_types[owner].get_methods() if method.get_name() == entry)
            lines = code(method)
            assert any('getStatusHeight' in line for line in lines)
            assert any('Landroid/widget/FrameLayout;->setY(F)V' in line for line in lines)
            assert any('ValueAnimator;->setDuration(J)' in line for line in lines)
            assert not any(PANEL + '->setLayoutParams' in line or PANEL + '->setMinimumHeight' in line for line in lines)
            movement[owner] = entry
        xml = AXMLPrinter(archive.read('res/as/baj.xml')).get_xml().decode()
        assert 'android:layout_marginBottom="50.000000dip"' in xml
        xml_panel = AXMLPrinter(archive.read('res/as/ban.xml')).get_xml().decode()
        assert 'android:layout_height="-1"' in xml_panel and 'android:layout_weight="1.000000"' in xml_panel
    return {'edition': target['edition'], 'version': target['versionName'], 'sha256': target['sourceSha256'],
            'emitter': EMITTER, 'ownerField': owners[0].get_name(), 'composeSlots': bottom_fields,
            'deleteHostId': '0x7f11080c/apk', 'bottomGravity': 80, 'motion': movement,
            'scope': 'Native control-flow and layout-contract evidence; not a live screenshot or device acceptance test'}


if __name__ == '__main__':
    target = next(target for target in json.loads((ROOT / 'analysis-targets.json').read_text())['targets'] if target['edition'] == 'cn')
    print(json.dumps(verify(target), ensure_ascii=False, indent=2))
