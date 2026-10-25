package dev.ledgerline.stock;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import dev.ledgerline.product.Product;
import dev.ledgerline.sales.SalesOrder;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

// Un mouvement ne se modifie jamais : pour corriger une erreur, on fait un mouvement inverse.
@Entity
public class StockMove {

	public enum Type { IN, OUT }

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Product product;

	@Enumerated(EnumType.STRING)
	private Type type;

	private BigDecimal quantity;

	private String reason;

	@ManyToOne(fetch = FetchType.LAZY)
	private SalesOrder salesOrder;

	private OffsetDateTime createdAt = OffsetDateTime.now();

	protected StockMove() {
	}

	public StockMove(Product product, Type type, BigDecimal quantity, String reason, SalesOrder salesOrder) {
		this.product = product;
		this.type = type;
		this.quantity = quantity;
		this.reason = reason;
		this.salesOrder = salesOrder;
	}

	public Long getId() {
		return id;
	}

	public Product getProduct() {
		return product;
	}

	public Type getType() {
		return type;
	}

	public BigDecimal getQuantity() {
		return quantity;
	}

	public String getReason() {
		return reason;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

}
