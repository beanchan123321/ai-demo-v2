#!/usr/bin/env python3
"""KB 模块开发与设计规范静态自检门禁（2026-11-30 复盘固化）。"""

from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parent.parent


def main() -> int:
    errors: list[str] = []

    # 1. 运行日志配置检查
    logback = ROOT / "api/kb-service/src/main/resources/logback-spring.xml"
    if not logback.exists():
        errors.append("缺少 api/kb-service/src/main/resources/logback-spring.xml")

    # 2. OperationLog 审计注解检查
    kb_app = (ROOT / "api/kb-service/src/main/java/com/aidemo/api/kb/KbServiceApplication.java").read_text(encoding="utf-8")
    if "OperationLogAspect.class" not in kb_app:
        errors.append("KbServiceApplication 未 @Import(OperationLogAspect.class)")

    for ctrl in sorted((ROOT / "api/kb-service/src/main/java").rglob("*Controller.java")):
        text = ctrl.read_text(encoding="utf-8")
        if "@OperationLog" not in text:
            errors.append(f"Controller 缺少 @OperationLog 注解: {ctrl.relative_to(ROOT)}")

    # 3. 前端页面规范检查
    for vue in sorted((ROOT / "web/apps/kb/src/pages").glob("*.vue")):
        text = vue.read_text(encoding="utf-8")
        if re.search(r"router\.(push|replace)\(\s*\{[^}]*query\s*:", text, re.S):
            errors.append(f"禁止在 URL query 中暴露参数（请改用 navContext）: {vue.relative_to(ROOT)}")
        if "state-grid-logo" in text:
            errors.append(f"禁止引用旧项目 state-grid-logo 资产: {vue.relative_to(ROOT)}")
        for m in re.finditer(r'<el-table-column\b([^>]*label="操作"[^>]*)>', text, re.S):
            attrs = m.group(1)
            if 'align="center"' not in attrs:
                errors.append(f'表格操作列缺少 align="center": {vue.relative_to(ROOT)}')

    if errors:
        print("KB STANDARDS CHECK FAILED:")
        for err in errors:
            print(f"  - {err}")
        return 1

    print("KB STANDARDS CHECK PASSED (0 violations)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
