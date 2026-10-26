package dev.ledgerline.invoicing;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToOne;

// Un avoir reprend les montants de la facture qu'il annule. Comme une facture, il ne change plus jamais.
@Entity
public class CreditNote {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@OneToOne(fetch = FetchType.LAZY, optional = false)
	private Invoice invoice;

	private LocalDate issuedOn;

	private String reason;

	private BigDecimal totalExclVat;

	private BigDecimal totalVat;

	private BigDecimal totalInclVat;

	protected CreditNote() {
	}

	CreditNote(Invoice invoice, LocalDate issuedOn, String reason) {
		this.invoice = invoice;
		this.issuedOn = issuedOn;
		this.reason = reason;
		this.totalExclVat = invoice.getTotalExclVat();
		this.totalVat = invoice.getTotalVat();
		this.totalInclVat = invoice.getTotalInclVat();
	}

	public String number() {
		return "AV-%05d".formatted(id);
	}

	public Long getId() {
		return id;
	}

	public LocalDate getIssuedOn() {
		return issuedOn;
	}

	public String getReason() {
		return reason;
	}

	public BigDecimal getTotalExclVat() {
		return totalExclVat;
	}

	public BigDecimal getTotalVat() {
		return totalVat;
	}

	public BigDecimal getTotalInclVat() {
		return totalInclVat;
	}

}
