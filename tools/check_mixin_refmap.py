"""Mixin 全覆盖静态核对：每个 mixin 类 x 对应 refmap，逐条 injection 目标核对。

判据：
  A. 配置里列出的每个 mixin 类都必须在对应 refmap 的 mappings 里有条目；
  B. 源码里每个 injection 的 method= 与 @At target= 都能在 refmap 里找到映射（key 命中）；
  C. refmap 里每条映射的右侧成员名都必须是 SRG（m_/f_ / <init>/<clinit>），不得残留 mojmap 名；
  D. refmap 里不得出现配置外的类。
"""
import json
import re
import sys
import zipfile
from pathlib import Path

ROOT = Path(r"D:/hermes/item/game/ski-mod-1.20.1")
JAR = ROOT / "forge/build/libs/skis-1.2-1.20.1-forge.jar"

METHOD_RE = re.compile(r'method\s*=\s*"([^"]*)"')
METHOD_SET_RE = re.compile(r'method\s*=\s*\{(.*?)\}', re.S)
TARGET_RE = re.compile(r'target\s*=\s*"([^"]*)"')
INJ_RE = re.compile(r"@(Inject|Redirect|ModifyArg|ModifyArgIndex|ModifyVariable|ModifyConstant|"
                    r"ModifyExpressionValue|ModifyReturnValue|ModifyReceiver|WrapOperation|"
                    r"WrapWithCondition|WrapMethod|ModifyArgs)\b")

SRG_RE = re.compile(r"m_\d+_|f_\d+_|<init>|<clinit>")


def read_json(path):
    return json.loads(Path(path).read_text(encoding="utf-8"))


def cfg_classes(cfg):
    return cfg.get("mixins", []) + cfg.get("client", []) + cfg.get("server", [])


def src_for(pkg, cls):
    rel = pkg.replace(".", "/") + "/" + cls + ".java"
    for base in ("shared/main/java", "shared/client/java", "forge/src/main/java", "forge/src/client/java"):
        p = ROOT / base / rel
        if p.exists():
            return p
    return None


def norm(text):
    return re.sub(r"\s+", "", text)


def keys_match(key, token):
    """refmap key 命中 token：同名，或 token 是该重载的全签名。"""
    if key == token:
        return True
    if key.startswith(token + "("):
        return True
    # target 形如 Lowner;name(desc)ret
    if token.startswith("L") and ";" in token:
        owner, rest = token.split(";", 1)
        if key == token:
            return True
        if key.endswith(rest) and key.startswith(token):
            return True
    return False


def main():
    with zipfile.ZipFile(JAR) as z:
        names = set(z.namelist())
        refmaps = {n: json.loads(z.read(n).decode("utf-8")) for n in names if n.endswith("refmap.json")}

    missing_class, missing_token, bad_value, unknown_class = [], [], [], []
    per_class = []

    configs = [
        (ROOT / "forge/src/main/resources/skis.mixins.json", "skis.refmap.json"),
        (ROOT / "forge/src/client/resources/skis.client.mixins.json", "skis.client.refmap.json"),
    ]

    used_keys = set()
    for cfg_path, refmap_name in configs:
        cfg = read_json(cfg_path)
        pkg = cfg["package"]
        rm = refmaps[refmap_name]["mappings"]
        declared = cfg.get("refmap")
        assert declared == refmap_name, (declared, refmap_name)
        for cls in cfg_classes(cfg):
            fq = pkg + "." + cls
            fq_slash = fq.replace(".", "/")
            entry = rm.get(fq_slash)
            src = src_for(pkg, cls)
            text = src.read_text(encoding="utf-8") if src else ""
            text_wo_block = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
            text_wo_block = re.sub(r"//[^\n]*", "", text_wo_block)

            inj_count = len(INJ_RE.findall(text_wo_block))
            tokens = []
            for m in METHOD_RE.findall(text_wo_block):
                tokens.append(m.strip())
            for grp in METHOD_SET_RE.findall(text_wo_block):
                tokens += [t for t in re.findall(r'"([^"]*)"', grp)]
            targets = [t for t in TARGET_RE.findall(text_wo_block) if t.startswith("L")]

            if entry is None:
                missing_class.append(f"{fq_slash} (config={cfg_path.name}, injections={inj_count}, tokens={len(tokens) + len(targets)})")
                per_class.append((refmap_name, cls, inj_count, len(tokens) + len(targets), "CLASS-MISSING"))
                continue

            keys = list(entry.keys())
            used_keys.update((refmap_name, fq_slash, k) for k in keys)
            unmatched = [t for t in tokens if not any(keys_match(k, t) for k in keys)]
            unmatched_t = [t for t in targets if not any(keys_match(k, t) for k in keys)]
            for t in unmatched:
                missing_token.append(f"{fq_slash} method={t} (refmap keys={keys})")
            for t in unmatched_t:
                missing_token.append(f"{fq_slash} @At target={t} (refmap keys={keys})")

            per_class.append((refmap_name, cls, inj_count, len(tokens) + len(targets),
                              "OK" if not unmatched and not unmatched_t else "TOKEN-MISSING"))

        for cls in rm:
            short = cls.rsplit("/", 1)[-1]
            if short not in cfg_classes(cfg):
                unknown_class.append(f"{refmap_name}: {cls}")

    # C: 每条映射右侧必须是 SRG 成员名
    for rm_name, rm in refmaps.items():
        for cls, mapping in rm["mappings"].items():
            for k, v in mapping.items():
                # 形如 Lowner;member(desc)ret —— 取第一个 ';' 之后的成员名（描述符里还有 ';'）
                member = v.split(";", 1)[1] if ";" in v else v
                member = member.split("(")[0]
                if not SRG_RE.fullmatch(member):
                    bad_value.append(f"{rm_name}: {cls} {k} -> {v}")

    print("== 每类核对（refmap, class, 注入点数, 引用 token 数, 结果）==")
    for row in per_class:
        print("  ", *row)
    print("\n== A. 配置里有、refmap 里没有的类 ==")
    print("\n".join("  " + x for x in missing_class) or "  none")
    print("\n== B. refmap 里找不到映射的 injection token ==")
    print("\n".join("  " + x for x in missing_token) or "  none")
    print("\n== C. 右侧未重映射（非 SRG）的条目 ==")
    print("\n".join("  " + x for x in bad_value) or "  none")
    print("\n== D. refmap 里多出的（配置未声明）类 ==")
    print("\n".join("  " + x for x in unknown_class) or "  none")
    print("\n== 汇总 ==")
    print(f"  refmap 文件: {sorted(refmaps)}")
    print(f"  类总数={len(per_class)} 缺失类={len(missing_class)} 缺失token={len(missing_token)} 未重映射条目={len(bad_value)} 多余类={len(unknown_class)}")
    return 0 if not (missing_class or missing_token or bad_value or unknown_class) else 1


if __name__ == "__main__":
    sys.exit(main())
