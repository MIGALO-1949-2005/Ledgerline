package dev.ledgerline.stock;

import java.math.BigDecimal;

import dev.ledgerline.product.Product;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

// Un produit compté : stock théorique (calculé par l'appli), stock compté, et coût moyen du moment.
@Entity
public class InventoryLine {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Inventory inventory;

	private int position;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Product product;

	private BigDecimal expected;

	private BigDecimal counted;

	private BigDecimal unitCost;

	protected InventoryLine() {
	}

	InventoryLine(Inventory inventory, int position, Product product, BigDecimal expected, BigDecimal counted,
			BigDecimal unitCost) {
		this.inventory = inventory;
		this.position = position;
		this.product = product;
		this.expected = expected;
		this.counted = counted;
		this.unitCost = unitCost;
	}

	// Positif : on a trouvé plus que prévu (entrée) ; négatif : il en manque (sortie).
	public BigDecimal difference() {
		return counted.subtract(expected);
	}

	public Product getProduct() {
		return product;
	}

	public BigDecimal getExpected() {
		return expected;
	}

	public BigDecimal getCounted() {
		return counted;
	}

	public BigDecimal getUnitCost() {
		return unitCost;
	}

}
