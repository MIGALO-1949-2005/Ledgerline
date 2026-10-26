package dev.ledgerline.invoicing;

import java.math.BigDecimal;

import dev.ledgerline.sales.PricedLine;
import dev.ledgerline.sales.QuoteLine;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

// Copie figée d'une ligne de commande : référence, nom, prix... rien ne pointe vers le produit vivant.
@Entity
public class InvoiceLine implements PricedLine {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Invoice invoice;

	private int position;

	private String reference;

	private String name;

	private String unit;

	private BigDecimal quantity;

	private BigDecimal unitPrice;

	private BigDecimal vatRate;

	protected InvoiceLine() {
	}

	InvoiceLine(Invoice invoice, QuoteLine source, BigDecimal quantity) {
		this.invoice = invoice;
		this.position = source.getPosition();
		this.reference = source.getProduct().getReference();
		this.name = source.getProduct().getName();
		this.unit = source.getProduct().getUnit().name();
		this.quantity = quantity;
		this.unitPrice = source.getUnitPrice();
		this.vatRate = source.getVatRate();
	}

	public int getPosition() {
		return position;
	}

	public String getReference() {
		return reference;
	}

	public String getName() {
		return name;
	}

	public String getUnit() {
		return unit;
	}

	@Override
	public BigDecimal getQuantity() {
		return quantity;
	}

	@Override
	public BigDecimal getUnitPrice() {
		return unitPrice;
	}

	@Override
	public BigDecimal getVatRate() {
		return vatRate;
	}

}
