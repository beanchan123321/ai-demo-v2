package com.aidemo.common.logging;

import org.apache.ibatis.logging.Log;
import org.apache.ibatis.logging.slf4j.Slf4jImpl;

/**
 * 带脱敏能力的 MyBatis 日志实现。
 *
 * <p>替换默认的 {@code Slf4jImpl}：DEBUG/TRACE 级别的 SQL 与参数日志在输出前先经过
 * {@link SqlLogDesensitizer} 掩码，其余级别与行为完全一致。这样既保留 SQL 排查能力，
 * 又不会把渠道 config 里的邮箱授权码、AccessKey、Webhook token 打进日志。</p>
 *
 * <p>启用方式（配置在 Nacos 或 application.yaml）：</p>
 * <pre>
 * mybatis:
 *   configuration:
 *     log-impl: com.aidemo.common.logging.DesensitizedSqlLogImpl
 * </pre>
 *
 * @author Bolt
 */
//@AI-GEN:2026-10-22 [NEW] by [GLM] CHB - 自定义 MyBatis Log 实现，SQL 参数日志脱敏
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（P2修脱敏：warn/error 旁路补齐，SQL 异常消息同样可能携带参数值，COD-DATA-02）
public class DesensitizedSqlLogImpl implements Log {

    private final Log delegate;

    public DesensitizedSqlLogImpl(String clazz) {
        this.delegate = new Slf4jImpl(clazz);
    }

    @Override
    public boolean isDebugEnabled() {
        return delegate.isDebugEnabled();
    }

    @Override
    public boolean isTraceEnabled() {
        return delegate.isTraceEnabled();
    }

    @Override
    public void error(String s, Throwable e) {
        delegate.error(SqlLogDesensitizer.desensitize(s), e);
    }

    @Override
    public void error(String s) {
        delegate.error(SqlLogDesensitizer.desensitize(s));
    }

    @Override
    public void debug(String s) {
        delegate.debug(SqlLogDesensitizer.desensitize(s));
    }

    @Override
    public void trace(String s) {
        delegate.trace(SqlLogDesensitizer.desensitize(s));
    }

    @Override
    public void warn(String s) {
        delegate.warn(SqlLogDesensitizer.desensitize(s));
    }
}
