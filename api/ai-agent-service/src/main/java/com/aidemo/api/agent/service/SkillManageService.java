package com.aidemo.api.agent.service;

import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.config.AiAgentProperties.ErrorMessages;
import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.dto.SkillDetailVO;
import com.aidemo.api.agent.dto.SkillSaveReq;
import com.aidemo.api.agent.entity.AiSkill;
import com.aidemo.api.agent.mapper.AiSkillMapper;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 业务 Skill 管理服务（仅支持声明式 Markdown SOP + 平台 Tool 绑定，严禁执行任意脚本）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SkillManageService {

    private final AiSkillMapper skillMapper;
    private final SnowflakeIdGenerator idGenerator;
    private final AgentErrorMessages errors;
    private final ContentVersionService contentVersionService;

    public List<SkillDetailVO> list(AgentDtos.SkillQueryReq req) {
        long tenantId = TenantContext.require().tenantId();
        String keyword = req != null ? req.keyword() : null;
        String status = req != null ? req.status() : null;
        return skillMapper.list(tenantId, keyword, status).stream()
                .map(s -> toDetail(tenantId, s))
                .toList();
    }

    public SkillDetailVO detail(long id) {
        long tenantId = TenantContext.require().tenantId();
        AiSkill skill = skillMapper.findById(tenantId, id);
        if (skill == null) {
            throw errors.error(404, ErrorMessages.SKILL_NOT_FOUND);
        }
        return toDetail(tenantId, skill);
    }

    @Transactional(rollbackFor = Exception.class)
    public SkillDetailVO create(SkillSaveReq req) {
        long tenantId = TenantContext.require().tenantId();
        if (skillMapper.findByCode(tenantId, req.getCode().trim()) != null) {
            throw errors.error(400, ErrorMessages.SKILL_CODE_EXISTS, "code", req.getCode());
        }
        AiSkill entity = new AiSkill();
        entity.setId(idGenerator.nextId());
        entity.setTenantId(tenantId);
        entity.setCode(req.getCode().trim());
        entity.setName(req.getName().trim());
        entity.setDescription(req.getDescription().trim());
        entity.setInstructionsMd(req.getInstructionsMd());
        entity.setVersion(1);
        entity.setStatus("DRAFT");
        entity.setVisibility(VISIBILITY_PUBLIC.equalsIgnoreCase(req.getVisibility()) ? VISIBILITY_PUBLIC : "TENANT");
        skillMapper.insert(entity);
        syncToolRels(tenantId, entity.getId(), req.getToolCodes());
        log.info("创建业务Skill: tenantId={}, id={}, code={}", tenantId, entity.getId(), entity.getCode());
        return detail(entity.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public SkillDetailVO update(SkillSaveReq req) {
        if (req.getId() == null) {
            throw errors.error(400, ErrorMessages.ID_REQUIRED);
        }
        long tenantId = TenantContext.require().tenantId();
        AiSkill existing = skillMapper.findById(tenantId, req.getId());
        if (existing == null) {
            throw errors.error(404, ErrorMessages.SKILL_NOT_FOUND);
        }
        existing.setName(req.getName().trim());
        existing.setDescription(req.getDescription().trim());
        existing.setInstructionsMd(req.getInstructionsMd());
        existing.setVisibility(VISIBILITY_PUBLIC.equalsIgnoreCase(req.getVisibility()) ? VISIBILITY_PUBLIC : "TENANT");
        skillMapper.update(existing);
        syncToolRels(tenantId, existing.getId(), req.getToolCodes());
        if ("PUBLISHED".equalsIgnoreCase(existing.getStatus())) {
            syncInstructions(tenantId, existing);
        }
        log.info("更新业务Skill: tenantId={}, id={}, code={}", tenantId, existing.getId(), existing.getCode());
        return detail(existing.getId());
    }

    public SkillDetailVO publish(long id) {
        long tenantId = TenantContext.require().tenantId();
        if (skillMapper.publish(tenantId, id) == 0) {
            throw errors.error(404, ErrorMessages.SKILL_NOT_FOUND);
        }
        AiSkill published = skillMapper.findById(tenantId, id);
        if (published != null) {
            syncInstructions(tenantId, published);
        }
        log.info("发布业务Skill: tenantId={}, id={}", tenantId, id);
        return detail(id);
    }

    public void delete(long id) {
        long tenantId = TenantContext.require().tenantId();
        if (skillMapper.softDelete(tenantId, id) == 0) {
            throw errors.error(404, ErrorMessages.SKILL_NOT_FOUND);
        }
        log.info("删除业务Skill: tenantId={}, id={}", tenantId, id);
    }

    /**
     * 导入标准 SKILL.md（YAML frontmatter + Markdown 正文）。
     */
    @Transactional(rollbackFor = Exception.class)
    public SkillDetailVO importSkillMd(String markdown) {
        ParsedSkillMd parsed = parseSkillMd(markdown);
        long tenantId = TenantContext.require().tenantId();
        AiSkill existing = skillMapper.findByCode(tenantId, parsed.code());
        SkillSaveReq req = new SkillSaveReq();
        req.setCode(parsed.code());
        req.setName(parsed.name());
        req.setDescription(parsed.description());
        req.setInstructionsMd(parsed.body());
        req.setToolCodes(parsed.tools());
        if (existing != null) {
            req.setId(existing.getId());
            return update(req);
        }
        return create(req);
    }

    public String exportSkillMd(long id) {
        SkillDetailVO vo = detail(id);
        StringBuilder sb = new StringBuilder();
        sb.append("---\n");
        sb.append("code: ").append(vo.getCode()).append('\n');
        sb.append("name: ").append(vo.getName()).append('\n');
        sb.append("description: ").append(vo.getDescription().replace('\n', ' ')).append('\n');
        if (vo.getToolCodes() != null && !vo.getToolCodes().isEmpty()) {
            sb.append("tools: ").append(String.join(", ", vo.getToolCodes())).append('\n');
        }
        sb.append("---\n\n");
        sb.append(vo.getInstructionsMd());
        return sb.toString();
    }

    public record ParsedSkillMd(String code, String name, String description, List<String> tools, String body) {}

    public ParsedSkillMd parseSkillMd(String markdown) {
        if (markdown == null || !markdown.trim().startsWith("---")) {
            throw errors.error(400, ErrorMessages.SKILL_MD_FRONTMATTER_REQUIRED);
        }
        String normalized = markdown.replace("\r\n", "\n").trim();
        int secondDash = normalized.indexOf("\n---", 3);
        if (secondDash < 0) {
            throw errors.error(400, ErrorMessages.SKILL_MD_FRONTMATTER_UNCLOSED);
        }
        String frontmatter = normalized.substring(3, secondDash).trim();
        String body = normalized.substring(secondDash + 4).trim();
        if (body.isEmpty()) {
            throw errors.error(400, ErrorMessages.SKILL_MD_BODY_REQUIRED);
        }
        Map<String, String> meta = parseFrontmatter(frontmatter);
        String name = meta.getOrDefault("name", "");
        String description = meta.getOrDefault("description", "");
        String code = meta.getOrDefault("code", name.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("(^-)|(-$)", ""));
        if (name.isBlank() || description.isBlank() || code.isBlank()) {
            throw errors.error(400, ErrorMessages.SKILL_MD_META_REQUIRED);
        }
        List<String> tools = parseToolsList(meta.getOrDefault("tools", ""));
        return new ParsedSkillMd(code, name, description, tools, body);
    }

    private static final String VISIBILITY_PUBLIC = "PUBLIC";

    private static Map<String, String> parseFrontmatter(String frontmatter) {
        Map<String, String> meta = new LinkedHashMap<>();
        for (String line : frontmatter.split("\n")) {
            int colon = line.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String k = line.substring(0, colon).trim().toLowerCase();
            String v = line.substring(colon + 1).trim();
            if ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'"))) {
                v = v.substring(1, v.length() - 1);
            }
            meta.put(k, v);
        }
        return meta;
    }

    private static List<String> parseToolsList(String toolsRaw) {
        List<String> tools = new ArrayList<>();
        if (toolsRaw.isBlank()) {
            return tools;
        }
        String cleaned = toolsRaw.replace("[", "").replace("]", "");
        Arrays.stream(cleaned.split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(tools::add);
        return tools;
    }

    private void syncToolRels(long tenantId, long skillId, List<String> toolCodes) {
        skillMapper.deleteToolRels(tenantId, skillId);
        if (toolCodes != null) {
            for (String code : toolCodes.stream().map(String::trim).filter(s -> !s.isEmpty()).distinct().toList()) {
                skillMapper.insertToolRel(idGenerator.nextId(), tenantId, skillId, code);
            }
        }
    }

    private SkillDetailVO toDetail(long tenantId, AiSkill skill) {
        SkillDetailVO vo = new SkillDetailVO();
        BeanUtils.copyProperties(skill, vo);
        if (contentVersionService != null) {
            vo.setInstructionsMd(contentVersionService.resolve(tenantId,
                    ContentVersionService.TYPE_SKILL_INSTRUCTION, skill.getCode(), skill.getInstructionsMd()));
        }
        vo.setToolCodes(skillMapper.listToolCodes(tenantId, skill.getId()));
        return vo;
    }

    private void syncInstructions(long tenantId, AiSkill skill) {
        if (contentVersionService == null) {
            return;
        }
        contentVersionService.syncPublishedBody(tenantId, ContentVersionService.TYPE_SKILL_INSTRUCTION,
                skill.getCode(), skill.getInstructionsMd(), TenantContext.require().username());
    }
}
