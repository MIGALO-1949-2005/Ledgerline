package dev.ledgerline.bank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import dev.ledgerline.bank.StatementCsv.InvalidStatement;
import dev.ledgerline.bank.StatementCsv.Line;

class StatementCsvTests {

	@Test
	void readsAFrenchBankExportWithHeaderBomAndQuotes() {
		String csv = "﻿Date;Libellé;Montant\r\n"
				+ "31/10/2026;VIR RECU CLIENT EXEMPLE;1 234,56\r\n"
				+ "\r\n"
				+ "2026-10-30;\"FRAIS ; TENUE DE COMPTE\";-12,50\r\n"
				+ "29/10/2026;\"REMISE CHQ \"\"EXEMPLE\"\"\";1.000,00\r\n"
				+ "28/10/2026;PRLV EXEMPLE;-99.9\n";

		assertThat(StatementCsv.parse(csv)).containsExactly(
				new Line(LocalDate.of(2026, 10, 31), "VIR RECU CLIENT EXEMPLE", new BigDecimal("1234.56")),
				new Line(LocalDate.of(2026, 10, 30), "FRAIS ; TENUE DE COMPTE", new BigDecimal("-12.50")),
				new Line(LocalDate.of(2026, 10, 29), "REMISE CHQ \"EXEMPLE\"", new BigDecimal("1000.00")),
				new Line(LocalDate.of(2026, 10, 28), "PRLV EXEMPLE", new BigDecimal("-99.90")));
	}

	@Test
	void aNonBreakingSpaceIsAThousandsSeparator() {
		assertThat(StatementCsv.parse("01/10/2026;X;-2 500,00").get(0).amount()).isEqualByComparingTo("-2500.00");
	}

	@Test
	void eachErrorNamesItsLine() {
		assertThatThrownBy(() -> StatementCsv.parse("Date;Libellé;Montant\n01/10/2026;OK;1,00\n32/10/2026;X;1,00"))
			.isInstanceOf(InvalidStatement.class).hasMessage("Ligne 3 : date « 32/10/2026 » illisible (31/10/2026 ou 2026-10-31).");
		assertThatThrownBy(() -> StatementCsv.parse("01/10/2026;X;abc")).hasMessageContaining("Ligne 1 : montant « abc » illisible");
		assertThatThrownBy(() -> StatementCsv.parse("01/10/2026;X;0,00")).hasMessageContaining("invalide (non nul");
		assertThatThrownBy(() -> StatementCsv.parse("01/10/2026;X;1,234")).hasMessageContaining("2 décimales au plus");
		assertThatThrownBy(() -> StatementCsv.parse("01/10/2026;X")).hasMessageContaining("3 colonnes attendues");
		assertThatThrownBy(() -> StatementCsv.parse("01/10/2026; ;1,00")).hasMessageContaining("libellé vide");
		assertThatThrownBy(() -> StatementCsv.parse("Date;Libellé;Montant\n\n")).hasMessage("Le relevé ne contient aucune opération.");
	}

}
