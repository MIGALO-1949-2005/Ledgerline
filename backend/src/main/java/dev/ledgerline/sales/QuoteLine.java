package dev.ledgerline.sales;

import java.math.BigDecimal;

import dev.ledgerline.product.Product;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

@Entity
public class QuoteLine implements PricedLine {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Quote quote;

	private int position;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Product product;

	private BigDecimal quantity;

	// Copiés du produit à la création : le devis garde le prix promis au client.
	private BigDecimal unitPrice;

	private BigDecimal vatRate;

	protected QuoteLine() {
	}

	public QuoteLine(Product product, BigDecimal quantity) {
		this.product = product;
		this.quantity = quantity;
		this.unitPrice = product.getUnitPrice();
		this.vatRate = product.getVatRate();
	}

	void attachTo(Quote quote, int position) {
		this.quote = quote;
		this.position = position;
	}

	public Long getId() {
		return id;
	}

	public int getPosition() {
		return position;
	}

	public Product getProduct() {
		return product;
	}

	public BigDecimal getQuantity() {
		return quantity;
	}

	public BigDecimal getUnitPrice() {
		return unitPrice;
	}

	public BigDecimal getVatRate() {
		return vatRate;
	}

}
