package dev.ledgerline.stock;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import dev.ledgerline.product.Product;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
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

	// avgCost : coût moyen pondéré d'une unité ; value : ce que vaut le stock disponible à ce coût.
	// available : stock physique ; toDeliver : commandé pas encore livré ; forecast = available − toDeliver.
	public record StockLevel(Long productId, String reference, String name, String unit, String available,
			String toDeliver, String forecast, String minStock, Alert alert, String avgCost, String value) {

		// L'alerte regarde le PRÉVU : 10 en stock mais 10 déjà promis à un client, c'est une rupture à venir.
		// RUPTURE : rien de libre. BAS : il reste un peu de libre, mais pas plus que le seuil → à recommander.
		static StockLevel of(Product p, BigDecimal available, BigDecimal toDeliver) {
			BigDecimal forecast = available.subtract(toDeliver);
			Alert alert = forecast.signum() <= 0 ? Alert.RUPTURE
					: forecast.compareTo(p.getMinStock()) <= 0 ? Alert.BAS : null;
			// La valeur du stock reste celle du stock physique : ce qu'on possède vraiment.
			BigDecimal value = available.signum() > 0 ? Valuation.value(available, p.getAvgCost()) : BigDecimal.ZERO.setScale(2);
			return new StockLevel(p.getId(), p.getReference(), p.getName(), p.getUnit().name(), qty(available),
					qty(toDeliver), qty(forecast), qty(p.getMinStock()), alert, p.getAvgCost().setScale(4).toPlainString(),
					value.toPlainString());
		}
	}

	// Une ligne de la feuille d'inventaire : ce qu'on a compté pour un produit.
	public record CountRequest(
			@NotNull(message = "Le produit est obligatoire.") Long productId,
			@NotNull(message = "La quantité comptée est obligatoire.")
			@DecimalMin(value = "0", message = "La quantité comptée ne peut pas être négative.")
			@Digits(integer = 9, fraction = 3, message = "Quantité : 3 décimales au plus.")
			BigDecimal counted) {
	}

	public record InventoryRequest(@NotEmpty(message = "Compte au moins un produit.") List<@Valid @NotNull CountRequest> lines) {
	}

	// difference = compté − théorique ; differenceValue = l'écart au coût moyen (négatif : du stock perdu).
	public record InventoryLineResponse(Long productId, String reference, String name, String unit, String expected,
			String counted, String difference, String unitCost, String differenceValue) {
	}

	public record InventoryResponse(Long id, String number, LocalDate countedOn, List<InventoryLineResponse> lines,
			String totalDifferenceValue) {

		static InventoryResponse from(Inventory inventory) {
			List<InventoryLineResponse> lines = inventory.getLines().stream().map(l -> {
				Product p = l.getProduct();
				return new InventoryLineResponse(p.getId(), p.getReference(), p.getName(), p.getUnit().name(),
						qty(l.getExpected()), qty(l.getCounted()), qty(l.difference()), l.getUnitCost().setScale(4).toPlainString(),
						Valuation.value(l.difference(), l.getUnitCost()).toPlainString());
			}).toList();
			BigDecimal total = lines.stream().map(l -> new BigDecimal(l.differenceValue())).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
			return new InventoryResponse(inventory.getId(), inventory.number(), inventory.getCountedOn(), lines,
					total.toPlainString());
		}
	}

	// unitCost : coût unitaire figé au moment du mouvement (null = mouvement ancien, coût inconnu).
	public record MoveResponse(Long id, Long productId, StockMove.Type type, String quantity, String reason,
			OffsetDateTime createdAt, String unitCost) {

		static MoveResponse from(StockMove m) {
			return new MoveResponse(m.getId(), m.getProduct().getId(), m.getType(), qty(m.getQuantity()), m.getReason(),
					m.getCreatedAt(), m.getUnitCost() == null ? null : m.getUnitCost().setScale(4).toPlainString());
		}
	}

	// 12.500 → "12.5", 0E-3 → "0" : une quantité lisible, sans zéros inutiles.
	static String qty(BigDecimal q) {
		return q.signum() == 0 ? "0" : q.stripTrailingZeros().toPlainString();
	}

}
