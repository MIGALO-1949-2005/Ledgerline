package dev.ledgerline.manufacturing;

import java.math.BigDecimal;

import dev.ledgerline.product.Product;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

// Besoin total en un composant pour TOUT l'ordre (ex. 8 vis × 10 panneaux = 80 vis).
@Entity
public class ManufacturingLine {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private ManufacturingOrder manufacturingOrder;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Product component;

	private BigDecimal quantity;

	protected ManufacturingLine() {
	}

	ManufacturingLine(ManufacturingOrder order, Product component, BigDecimal quantity) {
		this.manufacturingOrder = order;
		this.component = component;
		this.quantity = quantity;
	}

	public Product getComponent() {
		return component;
	}

	public BigDecimal getQuantity() {
		return quantity;
	}

}
