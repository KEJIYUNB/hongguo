import argparse
from collections import defaultdict
import hashlib
import json
from pathlib import Path
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[1]
VIDEO = 'Lcom/dragon/read/component/shortvideo/'
HOLDER = VIDEO + 'impl/v2/view/holder/'
ENGINE = 'Lcom/ss/ttvideoengine/TTVideoEngine;'
RESOLUTION = 'Lcom/ss/ttvideoengine/Resolution;'
PROFILES = [
    {
        'versionCode': 63599,
        'path': str(ROOT / 'analysis-apks/com.phoenix.read-6.3.5.99.apk'),
        'sha256': '316b9ba04b4cb590af3540ac6e2e176f4b5dd7586fbafb3bdb31aaec7b95f050',
        'holder': HOLDER + 'i;',
        'base': HOLDER + 'c;',
        'state': VIDEO + 'impl/v2/core/g;',
        'speed': VIDEO + 'impl/shortserieslayer/speed/VideoSpeedLayout;',
        'quality': VIDEO + 'impl/definition/k$a;',
        'progress': VIDEO + 'impl/view/SSSeekBarFixed;',
        'composite': VIDEO + 'impl/shortserieslayer/progressbarlayer/i;',
        'player': VIDEO + 'impl/v2/core/m;',
        'preference': VIDEO + 'impl/definition/h$a;',
        'adEnd': 'Lcom/dragon/read/pages/video/layers/advideoendlayer/a;',
        'infoPanel': VIDEO + 'impl/shortserieslayer/infolayer/b;',
        'fragment': VIDEO + 'impl/v2/ShortSeriesSingleFragment;',
        'clearService': VIDEO + 'impl/v2/core/i;',
    },
    {
        'versionCode': 74964,
        'path': str(ROOT / 'analysis-inputs/com.phoenix.read_7.4.9.64_74964_409bebaab0f1a23668f163f7223c10ef340b93808ccf7b6370b9f2d4f3b73626.apk'),
        'sha256': '409bebaab0f1a23668f163f7223c10ef340b93808ccf7b6370b9f2d4f3b73626',
        'holder': HOLDER + 'SingleVideoHolder;',
        'base': 'Loe5/b0;',
        'state': 'Lae5/f;',
        'speed': 'Lcom/dragon/read/component/seriessdk/ui/titlebar/VideoSpeedLayout;',
        'progress': 'Lcom/dragon/read/component/seriessdk/ui/progressbarlayer/SSSeekBarFixed;',
    },
    {
        'versionCode': 75164,
        'path': str(ROOT / 'analysis-inputs/com.phoenix.read_7.5.1.17_75164_4ff72f272044729bdbeb87071f362927d41b58850ad641007da852ef063c43f3.apk'),
        'sha256': '4ff72f272044729bdbeb87071f362927d41b58850ad641007da852ef063c43f3',
        'holder': HOLDER + 'SingleVideoHolder;',
        'base': HOLDER + 'CommonShortVideoHolder;',
        'state': 'Lnf5/g;',
        'speed': 'Lcom/dragon/read/component/seriessdk/ui/titlebar/VideoSpeedLayout;',
        'quality': 'Ly35/r$a;',
        'progress': 'Lcom/dragon/read/component/seriessdk/ui/progressbarlayer/SSSeekBarFixed;',
    },
]


def main():
    parser = argparse.ArgumentParser(description='只读核验原包的混淆 UI 契约，不安装应用，不模拟 DexKit 运行时命中')
    parser.add_argument('--dexlib-jar', type=Path, required=True)
    parser.add_argument('--report', type=Path, required=True)
    args = parser.parse_args()
    results = []
    with tempfile.TemporaryDirectory(prefix='hongguo-adaptive-apks-') as temp:
        work = Path(temp)
        subprocess.run(['javac', '-cp', str(args.dexlib_jar), '-d', str(work),
                        str(ROOT / 'tools/apk_evidence/HostContractInventory.java')], check=True)
        for profile in PROFILES:
            path = Path(profile['path'])
            with path.open('rb') as stream:
                digest = hashlib.file_digest(stream, 'sha256').hexdigest()
            if digest != profile['sha256']:
                raise ValueError(f'原包哈希不匹配: {path}')
            owners = {v for v in profile.values() if isinstance(v, str) and v.startswith('L') and v.endswith(';')}
            if profile['versionCode'] == 63599:
                owners.update({HOLDER + 'f;', VIDEO + 'impl/shortserieslayer/progressbarlayer/SeriesProhibitVerticalScrollSeekBar;'})
            table = work / 'inventory.tsv'
            subprocess.run(['java', '-Xmx1100m', '-cp', str(args.dexlib_jar) + ':' + str(work),
                            'HostContractInventory', str(path), str(table), *sorted(owners)], check=True)
            methods = defaultdict(list)
            fields = defaultdict(list)
            parents = {}
            for line in table.open():
                row = line.rstrip('\n').split('\t')
                if row[0] == 'C':
                    parents[row[1]] = row[2]
                elif row[0] == 'M':
                    methods[row[1]].append(row)
                elif row[0] == 'F':
                    fields[row[1]].append(row)
            checks = []

            def require(value, name):
                if not value:
                    raise AssertionError(f'{profile["versionCode"]}: {name}')
                checks.append(name)

            require(parents.get(profile['holder']) == profile['base'], 'holder direct superclass agrees')
            chain = []
            current = profile['holder']
            while current in parents:
                chain.append(current)
                current = parents[current]
            require('Lcom/dragon/read/recyler/AbsRecyclerViewHolder;' in chain, 'holder belongs to actual recycler hierarchy')
            require(any(r[2] == '<init>' and 'SingleVideoHolder' in r[6].split(' | ')
                        for r in methods[profile['holder']]), 'constructor retains semantic holder string')
            state_sig = '(' + profile['state'] + 'I)V'
            state = [r for r in methods[profile['holder']] if r[3] == state_sig and not int(r[4]) & (8 | 1024 | 4096)]
            require(len(state) == 1, 'one concrete playback state override')
            require(any(r[2:4] == state[0][2:4] for r in methods[profile['base']]), 'state override matches superclass')
            for result in (ENGINE, RESOLUTION, '[' + RESOLUTION):
                require(any(r[3] == '()' + result and not int(r[4]) & 8 for r in methods[profile['state']]),
                        'playback interface exposes ' + result)
            speed = [r for r in methods[profile['speed']] if r[3] == '(F)V' and
                     '->getSpeedTextView()' in r[7] and not int(r[4]) & (8 | 1024)]
            require(len(speed) == 1, 'one float speed label writer linked to text getter')
            require(any(r[2] == 'getSpeedTextView' and r[3].startswith('()L') for r in methods[profile['speed']]),
                    'speed label getter exists')
            require(profile['progress'] in parents, 'video progress class exists')
            if 'quality' in profile:
                quality = methods[profile['quality']]
                finish = [r for r in quality if r[3] == '(Ljava/lang/String;Ljava/lang/String;II)V' and
                          'showDefinitionFinishToast' in r[6].split(' | ') and not int(r[4]) & 1024]
                require(len(finish) == 1, 'one semantic quality finish method')
                create = [r for r in quality if r[3] == '(I)V' and not int(r[4]) & (1024 | 4096) and
                          int(r[4]) & 8 == int(finish[0][4]) & 8]
                require(len(create) == 1, 'quality creation and finish invocation modes agree')
                require(profile['quality'] + '->' + create[0][2] + '(I)V' in finish[0][7],
                        'quality finish actually invokes selected creation method')
            if 'composite' in profile:
                composite = methods[profile['composite']]
                for getter in ('getSeekBar', 'getThumbView', 'getLottieView'):
                    require(any(r[2] == getter and r[3].startswith('()L') for r in composite), getter + ' exists')
                require(any(r[3] == 'Lcom/dragon/read/component/shortvideo/impl/shortserieslayer/progressbarlayer/i;'
                            for owner in chain for r in fields[owner]), 'holder hierarchy owns composite progress field')
                require(parents.get(VIDEO + 'impl/shortserieslayer/progressbarlayer/SeriesProhibitVerticalScrollSeekBar;') == profile['progress'],
                        'composite seekbar inherits video progress class')
            if 'player' in profile:
                player = methods[profile['player']]
                speed_entries = [r for r in player if r[3] == '(I)V' and 'setPlaySpeed speed=' in r[6]]
                require(len(speed_entries) == 1, 'native percent setter uniquely identified by speed log')
                require(any(r[3] == '(ILcom/ss/ttvideoengine/TTVideoEngine;)V' and
                            '->setPlaybackParams(' in r[7] and '1120403456' in r[8].split(',') for r in player),
                        'native percent helper configures actual engine PlaybackParams with percent division')
                models = [r for r in player if r[3] == '(Lcom/ss/ttvideoengine/model/VideoModel;)V' and
                          '->configResolution(' in r[7] and '->getSupportResolutions()' in r[7]]
                require(len(models) == 1, 'one native preplay model entry chooses supported resolution')
                selectors = [r for r in methods[profile['preference']] if r[3] == '([' + RESOLUTION + 'Ljava/lang/String;)' + RESOLUTION and
                             profile['preference'] + '->c(Ljava/lang/String;)' + RESOLUTION in r[7] and
                             profile['preference'] + '->' + r[2] + r[3] in models[0][7]]
                require(len(selectors) == 1 and profile['preference'] + '->' + selectors[0][2] + selectors[0][3] in models[0][7],
                        'native model entry directly invokes legacy resolution selector')
                preferences = [r for r in methods[profile['preference']] if r[2] == 'c' and
                               r[3] == '(Ljava/lang/String;)' + RESOLUTION and 'definition_cache' in r[6] and not int(r[4]) & 8]
                require(len(preferences) == 1, 'actual preference is an instance read, not definition string decoder')
                ads = [r for r in methods[profile['adEnd']] if r[3] == '()V' and 'show ad video end view' in r[6]]
                require(len(ads) == 1, 'renamed end-ad display identified by native show log')
                require(any(r[2] == 'handleVideoEvent' and profile['adEnd'] + '->' + ads[0][2] + '()V' in r[7] for r in methods[profile['adEnd']]), 'completion event calls actual ad display')
            if 'infoPanel' in profile:
                require(any(r[2] == '<init>' and r[3] == '(Landroid/content/Context;I)V' and 'ShortSeriesInfoPanel' in r[6]
                            for r in methods[profile['infoPanel']]), 'current native information panel constructor has semantic identity')
                require(any(r[3] == profile['infoPanel'] for r in fields[profile['base']]),
                        'current holder directly owns native information panel')
                dialogs = [r for r in methods[profile['fragment']] if r[3] == '(Landroid/content/Context;Lcom/dragon/read/component/shortvideo/api/model/CommentLaunchArgs;)Landroid/app/Dialog;']
                require(len(dialogs) == 1 and 'api/docker/b;->a(Landroid/content/Context;' in dialogs[0][7],
                        'current comment path actually returns native Dialog through native provider')
                labels = [r for r in methods[profile['base']] if r[3] == '()V' and '全屏观看' in r[6]]
                require(len(labels) == 1 and '->setText(' in labels[0][7] and '->t:Landroid/widget/TextView;' in labels[0][5],
                        'current fullscreen action is the holder-owned TextView, not newer independent button class')
                require(any(r[3] == profile['clearService'] for r in fields[profile['base']]),
                        'current holder owns native immersive service')
                clears = [r for r in methods[profile['clearService']] if r[3] in ('(Z)V','(ZZ)V') and not int(r[4]) & (8 | 1024 | 4096)]
                require(len(clears) == 1 and clears[0][3] == '(ZZ)V' and 'immersiveSeriesModeListeners' in clears[0][6] and
                        '->f(Z)V' in clears[0][7], 'current two-flag clear service dispatches state to native holder listeners')
            results.append({'versionCode': profile['versionCode'], 'sha256': digest, 'checks': checks,
                            'holder': profile['holder'], 'stateMethod': state[0][2], 'speedMethod': speed[0][2]})
            print(f'PASS {profile["versionCode"]}: {len(checks)} APK contracts; state={state[0][2]}, speed={speed[0][2]}')
    args.report.write_text(json.dumps({'scope': '原包静态契约，不等于 DexKit 实机命中或功能验收', 'results': results}, ensure_ascii=False, indent=2) + '\n')


if __name__ == '__main__':
    main()
