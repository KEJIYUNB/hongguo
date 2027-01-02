from hook_sources import read_hooks
import argparse
import json
from pathlib import Path
import re
import sys


def section(text, start, end):
    return text.split(start, 1)[1].split(end, 1)[0]


def verify(root):
    code = root / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    targets = (code / 'DexTargets.kt').read_text(encoding='utf-8')
    cache = (code / 'DexCacheStore.kt').read_text(encoding='utf-8')
    hooks = read_hooks(code)
    coverage = (code / 'DexQueryCoverage.kt').read_text(encoding='utf-8')
    resolver = (code / 'DexAutoResolver.kt').read_text(encoding='utf-8')
    structural = (code / 'DexStructuralResolver.kt').read_text(encoding='utf-8')
    model = section(targets, 'internal data class TargetOverride(', '\n)')
    declarations = dict(re.findall(r'val (\w+): ([^\n]+?) = ', model))
    declarations.pop('missed')
    expected = set(declarations)
    target_fields = re.findall(r'"(\w+)"', section(targets, 'internal val TARGET_FIELDS', 'internal val TARGET_LIST_FIELDS'))
    list_fields = set(re.findall(r'"(\w+)"', section(targets, 'internal val TARGET_LIST_FIELDS', 'internal val KEY_TO_FIELD')))
    mapped = set(re.findall(r'to "(\w+)"', section(targets, 'internal val KEY_TO_FIELD', '@OptIn')))
    merged = section(targets, 'internal fun TargetOverride.merge', 'internal val TARGET_FIELDS')
    applied = section(hooks, 'internal fun applyOverride(', 'fun namesFor(')
    unused = set(re.findall(r'"(\w+)"', coverage.split('internal val UNUSED_TARGET_FIELDS = ', 1)[1].split('\n', 1)[0]))
    errors = []
    validation = (code / 'DexTargetValidation.kt').read_text(encoding='utf-8')
    contract_keys = ['speedControllerScopeMethod', 'speedControllerCommitMethod', 'feedTabLayoutMethod']
    for field in contract_keys:
        if f'DexMethodContracts.matches("{field}",' not in targets:
            errors.append('查询未使用统一签名契约: ' + field)
        if f'DexMethodContracts.matches("{field}",' not in hooks:
            errors.append('Hook 消费未使用统一签名契约: ' + field)
        if f'contract("{field}",' not in validation:
            errors.append('结构校验未使用统一签名契约: ' + field)
    if 'DexMethodContracts.matches(key, it)' not in validation:
        errors.append('结构校验未执行统一签名契约')
    if set(target_fields) != expected or len(target_fields) != len(expected):
        errors.append('TARGET_FIELDS 与 TargetOverride 不一致或存在重复')
    if list_fields != {key for key, value in declarations.items() if value.startswith('List')}:
        errors.append('TARGET_LIST_FIELDS 与列表字段不一致')
    if not expected.issubset(mapped):
        errors.append('诊断映射缺项: ' + ','.join(sorted(expected - mapped)))
    if not unused.issubset(expected):
        errors.append('保留字段未在目标模型内')
    checks = {}
    for field, datatype in declarations.items():
        reader = 'l' if datatype.startswith('List') else 's'
        writer = 'putList' if datatype.startswith('List') else 'put'
        slots = {
            'merge': bool(re.search(r'\b' + field + r' = base\.' + field, merged)),
            'load': bool(re.search(r'\b' + field + r' = ' + reader + r'\("' + field + r'"\)', cache)),
            'save': writer + '("' + field + '", o.' + field + ')' in cache,
            'apply': bool(re.search(r'\b' + field + r' = ', applied)),
            'coverage': '"' + field + '" to ' + field in coverage,
            'reserved': field in unused,
        }
        checks[field] = slots
        for name in ['merge', 'load', 'save', 'apply', 'coverage']:
            if not slots[name]:
                errors.append(field + ':' + name + ' 缺失')
    stages = len(re.findall(r'^        step\(', targets, re.MULTILINE))
    planned = int(re.search(r'const val PROBE_SLOTS = (\d+)', targets).group(1))
    if stages != planned:
        errors.append(f'进度阶段数不一致: 实际 {stages}, 声明 {planned}')
    if 'DexNative.ensure(context, context.applicationInfo)' in targets:
        errors.append('DexNative 错将宿主信息当作模块信息')
    if 'DexNative.ensure(context, moduleInfo)' not in targets:
        errors.append('DexNative 未使用模块 APK 回退')
    if re.search(r'getMethodsOrEmpty\("structural:', structural):
        errors.append('结构查询键缺少版本及 owner 隔离')
    if 'DexSourceIdentity.key(context.applicationInfo)' not in cache:
        errors.append('缓存未绑定 APK 来源指纹')
    if 'DexTargetValidation.problems(cached, classLoader)' not in resolver:
        errors.append('缓存加载未校验已解析的可选入口')
    if 'probes.probe().normalized()' not in targets:
        errors.append('缺失状态未按实际字段值归一化')
    if 'hidePauseAd" &&' in targets:
        errors.append('暂停广告错误定位到隐藏入口')
    if 'step("定位全屏观看按钮") { probeFullscreenWatch() }' not in targets:
        errors.append('全屏观看按钮未进入自动查询阶段')
    if 'fullscreenWatchClass' not in cache or 'fullscreenWatchClass' not in validation:
        errors.append('全屏观看按钮查询结果未持久化或校验')
    if 'fullscreenWatchRequired' not in resolver:
        errors.append('国际版全屏观看目标查询未命中时仍会误写入完成缓存')
    if 'step("定位评论活动栏") { probeCommentPromotion() }' not in targets:
        errors.append('评论活动栏未进入自动查询阶段')
    if 'commentPromotionRequired(cached)' not in resolver or 'commentPromotionRequired(result.override)' not in resolver:
        errors.append('评论活动栏未命中时仍会误用或保存完成缓存')
    if 'paramTypes(kotlin.Pair::class.java)' in targets:
        errors.append('宿主 Pair 查询仍使用会被模块 R8 改名的类型字面量')
    schema = (code / 'DownloadLimitSchema.kt').read_text(encoding='utf-8')
    if 'ProfileInspector.fields(type)' in schema or 'type.declaredFields' not in schema:
        errors.append('下载字段映射仍可能包含 ART Object 的 monitor 字段')
    if 'QueryCandidateContracts.qualityTextField' not in targets or 'showDefinitionFinishToast' not in targets:
        errors.append('画质提示候选缺少语义和自有 TextView 双重校验')
    if 'QueryCandidateContracts.directGetter' not in targets or 'callsAdapterConstructor' not in targets:
        errors.append('选集分页入口未区分读取入口、包装入口和新建工厂')
    if 'coverageReport(pkg, versionCode)' not in resolver or 'hostSummary(' not in resolver:
        errors.append('结果统计未区分真实未命中与已核验原生路径')
    if 'isFullscreenWatchControl(v)' in section(hooks, 'internal fun quickMatch(', 'internal fun isOverseaEpisodeStrip('):
        errors.append('全屏观看按钮仍依赖基础控件匹配')
    for field in ['progressBar', 'toolbarShowMethod', 'oledApplyMethod', 'downloadLimitFields', 'qualityHelperClass',
                  'qualityToastField', 'qualitySpinnerField', 'qualityTextField', 'playTipTextField', 'playTipShowMethod', 'playTipHideMethod', 'shortCleanManagerMethod', 'autoplayPlayer', 'rightBindingMethods', 'fullscreenWatchClass', 'commentPromotionStateClass', 'commentPromotionTextFields']:
        if 'gNames.' + field not in hooks:
            errors.append('已查询但未消费: ' + field)
    new_fields = ['glassFrameClass', 'glassBarClass', 'glassTabListMethod', 'glassItemClass',
                  'glassTypeMethod', 'glassTextMethod', 'glassActivityClass', 'glassSelectedField',
                  'glassNavigateMethod']
    glass = (code / 'LiquidGlassBar.kt').read_text(encoding='utf-8')
    editor = (code / 'PlayerLayoutEditor.kt').read_text(encoding='utf-8')
    for key in new_fields:
        if key not in expected or ('record("' + key + '"' not in targets and 'hit("' + key + '"' not in targets):
            errors.append('新功能没有真实探测结果: ' + key)
        consumer = glass
        if key not in consumer:
            errors.append('新功能查询未消费: ' + key)
    if 'newFeatureQuerySchema' not in cache:
        errors.append('旧适配表未按新增功能schema失效')
    if 'Hooks.rightKindForView(view)' not in editor or 'Hooks.gNames.progressBarAlt' not in editor:
        errors.append('编辑器未复用查询后的互动及进度条识别')
    return {
        'passed': not errors,
        'targetFields': len(expected),
        'activeFields': len(expected - unused),
        'reservedFields': sorted(unused),
        'probeStages': stages,
        'fields': checks,
        'errors': errors,
        'scope': '检查工程字段管线、关键消费和缓存隔离；不证明宿主运行时命中或界面资源自动适配',
    }


def main():
    parser = argparse.ArgumentParser(description='只读检查红果自动查询管线完整性，不读取签名密码、不安装 APK')
    parser.add_argument('--root', type=Path, default=Path(__file__).resolve().parents[1])
    parser.add_argument('--report', type=Path)
    args = parser.parse_args()
    result = verify(args.root)
    if args.report:
        args.report.write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    for error in result['errors']:
        print('FAIL:', error)
    print(f"{'PASS' if result['passed'] else 'FAIL'}: {result['targetFields']} 个槽位，{result['activeFields']} 个有效查询槽位，{result['probeStages']} 个阶段")
    print(result['scope'])
    return 0 if result['passed'] else 1


if __name__ == '__main__':
    sys.exit(main())
