package dev.ledgerline.user;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

// Au démarrage, si aucun utilisateur n'existe, crée le premier ADMIN à partir de application-local.properties.
// Sans lui, personne ne pourrait se connecter pour créer les autres comptes.
// SmartInitializingSingleton (et pas ApplicationRunner) : l'admin existe AVANT que le serveur web réponde,
// sinon une connexion juste après le démarrage pouvait recevoir 401.
@Component
public class FirstAdmin implements SmartInitializingSingleton {

	private final AppUserRepository users;

	private final UserService userService;

	private final String email;

	private final String password;

	public FirstAdmin(AppUserRepository users, UserService userService,
			@Value("${ledgerline.first-admin.email:}") String email,
			@Value("${ledgerline.first-admin.password:}") String password) {
		this.users = users;
		this.userService = userService;
		this.email = email;
		this.password = password;
	}

	@Override
	public void afterSingletonsInstantiated() {
		if (users.count() == 0 && !email.isBlank() && !password.isBlank()) {
			userService.create(new UserRequest("Administrateur", email, password, AppUser.Role.ADMIN));
		}
	}

}
