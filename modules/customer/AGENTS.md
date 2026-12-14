# customer — social (OAuth) auth flow

OAuth social login. Produces a **USER** `User` via `user-api`. The auth flow persists via `user`, and
only transient signup state lives in Redis. customer-core owns `customer_schema`; the only mapped table
is `user_addresses` (shipping addresses). Shared auth-area map + identity invariants: see
`modules/user/AGENTS.md`.

## Status

- ✅ social login / signup / logout / refresh.
- ✅ shipping addresses (SPR-240) — `CustomerAddressUseCase`; other domains read via `CustomerAddressQueryUseCase`.
- 🚧 customer profile / grade / preferences — not built.

## Owns

- OAuth flow (`spring-boot-starter-oauth2-client`). **The auth flow has no JPA** — an identity entity
  here is wrong (persist via `user`). `db-core` is here for `customer_schema` only.
- Transient signup state in **Redis** (single-use, TTL'd, unguessable id).

## Conventions

- Create the user via **`UserAccountUseCase`** (`RegisterSocialCustomerCommand`, role = USER) —
  never `new User`.
- Provider value is validated (`INVALID_OAUTH_PROVIDER`); OAuth state / redirect validated.
- The OAuth authorization request (state) lives in an AES-GCM cookie, **not the session** — start and callback
  may land on different Pods (`CookieOAuth2AuthorizationRequestRepository`). Failures redirect to the front with
  a fixed code only, never the provider's message (`CustomerOAuth2FailureHandler`).
- Login / logout / refresh orchestrated **here**, using `common/web` JWT + token stores
  (`RefreshTokenStore`, `AccessTokenBlacklist`) — same mechanism as seller. Logout / reuse-grace rules:
  `modules/user/AGENTS.md` (auth-area map).

## Shipping addresses — invariants

- ≤ 10 per user; with ≥ 1 address, **exactly one is default** (first becomes default; deleting the
  default promotes the latest). Writes serialize per user via a transaction advisory lock; the partial
  unique index `(user_id) WHERE is_default` is the backstop (`CustomerAddressService`, `CustomerAddressRepositoryImpl`).
- Another user's address id = `ADDRESS_NOT_FOUND`, never 403 (no existence leak).
- Recipient / phone / address columns hold AES-GCM ciphertext `<keyId>:<b64>` (`AddressFieldCipher`); the
  encrypt/decrypt boundary is `CustomerAddressMapper` only. **Never drop an old key while rows written with it remain.**

## Errors

Throw `CustomerException` (→ `CustomerErrorCode`, `CUSTOMER-0xx`) — never raw exceptions from services.
Notable: `INVALID_OAUTH_PROVIDER`, `INVALID_SIGNUP_SESSION` (social signup sid),
`INVALID_LOGIN_CODE` (temporary login code).

## Tests

`customer-core/src/test` — service tests (Mockito on ports), FixtureMonkey fixtures, fixed `Clock`.
Addresses: Testcontainers Postgres + real Flyway (`AbstractCustomerAddressIntegrationTest`), no rollback — isolation by random userId.
Run: `./gradlew :modules:customer:customer-core:test`.

## Security

- **⚠️ Posture: allow-by-default (footgun).** The customer chain ends in `anyRequest().permitAll()`;
  only `CUSTOMER_PROTECTED_MATCHERS` (in `ApiSecurityConfig`: `me`, `me/nickname`, `me/profile-image`) require
  auth. **A new customer endpoint is PUBLIC unless added to `CUSTOMER_PROTECTED_MATCHERS`** — every new
  sensitive endpoint MUST be added there. Source of truth = `ApiSecurityConfig`.
- **Intentional:** `login` / refresh return the access token (body / `Authorization`) and the refresh
  token (cookie) — by design, **not** a token leak.
- Full attack surface: `.claude/review/security-reviewer-methodology.md` (OAuth, token lifecycle, PII, authz).
