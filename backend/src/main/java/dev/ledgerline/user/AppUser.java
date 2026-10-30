package dev.ledgerline.user;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "app_user")
public class AppUser {

	public enum Role { ADMIN, COMMERCIAL, MAGASINIER }

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String name;

	private String email;

	// Jamais le mot de passe lui-même : seulement son empreinte BCrypt, impossible à inverser.
	private String passwordHash;

	@Enumerated(EnumType.STRING)
	private Role role;

	// Augmente à chaque changement de mot de passe : les jetons déjà donnés ne passent plus (SessionValidator).
	private int sessionVersion;

	protected AppUser() {
	}

	public AppUser(String name, String email, String passwordHash, Role role) {
		this.name = name;
		this.email = email;
		this.passwordHash = passwordHash;
		this.role = role;
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public String getEmail() {
		return email;
	}

	// On ne garde que l'empreinte (hash) du mot de passe, jamais le mot de passe lui-même.
	public void changePasswordHash(String passwordHash) {
		this.passwordHash = passwordHash;
		this.sessionVersion++;
	}

	public int getSessionVersion() {
		return sessionVersion;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public Role getRole() {
		return role;
	}

}
