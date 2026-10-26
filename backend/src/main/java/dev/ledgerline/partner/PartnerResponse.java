package dev.ledgerline.partner;

// Ce que l'API renvoie : on choisit les champs exposés, l'entité reste interne.
public record PartnerResponse(Long id, Partner.Type type, String name, String city, String phone, String email,
		String ice, String taxId, String tradeRegister) {

	static PartnerResponse from(Partner p) {
		return new PartnerResponse(p.getId(), p.getType(), p.getName(), p.getCity(), p.getPhone(), p.getEmail(),
				p.getIce(), p.getTaxId(), p.getTradeRegister());
	}

}
