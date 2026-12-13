# Changelog

## [0.3.0] - 2026-12-14

This version holds its own API version ([#663](https://github.com/SE-UUlm/snowballr-backend/issues/663)).

### Changed

- Use combination of project and paper ID instead of project paper ID ([#708](https://github.com/SE-UUlm/snowballr-backend/issues/708)) (Felix Schlegel)
  - `GetNextPaper`
  - `GetNextPaperToReview`
  - `GetPreviousPaper`
  - `GetProjectPaper`
  - `CreateReview`

### Added

- Add `OPEN_ALEX` and `IEEE_XPLORE` as external ID types ([#715](https://github.com/SE-UUlm/snowballr-backend/issues/715)) (Felix Schlegel)
- Add `REGISTRATION_AUTO_VERIFY_ENABLED` to auto-verify registered users ([#697](https://github.com/SE-UUlm/snowballr-backend/issues/697)) (Jesper Engberg)
- Add fetcher for OpenAlex ([#530](https://github.com/SE-UUlm/snowballr-backend/issues/530)) (Felix Schlegel)
- Add dummy mailer implementation (configurable via `MAILER_IMPLEMENTATION` env variable) ([#681](https://github.com/SE-UUlm/snowballr-backend/issues/681)) (Jesper Engberg)
- Add dummy fetcher implementation (configurable via `FETCHER_IMPLEMENTATION` env variable) ([#679](https://github.com/SE-UUlm/snowballr-backend/issues/679)) (Jesper Engberg)
- Add implementation of `DeleteCriterion` call ([#185](https://github.com/SE-UUlm/snowballr-backend/issues/185)) (Felix Schlegel)
- Continue REST migration
  - Add endpoints that mirror (most) gRPC calls ([#600](https://github.com/SE-UUlm/snowballr-backend/issues/600)) (Felix Schlegel)
  - Add feature flag for REST API (`REST_API_ENABLED`) ([#702](https://github.com/SE-UUlm/snowballr-backend/issues/702)) (Felix Schlegel)
  - Add security and context filter ([#583](https://github.com/SE-UUlm/snowballr-backend/issues/583)) (Felix Schlegel)
- Add implementation of `UpdateUserSettings` call ([#96](https://github.com/SE-UUlm/snowballr-backend/issues/96)) (Felix Schlegel)
- Add retry options for fetcher orchestration process (`FETCHER_RETRIES`, `FETCHER_RETRY_DELAY_IN_MILLIS`) ([#635](https://github.com/SE-UUlm/snowballr-backend/issues/635)) (Felix Schlegel)
- Add normalization of paper data ([#592](https://github.com/SE-UUlm/snowballr-backend/issues/592), [#594](https://github.com/SE-UUlm/snowballr-backend/issues/594)) (Felix Schlegel)
- Add type-specific validation for external IDs ([#593](https://github.com/SE-UUlm/snowballr-backend/issues/593)) (Felix Schlegel)

### Removed

- Remove unused and unimplemented gRPC calls ([#701](https://github.com/SE-UUlm/snowballr-backend/issues/701), [#708](https://github.com/SE-UUlm/snowballr-backend/issues/708)) (Felix Schlegel)
  - `RequestPasswordReset`
  - `ResetPassword`
  - `SoftUndeleteUser`
  - `GetAllPapersToReview`
  - `GetAllDeletedProjects`
  - `GetAllArchivedProjects`
  - `SoftUndeleteProject`
  - `UpdateProjectPaper`
  - `RemovePaperFromProject`
  - `UpdateReview`
  - `DeleteReview`
  - `GetPaperPdf`
  - `SetPaperPdf`
  - `GetAllReviewsForProjectPaper`

### Fixed

- Check for process access in `GetInviteCandidates` call if `projectId` was provided ([#707](https://github.com/SE-UUlm/snowballr-backend/issues/707)) (Felix Schlegel)
- Only use project criteria for creating a review ([#675](https://github.com/SE-UUlm/snowballr-backend/issues/675)) (Felix Schlegel)
- Store user criteria in the user's settings ([#670](https://github.com/SE-UUlm/snowballr-backend/issues/670)) (Felix Schlegel)
- Compare DOIs case-insensitively ([#640](https://github.com/SE-UUlm/snowballr-backend/issues/640)) (Felix Schlegel)
- Bind user search parameters in raw SQL queries ([#605](https://github.com/SE-UUlm/snowballr-backend/issues/605)) (Moritz Wieland)

## [0.2.0] - 2026-08-16

This version uses API version [v0.16.0](https://github.com/SE-UUlm/snowballr-api/releases/tag/v0.16.0).

### Changed

- Change external ID format from a string to a list of type-value pairs ([#514](https://github.com/SE-UUlm/snowballr-backend/issues/514)) (Felix Schlegel)

### Added

- Add paper comparison and merging functionality ([#499](https://github.com/SE-UUlm/snowballr-backend/issues/499)) (Felix Schlegel)
- Start REST migration
  - add initial endpoints ([#573](https://github.com/SE-UUlm/snowballr-backend/issues/573)) (Felix Schlegel)
  - publish TS client on npm as `@se-uulm/snowballr-api-client` ([#581](https://github.com/SE-UUlm/snowballr-backend/issues/581)) (Felix Schlegel)
- Add implementation of `SearchLocalProjectPaperCandidates` call ([#504](https://github.com/SE-UUlm/snowballr-backend/issues/504)) (Felix Schlegel)
- Add implementation of `SearchFetcherProjectPaperCandidates` call ([#440](https://github.com/SE-UUlm/snowballr-backend/issues/440)) (Felix Schlegel)
- Add fetcher orchestrator ([#493](https://github.com/SE-UUlm/snowballr-backend/issues/493), [#441](https://github.com/SE-UUlm/snowballr-backend/issues/441)) (Felix Schlegel)
- Add implementation of `ChangePassword` call ([#93](https://github.com/SE-UUlm/snowballr-backend/issues/93)) (Moritz Wieland)
- Add fetcher plugin system ([#123](https://github.com/SE-UUlm/snowballr-backend/issues/123), [#152](https://github.com/SE-UUlm/snowballr-backend/issues/152), [#154](https://github.com/SE-UUlm/snowballr-backend/issues/154), [#155](https://github.com/SE-UUlm/snowballr-backend/issues/155), [#468](https://github.com/SE-UUlm/snowballr-backend/issues/468), [#451](https://github.com/SE-UUlm/snowballr-backend/issues/451), [#437](https://github.com/SE-UUlm/snowballr-backend/issues/437), [#497](https://github.com/SE-UUlm/snowballr-backend/issues/497), [#529](https://github.com/SE-UUlm/snowballr-backend/issues/529)) (Luca Schlecker, Moritz Wieland, Felix Schlegel)
  - IEEE Xplore fetcher ([#152](https://github.com/SE-UUlm/snowballr-backend/issues/152)) (Luca Schlecker)
  - Semantic Scholar fetcher ([#513](https://github.com/SE-UUlm/snowballr-backend/issues/513)) (Felix Schlegel)
- Enable update of number of reviewers and decision matrix in project settings (`UpdateProject`) ([#433](https://github.com/SE-UUlm/snowballr-backend/issues/433)) (Felix Schlegel)
- Add more details to project invitation and account verification emails ([#364](https://github.com/SE-UUlm/snowballr-backend/issues/364)) (Felix Schlegel)
  - project invitation: inviter name, project name, and invitation expiration time
  - account verification: verification expiration time
- Make token lifetimes configurable via `INVITATION_TOKEN_LIFETIME_IN_DAYS` and `VERIFICATION_TOKEN_LIFETIME_IN_DAYS` ([#364](https://github.com/SE-UUlm/snowballr-backend/issues/364)) (Felix Schlegel)
- Determine the final paper decision based on the decision matrix (`CreateReview`) ([#345](https://github.com/SE-UUlm/snowballr-backend/issues/345)) (Leonhard Alkewitz)
- Add project export functionality via `GetAvailableExportFormats` and `ExportProject` ([#363](https://github.com/SE-UUlm/snowballr-backend/issues/363), [#187](https://github.com/SE-UUlm/snowballr-backend/issues/187)) (Felix Schlegel)
- Add Cron jobs ([#317](https://github.com/SE-UUlm/snowballr-backend/issues/317)) (Moritz Wieland)
  - every day at 12:00 AM
    - remove expired verification or invitation tokens
    - clear information of soft-deleted users and projects after X days (configured by `SENSITIVE_INFORMATION_RETENTION_DAYS`)
  - first day of every month at 12:00 AM
    - remove soft-deleted users and projects that have been cleared

### Fixed

- Set project status to `ACTIVE_LOCKED` after first review (`CreateReview`) ([#525](https://github.com/SE-UUlm/snowballr-backend/issues/525)) (Felix Schlegel)
- Fix privilege escalation via field-mask key mismatch (`UpdateUser`) ([#527](https://github.com/SE-UUlm/snowballr-backend/issues/527)) (Moritz Wieland)
- Return `FORBIDDEN` status when deleted project is requested by non-admin user (`GetProjectById`) ([#420](https://github.com/SE-UUlm/snowballr-backend/issues/420)) (Felix Schlegel)
- Enable update of project fetcher settings (`UpdateProject`) ([#421](https://github.com/SE-UUlm/snowballr-backend/issues/421)) (Felix Schlegel)
- Delete invitations when the related project is deleted (`SoftDeleteProject`) ([#391](https://github.com/SE-UUlm/snowballr-backend/issues/391)) (Felix Schlegel)
- Enable removal of registered non-member users (`RemoveProjectMember`) ([#417](https://github.com/SE-UUlm/snowballr-backend/issues/417)) (Felix Schlegel)
- Ignore invitations for already existent project members (`InviteUserToProject`) ([#408](https://github.com/SE-UUlm/snowballr-backend/issues/408)) (Felix Schlegel)
- Enable removal of pending invitations for not registered users (`RemoveProjectMember`) ([#361](https://github.com/SE-UUlm/snowballr-backend/issues/361)) (Felix Schlegel)
- Remove already invited users from invite candidates (`GetInviteCandidates`) ([#357](https://github.com/SE-UUlm/snowballr-backend/issues/357)) (Leonhard Alkewitz)

## [0.1.0] - 2025-10-31

_:seedling: Initial release._

This version uses API version [v0.9.0](https://github.com/SE-UUlm/snowballr-api/releases/tag/v0.9.0).

[0.3.0]: https://github.com/SE-UUlm/snowballr-backend/releases/tag/v0.3.0

[0.2.0]: https://github.com/SE-UUlm/snowballr-backend/releases/tag/v0.2.0

[0.1.0]: https://github.com/SE-UUlm/snowballr-backend/releases/tag/v0.1.0
