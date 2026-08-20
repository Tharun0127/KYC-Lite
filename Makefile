# =============================================================================
# KYC-Lite
#
# One entry point for the things a developer or a reviewer actually runs, so
# nobody has to reconstruct a nine-word Maven invocation from the README.
#
#   make up      bring the whole stack up
#   make seed    load the demonstration portfolio
#   make test    run every test suite
# =============================================================================

SHELL := /bin/bash
.DEFAULT_GOAL := help

COMPOSE      ?= docker compose
MVN          ?= ./backend/mvnw
MVN_FALLBACK ?= mvn
NPM          ?= npm
BASE_URL     ?= http://localhost:8080

# Prefer the wrapper when it is present, so the build uses a pinned Maven.
MAVEN := $(shell test -x $(MVN) && echo $(MVN) || echo $(MVN_FALLBACK))

.PHONY: help
help: ## Show this help
	@echo "KYC-Lite"
	@echo
	@grep -E '^[a-zA-Z_-]+:.*?## .*$$' $(MAKEFILE_LIST) \
		| awk 'BEGIN {FS = ":.*?## "}; {printf "  \033[36m%-16s\033[0m %s\n", $$1, $$2}'
	@echo

# -----------------------------------------------------------------------------
# Stack
# -----------------------------------------------------------------------------

.PHONY: up
up: ## Build and start the whole stack (Oracle, both services, NGINX)
	$(COMPOSE) up --build -d
	@echo
	@echo "Waiting for the edge to report healthy. Oracle takes a minute on a cold start."
	@for i in $$(seq 1 120); do \
		if curl -sSf $(BASE_URL)/healthz >/dev/null 2>&1; then \
			echo "Ready:  $(BASE_URL)"; \
			echo "Swagger: $(BASE_URL)/swagger-ui.html"; \
			exit 0; \
		fi; \
		sleep 2; \
	done; \
	echo "The stack did not become healthy. Try: make logs"; exit 1

.PHONY: down
down: ## Stop the stack, keeping the database volume
	$(COMPOSE) down

.PHONY: clean
clean: ## Stop the stack and discard the database volume and build output
	$(COMPOSE) down -v
	$(MAVEN) -f backend/pom.xml -B clean -q || true
	rm -rf frontend/dist frontend/coverage

.PHONY: logs
logs: ## Follow the logs of every service
	$(COMPOSE) logs -f --tail=100

.PHONY: ps
ps: ## Show container status
	$(COMPOSE) ps

.PHONY: seed
seed: ## Load ~25 demonstration applications through the public API
	./scripts/seed-demo-data.sh $(BASE_URL)

# -----------------------------------------------------------------------------
# Tests
# -----------------------------------------------------------------------------

.PHONY: test
test: test-backend test-frontend ## Run every test suite

.PHONY: test-backend
test-backend: ## Backend unit and integration tests, with the JaCoCo gate
	$(MAVEN) -f backend/pom.xml -B verify

.PHONY: test-backend-fast
test-backend-fast: ## Backend tests only, skipping the Testcontainers suite
	$(MAVEN) -f backend/pom.xml -B test

.PHONY: test-frontend
test-frontend: ## Frontend tests with the coverage gate
	cd frontend && $(NPM) run test:coverage

.PHONY: test-oracle
test-oracle: ## Only the Testcontainers suite; needs a running Docker daemon
	$(MAVEN) -f backend/pom.xml -B verify -DskipUnitTests=true -Dtest=skip -DfailIfNoTests=false

# -----------------------------------------------------------------------------
# Quality
# -----------------------------------------------------------------------------

.PHONY: lint
lint: lint-frontend lint-types check-diagrams ## Lint everything

.PHONY: lint-frontend
lint-frontend: ## ESLint over the frontend sources
	cd frontend && $(NPM) run lint

.PHONY: lint-types
lint-types: ## TypeScript type check, without emitting
	cd frontend && $(NPM) run lint:types

.PHONY: check-diagrams
check-diagrams: ## Parse every Mermaid diagram in the markdown
	node scripts/check-mermaid.mjs

.PHONY: sonar
sonar: ## Run the SonarCloud analysis (needs SONAR_TOKEN)
	$(MAVEN) -f backend/pom.xml -B verify sonar:sonar

# -----------------------------------------------------------------------------
# Build
# -----------------------------------------------------------------------------

.PHONY: build
build: ## Build both jars and the frontend bundle
	$(MAVEN) -f backend/pom.xml -B package -DskipTests
	cd frontend && $(NPM) ci && $(NPM) run build

.PHONY: analyze
analyze: ## Build the frontend and write a bundle treemap
	cd frontend && $(NPM) run analyze
	@echo "Report: frontend/dist/bundle-report.html"
