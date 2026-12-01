package ru.tsu.bugtracker.analytics;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.stereotype.Service;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

import ru.tsu.bugtracker.analytics.dto.PeriodReportDto;
import ru.tsu.bugtracker.analytics.dto.ReportExportFormat;
import ru.tsu.bugtracker.bug.dto.BugSummaryDto;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Exports period analytics reports as JSON, CSV or PDF documents.
 */
@Service
public class ReportExportService {

	private static final char UTF_8_BOM = '\uFEFF';

	private static final String[] CSV_HEADERS = { "Key", "Title", "Status", "Priority", "Assignee", "CreatedAt" };

	private static final String[] PDF_HEADERS = { "Key", "Title", "Status", "Priority", "Assignee" };

	private final ObjectMapper objectMapper;

	public ReportExportService(ObjectMapper objectMapper) {
		this.objectMapper = objectMapper;
	}

	/**
	 * Exports the given report in the requested format.
	 *
	 * @param report report to export
	 * @param format target format
	 * @return serialized report
	 */
	public byte[] export(PeriodReportDto report, ReportExportFormat format) {
		if (report == null) {
			throw new IllegalArgumentException("Report must not be null");
		}
		if (format == null) {
			throw new IllegalArgumentException("Export format must not be null");
		}
		return switch (format) {
			case JSON -> exportJson(report);
			case CSV -> exportCsv(report);
			case PDF -> exportPdf(report);
		};
	}

	private byte[] exportJson(PeriodReportDto report) {
		try {
			return this.objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(report);
		}
		catch (JacksonException ex) {
			throw new IllegalStateException("Failed to export report to JSON", ex);
		}
	}

	private byte[] exportCsv(PeriodReportDto report) {
		StringBuilder csv = new StringBuilder();
		csv.append(UTF_8_BOM);

		appendCsvRow(csv, "Project", report.projectName());
		appendCsvRow(csv, "Period", formatPeriod(report.from(), report.to()));
		appendCsvRow(csv, "Created", Long.toString(report.createdCount()));
		appendCsvRow(csv, "Closed", Long.toString(report.closedCount()));
		appendCsvRow(csv, "Reopened", Long.toString(report.reopenedCount()));
		csv.append('\n');

		appendCsvRow(csv, CSV_HEADERS);
		for (BugSummaryDto bug : bugs(report)) {
			appendCsvRow(csv,
					bug.key(),
					bug.title(),
					bug.status() == null ? "" : bug.status().name(),
					bug.priority() == null ? "" : bug.priority().name(),
					bug.assignee() == null ? "" : bug.assignee().fullName(),
					formatInstant(bug.createdAt()));
		}

		return csv.toString().getBytes(StandardCharsets.UTF_8);
	}

	private byte[] exportPdf(PeriodReportDto report) {
		Document document = new Document(PageSize.A4.rotate(), 36, 36, 36, 36);
		ByteArrayOutputStream output = new ByteArrayOutputStream();

		try {
			PdfWriter.getInstance(document, output);
			document.open();

			Font titleFont = FontFactory.getFont(FontFactory.HELVETICA, 16, Font.BOLD);
			Font subtitleFont = FontFactory.getFont(FontFactory.HELVETICA, 11, Font.NORMAL);
			Font headerFont = FontFactory.getFont(FontFactory.HELVETICA, 10, Font.BOLD);
			Font cellFont = FontFactory.getFont(FontFactory.HELVETICA, 9, Font.NORMAL);

			String projectName = report.projectName() == null ? "" : report.projectName();
			document.add(new Paragraph(projectName, titleFont));
			document.add(new Paragraph("Period: " + formatPeriod(report.from(), report.to()), subtitleFont));
			document.add(new Paragraph(
					"Created: " + report.createdCount()
							+ "    Closed: " + report.closedCount()
							+ "    Reopened: " + report.reopenedCount(),
					subtitleFont));
			document.add(new Paragraph(" "));

			PdfPTable table = new PdfPTable(PDF_HEADERS.length);
			table.setWidthPercentage(100);
			table.setWidths(new float[] { 1.5f, 5f, 1.7f, 1.7f, 3f });

			for (String header : PDF_HEADERS) {
				table.addCell(pdfCell(header, headerFont, true));
			}

			for (BugSummaryDto bug : bugs(report)) {
				table.addCell(pdfCell(bug.key(), cellFont, false));
				table.addCell(pdfCell(bug.title(), cellFont, false));
				table.addCell(pdfCell(bug.status() == null ? "" : bug.status().name(), cellFont, false));
				table.addCell(pdfCell(bug.priority() == null ? "" : bug.priority().name(), cellFont, false));
				table.addCell(pdfCell(
						bug.assignee() == null ? "" : bug.assignee().fullName(),
						cellFont,
						false));
			}

			document.add(table);
			document.close();
			return output.toByteArray();
		}
		catch (DocumentException ex) {
			throw new IllegalStateException("Failed to export report to PDF", ex);
		}
	}

	private static void appendCsvRow(StringBuilder csv, String... values) {
		for (int i = 0; i < values.length; i++) {
			if (i > 0) {
				csv.append(',');
			}
			csv.append(escapeCsv(values[i]));
		}
		csv.append('\n');
	}

	private static String escapeCsv(String value) {
		if (value == null || value.isEmpty()) {
			return "";
		}
		boolean needsQuoting = value.indexOf(',') >= 0
				|| value.indexOf('"') >= 0
				|| value.indexOf('\n') >= 0
				|| value.indexOf('\r') >= 0;
		if (!needsQuoting) {
			return value;
		}
		return '"' + value.replace("\"", "\"\"") + '"';
	}

	private static PdfPCell pdfCell(String value, Font font, boolean header) {
		PdfPCell cell = new PdfPCell(new Phrase(value == null ? "" : value, font));
		cell.setPadding(4f);
		if (header) {
			cell.setBackgroundColor(new Color(230, 230, 230));
		}
		return cell;
	}

	private static List<BugSummaryDto> bugs(PeriodReportDto report) {
		return report.bugs() == null ? List.of() : report.bugs();
	}

	private static String formatPeriod(LocalDate from, LocalDate to) {
		return (from == null ? "" : from.toString()) + " - " + (to == null ? "" : to.toString());
	}

	private static String formatInstant(Instant instant) {
		return instant == null ? "" : DateTimeFormatter.ISO_INSTANT.format(instant);
	}

}
