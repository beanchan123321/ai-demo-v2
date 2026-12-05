package com.aidemo.api.agent.service;

/**
 * 配置模板渲染：把 {@code {key}} 占位符按顺序替换为运行时事实。
 *
 * <p>只做字符串替换，不解释表达式。模板里的占位符只允许承载「数值 / 列表 / 已渲染子块」，
 * 避免模板退化成新的逻辑分支。编排层与错误文案共用同一实现，保证两处占位符语义一致。
 */
public final class TemplateRenderer {

    private TemplateRenderer() {
    }

    /**
     * @param template  配置模板，null 视为空串
     * @param keyValues 成对的「占位符名, 值」；值 null 按空串处理
     */
    public static String render(String template, String... keyValues) {
        String out = template == null ? "" : template;
        if (keyValues == null) {
            return out;
        }
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            out = out.replace("{" + keyValues[i] + "}", keyValues[i + 1] == null ? "" : keyValues[i + 1]);
        }
        return out;
    }
}
