package com.aidemo.api.kb.base.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 文档自动切片请求：传入原文后按句末对齐自动切分并生成前后上下文窗口。
 */
public record AutoChunkReq(
        String rawText,
        @Min(value = 50, message = "切片长度不能小于 50")
        @Max(value = 4000, message = "切片长度不能超过 4000")
        Integer chunkSize,
        @DecimalMin(value = "0.0", message = "上下文比例不能小于 0")
        @DecimalMax(value = "1.0", message = "上下文比例不能超过 1")
        Double contextRatio
) {}
