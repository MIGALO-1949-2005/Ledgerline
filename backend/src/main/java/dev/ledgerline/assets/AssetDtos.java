package dev.ledgerline.assets;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import dev.ledgerline.assets.FixedAsset.Category;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class AssetDtos {

	private AssetDtos() {
	}

	public record AssetRequest(
			@NotBlank(message = "Le nom est obligatoire.") @Size(max = 150, message = "Le nom fait au plus 150 caractères.") String name,
			@NotNull(message = "La catégorie est obligatoire.") Category category,
			@NotNull(message = "La date d'achat est obligatoire.") LocalDate acquiredOn,
			@NotNull(message = "Le coût HT est obligatoire.")
			@DecimalMin(value = "0", inclusive = false, message = "Le coût doit être positif.")
			@Digits(integer = 11, fraction = 2, message = "Coût : 2 décimales au plus.")
			BigDecimal cost,
			@NotNull(message = "Le taux de TVA est obligatoire.") BigDecimal vatRate,
			@NotNull(message = "La durée est obligatoire.")
			@Min(value = 1, message = "Durée : 1 an au moins.") @Max(value = 50, message = "Durée : 50 ans au plus.")
			Integer usefulLifeYears) {
	}

	public record AnnuityResponse(int year, String amount, String accumulated, String netValue, boolean booked) {
	}

	// netBookValue : coût − dotations déjà passées en comptabilité.
	public record AssetResponse(Long id, String name, Category category, LocalDate acquiredOn, String cost, String vatRate,
			String vat, int usefulLifeYears, String netBookValue, List<AnnuityResponse> plan) {
	}

	public record YearResult(int year, int assets, String total) {
	}

}
