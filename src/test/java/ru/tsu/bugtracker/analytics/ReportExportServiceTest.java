package ru.tsu.bugtracker.analytics;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import ru.tsu.bugtracker.analytics.dto.PeriodReportDto;
import ru.tsu.bugtracker.analytics.dto.ReportExportFormat;
import ru.tsu.bugtracker.bug.dto.BugSummaryDto;
import tools.jackson.databind.ObjectMapper;

class ReportExportServiceTest {

	private final ReportExportService service = new ReportExportService(new ObjectMapper());

	@Test
	void export_csv_escapesQuotesAndCommas() {
		PeriodReportDto report = report("Acme, Inc \"Core\"", "He said \"hi\", then left");

		String csv = new String(service.export(report, ReportExportFormat.CSV), StandardCharsets.UTF_8);

		assertTrue(csv.contains("\"Acme, Inc \"\"Core\"\"\""));
		assertTrue(csv.contains("\"He said \"\"hi\"\", then left\""));
	}

	@Test
	void export_json_containsProjectName() {
		PeriodReportDto report = report("Demo Project", "Plain title");

		String json = new String(service.export(report, ReportExportFormat.JSON), StandardCharsets.UTF_8);

		assertTrue(json.contains("\"projectName\""));
		assertTrue(json.contains("Demo Project"));
	}

	@Test
	void export_pdf_startsWithPdfHeader() {
		byte[] pdf = service.export(report("Demo Project", "Plain title"), ReportExportFormat.PDF);

		assertArrayEquals("%PDF".getBytes(StandardCharsets.US_ASCII), Arrays.copyOf(pdf, 4));
	}

	private static PeriodReportDto report(String projectName, String bugTitle) {
		UUID projectId = UUID.randomUUID();
		BugSummaryDto bug = new BugSummaryDto(
				UUID.randomUUID(), projectId, "BUG-1", bugTitle,
				null, null, null, null, null, null, null, null, null, null,
				false, Instant.parse("2026-01-15T10:00:00Z"), null);
		return new PeriodReportDto(
				projectId, projectName, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31),
				1L, 0L, 0L, null, null, List.of(bug));
	}

}
