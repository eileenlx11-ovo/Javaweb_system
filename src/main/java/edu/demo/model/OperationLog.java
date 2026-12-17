package edu.demo.model;

public record OperationLog(
        long id,
        long createdAt,
        String operatorId,
        String operatorName,
        String operatorRole,
        String action,
        String httpMethod,
        String requestUri,
        String clientIp,
        int statusCode,
        String result,
        long durationMs,
        String detail
) { }
