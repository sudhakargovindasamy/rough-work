package com.universaldatabasegateway.dto;

import java.util.List;

public final class ExplorerDtos {
    private ExplorerDtos() {}

    public record TableSummaryDto(
            String catalog,
            String schema,
            String name,
            String type,
            String remarks
    ) {}

    public record ColumnMetadataDto(
            String name,
            String dataType,
            int size,
            int decimalDigits,
            boolean nullable,
            boolean primaryKey,
            String defaultValue,
            String remarks
    ) {}

    public record ForeignKeyDto(
            String name,
            String columnName,
            String referencedSchema,
            String referencedTable,
            String referencedColumn
    ) {}

    public record IndexDto(
            String name,
            String columnName,
            boolean unique,
            int ordinalPosition
    ) {}

    public record TableMetadataDto(
            String catalog,
            String schema,
            String tableName,
            List<ColumnMetadataDto> columns,
            List<String> primaryKeys,
            List<ForeignKeyDto> foreignKeys,
            List<IndexDto> indexes
    ) {}

    public record TableDataPageDto(
            String tableName,
            List<String> columns,
            List<String> columnTypes,
            List<List<Object>> rows,
            int page,
            int size,
            long totalRows,
            long executionTimeMs
    ) {}
}
