package dev.ledgerline.accounting;

import java.math.BigDecimal;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

// Une ligne d'écriture : un compte, et un montant au débit OU au crédit.
@Entity
public class JournalLine {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private JournalEntry entry;

	private int position;

	private String accountCode;

	private BigDecimal debit;

	private BigDecimal credit;

	protected JournalLine() {
	}

	JournalLine(JournalEntry entry, int position, String accountCode, BigDecimal debit, BigDecimal credit) {
		this.entry = entry;
		this.position = position;
		this.accountCode = accountCode;
		this.debit = debit;
		this.credit = credit;
	}

	public Long getId() {
		return id;
	}

	public String getAccountCode() {
		return accountCode;
	}

	public BigDecimal getDebit() {
		return debit;
	}

	public BigDecimal getCredit() {
		return credit;
	}

}
