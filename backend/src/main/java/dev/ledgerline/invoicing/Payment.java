package dev.ledgerline.invoicing;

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

@Entity
public class Payment {

	public enum Method { VIREMENT, CHEQUE, ESPECES, CARTE }

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Invoice invoice;

	private BigDecimal amount;

	private LocalDate paidOn;

	@Enumerated(EnumType.STRING)
	private Method method;

	private String reference;

	protected Payment() {
	}

	Payment(Invoice invoice, BigDecimal amount, LocalDate paidOn, Method method, String reference) {
		this.invoice = invoice;
		this.amount = amount;
		this.paidOn = paidOn;
		this.method = method;
		this.reference = reference;
	}

	public Long getId() {
		return id;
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
