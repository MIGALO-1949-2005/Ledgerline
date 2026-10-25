package dev.ledgerline.product;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class Product {

	public enum Unit { M2, PIECE }

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String reference;

	private String name;

	@Enumerated(EnumType.STRING)
	private Unit unit;

	// Montants envoyés en texte ("85.00") : JavaScript ne perd ni les zéros ni la précision.
	@JsonFormat(shape = JsonFormat.Shape.STRING)
	private BigDecimal unitPrice;

	@JsonFormat(shape = JsonFormat.Shape.STRING)
	private BigDecimal vatRate;

	// Seuil d'alerte de stock (0 = alerte seulement en rupture).
	@JsonFormat(shape = JsonFormat.Shape.STRING)
	private BigDecimal minStock = BigDecimal.ZERO;

	// Coût moyen pondéré, tenu à jour par StockService à chaque entrée. Jamais envoyé avec le produit
	// (ni modifiable par l'API produits) : il apparaît seulement dans la valorisation du stock.
	@JsonIgnore
	private BigDecimal avgCost = BigDecimal.ZERO;

	public Long getId() {
		return id;
	}

	public String getReference() {
		return reference;
	}

	public void setReference(String reference) {
		this.reference = reference;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public Unit getUnit() {
		return unit;
	}

	public void setUnit(Unit unit) {
		this.unit = unit;
	}

	public BigDecimal getUnitPrice() {
		return unitPrice;
	}

	public void setUnitPrice(BigDecimal unitPrice) {
		this.unitPrice = unitPrice;
	}

	public BigDecimal getVatRate() {
		return vatRate;
	}

	public void setVatRate(BigDecimal vatRate) {
		this.vatRate = vatRate;
	}

	public BigDecimal getMinStock() {
		return minStock;
	}

	public void setMinStock(BigDecimal minStock) {
		this.minStock = minStock;
	}

	public BigDecimal getAvgCost() {
		return avgCost;
	}

	public void setAvgCost(BigDecimal avgCost) {
		this.avgCost = avgCost;
	}

}
