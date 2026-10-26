package dev.ledgerline.partner;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PartnerService {

	private final PartnerRepository partners;

	public PartnerService(PartnerRepository partners) {
		this.partners = partners;
	}

	public List<PartnerResponse> search(String q) {
		List<Partner> found = (q == null || q.isBlank())
				? partners.findAllByOrderByNameAsc()
				: partners.findByNameContainingIgnoreCaseOrCityContainingIgnoreCaseOrderByNameAsc(q.trim(), q.trim());
		return found.stream().map(PartnerResponse::from).toList();
	}

	public PartnerResponse create(PartnerRequest r) {
		Partner partner = new Partner(r.type(), r.name().trim(), clean(r.city()), clean(r.phone()), clean(r.email()));
		partner.setLegalIds(clean(r.ice()), clean(r.taxId()), clean(r.tradeRegister()));
		return PartnerResponse.from(partners.save(partner));
	}

	// Les factures déjà émises gardent l'ancien nom et l'ancien ICE : elles en ont une copie figée.
	@Transactional
	public PartnerResponse update(Long id, PartnerRequest r) {
		Partner partner = partners.findById(id)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Contact introuvable."));
		partner.update(r.type(), r.name().trim(), clean(r.city()), clean(r.phone()), clean(r.email()));
		partner.setLegalIds(clean(r.ice()), clean(r.taxId()), clean(r.tradeRegister()));
		return PartnerResponse.from(partner);
	}

	// Un champ facultatif laissé vide est enregistré comme « pas de valeur » (NULL), pas comme "".
	private static String clean(String s) {
		return (s == null || s.isBlank()) ? null : s.trim();
	}

}
