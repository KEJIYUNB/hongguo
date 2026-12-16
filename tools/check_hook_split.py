import argparse
import os
from pathlib import Path
import re
import subprocess
import sys


def main():
    parser = argparse.ArgumentParser(description='检查 Hooks 拆分后的模块入口和本地播放、界面回归，不安装 APK')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    args = parser.parse_args()
    cache = args.gradle_cache.resolve(strict=True)
    tools = Path(__file__).resolve().parent
    root = tools.parent
    hooks = root / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    core = (hooks / 'Hooks.kt').read_text(encoding='utf-8')
    for name in ('installBusinessHooks', 'installDemoHooks', 'showUpdateDialogIfAvailable'):
        if len(re.findall(r'^    fun ' + name + r'\(', core, re.M)) != 1:
            raise SystemExit(f'Hooks.kt: public entry changed: {name}')
    if re.search(r'^internal fun Hooks\.install', core, re.M):
        raise SystemExit('Place new installers in hooks/install, not Hooks.kt')
    for folder in ('logic', 'install'):
        parts = sorted((hooks / folder).glob('*.kt'))
        if not parts:
            raise SystemExit(f'Missing sources: {folder}')
        for part in parts:
            if not part.read_text(encoding='utf-8').startswith('package xyz.kejiyu.hongguo.hooks\n'):
                raise SystemExit(f'Unexpected Kotlin package: {part.name}')
    suites = ('ui_refresh', 'quality', 'startup_update', 'home_channel', 'bottom_tab',
              'auto_fullscreen', 'mine_cards', 'mine_sidebar', 'panel_ui', 'query')
    commands = [['verify_query_coverage.py']]
    commands.extend([f'run_{name}_regression.py', '--gradle-cache', str(cache)] for name in suites)
    commands.append(['run_quality_regression.py', '--gradle-cache', str(cache), '--minified'])
    env = os.environ.copy()
    env.pop('PYTHONOPTIMIZE', None)
    for filename, *flags in commands:
        print('RUN', filename, *flags, flush=True)
        subprocess.run([sys.executable, '-B', str(tools / filename), *flags], cwd=root, check=True, env=env)
        print('OK', filename, *flags, flush=True)
    print(f'PASS {len(commands)} local checks; no host or device verification')


if __name__ == '__main__':
    main()
