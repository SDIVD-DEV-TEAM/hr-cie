# Evaluation RH – API (hr-cie)

API REST de gestion des ressources humaines et d'évaluation des employés : organisation, postes, grades, campagnes d'évaluation, fiches de notation (scorecards), délégations, dérogations et contestations.

## Stack technique

- Java 17, Spring Boot 3.4
- Spring Web, Security (JWT), Validation, Data JPA / Hibernate
- PostgreSQL 15
- MapStruct, Lombok
- Thymeleaf, Apache POI (Excel), OpenPDF / Flying Saucer (PDF)
- Springdoc OpenAPI (Swagger UI), Actuator + Prometheus
- Qualité : Checkstyle, SpotBugs, PMD, JaCoCo

## Architecture

Architecture hexagonale, sous `src/main/java/com/cie/hr` :

| Package          | Rôle                                                              |
|------------------|-------------------------------------------------------------------|
| `application`    | Contrôleurs REST, adaptateurs de cas d'usage                      |
| `domain`         | Objets métier (`Employee`, `Scorecard`, `Campaign`…) et ports      |
| `infrastructure` | Entités JPA, repositories, services de requêtes                   |
| `common`         | Sécurité (filtre JWT), entité de base, utilitaires                |

Les entités du domaine (`domain/entity`) sont séparées des entités de persistance (`infrastructure/entity`, suffixe `Entity`).

## Prérequis

- JDK 17
- Maven (le wrapper `mvnw` est fourni)
- PostgreSQL 15, ou Docker et Docker Compose

## Lancer le projet

### Avec Docker (API + base)

```bash
docker compose -f docker-compose.local.yml up --build
```

- API : http://localhost:8090
- PostgreSQL : `localhost:5434` (base `hr_db`)

### En local avec Maven

1. Démarrer une base PostgreSQL.
2. Renseigner la connexion, le secret JWT et la configuration mail via des variables d'environnement ou le fichier `application-dev.properties` :
   - `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`
   - `jwt.secret`
   - `SPRING_MAIL_PASSWORD`
3. Lancer l'application :

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Le port par défaut est `8090`.

## Documentation de l'API

Swagger UI : http://localhost:8090/swagger-ui.html
Spécification OpenAPI : http://localhost:8090/v3/api-docs

## Base de données

Le schéma est généré par Hibernate (`spring.jpa.hibernate.ddl-auto=update`). Il n'y a pas encore de scripts de migration (Flyway/Liquibase).

Tables principales : `employees`, `jobs`, `organizations`, `organization_types`, `grades`, `campaigns`, `delegations`, `derogations`, `derogation_requests`, `disputes`, `employee_job_history`, `employee_departures`, `note_distribution`.

## Tests et qualité

```bash
./mvnw test              # tests
./mvnw verify            # tests + analyses (Checkstyle, SpotBugs, PMD, JaCoCo)
```

## Déploiement

- CI/CD : workflows GitHub Actions dans `.github/workflows` (`hr-dev-deploy.yml`, `hr-prod-deploy.yml`)
- Script de déploiement : `scripts/deploy.sh`
- Image Docker : `Dockerfile`

## Sécurité

Ne jamais committer de secrets (mots de passe, `jwt.secret`, identifiants mail). Les fournir par variables d'environnement ou par les secrets du pipeline.
