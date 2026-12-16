#!/usr/bin/env python3
import argparse
import io
import json
import os
import sys
import zipfile

REMOVED = {
    "OfficialSignature": ("官方签名伪装已安装", "official_signature_identity"),
    "NetCodeAudit": ("接口审计已安装", "net_code_audit"),
    "RequestSanitizer": ("请求参数清洗已安装", "request_sanitizer"),
    "IllegalAccessBlocker": ("版本拦截已安装", "block_illegal_access", "illegal_access_as_success",
                             "屏蔽版本不安全提示", "把 ILLEGAL_ACCESS 当成功"),
}
REMOVED_LIBS = {"libmetaguard.so", "libmetaguard2.so", "libmgt3.so"}

CORE_BASELINE = ["业务Hook开始安装", "DEX启动：开始安装业务Hook"]

MODULE_ENTRY_PREFIX = "assets/npatch/modules/"
ORIGIN_ENTRY = "assets/npatch/origin.apk"
CN_OFFICIAL_BYTES = 160401833
INTL_OFFICIAL_BYTES = 285371572


def read_zip(data, name):
    with zipfile.ZipFile(io.BytesIO(data)) as zf:
        try:
            return zf.read(name)
        except KeyError:
            return None


def list_zip(data):
    with zipfile.ZipFile(io.BytesIO(data)) as zf:
        return [(i.filename, i.file_size) for i in zf.infolist()]


def analyse_module(module_bytes):
    entries = list_zip(module_bytes)
    dex_names = [n for n, _ in entries if n.startswith("classes") and n.endswith(".dex")]
    if not dex_names:
        return {"error": "模块内没有 classes*.dex"}

    dex = [read_zip(module_bytes, n) for n in dex_names]

    def contains(text):
        encoded = text.encode("utf-8")
        return any(encoded in blob for blob in dex)

    residual = [name for name, markers in REMOVED.items() if any(map(contains, markers))]
    residual.extend(n for n, _ in entries if n.rsplit("/", 1)[-1] in REMOVED_LIBS)
    missing = [marker for marker in CORE_BASELINE if not contains(marker)]
    return {
        "entries": len(entries),
        "dex": dex_names,
        "dex_bytes": sum(map(len, dex)),
        "core_ok": not missing,
        "missing": missing,
        "residual": residual,
        "pass": not missing and not residual,
    }


def analyse_any(path):
    with open(path, "rb") as f:
        data = f.read()

    entries = list_zip(data)
    names = {n: s for n, s in entries}
    is_bundle = ORIGIN_ENTRY in names or any(n.startswith(MODULE_ENTRY_PREFIX) for n in names)

    result = {
        "path": path,
        "bytes": len(data),
        "bundle": is_bundle,
    }

    if not is_bundle:
        result["module"] = analyse_module(data)
        result["pass"] = result["module"].get("pass", False)
        return result

    modules = [n for n in names if n.startswith(MODULE_ENTRY_PREFIX) and n.endswith(".apk")]
    if not modules:
        result["error"] = "集成包里没有 assets/npatch/modules/*.apk"
        result["pass"] = False
        return result

    emb = modules[0]
    emb_bytes = read_zip(data, emb)
    result["embedded_module"] = emb
    result["embedded_bytes"] = len(emb_bytes)
    result["embedded"] = analyse_module(emb_bytes)

    origin_size = names.get(ORIGIN_ENTRY)
    result["origin_entry"] = ORIGIN_ENTRY if origin_size is not None else None
    result["origin_bytes"] = origin_size
    result["origin_official"] = origin_size in (CN_OFFICIAL_BYTES, INTL_OFFICIAL_BYTES)

    result["pass"] = bool(result["embedded"].get("pass")) and bool(result["origin_official"])
    return result


def render(r):
    lines = []
    lines.append("=" * 78)
    lines.append(f"目标: {r['path']}")
    lines.append(f"字节: {r['bytes']}   类型: {'NPatch 集成包' if r['bundle'] else '模块 APK'}")
    lines.append("-" * 78)

    if "error" in r:
        lines.append(f"错误: {r['error']}")
        lines.append("判定: FAIL")
        return "\n".join(lines)

    if r["bundle"]:
        lines.append(f"内嵌模块: {r['embedded_module']}   {r['embedded_bytes']} 字节")
        lines.append(f"内嵌原包: {r['origin_entry']}   {r['origin_bytes']} 字节   大小符合预期={'是' if r['origin_official'] else '否'}")
    m = r["embedded"] if r["bundle"] else r["module"]
    if "error" in m:
        lines.append(f"错误: {m['error']}")
    else:
        lines.append(f"模块 dex: {', '.join(m['dex'])}   合计 {m['dex_bytes']} 字节")
        lines.append("核心入口缺失: " + (", ".join(m["missing"]) or "无"))
        lines.append("旧拦截残留标记: " + (", ".join(m["residual"]) or "无"))
    lines.append(f"判定: {'PASS' if r['pass'] else 'FAIL'}")
    return "\n".join(lines)


def main():
    ap = argparse.ArgumentParser(description="检查 K 模块核心入口和旧免 Root 拦截残留标记")
    ap.add_argument("paths", nargs="+")
    ap.add_argument("--json", action="store_true")
    args = ap.parse_args()

    results = []
    for p in args.paths:
        if not os.path.isfile(p):
            results.append({"path": p, "error": "文件不存在", "pass": False})
            continue
        results.append(analyse_any(p))

    if args.json:
        print(json.dumps(results, ensure_ascii=False, indent=2))
    else:
        for r in results:
            if "error" in r and "bundle" not in r:
                print(f"{r['path']}: {r['error']}")
                continue
            print(render(r))

    return 0 if all(r.get("pass") for r in results) else 1


if __name__ == "__main__":
    sys.exit(main())
