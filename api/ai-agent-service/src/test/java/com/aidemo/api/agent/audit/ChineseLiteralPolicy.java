package com.aidemo.api.agent.audit;

import java.util.List;

/**
 * 中文字面量的归属策略：决定一条候选字面量是「可接受的语言形状」还是「必须收敛的债务」。
 *
 * <p>这里只放文件级规则与极少数逐条例外，避免把台账变成第二份源码。任何新增的「业务话术」
 * 都不应该出现在这里的白名单里——它应该被抽到配置或提示词，然后从台账消失。
 *
 * <p>归属口径见 {@code docs/architecture/ai-agent-platform/PLAN-20261205-agent-decoupling.md}
 * 的 B3 小节：日志、Swagger、审计注解由扫描器自动放行；其余只允许
 * {@link Kind#LANGUAGE_SHAPE}（跨业务通用语言形状）与 {@link Kind#DEBT}（已登记、只减不增）。
 */
final class ChineseLiteralPolicy {

    enum Kind {
        /** 跨业务通用的语言形状：时间词、计数词、比较符、字段识别兜底正则等。 */
        LANGUAGE_SHAPE,
        /** 错误码常量。当前错误码为 ASCII，正常不会进入候选，保留该类型以备后续。 */
        ERROR_CODE,
        /** 已登记的业务话术债务，必须按 target 批次收敛，只减不增。 */
        DEBT
    }

    /** 债务收敛批次。B7 负责把提示词、配置默认值与对外文案收敛到单一来源。 */
    static final String CONSOLIDATE_TARGET = "B7";

    private static final List<String> CHITCHAT_WORDS =
            List.of("你好", "您好", "早上好", "下午好", "晚上好", "谢谢", "感谢", "再见");

    record Rule(Kind kind, String target) {
        static Rule accepted(Kind kind) {
            return new Rule(kind, "-");
        }

        static Rule debt() {
            return new Rule(Kind.DEBT, CONSOLIDATE_TARGET);
        }
    }

    private ChineseLiteralPolicy() {
    }

    static Rule classify(String file, String literal) {
        String name = fileName(file);
        return switch (name) {
            case "DatasetQuestionParser.java" -> classifyParser(literal);
            case "AgentOrchestratorService.java" -> classifyOrchestrator(literal);
            case "AgentQueryRewriteService.java" -> classifyRewrite(literal);
            default -> Rule.debt();
        };
    }

    /** 意图/时间/比较词表属通用语言形状；输出前缀碎片仍是对外文案，记债务。 */
    private static Rule classifyParser(String literal) {
        if (literal.startsWith("（") || literal.startsWith("，")) {
            return Rule.debt();
        }
        return Rule.accepted(Kind.LANGUAGE_SHAPE);
    }

    /** 编排层只保留「问句模式」正则；提示词片段、表格头、JSON 协议文案一律记债务。 */
    private static Rule classifyOrchestrator(String literal) {
        if (literal.startsWith("(?s)") || literal.contains("(?<")) {
            return Rule.accepted(Kind.LANGUAGE_SHAPE);
        }
        return Rule.debt();
    }

    /** 寒暄识别词是通用语言形状；重写提示词本体属于提示词单一事实源，记债务。 */
    private static Rule classifyRewrite(String literal) {
        if (CHITCHAT_WORDS.contains(literal)) {
            return Rule.accepted(Kind.LANGUAGE_SHAPE);
        }
        return Rule.debt();
    }

    private static String fileName(String file) {
        int slash = file.lastIndexOf('/');
        return slash < 0 ? file : file.substring(slash + 1);
    }
}
