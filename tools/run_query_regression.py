import argparse
from pathlib import Path
import shutil
import subprocess
import tempfile


def main():
    parser = argparse.ArgumentParser(description='在 JVM 模拟环境检查查询覆盖、缓存读写、字段映射，不启动或安装红果')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    parser.add_argument('--java', default=shutil.which('java') or 'java')
    parser.add_argument('--root', type=Path, default=Path(__file__).resolve().parents[1])
    args = parser.parse_args()
    cache = args.gradle_cache / 'caches/modules-2/files-2.1'
    if not cache.is_dir():
        parser.error('请指定已完成构建的 GRADLE_USER_HOME')

    def jar(group, artifact, version):
        files = list((cache / group / artifact / version).rglob('*.jar'))
        if len(files) != 1:
            parser.error(f'缺少或存在多个编译依赖: {group}:{artifact}:{version}')
        return str(files[0])

    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.1.0')
    classpath = ':'.join([
        jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.1.0'),
        stdlib,
        jar('org.jetbrains.kotlin', 'kotlin-script-runtime', '2.1.0'),
        jar('org.jetbrains.kotlin', 'kotlin-daemon-embeddable', '2.1.0'),
        jar('org.jetbrains.intellij.deps', 'trove4j', '1.0.20200330'),
        jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.6.4'),
        jar('org.jetbrains', 'annotations', '13.0'),
    ])
    source = args.root / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    fixtures = Path(__file__).resolve().parent / 'autoquery_audit_tests'
    hook_source = (source / 'install/ServiceHooks.kt').read_text(encoding='utf-8')
    vip_hooks = hook_source.split('internal fun Hooks.installAdVipHooks(', 1)[1]
    if 'gMasterOn && gVipOn' in vip_hooks or vip_hooks.count('NativeAccountBridgeProtection.overridesAllowed(gMasterOn, gVipOn)') != 16:
        parser.error('会员状态覆盖入口未全部使用账号桥接原生隔离')
    if vip_hooks.index('NativeAccountBridgeProtection.install(module, classLoader)') > vip_hooks.index('"vipIsVip"'):
        parser.error('账号桥接保护未在会员状态覆盖前安装')
    print('PASS all 16 membership override branches honor native account bridge scope', flush=True)
    declarations = (source / 'DexTargets.kt').read_text(encoding='utf-8')
    begin = declarations.index('internal data class TargetOverride(')
    end = declarations.index('@OptIn(DexKitExperimentalApi::class)', begin)
    with tempfile.TemporaryDirectory(prefix='hongguo-query-regression-') as temp:
        work = Path(temp)
        target = work / 'Targets.kt'
        target.write_text('package xyz.kejiyu.hongguo.hooks\n\n' + declarations[begin:end], encoding='utf-8')
        sources = [str(target)] + [str(path) for path in sorted(fixtures.glob('*.kt')) if path.name not in {"ProfileInspector.kt", "TargetNames.kt"}]
        sources += [str(source / name) for name in ['NewFeatureContracts.kt', 'ProfileInspector.kt', 'TargetNames.kt', 'NativeSpeedPolicy.kt', 'AdaptiveUiContracts.kt', 'CnHost.kt', 'DexQueryCoverage.kt', 'DexScanProgress.kt', 'DownloadLimitSchema.kt', 'DexCacheStore.kt', 'DexTargetValidation.kt', 'DexMethodContracts.kt', 'FullscreenStatusPolicy.kt', 'PullRefreshPolicy.kt', 'PugcFilterPolicy.kt', 'PugcHostContract.kt', 'PlaybackRecoveryState.kt', 'RightBindingRecovery.kt', 'CommentTargetPolicy.kt', 'PlaybackReflectionCache.kt', 'PauseRestorePolicy.kt', 'SpeedUiRecovery.kt', 'NativeContentLoadScope.kt', 'NavigationBarPolicy.kt', 'FeedContentFilterPolicy.kt', 'FeedTagPolicy.kt', 'FeedTagRegistry.kt', 'FeedVideoTypePolicy.kt', 'HomeChannelPolicy.kt', 'CommentPromotionContract.kt', 'CommentPromotionHooks.kt', 'QueryCandidateContracts.kt', 'DexCoverageReport.kt', 'NativeAccountBridgeProtection.kt']]
        subprocess.run([
            args.java, '-cp', classpath, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
            '-no-stdlib', '-no-reflect', '-classpath', stdlib, '-d', str(work / 'classes'),
        ] + sources, check=True)
        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.AdaptiveUiContractTestKt',
        ], check=True)
        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.NativeSpeedPolicyTestKt',
        ], check=True)
        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.CurrentHostPolicyTestKt',
        ], check=True)
        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.TestKt',
        ], check=True)
        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.FullscreenStatusTestKt',
        ], check=True)
        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.PullRefreshTestKt',
        ], check=True)

        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.PugcFilterTestKt',
        ], check=True)

        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.PugcHostContractTestKt',
        ], check=True)

        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.RightBindingRecoveryTestKt',
        ], check=True)

        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.CommentTargetPolicyTestKt',
        ], check=True)

        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.PlaybackReflectionCacheTestKt',
        ], check=True)

        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.PauseRestorePolicyTestKt',
        ], check=True)

        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.SpeedUiRecoveryTestKt',
        ], check=True)

        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.NativeContentLoadScopeTestKt',
        ], check=True)

        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.NavigationBarPolicyTestKt',
        ], check=True)

        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.FeedContentFilterTestKt',
        ], check=True)

        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.NativeAccountBridgeProtectionTestKt',
        ], check=True)

        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.QueryMissRegressionTestKt',
        ], check=True)

        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.CommentPromotionTestKt',
        ], check=True)

        subprocess.run([
            args.java, '-cp', str(work / 'classes') + ':' + stdlib, 'xyz.kejiyu.hongguo.hooks.HomeChannelPolicyTestKt',
        ], check=True)


if __name__ == '__main__':
    main()
