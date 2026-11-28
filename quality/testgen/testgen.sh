#!/usr/bin/env bash
# =============================================================================
# EvoLLM 式混合单测生成入口（EvoSuite + DeepSeek）
# 模式：
#   llm     -c <FQCN>                 纯 LLM 生成（Java 25 可用；覆盖率反馈迭代）
#   evo     -c <FQCN> -cp <CP>        EvoSuite 进化生成（官方仅支持 Java≤17/21 前字节码）
#   hybrid  -c <FQCN> -cp <CP>        evo 骨架 → LLM 补业务断言并转 JUnit5
# 产物：out/<时间戳>/（暂存区，人工批准前不入 src/test）
# =============================================================================
# v2 移植（ADV-151）：源 V1 quality-platform/testgen，LLM 网关=zcode
set -euo pipefail
cd "$(dirname "$0")"
REPO_ROOT="$(cd ../.. && pwd)"
# 进化引擎 = ModernEvoSuite（用户指定，ASM 9.9，2026-11-17 实测支持 Java 25；本机构建产物）
MES_HOME="${MES_HOME:-D:/data/tools/ModernEvoSuite}"
MES_CP="$MES_HOME/master/target/evosuite-master-1.2.1-SNAPSHOT.jar;$MES_HOME/client/target/evosuite-client-1.2.1-SNAPSHOT.jar"
# PATH 上的 java 可能是损坏的 jre7（01 评估 R7 实锤），一律走 JAVA_HOME
JAVABIN="${JAVA_HOME:-C:/Program Files/Java/jdk-25}/bin/java.exe"
[ -x "$JAVABIN" ] || JAVABIN=java
JAVACBIN="${JAVA_HOME:-C:/Program Files/Java/jdk-25}/bin/javac.exe"
[ -x "$JAVACBIN" ] || JAVACBIN=javac
EVOSUITE_JAR="${EVOSUITE_JAR:-}" # 兼容保留（已弃用 EvoSuite 1.2.0）

usage() { sed -n '2,10p' "$0"; exit 1; }

fqcn_to_src() { # com.a.b.C -> src/main/java/com/a/b/C.java（在模块中查找）
    local rel="${1//.//}"; rel="${rel//\//\/}" # noop for bash clarity
    find "$REPO_ROOT" -path "*/src/main/java/${1//.//}.java" -not -path "*/target/*" 2>/dev/null | head -1
}

MODE="${1:-}"; shift || true

# ---- verify [outdir]：对暂存产物做编译验证（javac 直接编译；FAIL=产物不可直接采用，需人工修复）----
if [ "$MODE" = "verify" ]; then
    VDIR="${1:-}"; [ -n "$VDIR" ] && [ -d "$VDIR" ] || VDIR="$(ls -dt "$(pwd)/out/"*/ 2>/dev/null | head -1)"
    [ -n "$VDIR" ] && [ -d "$VDIR" ] || { echo "[verify] 无产物目录"; exit 1; }
    rmdir "$(ls -dt "$(pwd)/out/"*/ 2>/dev/null | head -1)" 2>/dev/null || true # 清理历史空壳目录
    M2="${HOME}/.m2/repository"
    jar() { ls "$M2/$1"/*/"$2"-*.jar 2>/dev/null | grep -v sources | tail -1; }
    # javac 是 Windows 可执行：每个段单独 cygpath -w（cygpath -w -p 会把 C:\ 盘符拆坏，实测坑）
    CP="$(cygpath -w "$(jar org/junit/jupiter/junit-jupiter-api junit-jupiter-api)")"
    for dep in "org/opentest4j/opentest4j opentest4j" "org/apiguardian/apiguardian-api apiguardian-api" \
               "org/mockito/mockito-core mockito-core" "net/bytebuddy/byte-buddy byte-buddy" \
               "net/bytebuddy/byte-buddy-agent byte-buddy-agent" "org/objenesis/objenesis objenesis" \
               "junit/junit junit" "org/mockito/mockito-junit-jupiter mockito-junit-jupiter" \
               "org/junit/jupiter/junit-jupiter-params junit-jupiter-params"; do
        j="$(jar $dep)"; [ -n "$j" ] && CP="$CP;$(cygpath -w "$j")"
    done
    CP="$CP;$(cygpath -w "$REPO_ROOT/common/target/classes")"
    # EvoSuite 产物运行时依赖（org.evosuite.runtime.* 与 EvoRunner）
    EVO_RT="$(ls "$MES_HOME/runtime/target/evosuite-runtime-"*.jar 2>/dev/null | grep -v sources | tail -1)"
    [ -n "$EVO_RT" ] && CP="$CP;$(cygpath -w "$EVO_RT")"
    EVO_MASTER="$(ls "$MES_HOME/master/target/evosuite-master-"*.jar 2>/dev/null | grep -v sources | tail -1)"
    [ -n "$EVO_MASTER" ] && CP="$CP;$(cygpath -w "$EVO_MASTER")"
    EVO_CLIENT="$(ls "$MES_HOME/client/target/evosuite-client-"*.jar 2>/dev/null | grep -v sources | tail -1)"
    [ -n "$EVO_CLIENT" ] && CP="$CP;$(cygpath -w "$EVO_CLIENT")"
    mkdir -p "$VDIR/classes"
    CLASSES_W="$(cygpath -w "$VDIR/classes")"
    RC=0
    # 单次多文件编译：javac 自动解析 ESTest↔scaffolding 互依（逐个编译会因父类未编译而假失败）
    FILES=()
    while IFS= read -r f; do FILES+=("$(cygpath -w "$f")"); done < <(find "$VDIR" \( -name "*Test.java" -o -name "*_scaffolding.java" \) )
    if [ ${#FILES[@]} -eq 0 ]; then echo "[verify] 无产物"; exit 1; fi
    if "$JAVACBIN" -cp "$CP" -d "$CLASSES_W" "${FILES[@]}" 2> "$VDIR/compile-all.err"; then
        printf '[verify] PASS %s 个产物（含 scaffolding）\n' "${#FILES[@]}"
    else
        echo "[verify] FAIL（详见 $VDIR/compile-all.err）"; RC=1
    fi
    exit $RC
fi
FQCN=""; CP="$REPO_ROOT/common/target/classes"
while [ $# -gt 0 ]; do
    case "$1" in
        -c) FQCN="$2"; shift 2 ;;
        -cp) CP="$2"; shift 2 ;;
        *) shift ;;
    esac
done
[ -n "$FQCN" ] || usage

TS="$(date +%Y%m%d-%H%M%S)"
OUT="$(pwd)/out/$TS"; mkdir -p "$OUT" # verify 模式已在上方提前 return，不会产生空壳目录

SRC="$(fqcn_to_src "$FQCN")"
if [ -z "$SRC" ]; then echo "[testgen] 找不到源码: $FQCN（先编译对应模块或检查 FQCN）" >&2; exit 1; fi
CLS_NAME="${FQCN##*.}"

case "$MODE" in
llm)
    echo "[testgen] LLM 模式：$FQCN"
    node llm-gen.mjs --class-source "$SRC" --fqcn "$FQCN" --out "$OUT"
    ;;
evo)
    echo "[testgen] ModernEvoSuite 模式：$FQCN"
    ( cd "$OUT" && "$JAVABIN" -cp "$MES_CP" org.evosuite.EvoSuite -class "$FQCN" -projectCP "$CP" \
        -Dsearch_budget="${MES_BUDGET:-60}" 2>&1 | tee "$OUT/evo-run.log" | tail -6 )
    echo "[testgen] 产物在 $OUT/evosuite-tests/（JUnit4 风格；WARN Sandbox/RenderingHints 为新 JDK 降级提示，不影响生成）"
    ;;
hybrid)
    echo "[testgen] 混合模式：先 ModernEvoSuite 后 LLM"
    ( cd "$OUT" && "$JAVABIN" -cp "$MES_CP" org.evosuite.EvoSuite -class "$FQCN" -projectCP "$CP" \
        -Dsearch_budget="${MES_BUDGET:-60}" > "$OUT/evo-run.log" 2>&1 ) || echo "[testgen] ModernEvoSuite 失败（详见 evo-run.log），继续 LLM 路径"
    EVO_TEST="$(find "$OUT/evosuite-tests" -name '*ESTest.java' 2>/dev/null | head -1 || true)"
    if [ -n "$EVO_TEST" ]; then
        node llm-gen.mjs --class-source "$SRC" --fqcn "$FQCN" --out "$OUT" --evo-scaffold "$EVO_TEST"
    else
        node llm-gen.mjs --class-source "$SRC" --fqcn "$FQCN" --out "$OUT"
    fi
    ;;
*) usage ;;
esac

echo "[testgen] 完成。暂存产物：$OUT —— 人工审阅通过后自行拷入对应模块 src/test/java（禁止自动写入）"
