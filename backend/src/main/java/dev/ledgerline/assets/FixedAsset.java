package dev.ledgerline.assets;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

// Une immobilisation : un bien gardé plusieurs années (ordinateur, bureau, voiture). Son achat n'est pas une
// charge de l'année : il va à l'actif (classe 2), et c'est l'amortissement qui en fait une charge, année après année.
@Entity
public class FixedAsset {

	// Chaque catégorie a son compte d'immobilisation (23xx) et son compte d'amortissements (28xx) dans le CGNC.
	public enum Category {
		INFORMATIQUE("2355", "2835"), MOBILIER("2351", "2835"), TRANSPORT("2340", "2834");

		public final String assetAccount;

		public final String depreciationAccount;

		Category(String assetAccount, String depreciationAccount) {
			this.assetAccount = assetAccount;
			this.depreciationAccount = depreciationAccount;
		}
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String name;

	@Enumerated(EnumType.STRING)
	private Category category;

	private LocalDate acquiredOn;

	private BigDecimal cost; // HT : la TVA est récupérée, elle ne fait pas partie du coût

	private BigDecimal vatRate;

	private BigDecimal vat;

	private int usefulLifeYears;

	protected FixedAsset() {
	}

	FixedAsset(String name, Category category, LocalDate acquiredOn, BigDecimal cost, BigDecimal vatRate, BigDecimal vat,
			int usefulLifeYears) {
		this.name = name;
		this.category = category;
		this.acquiredOn = acquiredOn;
		this.cost = cost;
		this.vatRate = vatRate;
		this.vat = vat;
		this.usefulLifeYears = usefulLifeYears;
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public Category getCategory() {
		return category;
	}

	public LocalDate getAcquiredOn() {
		return acquiredOn;
	}

	public BigDecimal getCost() {
		return cost;
	}

	public BigDecimal getVatRate() {
		return vatRate;
	}

	public BigDecimal getVat() {
		return vat;
	}

	public int getUsefulLifeYears() {
		return usefulLifeYears;
	}

}
