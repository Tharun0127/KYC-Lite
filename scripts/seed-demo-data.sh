#!/usr/bin/env bash
# =============================================================================
# Seeds the running stack with a demonstration portfolio.
#
#   ./scripts/seed-demo-data.sh [base-url]
#
# Creates twenty-five client applications spread across every status and every
# risk band, including two that match the bundled sanctions list. Two of them
# are deliberately left parked and one is left with an undispositioned hit, so
# the queue shows the states a checker actually has to work through rather than
# twenty-five identical approved cases.
#
# The script drives the public API rather than writing to the database. Anything
# it creates has therefore been through the same validation, scoring, screening
# and audit journalling as a case created by hand -- which is the point: seed
# data written straight into tables can express states the workflow forbids.
# =============================================================================

set -Eeuo pipefail

BASE_URL="${1:-http://localhost:8080}"
API="${BASE_URL}/api/v1"

MAKER_ALICE="alice.maker"
MAKER_CAROL="carol.maker"
CHECKER_BOB="bob.checker"
CHECKER_DANA="dana.checker"

require() {
  command -v "$1" >/dev/null 2>&1 || { echo "This script needs $1 on the PATH." >&2; exit 1; }
}
require curl

log()  { printf '  %s\n' "$*"; }
step() { printf '\n== %s\n' "$*"; }

# Issues a token for a username and role.
login() {
  curl -sS -X POST "${API}/auth/login" \
    -H 'Content-Type: application/json' \
    -d "{\"username\":\"$1\",\"role\":\"$2\"}" \
  | sed -n 's/.*"token":"\([^"]*\)".*/\1/p'
}

# api METHOD TOKEN PATH [BODY] -> response body
api() {
  local method="$1" token="$2" path="$3" body="${4:-}"
  if [[ -n "${body}" ]]; then
    curl -sS -X "${method}" "${API}${path}" \
      -H "Authorization: Bearer ${token}" \
      -H 'Content-Type: application/json' \
      -d "${body}"
  else
    curl -sS -X "${method}" "${API}${path}" -H "Authorization: Bearer ${token}"
  fi
}

json_field() { sed -n "s/.*\"$1\":\"\([^\"]*\)\".*/\1/p" <<<"$2" | head -1; }

# Waits for the edge to answer before doing anything else. `docker compose up`
# returns as soon as the containers start, not when Oracle has opened.
wait_for_stack() {
  step "Waiting for ${BASE_URL}"
  for _ in $(seq 1 90); do
    if curl -sSf "${BASE_URL}/healthz" >/dev/null 2>&1; then
      log "the stack is up"
      return 0
    fi
    sleep 2
  done
  echo "The stack did not become healthy at ${BASE_URL}." >&2
  exit 1
}

# create_application TOKEN NAME ENTITY_TYPE INC OPS INDUSTRY TURNOVER VOLUME PEP LAYERS OWNER_NAME OWNER_PCT OWNER_PEP TAX_COUNTRY
create_application() {
  local token="$1" name="$2" entity="$3" inc="$4" ops="$5" industry="$6"
  local turnover="$7" volume="$8" pep="$9" layers="${10}"
  local owner="${11}" pct="${12}" owner_pep="${13}" tax="${14}"

  local payload
  payload=$(cat <<JSON
{
  "legalName": "${name}",
  "entityType": "${entity}",
  "countryOfIncorporation": "${inc}",
  "countryOfOperation": "${ops}",
  "industryCode": "${industry}",
  "annualTurnoverUsd": ${turnover},
  "expectedMonthlyVolumeUsd": ${volume},
  "pep": ${pep},
  "ownershipLayers": ${layers},
  "beneficialOwners": [
    {
      "fullName": "${owner}",
      "dateOfBirth": "1974-06-12",
      "nationality": "${inc}",
      "ownershipPercentage": ${pct},
      "pep": ${owner_pep}
    }
  ],
  "taxResidencies": [
    { "country": "${tax}", "tin": "${tax}$((RANDOM % 9000000 + 1000000))", "crsReportable": true, "fatcaReportable": false }
  ]
}
JSON
)
  json_field id "$(api POST "${token}" "/applications" "${payload}")"
}

main() {
  wait_for_stack

  step "Signing in"
  local alice carol bob dana
  alice=$(login "${MAKER_ALICE}" MAKER)
  carol=$(login "${MAKER_CAROL}" MAKER)
  bob=$(login "${CHECKER_BOB}" CHECKER)
  dana=$(login "${CHECKER_DANA}" CHECKER)
  [[ -n "${alice}" && -n "${bob}" ]] || { echo "Could not obtain a token." >&2; exit 1; }
  log "alice.maker, carol.maker, bob.checker, dana.checker"

  # -------------------------------------------------------------------------
  # Low-risk cases, approved. The bulk of a real book.
  # -------------------------------------------------------------------------
  step "Low-risk approved cases"
  local low_names=(
    "Kestrel Software Studio Limited|GB|SOFTWARE|450000|40000"
    "Harbourview Organic Farms Limited|NZ|AGRICULTURE|1200000|85000"
    "Aldgate Precision Manufacturing Limited|GB|MANUFACTURING|8400000|620000"
    "Nordlys Renewable Utilities AS|NO|UTILITIES|15000000|900000"
    "Meridian Learning Institute|CA|EDUCATION|3200000|180000"
    "Lakeside Clinical Partners|AU|HEALTHCARE|2100000|140000"
    "Fenwick Retail Group Limited|GB|RETAIL|22000000|1400000"
    "Sapphire Consulting Partners|IE|PROF_SERVICES|1800000|95000"
  )
  for entry in "${low_names[@]}"; do
    IFS='|' read -r name country industry turnover volume <<<"${entry}"
    local id
    id=$(create_application "${alice}" "${name}" PRIVATE_LIMITED "${country}" "${country}" \
      "${industry}" "${turnover}" "${volume}" false 1 "Helen Marchetti" 65 false "${country}")
    api POST "${alice}" "/applications/${id}/submit" >/dev/null
    api POST "${bob}" "/applications/${id}/approve" '{"comment":"Reviewed, no adverse findings"}' >/dev/null
    log "approved  ${name}"
  done

  # -------------------------------------------------------------------------
  # Medium-risk cases awaiting a checker: the working queue.
  # -------------------------------------------------------------------------
  step "Medium-risk cases pending approval"
  local medium_names=(
    "Bosphorus Textile Exports A.S.|TR|MANUFACTURING|18000000|1500000"
    "Gulf Star Logistics LLC|AE|LOGISTICS|26000000|2200000"
    "Andes Mineral Holdings S.A.|PE|EXTRACTIVES|31000000|2600000"
    "Bengal Commodity Traders Limited|BD|COMMODITY_TRADE|14000000|1100000"
    "Cape Point Property Developments|ZA|REAL_ESTATE|9500000|780000"
    "Danube Hospitality Group|RO|HOSPITALITY|6400000|420000"
  )
  for entry in "${medium_names[@]}"; do
    IFS='|' read -r name country industry turnover volume <<<"${entry}"
    local id
    id=$(create_application "${carol}" "${name}" PRIVATE_LIMITED "${country}" "${country}" \
      "${industry}" "${turnover}" "${volume}" false 2 "Nadia Osei" 40 false "${country}")
    api POST "${carol}" "/applications/${id}/submit" >/dev/null
    log "pending   ${name}"
  done

  # -------------------------------------------------------------------------
  # High-risk cases: opaque structures, PEP exposure, high-risk sectors.
  # -------------------------------------------------------------------------
  step "High-risk cases"
  local id
  id=$(create_application "${alice}" "Zenith Digital Assets Pte Ltd" PRIVATE_LIMITED SG SG \
    CRYPTO_VASP 48000000 12000000 false 4 "Marcus Chen" 18 false SG)
  api POST "${alice}" "/applications/${id}/submit" >/dev/null
  log "pending   Zenith Digital Assets Pte Ltd (crypto, opaque ownership)"

  id=$(create_application "${alice}" "Casa Bolivar Gaming Group" PRIVATE_LIMITED PA VE \
    GAMBLING 33000000 4100000 true 3 "Ricardo Salas" 22 true PA)
  api POST "${alice}" "/applications/${id}/submit" >/dev/null
  log "pending   Casa Bolivar Gaming Group (gambling, PEP)"

  id=$(create_application "${carol}" "Levant Bullion Exchange" TRUST LB LB \
    PRECIOUS_METALS 27000000 3300000 false 5 "Karim Haddad" 15 false LB)
  api POST "${carol}" "/applications/${id}/submit" >/dev/null
  log "pending   Levant Bullion Exchange (bullion, trust, FATF-listed)"

  id=$(create_application "${carol}" "Sahel Humanitarian Foundation" NGO ML ML \
    NON_PROFIT 4200000 260000 false 2 "Aminata Traore" 30 true ML)
  api POST "${carol}" "/applications/${id}/submit" >/dev/null
  log "pending   Sahel Humanitarian Foundation (NGO, FATF-listed, PEP)"

  # -------------------------------------------------------------------------
  # Sanctions matches. These two screen against pinned rows in the bundled
  # list, so the demo always has a confirmed match and an open hit to work.
  # -------------------------------------------------------------------------
  step "Sanctions matches"

  local orion_id
  orion_id=$(create_application "${alice}" "Orion Maritime Logistics Ltd" PRIVATE_LIMITED CY RU \
    LOGISTICS 42000000 3800000 false 3 "Dmitry Volkov" 55 false CY)
  api POST "${alice}" "/applications/${orion_id}/submit" >/dev/null

  # Confirm the match, which forces HIGH risk and blocks approval for good.
  local orion_hit
  orion_hit=$(api GET "${bob}" "/applications/${orion_id}" \
    | tr ',' '\n' | sed -n 's/.*"hits":\[{"id":"\([^"]*\)".*/\1/p' | head -1)
  if [[ -z "${orion_hit}" ]]; then
    orion_hit=$(api GET "${bob}" "/applications/${orion_id}" \
      | grep -o '"hits":\[[^]]*' | sed -n 's/.*"id":"\([0-9a-f-]\{36\}\)".*/\1/p' | head -1)
  fi
  if [[ -n "${orion_hit}" ]]; then
    api POST "${bob}" "/applications/${orion_id}/hits/${orion_hit}/disposition" \
      '{"disposition":"TRUE_MATCH","comment":"Name, jurisdiction and vessel history match the SDN entry. Escalated to Financial Crime Compliance."}' >/dev/null
    log "confirmed Orion Maritime Logistics Ltd (TRUE_MATCH, approval blocked)"
  else
    log "warning   no hit found on Orion Maritime Logistics Ltd; check the watchlist loaded"
  fi

  # Left open on purpose: this is the case a demo starts on.
  local volkov_id
  volkov_id=$(create_application "${carol}" "Volkov Petrochemical Trading LLC" PRIVATE_LIMITED AE RU \
    COMMODITY_TRADE 61000000 8200000 false 4 "Sergei Morozov" 24 false AE)
  api POST "${carol}" "/applications/${volkov_id}/submit" >/dev/null
  log "pending   Volkov Petrochemical Trading LLC (hit awaiting a verdict)"

  # -------------------------------------------------------------------------
  # Rejected, and drafts still being prepared.
  # -------------------------------------------------------------------------
  step "Rejected and draft cases"

  id=$(create_application "${alice}" "Pyxis Shell Holdings Limited" TRUST PA PA \
    TRUST_CSP 900000 75000 false 5 "Unnamed Nominee" 5 false PA)
  api POST "${alice}" "/applications/${id}/submit" >/dev/null
  api POST "${dana}" "/applications/${id}/reject" \
    '{"comment":"Ownership structure could not be evidenced beyond the nominee layer."}' >/dev/null
  log "rejected  Pyxis Shell Holdings Limited"

  id=$(create_application "${carol}" "Halcyon Remittance Services" PRIVATE_LIMITED PH PH \
    MSB 7800000 1900000 false 3 "Joel Ramos" 51 false PH)
  api POST "${carol}" "/applications/${id}/submit" >/dev/null
  api POST "${bob}" "/applications/${id}/reject" \
    '{"comment":"Money service business outside current risk appetite."}' >/dev/null
  log "rejected  Halcyon Remittance Services"

  local draft_names=(
    "Aurora Biotech Research Limited|SE|PHARMA|5600000|310000"
    "Copperfield Freight Systems|US|LOGISTICS|19000000|1600000"
    "Tamarind Hospitality Holdings|MY|HOSPITALITY|8100000|540000"
    "Whitethorn Legal Services LLP|GB|LEGAL_SERVICES|2400000|130000"
    "Sierra Telecom Infrastructure|CL|TELECOM|11500000|870000"
  )
  for entry in "${draft_names[@]}"; do
    IFS='|' read -r name country industry turnover volume <<<"${entry}"
    create_application "${alice}" "${name}" PRIVATE_LIMITED "${country}" "${country}" \
      "${industry}" "${turnover}" "${volume}" false 1 "Priya Raman" 70 false "${country}" >/dev/null
    log "draft     ${name}"
  done

  step "Done"
  cat <<SUMMARY

  25 applications seeded at ${BASE_URL}

  Sign in with any username. Two accounts to start from:

    alice.maker   as MAKER    prepared most of the portfolio
    bob.checker   as CHECKER  can review and decide

  Worth looking at first:
    - Volkov Petrochemical Trading LLC : a sanctions hit awaiting a verdict
    - Orion Maritime Logistics Ltd     : a confirmed match, approval blocked
    - any approved case                : its audit trail under /audit

SUMMARY
}

main "$@"
