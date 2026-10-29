package dev.ledgerline.bank;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

// Une opération du relevé de la banque. Elle ne se modifie pas ; seul son pointage changera (étape 18b).
@Entity
public class BankStatementLine {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private LocalDate valueDate;

	private String label;

	private BigDecimal amount;

	// La ligne 5141 avec laquelle elle est pointée ; null = pas encore pointée.
	private Long journalLineId;

	protected BankStatementLine() {
	}

	BankStatementLine(LocalDate valueDate, String label, BigDecimal amount) {
		this.valueDate = valueDate;
		this.label = label;
		this.amount = amount;
	}

	void match(Long journalLineId) {
		this.journalLineId = journalLineId;
	}

	void unmatch() {
		this.journalLineId = null;
	}

	public Long getId() {
		return id;
	}

	public LocalDate getValueDate() {
		return valueDate;
	}

	public String getLabel() {
		return label;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public Long getJournalLineId() {
		return journalLineId;
	}

}
