package dev.ledgerline.purchasing;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

// Un paiement fait à un fournisseur pour l'une de ses factures.
@Entity
public class SupplierPayment {

	public enum Method { VIREMENT, CHEQUE, ESPECES }

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private SupplierInvoice supplierInvoice;

	private BigDecimal amount;

	private LocalDate paidOn;

	@Enumerated(EnumType.STRING)
	private Method method;

	private String reference;

	protected SupplierPayment() {
	}

	SupplierPayment(SupplierInvoice supplierInvoice, BigDecimal amount, LocalDate paidOn, Method method, String reference) {
		this.supplierInvoice = supplierInvoice;
		this.amount = amount;
		this.paidOn = paidOn;
		this.method = method;
		this.reference = reference;
	}

	public Long getId() {
		return id;
	}

	public SupplierInvoice getSupplierInvoice() {
		return supplierInvoice;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public LocalDate getPaidOn() {
		return paidOn;
	}

	public Method getMethod() {
		return method;
	}

	public String getReference() {
		return reference;
	}

}
