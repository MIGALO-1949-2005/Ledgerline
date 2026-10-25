package dev.ledgerline.stock;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import dev.ledgerline.product.Product;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class StockDtos {

	private StockDtos() {
	}

	public enum Alert { RUPTURE, BAS }

	public record MoveRequest(
			@NotNull(message = "Le produit est obligatoire.") Long productId,
			@NotNull(message = "Le type est obligatoire.") StockMove.Type type,
			@NotNull(message = "La quantité est obligatoire.")
			@DecimalMin(value = "0", inclusive = false, message = "La quantité doit être positive.")
			@Digits(integer = 9, fraction = 3, message = "Quantité : 3 décimales au plus.")
			BigDecimal quantity,
			@NotBlank(message = "Le motif est obligatoire.")
			@Size(max = 200, message = "Le motif fait au plus 200 caractères.")
			String reason) {
	}

	public record MinStockRequest(
			@NotNull(message = "Le seuil est obligatoire.")
			@DecimalMin(value = "0", message = "Le seuil ne peut pas être négatif.")
			@Digits(integer = 9, fraction = 3, message = "Seuil : 3 décimales au plus.")
			BigDecimal minStock) {
	}

	public record StockLevel(Long productId, String reference, String name, String unit, String available,
			String minStock, Alert alert) {

		// RUPTURE : plus rien. BAS : il reste un peu, mais pas plus que le seuil → à recommander.
		static StockLevel of(Product p, BigDecimal available) {
			Alert alert = available.signum() <= 0 ? Alert.RUPTURE
					: available.compareTo(p.getMinStock()) <= 0 ? Alert.BAS : null;
			return new StockLevel(p.getId(), p.getReference(), p.getName(), p.getUnit().name(), qty(available),
					qty(p.getMinStock()), alert);
		}
	}

	public record MoveResponse(Long id, Long productId, StockMove.Type type, String quantity, String reason,
			OffsetDateTime createdAt) {

		static MoveResponse from(StockMove m) {
			return new MoveResponse(m.getId(), m.getProduct().getId(), m.getType(), qty(m.getQuantity()), m.getReason(),
					m.getCreatedAt());
		}
	}

	// 12.500 → "12.5", 0E-3 → "0" : une quantité lisible, sans zéros inutiles.
	static String qty(BigDecimal q) {
		return q.signum() == 0 ? "0" : q.stripTrailingZeros().toPlainString();
	}

}
