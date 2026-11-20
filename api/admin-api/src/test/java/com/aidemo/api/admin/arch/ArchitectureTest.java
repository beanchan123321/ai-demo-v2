//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1118：测试工具类补私有构造（@ArchTest 均为静态成员，不受影响）
// （controller 不得直接调用 mapper）。QD-09 外购工具例外；存量合规基线由本测试锁定，增量必合规。
package com.aidemo.api.admin.arch;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.freeze.FreezingArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * admin-api 架构红线测试（AGENTS.md §5.3）。
 *
 * <p>覆盖范围 = 本模块主代码（不含测试）。后续逐条补齐红线 1/2/4/5 时，
 * 若存在已登记的存量违反（如红线 5 的 SysMenuServiceImpl），先修复存量再启用规则，
 * 不得放宽规则。</p>
 */
@AnalyzeClasses(packages = "com.aidemo.api.admin", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {


    private ArchitectureTest() {
    }
    /**
     * 红线 3：controller 不得直接调用 mapper（必须经 service 层）。
     *
     * <p>存量违反已冻结登记（archunit-store：TotpController 直调 SysUserMapper，2026-11-17 实测发现，
     * AGENTS §17 未记录的新架构债）——新增违反仍会失败；存量整改后跑 {@code -Darchunit.freeze.refreeze=true}
     * 重建基线缩量。</p>
     */
    @ArchTest
    static final ArchRule controllerMustNotDependOnMapper =
            FreezingArchRule.freeze(
                    noClasses().that().resideInAPackage("..controller..")
                            .should().dependOnClassesThat().resideInAPackage("..mapper.."));
}
