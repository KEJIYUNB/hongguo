import hashlib
import json
from pathlib import Path
import re
import struct
import zipfile

from androguard.core.dex import DEX
from loguru import logger

logger.remove()
ROOT = Path(__file__).resolve().parents[2]
ADAPTER = 'Lcom/dragon/read/component/shortvideo/impl/v2/view/adapter/a;'
DATA = 'Lcom/dragon/read/component/shortvideo/data/saas/video/SaasVideoData;'


def code(method):
    return [instruction.get_name() + ' ' + instruction.get_output() for instruction in method.get_instructions()]


def defines(raw, descriptor):
    strings_offset = struct.unpack_from('<I', raw, 60)[0]
    types_offset = struct.unpack_from('<I', raw, 68)[0]
    class_count, classes_offset = struct.unpack_from('<II', raw, 96)
    for index in range(class_count):
        type_index = struct.unpack_from('<I', raw, classes_offset + index * 32)[0]
        string_index = struct.unpack_from('<I', raw, types_offset + type_index * 4)[0]
        offset = struct.unpack_from('<I', raw, strings_offset + string_index * 4)[0]
        while raw[offset] & 128:
            offset += 1
        offset += 1
        if raw[offset:raw.index(0, offset)].decode('utf-8', 'replace') == descriptor:
            return True
    return False


def verify(target):
    source = Path(target['sourcePath'])
    assert hashlib.sha256(source.read_bytes()).hexdigest() == target['sourceSha256']
    domestic = target['edition'] == 'cn'
    dex_entry = 'classes19.dex' if domestic else 'classes12.dex'
    entry_name = 'e1' if domestic else 'k1'
    gate_name = 'Lpc5/l2;' if domestic else 'Lf35/l2;'
    with zipfile.ZipFile(source) as archive:
        dex = DEX(archive.read(dex_entry))
        classes = {owner.get_name(): owner for owner in dex.get_classes()}
        methods = list(classes[ADAPTER].get_methods())
        candidates = [method for method in methods if method.get_name() == entry_name and
                      method.get_descriptor().replace(' ', '') == '(' + DATA + 'Ljava/lang/String;I)V']
        assert len(candidates) == 1
        entry = candidates[0]
        assert not entry.get_access_flags() & 8
        constructors = [method for method in methods if method.get_name() == '<init>']
        assert any('Landroidx/viewpager2/widget/ViewPager2;' in method.get_descriptor() for method in constructors)
        parent = classes[ADAPTER].get_superclassname()
        for _ in range(5):
            if parent == 'Landroidx/recyclerview/widget/RecyclerView$Adapter;':
                break
            parent_type = classes.get(parent)
            if parent_type is None:
                for code_entry in archive.namelist():
                    if not code_entry.endswith('.dex'):
                        continue
                    raw = archive.read(code_entry)
                    if defines(raw, parent):
                        parent_type = next(owner for owner in DEX(raw).get_classes() if owner.get_name() == parent)
                        break
            assert parent_type is not None, parent
            parent = parent_type.get_superclassname()
        assert parent == 'Landroidx/recyclerview/widget/RecyclerView$Adapter;'
        lines = code(entry)
        assert any('"transformToLand scrollState:"' in line for line in lines)
        assert any('"sensor_horizontal"' in line for line in lines)
        assert sum(line.startswith('return-void') for line in lines) >= 3
        gate_call = gate_name + '->h(' + DATA
        assert any(gate_call in line for line in lines)
        lock = [line for line in lines if line.startswith('invoke-virtual') and
                ADAPTER + '->' in line and '(Ljava/lang/String; Z)Z' in line]
        assert len(lock) == 1
        lock_name = re.search(r';->([^\(]+)\(', lock[0]).group(1)
        native_lock = next(method for method in methods if method.get_name() == lock_name and
                           method.get_descriptor().replace(' ', '') == '(Ljava/lang/String;Z)Z')
        lock_lines = code(native_lock)
        assert any('Ljava/util/Collection;->isEmpty()Z' in line for line in lock_lines)
        gate = classes[gate_name]
        eligibility = next(method for method in gate.get_methods() if method.get_name() == 'h')
        supported = next(method for method in gate.get_methods() if method.get_name() == 'i')
        eligibility_lines = code(eligibility)
        supported_lines = code(supported)
        assert any('not in idle' in line for line in eligibility_lines)
        assert any('has dialog window, not transform to land' in line for line in eligibility_lines)
        assert any('not start play' in line for line in eligibility_lines)
        assert any(DATA + '->vertical Z' in line for line in supported_lines)
        for body in [lines, lock_lines, eligibility_lines, supported_lines]:
            assert not any('accelerometer_rotation' in line or 'Landroid/provider/Settings$System;' in line for line in body)
        print('PASS', target['edition'], target['versionName'], target['sourceSha256'])
        print('ENTRY', dex_entry, ADAPTER + '->' + entry_name, 'same native sensor request path retained')
        print('COLD_OWNER', 'native controller extends RecyclerView.Adapter and binds ViewPager2; ancestor adapter lookup does not require first sensor invocation')
        print('NATIVE_GATES', gate_name, lock_name, 'video/scroll/dialog/play/interaction checks remain untouched')
        print('EARLY_RETURN', 'native entry returns void on rejected eligibility or interaction lock; return is not launch acknowledgement')
        launch_name = 'v5' if domestic else 's5'
        launch = next(method for method in methods if method.get_name() == launch_name and
                      method.get_descriptor().endswith(';)V'))
        launch_lines = code(launch)
        assert any('ShortSeriesLandActivity;' in line for line in launch_lines)
        assert any('Landroid/content/Context;->startActivity(Landroid/content/Intent;)V' in line for line in launch_lines)
        print('LAUNCH', launch_name, 'native holder transfer and startActivity intent path retained; retry acknowledgement uses scoped launch hook')
        print('ROTATION', 'entry, native lock and immediate eligibility methods do not directly read Settings.System rotation')
    production = (ROOT / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks/AutoFullscreen.kt').read_text()
    sensor = (ROOT / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks/AutoFullscreenSensor.kt').read_text()
    assert 'SensorManager.SENSOR_DELAY_UI, 0, handler' in sensor
    assert 'OrientationEventListener' not in production + sensor
    assert 'Sensor.TYPE_ACCELEROMETER' in sensor and 'elapsedRealtimeNanos()' in sensor
    assert 'if (received) return true' in sensor and '!restarted' in sensor
    assert all(token not in production + sensor for token in ['Settings.System', 'ContentObserver', 'ACCELEROMETER_ROTATION'])
    assert 'method.invoke(controller, data, AutoFullscreenContract.SENSOR_SOURCE, direction.orientation)' in production
    assert 'Hooks.isWindowedMode' not in production
    assert 'activity.isInMultiWindowMode' in production and 'activity.isInPictureInPictureMode' in production
    assert 'getMethod("getAdapter")' in production and 'androidx.recyclerview.widget.RecyclerView' in production
    print('MODULE', 'raw accelerometer, UI rate, zero batch latency and bounded first-sample re-registration; no global rotation-setting changes; original native entry preserved')


if __name__ == '__main__':
    for item in json.loads((ROOT / 'analysis-targets.json').read_text())['targets']:
        verify(item)
