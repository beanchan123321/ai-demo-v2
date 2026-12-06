package com.aidemo.api.agent.dto;

import com.aidemo.api.agent.entity.AiContentChangeLog;
import com.aidemo.api.agent.entity.AiContentVersion;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;

/**
 * 内容版本管理接口的请求/响应契约。
 */
public final class ContentVersionDtos {

    private ContentVersionDtos() {
    }

    public record QueryReq(String contentType, String contentCode, Integer limit) {
    }

    public record DetailReq(@NotBlank String contentType, @NotBlank String contentCode) {
    }

    public record SaveDraftReq(@NotBlank String contentType,
                               @NotBlank String contentCode,
                               @NotBlank String body,
                               @Size(max = 500) String changeNote) {
    }

    public record VersionReq(@NotBlank String contentType,
                             @NotBlank String contentCode,
                             @NotNull @Min(1) Integer version,
                             @Size(max = 500) String changeNote) {
    }

    public record HistoryReq(@NotBlank String contentType,
                             @NotBlank String contentCode,
                             Integer limit) {
    }

    public record EvictReq(String contentType, String contentCode) {
    }

    public record ContentDetail(String contentType,
                                String contentCode,
                                String effectiveBody,
                                Integer publishedVersion,
                                List<AiContentVersion> versions,
                                List<AiContentChangeLog> history) {
    }

    public record ImportResult(String contentType, int created, Map<String, Integer> versions) {
    }
}
