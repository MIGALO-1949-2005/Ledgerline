package dev.ledgerline.assets;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.accounting.Bookkeeper;
import dev.ledgerline.assets.AssetDtos.AnnuityResponse;
import dev.ledgerline.assets.AssetDtos.AssetRequest;
import dev.ledgerline.assets.AssetDtos.AssetResponse;
import dev.ledgerline.assets.AssetDtos.YearResult;
import dev.ledgerline.assets.DepreciationPlan.Annuity;
import dev.ledgerline.vat.MoroccanVat;

@Service
public class FixedAssetService {

	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

	private final FixedAssetRepository assets;

	private final DepreciationRepository depreciations;

	private final Bookkeeper bookkeeper;

	private final Clock clock;

	public FixedAssetService(FixedAssetRepository assets, DepreciationRepository depreciations, Bookkeeper bookkeeper,
			Clock clock) {
		this.assets = assets;
		this.depreciations = depreciations;
		this.bookkeeper = bookkeeper;
		this.clock = clock;
	}

	// L'achat est payé par la banque le jour même : l'écriture IMMO part aussitôt.
	@Transactional
	public AssetResponse create(AssetRequest r) {
		if (!MoroccanVat.isAllowed(r.vatRate())) {
			throw new BusinessRuleException(MoroccanVat.MESSAGE);
		}
		if (r.acquiredOn().isAfter(LocalDate.now(clock))) {
			throw new BusinessRuleException("La date d'achat ne peut pas être dans le futur.");
		}
		BigDecimal vat = r.cost().multiply(r.vatRate()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
		FixedAsset asset = assets.save(new FixedAsset(r.name().trim(), r.category(), r.acquiredOn(), r.cost(), r.vatRate(),
				vat, r.usefulLifeYears()));
		bookkeeper.assetAcquired(asset);
		return response(asset);
	}

	@Transactional(readOnly = true)
	public List<AssetResponse> list() {
		return assets.findAllByOrderByAcquiredOnAscIdAsc().stream().map(this::response).toList();
	}

	// Les dotations d'une année, pour tous les biens, en une fois (d'habitude à la fin de l'année, avant la clôture).
	// Dans l'ordre : l'année d'avant doit être passée, sinon le cumul et la valeur nette seraient faux.
	@Transactional
	public YearResult depreciate(int year) {
		if (year > LocalDate.now(clock).getYear()) {
			throw new BusinessRuleException("Les dotations de %d ne se passent pas avant l'année %d.".formatted(year, year));
		}
		int count = 0;
		BigDecimal total = BigDecimal.ZERO.setScale(2);
		for (FixedAsset asset : assets.findAllByOrderByAcquiredOnAscIdAsc()) {
			Set<Integer> booked = bookedYears(asset);
			Annuity annuity = plan(asset).stream().filter(a -> a.year() == year).findFirst().orElse(null);
			if (annuity == null || booked.contains(year)) {
				continue;
			}
			if (year > asset.getAcquiredOn().getYear() && !booked.contains(year - 1)) {
				throw new BusinessRuleException("%s : passe d'abord la dotation de %d.".formatted(asset.getName(), year - 1));
			}
			bookkeeper.depreciationBooked(depreciations.save(new Depreciation(asset, year, annuity.amount())));
			count++;
			total = total.add(annuity.amount());
		}
		if (count == 0) {
			throw new BusinessRuleException("Aucune dotation à passer pour %d.".formatted(year));
		}
		return new YearResult(year, count, total.toPlainString());
	}

	private static List<Annuity> plan(FixedAsset asset) {
		return DepreciationPlan.of(asset.getCost(), asset.getAcquiredOn(), asset.getUsefulLifeYears());
	}

	private Set<Integer> bookedYears(FixedAsset asset) {
		return depreciations.findByFixedAssetId(asset.getId()).stream().map(Depreciation::getYear).collect(Collectors.toSet());
	}

	private AssetResponse response(FixedAsset asset) {
		Set<Integer> booked = bookedYears(asset);
		List<AnnuityResponse> plan = plan(asset).stream()
			.map(a -> new AnnuityResponse(a.year(), a.amount().toPlainString(), a.accumulated().toPlainString(),
					a.netValue().toPlainString(), booked.contains(a.year())))
			.toList();
		// La VNC du bilan : le coût moins ce qui est déjà passé en comptabilité (pas ce qui est seulement prévu).
		BigDecimal netBookValue = plan(asset).stream().filter(a -> booked.contains(a.year()))
			.map(Annuity::amount).reduce(asset.getCost(), BigDecimal::subtract);
		return new AssetResponse(asset.getId(), asset.getName(), asset.getCategory(), asset.getAcquiredOn(),
				asset.getCost().toPlainString(), asset.getVatRate().stripTrailingZeros().toPlainString(),
				asset.getVat().toPlainString(), asset.getUsefulLifeYears(), netBookValue.toPlainString(), plan);
	}

}
