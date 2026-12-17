# gRPC → REST + Spring Boot Migration Plan

Migration of the backend from gRPC to a REST API on **Spring Boot MVC**, replacing
protobuf-generated types with our own Kotlin types and a code-first generated TS client.

**Strategy:** strangler-fig, single JVM / two ports. gRPC remains the production transport
until a single final cutover. The enabling idea is a **domain-model seam** — make the service
layer transport-neutral *first*, so both gRPC (now) and REST (later) are thin mappers over the
same Kotlin types. No protobuf hop survives in the REST path, so nothing ossifies.

Frontend counterpart:
[`REST_MIGRATION_PLAN.md`](https://github.com/SE-UUlm/snowballr-frontend/blob/develop/docs/REST_MIGRATION_PLAN.md)
(tracking issue [SE-UUlm/snowballr-frontend#827](https://github.com/SE-UUlm/snowballr-frontend/issues/827)).

> **Biggest risk — Phase 0 discipline.** If REST controllers are written before the service
> layer is genuinely proto-free, the double-mapping ossifies and the whole benefit is lost.
> **Phase 0 must land first.**

## Locked decisions

| Area                | Decision                                                                                                                                                                                                                             |
|---------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Transport/framework | Spring **MVC** (not WebFlux — persistence is blocking JDBC via Exposed); keep `suspend` services                                                                                                                                     |
| Contract            | **Code-first**: springdoc emits `openapi.json` (CI drift-check) → openapi-generator TS npm client published from backend CI; retire `snowballr-api` repo                                                                             |
| DTOs                | Kotlin data classes + Jackson; `XDto` / `CreateXRequest` / `UpdateXRequest`                                                                                                                                                          |
| Updates             | **Full-replace** (`PUT`, every field required) for simple resources, **intent endpoints** for special cases (status, settings); project settings are a partial update (`PATCH`, omitted fields unchanged, #744); field masks removed |
| Coexistence         | Koin keeps owning services; Spring owns only the web layer; controllers get services by constructor injection via `KoinBridge`; **Koin→Spring DI is the LAST step**                                                                  |
| Enums               | Native Kotlin enums replacing proto enums (no prod data → free swap; currently persisted by ordinal)                                                                                                                                 |
| Identity            | Neutral `RequestContext` coroutine-context element replacing `io.grpc.Context`; Spring Security only at the edge filter                                                                                                              |
| Validation          | Existing Arrow validators stay for gRPC; REST DTOs, path and query parameters get Bean Validation additively                                                                                                                         |
| Exceptions          | Keep `SnowballRException` hierarchy; add `@RestControllerAdvice` + `ProblemDetail`                                                                                                                                                   |
| Tests               | Per-domain lockstep migration of the proto-coupled tests; thin `@WebMvcTest` slices, small and later                                                                                                                                 |
| Cutover             | Continuous frontend integration against staging; single production switch; `/api/v1` + semver from endpoint one                                                                                                                      |

Domains (the 12 services, used as the per-domain unit of work below):
`User`, `Project`, `Paper`, `Review`, `Criterion`, `ProjectPaper`, `ProjectMember`,
`Invitation`, `ReadingList`, `Authentication`, `Fetcher`, `Export`.

---

## Phase 0 — Neutralize the service layer (no REST yet; gRPC still the only transport)

Goal: services speak only domain/command Kotlin types; protobuf lives **only** in the gRPC
mapping layer. Work proceeds **per-domain**, tests migrated in lockstep (same PR).

### 0.1 Native enums (replace proto enums)

- [x] Define native Kotlin enums for `ProjectStatus`, `SnowballingType`, `ReviewDecision`, `UserRole`, `UserStatus`,
  `MemberRole` (+ any others)
- [x] Update `table/` Exposed `enumeration<>` columns to native enums
- [x] Update `table/columntypes/` if affected
- [x] Update repositories to use native enums
- [x] Update `model/dto/` domain classes to use native enums
- [x] Update validators and business logic that branch on enum values
- [x] Add proto↔native enum mapping in the gRPC layer
- [x] Migrate affected tests in lockstep
- [x] Recreate/drop dev schema (no prod data)

### 0.2 Neutral `RequestContext`

- [x] Create `RequestContext` as a Kotlin coroutine-context element (transport-agnostic package): `userId`,
  `authStatus`, mutable cookie sink
- [x] Provide `RequestContext.current()` accessor + `ThreadContextElement` bridging
- [x] gRPC `AuthenticationInterceptor` populates `RequestContext` instead of `io.grpc.Context`
- [x] Swap `ServiceHelper.withUser` / `GrpcContext.getUserIdFromContext()` → `RequestContext.current()`
- [x] Move cookie-sink writes (`AuthenticationManager` `COOKIES_TO_SET`) onto `RequestContext`; gRPC interceptor drains
  it to metadata
- [x] Remove `io.grpc.Context` usage from the service/auth layer
- [x] Migrate affected tests

### 0.3 Domain command types + transport-neutral service signatures (per-domain)

For each domain —
`[x] User · [x] Project · [x] Paper · [x] Review · [x] Criterion · [x] ProjectPaper ·`
`[x] ProjectMember · [x] Invitation · [x] ReadingList · [x] Authentication · [x] Fetcher · [x] Export`:

- [x] Introduce input **command** types (e.g. `CreateXCommand`, `UpdateXCommand`) replacing proto `.Create`/`.Update`
- [x] Change service return types from `GrpcX` to domain types; hoist `.toGrpcX()` **up** into the gRPC server/mapping
  layer
- [x] Move `toGrpc*` extensions out of `model/dto/` into the gRPC layer
- [x] gRPC server method maps proto ↔ domain/command and calls the neutral service
- [x] Migrate that domain's tests proto→domain in the same PR

**Phase 0 exit criteria:** no `snowballr.*` / `com.google.protobuf` imports outside the `grpc/` package; full suite
green.
✅ Met, with the documented exception of `validation/` (kept proto-coupled for gRPC per the locked decision above).

---

## Phase 1 — Add REST alongside gRPC (gRPC still in production)

### 1.1 Spring Boot wiring

- [x] Add Spring Boot MVC to `build.gradle.kts`
- [x] Spring Boot becomes entrypoint; start grpc-netty as a `CommandLineRunner`/bean during coexistence
  (`GrpcServerConfig`; `Main.kt` still bootstraps Koin, orchestrator and scheduler before `startRestServer()`
  until Phase 3)
- [x] Embedded Tomcat on a second port next to grpc-netty; reconcile Netty versions
- [x] Bridge: controllers resolve existing `I*Service` singletons from Koin (`KoinBridge` exposes Koin singletons as
  Spring beans; controllers use constructor injection instead of
  `KoinComponent`; extend it as more domains get controllers)
- [x] Add `springdoc-openapi`; emit `openapi.json` at build; CI drift-check vs annotations
- [x] CI: generate + publish the TS npm clients (semver): REST, and gRPC until the cutover

### 1.2 Cross-cutting web layer

- [x] Spring Security filter: parse cookie → validate JWT → populate `RequestContext` (401/403)
  (`SecurityConfig` + `RequestContextFilter`)
- [x] `@RestControllerAdvice` mapping `SnowballRException` → HTTP via `ProblemDetail` (`RestExceptionHandler`), with an
  `errorCode` naming the error kind, since status codes alone are ambiguous (#742)
- [x] Versioned base path `/api/v1` (`Routes.BASE_ROUTE`)

### 1.3 Controllers per-domain (separate package)

For each domain (ticked: the domain has a controller) —
`[x] User · [x] Project · [x] Paper · [x] Review · [x] Criterion · [x] ProjectPaper ·`
`[x] ProjectMember · [x] Invitation · [x] ReadingList · [x] Authentication · [x] Fetcher · [x] Export`:

- [x] Request/response models (Jackson) in `model/incoming/` and `model/outgoing/`. OpenAPI annotations follow with
  the API documentation in Phase 2, Bean Validation in the next item
- [ ] Bean Validation on request bodies and on path and query parameters (`@Validated` controller), mirroring the gRPC
  validators. The services rely on those validators for some of these inputs, e.g. `{stage}` (>= 0), the fetcher
  search `query` (not blank, max length) and `relativeId`
- [x] DTO ↔ domain mappers (`from*` factories on the response models)
- [ ] Controller endpoints: full-replace for simple updates, **intent endpoints** for special cases. Done except for
  the rows without an `x` in the **Exists** column of `GRPC_TO_REST_MAPPING.md`
- [ ] Thin `@WebMvcTest` slice (mapping, status, validation, auth) — small, added incrementally
- [ ] Frontend integrates this domain via the generated client (step 5 of the
  [frontend plan](https://github.com/SE-UUlm/snowballr-frontend/blob/develop/docs/REST_MIGRATION_PLAN.md#step-5-switch-per-domain))

In progress (#600): every domain has a controller and its endpoints are in `api/openapi.json`, following
`GRPC_TO_REST_MAPPING.md`. Controllers return response models from `model/outgoing/`, never DTOs (enforced by
`LayerArchitectureTest`). The request/response models under `model/incoming/` and `model/outgoing/` have no Bean
Validation yet, and there are no `@WebMvcTest` slices yet (only `AuthWorkflowIntegrationTest`, `OpenApiContractTest` and
the MockMvc-based `RestApiFeatureFlagTest` and `ProjectsControllerTest`). Follow-ups from the review of #738: #745
(hide fetcher secrets from project members), #746 (move the response models out of the service layer once gRPC is
removed), #747 (load the entity once in the update endpoints) and #763 (errors must not reveal whether an entity
exists). Follow-up from the review of #739: #764 (Spring-level errors are answered with an empty 401).

### 1.4 Special cases

- [x] Binary endpoints (`exportProject`): `ResponseEntity<ByteArray>`/`Resource` with correct content-type (not JSON)
- [x] Health/metrics via Spring Actuator (`/actuator/health`, used by docker-compose healthchecks)

---

## Phase 2 — Cutover & cleanup

- [ ] All domains have REST equivalents + frontend integrated on staging
- [ ] One or two `@SpringBootTest` smoke tests per domain
- [ ] OpenAPI-driven fuzzing/resilience pass (e.g. Schemathesis) against the running REST API
- [ ] **Single production switch** to REST
- [ ] Drop the gRPC-Web proxy (`grpcwebproxy`, `Dockerfile.proxy`)
- [ ] Move the API documentation from the `.proto` files to the REST API (OpenAPI annotations on controllers and
  DTOs), so it ends up in `openapi.json` and the generated client. Must happen before the `.proto` files go away
- [ ] Give the service layer methods their own KDoc instead of "Service implementation of
  [SnowballRService.x]", and remove the `import se.uulm.snowballr.backend.grpc.SnowballRService` lines from the 12
  service files. These imports would no longer resolve once the gRPC server is deleted and break the build
- [ ] Delete gRPC server, interceptors, `.proto` consumption, reflection/health
- [x] Retire the `snowballr-api` repo (publishing relocated to backend CI, #663)

## Phase 3 — DI migration (last)

- [ ] Migrate services from Koin to Spring DI
- [ ] Remove Koin
- [ ] Re-home `SchedulerManager` / `FetcherOrchestrator` lifecycle under Spring

---

> Per-endpoint definition of done (keeps the conversion layer shrinking, never growing):
> frontend calls REST for it **and** the gRPC method is removed **and** no protobuf remains in that path.
