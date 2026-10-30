package dev.ledgerline.assets;

import java.math.BigDecimal;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

// La dotation d'une année, déjà passée en comptabilité (écriture AMORT au 31/12).
@Entity
public class Depreciation {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private FixedAsset fixedAsset;

	private int year;

	private BigDecimal amount;

	protected Depreciation() {
	}

	Depreciation(FixedAsset fixedAsset, int year, BigDecimal amount) {
		this.fixedAsset = fixedAsset;
		this.year = year;
		this.amount = amount;
	}

	public Long getId() {
		return id;
	}

	public FixedAsset getFixedAsset() {
		return fixedAsset;
	}

	public int getYear() {
		return year;
	}

	public BigDecimal getAmount() {
		return amount;
	}

}
