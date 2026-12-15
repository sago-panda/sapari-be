# order — cart · order · payment

Internal layout + dependency rules: `modules/AGENTS.md` + root `AGENTS.md`. Wired by `apps/api-app` (homelab).

## Status

- 🚧 **Cart works** (SPR-241, `CartService`): get grouped by seller / add (merge) / change quantity / remove one·selected·all.
  Not yet: store name and shipping fee in the cart view (after SPR-239), orders (SPR-242), payment (SPR-243).

## Cart invariants

- **A line is (buyer, option combination)** — re-adding merges in one upsert on the V1 partial unique index, so concurrent
  adds never make two lines (`CartItemJpaRepository.upsert`). `option_combination_id` is always set — products without
  options use their default combination (product `AGENTS.md`, Combination invariants); the `IS NULL` index is unused.
- **Price, stock and sale state are never stored** — read through `LookupPurchaseItemsUseCase` (product-api) on every
  add, change and view. Quantity is capped at available stock on add/change only; a view shows the stored quantity.
- Accepted: concurrent adds of new combinations by one buyer can pass 100 lines (`CartService.add`).
- Accepted: a selected delete racing a delete-all for the same buyer can deadlock; one request fails, the end state is
  the same (`CartItemJpaRepository`).
- **api-app runs `ddl-auto: none`** — a deploy prerequisite; why: `application.yml.example`.

## Tests

Run: `./gradlew :modules:order:order-core:test` — service tests (Mockito on ports) and repository tests on real
Postgres via Testcontainers (`support/AbstractRepositoryIntegrationTest`, needs Docker). The full HTTP flow with
product-core wired is `apps/api-app` `CartFlowIntegrationTest`.
