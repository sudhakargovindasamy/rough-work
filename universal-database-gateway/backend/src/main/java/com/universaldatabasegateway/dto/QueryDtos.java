package com.universaldatabasegateway.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class QueryDtos {
    private QueryDtos() {}

    public record ExecuteQueryRequest(
            @NotBlank(message = "SQL query is required.")
            @Size(max = 50000, message = "SQL query exceeds maximum length of 50,000 characters.")
            String sql,

            @Min(1) @Max(5000)
            Integer maxRows,

            @Min(1) @Max(120)
            Integer timeoutSeconds,

            boolean confirmWrite
    ) {}

    public record QueryResultDto(
            String statementType,
            List<String> columns,
            List<String> columnTypes,
            List<List<Object>> rows,
            int rowCount,
            int affectedRows,
            boolean truncated,
            long executionTimeMs,
            String message
    ) {}

    public record QueryHistoryDto(
            UUID id,
            UUID connectionId,
            String sqlText,
            String statementType,
            String status,
            int rowCount,
            long executionTimeMs,
            String errorMessage,
            Instant executedAt
    ) {}
}
