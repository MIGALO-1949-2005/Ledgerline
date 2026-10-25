# Image du serveur Java, construite en 2 étapes :
# 1) « build » : une image avec le JDK complet compile le projet et produit le .jar ;
# 2) « runtime » : une image légère avec seulement le JRE, qui reçoit juste ce .jar.
# L'image finale ne contient ni le code source, ni Maven, ni les outils de compilation.

FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
# D'abord le pom et le wrapper seuls : tant qu'ils ne changent pas, Docker réutilise les dépendances déjà téléchargées.
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline
COPY src src
# Les tests ont besoin d'une base PostgreSQL : ils tournent dans le CI, pas pendant la construction de l'image.
RUN ./mvnw -B -q package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
# Ne jamais lancer une appli en « root » dans un conteneur : on crée un utilisateur sans droits particuliers.
RUN useradd --system --uid 1001 ledgerline
USER ledgerline
COPY --from=build /app/target/backend-*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
