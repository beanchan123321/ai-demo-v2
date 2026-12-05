package com.aidemo.api.agent.config;

import com.aidemo.api.agent.dto.AgentSaveReq;
import com.aidemo.api.agent.dto.SkillSaveReq;
import jakarta.validation.Configuration;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DTO 校验文案回归：注解只写消息键，正文来自 {@code ai-agent.validation-messages}。
 *
 * <p>两个方向都要守住：
 * <ul>
 *   <li>运行时：校验器真的能把 {@code {validation-xxx}} 解析成配置里的中文；</li>
 *   <li>静态：dto 包里出现的每个消息键都能在 application.yaml 找到，避免新增 DTO 漏配。</li>
 * </ul>
 */
class AgentValidationMessageTest {

    private static final Pattern MESSAGE_KEY = Pattern.compile("message\\s*=\\s*\"\\{(validation-[^\"]+)}\"");
    private static final Path DTO_DIR = Path.of("src/main/java/com/aidemo/api/agent/dto");

    @Test
    void beanValidationShouldRenderConfiguredChineseMessages() {
        AiAgentProperties properties = AgentPropertiesFixture.fromApplicationYaml();
        Validator validator = validatorWith(properties);

        Set<ConstraintViolation<AgentSaveReq>> agentViolations = validator.validate(new AgentSaveReq());
        Set<String> agentMessages = messages(agentViolations);
        assertTrue(agentMessages.contains("code 不能为空"), agentMessages.toString());
        assertTrue(agentMessages.contains("name 不能为空"), agentMessages.toString());
        assertTrue(agentMessages.contains("description 不能为空"), agentMessages.toString());
        assertTrue(agentMessages.contains("systemPrompt 不能为空"), agentMessages.toString());
        agentMessages.forEach(message ->
                assertFalse(message.startsWith("{validation-"), "消息键未被解析：" + message));

        Set<ConstraintViolation<SkillSaveReq>> skillViolations = validator.validate(new SkillSaveReq());
        assertTrue(messages(skillViolations).contains("instructionsMd 不能为空"));
    }

    @Test
    void everyDtoMessageKeyShouldExistInApplicationYaml() throws IOException {
        AiAgentProperties properties = AgentPropertiesFixture.fromApplicationYaml();
        Set<String> keys = scanKeys(DTO_DIR);

        assertFalse(keys.isEmpty(), "dto 包里必须能扫描到消息键；路径不对会导致本测试失去意义");
        List<String> missing = keys.stream()
                .filter(key -> properties.resolveValidationMessage(key).isEmpty())
                .sorted()
                .toList();
        assertTrue(missing.isEmpty(), "以下消息键缺少配置：" + missing);
    }

    @Test
    void startupValidatorShouldRejectMissingMessageText() {
        AiAgentProperties properties = AgentPropertiesFixture.fromApplicationYaml();
        properties.getValidationMessages().remove("validation-agent-code-required");

        IllegalStateException ex = org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> new AiAgentConfigValidator(properties).afterPropertiesSet());

        assertTrue(ex.getMessage().contains("ai-agent.validation-messages.validation-agent-code-required"),
                ex.getMessage());
    }

    private static Validator validatorWith(AiAgentProperties properties) {
        Configuration<?> configuration = Validation.byDefaultProvider().configure();
        new AiAgentValidationMessageCustomizer(properties).customize(configuration);
        return configuration.buildValidatorFactory().getValidator();
    }

    private static Set<String> messages(Set<? extends ConstraintViolation<?>> violations) {
        Set<String> messages = new LinkedHashSet<>();
        violations.forEach(violation -> messages.add(violation.getMessage()));
        return messages;
    }

    private static Set<String> scanKeys(Path dir) throws IOException {
        Set<String> keys = new LinkedHashSet<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                Matcher matcher = MESSAGE_KEY.matcher(Files.readString(file, StandardCharsets.UTF_8));
                while (matcher.find()) {
                    keys.add(matcher.group(1));
                }
            }
        }
        return keys;
    }
}
