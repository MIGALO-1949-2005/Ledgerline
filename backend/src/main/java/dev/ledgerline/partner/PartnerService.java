package dev.ledgerline.partner;

import java.util.List;

import org.springframework.stereotype.Service;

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
		Partner saved = partners.save(new Partner(r.type(), r.name().trim(), clean(r.city()), clean(r.phone()), clean(r.email())));
		return PartnerResponse.from(saved);
	}

	// Un champ facultatif laissé vide est enregistré comme « pas de valeur » (NULL), pas comme "".
	private static String clean(String s) {
		return (s == null || s.isBlank()) ? null : s.trim();
	}

}
