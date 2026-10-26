package dev.ledgerline.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import dev.ledgerline.accounting.JournalEntry.Journal;
import dev.ledgerline.accounting.JournalEntry.SourceType;

// Tests purs : l'invariant de la partie double, sans base de données.
class JournalEntryTests {

	private static JournalEntry entry() {
		return new JournalEntry(Journal.VT, LocalDate.of(2026, 10, 1), "Test", SourceType.FACTURE, 1L);
	}

	@Test
	void aBalancedEntryPasses() {
		JournalEntry e = entry().debit("3421", new BigDecimal("120.00"))
			.credit("7111", new BigDecimal("100.00"))
			.credit("4455", new BigDecimal("20.00"))
			.checked();
		assertThat(e.getLines()).hasSize(3);
	}

	@Test
	void anUnbalancedEntryIsRefused() {
		JournalEntry e = entry().debit("3421", new BigDecimal("120.00")).credit("7111", new BigDecimal("100.00"));
		assertThatThrownBy(e::checked).isInstanceOf(IllegalStateException.class).hasMessageContaining("déséquilibrée");
	}

	@Test
	void zeroAmountsWriteNoLine() {
		// Produit exonéré (TVA 0 %) : pas de ligne de TVA à 0, l'écriture a deux lignes.
		JournalEntry e = entry().debit("3421", new BigDecimal("100.00"))
			.credit("7111", new BigDecimal("100.00"))
			.credit("4455", BigDecimal.ZERO.setScale(2))
			.checked();
		assertThat(e.getLines()).extracting(JournalLine::getAccountCode).containsExactly("3421", "7111");
	}

	@Test
	void aSingleLineIsNotAnEntry() {
		assertThatThrownBy(() -> entry().debit("3421", BigDecimal.ONE).checked()).isInstanceOf(IllegalStateException.class);
	}

}
