# //@AI-GEN:2026-11-22 [NEW] by [Codex] ADV-127 — v2 移植：源 V1 scripts/check_code_security.py（344 条评审转化静态门禁；条款权威 = v2 docs/standards/security/code-security.md SPEC-CODE-SECURITY）
# //@AI-GEN:2026-11-22 [MOD] by [Codex] ADV-127 前端 include 从 ai-admin 改为 frontend（v2 前端根），排除清单增 logs；其余规则语义与 V1 逐字一致
# -*- coding: utf-8 -*-
"""代码安全静态门禁：扫描新增违规并阻断，存量违规入基线。
（2026-11-19 起同时承载前端规范类条款：GW-FE-RSP-BREAKPOINT ← RSP-02，与安全条款共用基线机制。）

用法：
    python3 scripts/check_code_security.py                  # 检查（CI / 本地）
    python3 scripts/check_code_security.py --update-baseline  # 整改缩量后重建基线

基线文件：scripts/security-code-baseline.txt，格式 `规则ID|相对路径|数量`。
任一 (规则, 文件) 的当前命中数超过基线登记数即失败——存量不挡路、增量必合规。
"""
import argparse
import re
import sys
from collections import defaultdict
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent.parent  # quality/security/ -> repo root
BASELINE_PATH = Path(__file__).resolve().parent / "security-code-baseline.txt"

# 全局排除目录（相对路径段，统一正斜杠匹配）
EXCLUDE_DIR_PARTS = {
    ".git", ".idea", ".zcode", "target", "node_modules", "dist", "build",
    "backup", "working", "demo", "memory", "tmp", "logs",
}
EXCLUDE_FILE_SUFFIXES = {".bak", ".min.js", ".min.css", "package-lock.json"}

# allowlist：命中行先剔除这些模式再计数（用于合法豁免）
EW_WRAPPER_ALLOWLIST = re.compile(r"\$\{ew\.(?:sqlSegment|customSqlSegment)\}")


# N4 2026-11-15：GW-MAPPER-SOFTDEL-WHERE 的上下文谓词——仅 <update 块内的 WHERE 计入
def _in_update_block(lines, lineno):
    start = max(0, lineno - 40)
    for i in range(lineno - 1, start - 1, -1):
        low = lines[i].lower()
        if "<update" in low:
            return True
        if "</update>" in low or "<select" in low or "<insert" in low or "<delete" in low:
            return False
    return False

RULES = [
    {
        "id": "GW-SQLI-DOLLAR",
        "severity": "P0",
        "clause": "COD-GEN-02",
        "desc": "Mapper XML 使用 ${} 字符串拼接（SQL 注入风险，白名单拼接需注释说明）",
        "include": ["**/src/main/resources/mapper/**/*.xml", "**/src/main/resources/**/*Mapper.xml"],
        "patterns": [re.compile(r"\$\{")],
        "allowlist": [EW_WRAPPER_ALLOWLIST],
    },
    {
        "id": "GW-SQLI-STMT",
        "severity": "P0",
        "clause": "COD-GEN-02",
        "desc": 'Mapper XML 使用 statementType="STATEMENT"（整条 SQL 字符串替换）',
        "include": ["**/src/main/resources/mapper/**/*.xml", "**/src/main/resources/**/*Mapper.xml"],
        "patterns": [re.compile(r'statementType\s*=\s*"STATEMENT"')],
        "allowlist": [],
    },
    {
        # N2 2026-11-15：P0 整改产出——AiDataQueryServiceImpl FilterSpec.op 未白名单直接拼进 WHERE
        #（Java 侧拼接，GW-SQLI-DOLLAR 只扫 XML ${}，此为本规则盲区成因）。
        # 命中形状：变量被夹在两个字符串字面量中间的拼接（"... " + var + " ..."）。
        # 多数命中为良性（URL/标签/DDL），已全部入基线；新增命中必须在 PR 说明白名单/参数化依据。
        "id": "GW-SQLI-SANDWICH",
        "severity": "P1",
        "clause": "COD-GEN-02",
        "desc": 'Java 字符串字面量夹变量拼接（SQL 注入高危形状，如 col + " " + op + " "；新增必须白名单校验或参数化）',
        "include": ["**/src/main/java/**/*.java"],
        "patterns": [re.compile(r'\+\s*"[^"\n]{0,12}"\s*\+\s*[a-zA-Z_][a-zA-Z0-9_]*\s*\+\s*"[^"\n]{0,12}"')],
        # 误报豁免（2026-11-19，均不进 SQL 执行器）：
        # 1) PublishedApiParamGuard：被拦参数的提示文案 "${name}(systemKey)"，仅回显给用户
        # 2) TerminalImportTemplateWriteHandler：Excel 绝对区域引用公式 "$A$1:$A$10"（POI refersToFormula）
        "allowlist": [
            re.compile(r'blocked\.add\("\$\{"'),
            re.compile(r'return "\$" \+ letter'),
        ],
    },
    {
        "id": "GW-SELECT-STAR",
        "severity": "P1",
        "clause": "COD-SQL-01",
        "desc": "Mapper XML 使用 SELECT *（count(*) 放行；分页/新代码必须显式列清单）",
        "include": ["**/src/main/resources/mapper/**/*.xml", "**/src/main/resources/**/*Mapper.xml"],
        "patterns": [re.compile(r"\bselect\s+\*", re.IGNORECASE)],
        "allowlist": [],
    },
    {
        # N4 2026-11-15：P1 整改产出——多个模块 updateById 只按 id 过滤不带软删列，
        # 逻辑删行可被改写（admin-api 5 个 mapper / dw sync 等）。
        # 仅在 <update 块内判定（select 的 WHERE id 场景由业务语义决定，不纳入）；
        # 无软删列的表（审计/物理删）入基线豁免，新增命中需说明表无软删或补条件。
        "id": "GW-MAPPER-SOFTDEL-WHERE",
        "severity": "P1",
        "clause": "COD-SQL-02",
        "desc": 'update 语句 WHERE 仅按 id 过滤且无软删列条件（逻辑删行可被改写；无软删表需在 PR 说明）',
        "include": ["**/src/main/resources/mapper/**/*.xml", "**/src/main/resources/**/*Mapper.xml"],
        "patterns": [re.compile(r'WHERE\s+id\s*=\s*\#\{id\}')],
        "allowlist": [re.compile(r'deleted|delete_flag', re.IGNORECASE)],
        "custom": _in_update_block,
    },
    {
        "id": "GW-CMD-EXEC",
        "severity": "P0",
        "clause": "COD-GEN-03",
        "desc": "Java 执行外部命令 Runtime.exec / ProcessBuilder（须安全评审）",
        "include": ["**/src/main/java/**/*.java"],
        "patterns": [
            re.compile(r"Runtime\s*\.\s*getRuntime\s*\(\s*\)\s*\.\s*exec"),
            re.compile(r"new\s+ProcessBuilder\s*\("),
        ],
        "allowlist": [],
    },
    {
        "id": "GW-TLS-TRUSTALL",
        "severity": "P0",
        "clause": "COD-DATA-03",
        "desc": "Java 关闭 TLS 校验（ALLOW_ALL/trustAll/setInsecure）",
        "include": ["**/src/main/java/**/*.java"],
        "patterns": [
            re.compile(r"ALLOW_ALL_HOSTNAME_VERIFIER"),
            re.compile(r"trustAll", re.IGNORECASE),
            re.compile(r"trust_all", re.IGNORECASE),
            re.compile(r"setInsecure\s*\("),
        ],
        "allowlist": [],
    },
    {
        "id": "GW-RNG-INSECURE",
        "severity": "P1",
        "clause": "COD-INJ-06",
        "desc": "主代码使用 new Random()/Math.random（安全路径必须 SecureRandom）",
        "include": ["**/src/main/java/**/*.java"],
        "patterns": [
            re.compile(r"\bnew\s+Random\s*\("),
            re.compile(r"\bMath\s*\.\s*random\s*\("),
        ],
        "allowlist": [],
    },
    {
        "id": "GW-SECRET-LITERAL",
        "severity": "P0",
        "clause": "COD-GEN-01",
        "desc": '主代码硬编码凭据字面量（password|secret|apikey|accesskey|token 后接 :/= 再接引号串，${...} 占位除外）',
        # N1 2026-11-11：范围扩容——compose/nacos yaml 历史上泄漏过 Nacos/ES/Doris 明文口令（PRJ-CRY-04），
        # 种子脚本同样不得硬编码口令；.env/.env.example 以点前缀与 include 白名单天然排除，不纳入扫描。
        "include": [
            "**/src/main/java/**/*.java",
            "scripts/**/*.py",
            "docker-compose*.yml",
            "nacos-config/*.yaml",
        ],
        "patterns": [
            re.compile(
                # 分隔符扩为 [:=]（yaml 的 KEY: "v" 与 py/java 的 KEY = "v"）；
                # 值字符类排除 {} —— `${VAR}`、`${VAR:?required in .env}` 占位整体不命中；
                # 2026-11-17 词边界扩为 (?:\b|_)：下划线复合名（TEMP_PASSWORD/MY_SECRET）原 \b 不命中而整体漏检
                r'(?:\b|_)(?:password|passwd|secret|api[_-]?key|access[_-]?key|app[_-]?secret|secret[_-]?key|token)\w*\s*[:=]\s*(?:"([^"{}\n]{6,})"|\'([^\'{}\n]{6,})\')',
                re.IGNORECASE,
            ),
        ],
        # 豁免（2026-11-17 收窄，原"static final ALL_CAPS 全量豁免"会放过真实口令常量，
        # 实测探针（下划线复合名赋字面量口令）逃逸）：仅豁免结构性取值——
        #   形态1 值无数字且仅由字母与 :/_.- 空格组成（Header 名/Redis key 前缀/密码字符表）；
        #   形态2 纯特殊符号串（密码符号子集常量）。
        # 含数字的混合形态（典型口令）不再豁免；存量六处结构常量已按此口径实测零误报。
        "allowlist": [
            re.compile(r'static\s+final\s+[\w\[\]]+(?:\s*<[^>=]*>)?\s+[A-Z][A-Z0-9_]*\s*=\s*"(?![^"\n]*\d)[A-Za-z:@/_.\-\s]{6,}"'),
            re.compile(r'static\s+final\s+[\w\[\]]+(?:\s*<[^>=]*>)?\s+[A-Z][A-Z0-9_]*\s*=\s*"[@$!%*?&#~^]{6,}"'),
            # 形态3 字符表铁证：值后紧跟 .toCharArray()（密码随机字符表，真凭据不会是 char[] 表）
            re.compile(r'static\s+final\s+[\w\[\]]+\s+[A-Z][A-Z0-9_]*\s*=\s*"[^"\n]{6,}"\s*\.toCharArray\s*\('),
        ],
    },
    {
        "id": "GW-DEBUG-OUT",
        "severity": "P2",
        "clause": "COD-GEN-10",
        "desc": "主代码残留调试输出 System.out / printStackTrace",
        "include": ["**/src/main/java/**/*.java"],
        "patterns": [
            re.compile(r"System\s*\.\s*out\s*\."),
            re.compile(r"\.printStackTrace\s*\("),
        ],
        "allowlist": [],
    },
    {
        "id": "GW-FE-VHTML",
        "severity": "P1",
        "clause": "COD-FE-02",
        "desc": "前端 v-html 渲染（必须过 sanitize，否则 XSS）",
        "include": ["frontend/src/**/*.vue", "frontend/src/**/*.js", "frontend/src/**/*.ts"],
        "patterns": [re.compile(r"v-html\s*=")],
        "allowlist": [],
    },
    {
        "id": "GW-FE-INNERHTML",
        "severity": "P1",
        "clause": "COD-FE-02",
        "desc": "前端 innerHTML 拼接（XSS）",
        "include": ["frontend/src/**/*.vue", "frontend/src/**/*.js", "frontend/src/**/*.ts"],
        "patterns": [re.compile(r"innerHTML\s*=")],
        "allowlist": [],
    },
    {
        "id": "GW-FE-EVAL",
        "severity": "P0",
        "clause": "COD-FE-02",
        "desc": "前端 eval / new Function（代码注入）",
        "include": ["frontend/src/**/*.vue", "frontend/src/**/*.js", "frontend/src/**/*.ts"],
        "patterns": [
            re.compile(r"\beval\s*\("),
            re.compile(r"new\s+Function\s*\("),
        ],
        "allowlist": [],
    },
    {
        # 2026-11-19：RSP 响应式规范产出（docs/04-frontend/RESPONSIVE_LAYOUT.md）——
        # 断点边界值全站唯一集合约束（存量不挡路、增量必合规，基线登记 22 处存量）。
        # min-width 合法 = 1024/1280/1440/1920/2560；max-width 合法 = 1024/1279/1439/1919/2559
        # （区间法上边界 = 档位边界 −1，防与下一档 min-width 整数双命中）。
        # 仅匹配 @media 同行的宽度条件（全站 @media 均单行书写）；
        # prefers-reduced-motion 等无宽度查询的媒体行天然不命中，CSS 属性 min-width/max-width 不带 @media 前缀也不命中。
        "id": "GW-FE-RSP-BREAKPOINT",
        "severity": "P2",
        "clause": "RSP-02",
        "desc": "前端 @media 断点边界值超出 RSP-02 唯一集合（min-width∈{1024,1280,1440,1920,2560}，max-width∈{1024,1279,1439,1919,2559}）",
        "include": ["frontend/src/**/*.vue", "frontend/src/**/*.css", "frontend/src/**/*.scss"],
        "patterns": [
            re.compile(r"@media[^{]*min-width:\s*(?!(?:1024|1280|1440|1920|2560)px)\d+px"),
            re.compile(r"@media[^{]*max-width:\s*(?!(?:1024|1279|1439|1919|2559)px)\d+px"),
        ],
        "allowlist": [],
    },
]


def iter_repo_files():
    """遍历仓库文件，跳过排除目录与明显二进制/产物。"""
    for path in REPO_ROOT.rglob("*"):
        try:
            if not path.is_file():
                continue
        except OSError:
            continue  # v2 适配：Windows 无法 stat 的特殊文件（如 .artifacts 下 mysql.sock）跳过
        rel = path.relative_to(REPO_ROOT).as_posix()
        parts = set(rel.split("/")[:-1])
        if parts & EXCLUDE_DIR_PARTS:
            continue
        if any(rel.endswith(s) for s in EXCLUDE_FILE_SUFFIXES):
            continue
        if rel.startswith("."):
            continue
        yield rel, path


def compile_glob(pattern: str):
    """编译 ** 语义 glob：`**/` 匹配零个或多个目录段（含分隔符）；`*` 不跨段。"""
    parts = pattern.split("/")
    out = []
    for i, part in enumerate(parts):
        last = i == len(parts) - 1
        if part == "**":
            out.append(r".*" if last else r"(?:[^/]+/)*")
        else:
            seg = re.escape(part).replace(r"\*", r"[^/]*").replace(r"\?", r"[^/]")
            out.append(seg if last else seg + "/")
    return re.compile("^" + "".join(out) + "$")


_COMPILED = {}


def glob_match(rel: str, patterns) -> bool:
    pats = _COMPILED.setdefault(tuple(patterns), [compile_glob(p) for p in patterns])
    return any(p.match(rel) for p in pats)


def scan():
    """返回 {rule_id: {rel_path: [(lineno, line), ...]}}。"""
    hits = {rule["id"]: defaultdict(list) for rule in RULES}
    for rel, path in iter_repo_files():
        try:
            text = path.read_text(encoding="utf-8", errors="replace")
        except OSError:
            continue
        if "\x00" in text[:4096]:
            continue  # 二进制
        lines = text.splitlines()
        for rule in RULES:
            if not glob_match(rel, rule["include"]):
                continue
            # N3 2026-11-15：软删 WHERE 规则需要"是否处于 <update 块内"的上文，
            # 行级正则表达不了——允许规则声明 custom(lines, lineno) 谓词做上下文判定
            custom = rule.get("custom")
            for lineno, line in enumerate(lines, 1):
                remaining = line
                matched = False
                for pat in rule["patterns"]:
                    if pat.search(remaining):
                        matched = True
                if not matched:
                    continue
                if any(al.search(line) for al in rule["allowlist"]):
                    continue
                if custom is not None and not custom(lines, lineno):
                    continue
                hits[rule["id"]][rel].append((lineno, line.strip()[:160]))
    return hits


def load_baseline():
    baseline = defaultdict(int)
    if not BASELINE_PATH.exists():
        return baseline
    for raw in BASELINE_PATH.read_text(encoding="utf-8").splitlines():
        raw = raw.strip()
        if not raw or raw.startswith("#"):
            continue
        parts = raw.split("|")
        if len(parts) != 3:
            continue
        rule_id, rel, count = parts[0].strip(), parts[1].strip(), int(parts[2].strip())
        baseline[(rule_id, rel)] = count
    return baseline


def write_baseline(hits):
    rows = []
    for rule in RULES:
        for rel, occurrences in sorted(hits[rule["id"]].items()):
            rows.append(f"{rule['id']}|{rel}|{len(occurrences)}")
    BASELINE_PATH.write_text(
        "# 代码安全静态门禁基线（存量违规登记，增量必合规）\n"
        "# 格式：规则ID|相对路径|当前命中数；整改缩量后执行"
        " `py -3 quality/security/check_code_security.py --update-baseline` 重建\n"
        + ("\n".join(rows) + "\n" if rows else "# （空基线：当前无存量违规）\n"),
        encoding="utf-8",
    )
    return len(rows)


def main():
    parser = argparse.ArgumentParser(description="ai-demo-v2 代码安全静态门禁（ADV-127 移植）")
    parser.add_argument("--update-baseline", action="store_true", help="以当前扫描结果重建基线")
    args = parser.parse_args()

    hits = scan()

    if args.update_baseline:
        n = write_baseline(hits)
        total = sum(len(v) for rule in RULES for v in [hits[rule["id"]].values()] for v in v)
        print(f"[check_code_security] 基线已重建：{n} 条登记，共 {total} 处存量命中。")
        return 0

    baseline = load_baseline()
    violations = []  # (rule_id, severity, rel, new_count, sample_lines)
    for rule in RULES:
        for rel, occurrences in sorted(hits[rule["id"]].items()):
            known = baseline.get((rule["id"], rel), 0)
            if len(occurrences) > known:
                new_occ = occurrences[known:]
                violations.append((rule["id"], rule["severity"], rel, len(new_occ), new_occ))

    if not violations:
        print("[check_code_security] 通过：无新增违规。")
        return 0

    print(f"[check_code_security] 发现 {len(violations)} 个文件存在新增违规：\n")
    for rule_id, severity, rel, n, samples in sorted(violations, key=lambda x: (x[1], x[0], x[2])):
        print(f"  [{severity}] {rule_id} — {rel}（新增 {n} 处）")
        for lineno, line in samples[:5]:
            print(f"      L{lineno}: {line}")
        if len(samples) > 5:
            print(f"      ... 另有 {len(samples) - 5} 处")
    print(
        "\n阻断依据：docs/security/代码开发安全规范.md（CI 静态门禁第十章）。\n"
        "如属误报/合理豁免：在规则 allowlist 调整；如属存量整改缩量："
        "python3 scripts/check_code_security.py --update-baseline"
    )
    return 1


if __name__ == "__main__":
    sys.exit(main())
