package dev.ledgerline.purchasing;

import java.math.BigDecimal;

import dev.ledgerline.product.Product;
import dev.ledgerline.sales.PricedLine;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

@Entity
public class PurchaseLine implements PricedLine {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private PurchaseOrder purchase;

	private int position;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Product product;

	private BigDecimal quantity;

	private BigDecimal unitCost;

	// Copiée du produit : le taux de TVA ne dépend pas de qui vend ou achète.
	private BigDecimal vatRate;

	protected PurchaseLine() {
	}

	PurchaseLine(PurchaseOrder purchase, int position, Product product, BigDecimal quantity, BigDecimal unitCost) {
		this.purchase = purchase;
		this.position = position;
		this.product = product;
		this.quantity = quantity;
		this.unitCost = unitCost;
		this.vatRate = product.getVatRate();
	}

	public int getPosition() {
		return position;
	}

	public Product getProduct() {
		return product;
	}

	@Override
	public BigDecimal getQuantity() {
		return quantity;
	}

	// Pour Totals, le « prix unitaire » d'un achat est son coût.
	@Override
	public BigDecimal getUnitPrice() {
		return unitCost;
	}

	@Override
	public BigDecimal getVatRate() {
		return vatRate;
	}

}
