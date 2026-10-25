package dev.ledgerline.manufacturing;

import java.math.BigDecimal;

import dev.ledgerline.product.Product;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

// Une ligne de nomenclature : « 1 unité de product demande `quantity` de component ».
@Entity
public class BomLine {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Product product;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Product component;

	private BigDecimal quantity;

	protected BomLine() {
	}

	BomLine(Product product, Product component, BigDecimal quantity) {
		this.product = product;
		this.component = component;
		this.quantity = quantity;
	}

	public Product getProduct() {
		return product;
	}

	public Product getComponent() {
		return component;
	}

	public BigDecimal getQuantity() {
		return quantity;
	}

}
