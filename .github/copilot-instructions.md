# Copilot instructions for ProduktKompass

This repository is **public**. Never add secrets, tokens, passwords, personal data,
real documents or machine-specific paths to code, tests, docs, commits or logs.

## Project

ProduktKompass is a neutral web platform for looking up products, brands and
companies (which brand belongs to which group, headquarters, editorially checked
alternatives) without moral or political ratings. Capstone project, MVP scope:

- Public catalog: search, category/tag filters, product details with sources,
  check date and alternatives; guests use the tag search on `/products`.
- Users: registration, login/logout, password recovery, favorites, a persistent
  cart (`/cart`) with stored tag preferences, own tags.
- Admin: CRUD for products, brands, companies, categories, sources, users and
  roles, with audit log.
- Extras: Open Food Facts (OFF) file import, retailer lists, Mealie recipe ideas.

`README.md` (German) is the detailed reference for features, profiles and imports.

## Tech stack

- Java 21, Spring Boot 4.x, Maven Wrapper (`mvnw` / `mvnw.cmd`)
- Spring Data JPA, Flyway (`src/main/resources/db/migration`, `V<n>__name.sql`),
  PostgreSQL via Docker Compose; H2 for tests
- Spring Security with CSRF, Bean Validation, OpenAPI
- Thymeleaf templates with small vanilla JS files in `src/main/resources/static/js`
- Base package `de.heinzdanner.produktkompass` with feature packages:
  `audit`, `cart`, `config`, `openfoodfacts`, `product`, `recipe`, `report`,
  `retailer`, `user`, `usertag`, `validation`, `web`

## Build and test

```powershell
.\mvnw.cmd -B verify        # all Java tests + JaCoCo coverage (CI equivalent)
.\mvnw.cmd -B test "-Dtest=ClassA,ClassB"   # targeted tests
node --test src\test\js\cart-search.test.js src\test\js\paged-picker.test.mjs src\test\js\favorites.test.js
```

- Maven output is very noisy (SQL logging): redirect it to a file and search for
  `[ERROR]`, or read `target\surefire-reports\TEST-*.xml`.
- JS tests run the browser scripts in a `vm` harness with a fake DOM. New DOM
  APIs used in scripts must be added to the fake DOM in the test.
- MockMvc: use `get(URI.create(...))` for query strings with encoded spaces.
- Run Java and JS tests after every change; a task is not done while tests fail.

## Workflow

- Answer the user in **German**; keep explanations short. Code, comments,
  commit messages and PR descriptions are in English.
- For non-trivial tasks: inspect the code, propose a short plan, wait for
  approval, then implement in small verifiable steps.
- Do not add dependencies, frameworks, plugins or services without asking.
- Use only synthetic test data.
- `main` is branch-protected: work on a feature branch and open a pull request.
  CI (`.github/workflows/build.yml`) runs `mvnw verify` and SonarQube Cloud.
- Never commit the local helper folder `readme-entwurf/`.
- Update `README.md` when behavior visible to users or operators changes.

## Quality gate (SonarQube Cloud)

Reliability and Security must be rated A, duplication on new code at most 3 %.
Lessons learned:

- Never build redirect targets from request parameters (no `returnTo`/`redirect`
  params, not even with a whitelist). Redirect to fixed routes instead.
- Avoid regular expressions with backtracking risk on user input; prefer plain
  string operations.
- Extract shared logic instead of copying blocks between controllers/templates.
- Never put the CSRF token into GET URLs (e.g. when serializing forms in JS).

## UI conventions

- Every interactive feature must also work without JavaScript (plain form POST
  with CSRF token and redirect); JS only enhances it (e.g. AJAX favorite heart).
- Keep the UI consistent across tabs (guest catalog, user catalog, favorites,
  cart): same tag chips (`fragments/search-tag.html`), reset links, search
  button placement and product image fragment (`fragments/product-image.html`).
- Use accessible markup: labels, `aria-*` attributes, sufficient touch targets.
- Show data source badges (e.g. OFF) instead of mixing external data with
  editorial data silently.
