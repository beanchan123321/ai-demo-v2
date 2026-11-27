package com.aidemo.api.kb.base.dto;

/**
 * 文档自动切片请求：仅接收原文，切片大小/重叠/窗口扩展等策略统一由后端配置驱动。
 */
public record AutoChunkReq(String rawText) {}
