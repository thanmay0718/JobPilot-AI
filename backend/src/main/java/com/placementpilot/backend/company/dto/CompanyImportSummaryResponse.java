package com.placementpilot.backend.company.dto;

import java.util.List;

/**
 * Detailed summary returned by the company seed CSV importer (dry-run or live import).
 */
public record CompanyImportSummaryResponse(
        boolean dryRun,
        int totalRows,
        int validRows,
        int insertedCompanies,
        int updatedCompanies,
        int skippedDuplicates,
        int invalidRows,
        int missingCareersUrls,
        int companiesNeedingManualVerification,
        List<RowError> rowErrors
) {
    public record RowError(
            int rowNumber,
            String companyId,
            String reason
    ) {
    }
}
