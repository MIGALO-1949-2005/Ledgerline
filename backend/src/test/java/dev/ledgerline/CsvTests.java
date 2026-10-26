package dev.ledgerline;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CsvTests {

	@Test
	void plainTextStaysAsIs() {
		assertThat(Csv.cell("Client Alpha")).isEqualTo("Client Alpha");
		assertThat(Csv.cell(null)).isEmpty();
	}

	@Test
	void separatorsAndQuotesAreEscaped() {
		assertThat(Csv.cell("Alpha; Beta")).isEqualTo("\"Alpha; Beta\"");
		assertThat(Csv.cell("Le \"Gamma\"")).isEqualTo("\"Le \"\"Gamma\"\"\"");
	}

	@Test
	void formulasAreNeutralised() {
		assertThat(Csv.cell("=HYPERLINK(\"http://x\")")).startsWith("\"'=HYPERLINK");
		assertThat(Csv.cell("+33")).isEqualTo("'+33");
		assertThat(Csv.cell("@SUM(A1)")).isEqualTo("'@SUM(A1)");
	}

}
