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

	protected Partner() {
	}

	public Partner(Type type, String name, String city, String phone, String email) {
		this.type = type;
		this.name = name;
		this.city = city;
		this.phone = phone;
		this.email = email;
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

}
