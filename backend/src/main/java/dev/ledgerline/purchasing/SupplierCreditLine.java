package dev.ledgerline.purchasing;

import java.math.BigDecimal;

import dev.ledgerline.sales.PricedLine;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

// Une quantité retournée d'une ligne de l'achat : au coût et au taux de TVA de cette ligne.
@Entity
public class SupplierCreditLine implements PricedLine {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private SupplierCreditNote creditNote;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private PurchaseLine purchaseLine;

	private BigDecimal quantity;

	protected SupplierCreditLine() {
	}

	SupplierCreditLine(SupplierCreditNote creditNote, PurchaseLine purchaseLine, BigDecimal quantity) {
		this.creditNote = creditNote;
		this.purchaseLine = purchaseLine;
		this.quantity = quantity;
	}

	public PurchaseLine getPurchaseLine() {
		return purchaseLine;
	}

	@Override
	public BigDecimal getQuantity() {
		return quantity;
	}

	@Override
	public BigDecimal getUnitPrice() {
		return purchaseLine.getUnitPrice();
	}

	@Override
	public BigDecimal getVatRate() {
		return purchaseLine.getVatRate();
	}

}
