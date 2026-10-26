package dev.ledgerline.partner;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class Partner {

	public enum Type { CLIENT, SUPPLIER }

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	private Type type;

	private String name;

	private String city;

	private String phone;

	private String email;

	// Identifiants légaux marocains (facultatifs) : ICE à 15 chiffres, IF, RC.
	private String ice;

	private String taxId;

	private String tradeRegister;

	protected Partner() {
	}

	public Partner(Type type, String name, String city, String phone, String email) {
		this.type = type;
		this.name = name;
		this.city = city;
		this.phone = phone;
		this.email = email;
	}

	// Modifier un contact : on remplace tout, les valeurs ont déjà été vérifiées par PartnerRequest.
	public void update(Type type, String name, String city, String phone, String email) {
		this.type = type;
		this.name = name;
		this.city = city;
		this.phone = phone;
		this.email = email;
	}

	public void setLegalIds(String ice, String taxId, String tradeRegister) {
		this.ice = ice;
		this.taxId = taxId;
		this.tradeRegister = tradeRegister;
	}

	public Long getId() {
		return id;
	}

	public Type getType() {
		return type;
	}

	public String getName() {
		return name;
	}

	public String getCity() {
		return city;
	}

	public String getPhone() {
		return phone;
	}

	public String getEmail() {
		return email;
	}

	public String getIce() {
		return ice;
	}

	public String getTaxId() {
		return taxId;
	}

	public String getTradeRegister() {
		return tradeRegister;
	}

}
