# seller — local auth flow · shipping policies

Email + password authentication. Produces a **SELLER** `User` via `user-api`, and owns the local
password credential plus the seller's own tables (shipping policies). Shared auth-area map + identity
invariants: see `modules/user/AGENTS.md`.

## Status

- ✅ signup / login / logout / refresh / duplicate-check (email · phone · nickname).
- ✅ shipping policies — list / create (SPR-239, `SellerShippingPolicyService`); update·deactivate (21.3) not built.
  Ownership check when a product attaches a policy is SPR-168 (product side).
- 🚧 seller profile / store / settlement — not built.

## Owns

- **`LocalCredential`** (JPA, seller-core): `passwordHash` (Spring `PasswordEncoder`),
  `failedLoginCount`, `lockedAt`, `lastChangedAt`.
  Maps to `seller_schema.local_credentials` (DDL: `db/migration/seller/`; PK column `users_id`,
  no `created_at`/`updated_at` — doesn't extend `BaseEntity`).
- user-core owns the `User`; seller owns the local credential row and the seller's own tables below.
- **`ShippingPolicy`** (`seller_shipping_policies`, column↔field names in `ShippingPolicyMapper`).
  The default policy is `is_default`, **not** `is_active` — V1's table comment says otherwise and is obsolete
  (frozen file). One default per seller — partial unique index `uk_seller_shipping_policies_default`; a seller's
  first policy is always the default (`SellerShippingPolicyService`).

## Conventions

- Create/look up the user via **`UserAccountUseCase`** (`RegisterSellerCommand`, role = SELLER) —
  never `new User`.
- Login / logout / refresh are orchestrated **here**, using `common/web`
  (`JwtTokenProvider`, `RefreshTokenStore`, `AccessTokenBlacklist`).
  Logout and refresh-reuse rules: `modules/user/AGENTS.md` (auth-area map).
- Duplicate-check rules repeat across params and DTOs → prefer **composed constraints**
  (`@Email` / `@Nickname` / `@PhoneNumber`) over stacking `@NotBlank`+`@Pattern` everywhere.
- Login failure returns an **identical ambiguous message** (account-enumeration); lockout must be
  **actually enforced** (`failedLoginCount` / `lockedAt`).

## Errors

Throw `SellerException` (→ `SellerErrorCode`, `SELLER-0xx`) — never raw `IllegalState`/`RuntimeException`
from services. Login failure uses one ambiguous code (`INVALID_LOGIN_CREDENTIALS`) to avoid account
enumeration; the nickname cooldown surfaces as `NICKNAME_CHANGE_RESTRICTED`.

## Tests

`seller-core/src/test` — service tests (Mockito on ports), FixtureMonkey fixtures, fixed `Clock` via
`TimeProvider`. Run: `./gradlew :modules:seller:seller-core:test`.

## Security

- **Posture: deny-by-default.** The seller chain (`/api/v1/sellers/**`) ends in
  `anyRequest().hasRole("SELLER")`; only `SELLER_PUBLIC_MATCHERS` (in `ApiSecurityConfig`) is public
  (signup, check-email/phone, check-nickname, login, token/reissue, logout). A new seller endpoint is
  **auto-protected**. Source of truth = `ApiSecurityConfig` — don't duplicate the list here.
- **Intentional:** `login` / `token/reissue` return the access token (body / `Authorization`) and the
  refresh token (cookie). By design — **reviewers must NOT flag this as token leakage.**
- Full attack surface: `.claude/review/security-reviewer-methodology.md` (authz, token lifecycle, brute-force, PII).
