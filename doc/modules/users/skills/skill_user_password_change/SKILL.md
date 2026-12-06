---
name: skill_user_password_change
description: A skill to implement the password change features - self password change by a logged user and password change of another user by an administrator (god admin, all user admin, user admin). Explains the rules, the user states preventing the change and the API usage. Based on IoT Tower Control backend.
license: GPL-3.0
metadata:
  author: "disk91"
  version: "1.0.0"
---

# User Password Change

## Overview

Two front-end features change a password:

1. **Self change**: a logged user changes their own password (profile page, or forced change after a password
   expiration at login).
2. **Admin change**: an administrator sets a new password for **another** user from the user administration page
   (user list / user detail), e.g. a user who lost access to their email.

The password is not only a credential: it is also part of the key encrypting the user personal data (email, names,
phone, address, billing profile, 2FA secret…). The backend re-encrypts all these data with the new password during the
change. When the personal data of a user are not accessible anymore (user in purgatory, user expired after a long
inactivity), a password change would **reset the whole profile**: the admin API refuses it.

Data structures and code examples are in [assets/password_change.md](assets/password_change.md); translation keys are
in [assets/i18n.md](assets/i18n.md).

## When to use this skill

- When you build the self password change form of the profile page.
- When you add the **Change password** action to the user administration page.
- The forced change after an expired password at login is described in the login skill (`skill_user_login`); it uses
  the self change API described here.

## How to use this skill

Examples are written in TypeScript for Nuxt 4 / Nuxt UI but can be adapted to any framework. Every API error returns
the `ActionResult` structure `{ "status": "...", "message": "<i18n slug>" }`; display the `message` translated.

---

## Password rules

The rules are configurable on the backend and exposed by the public configuration API `GET /users/1.0/config`:

| Field | Meaning |
|---|---|
| `passwordMinSize` | Minimum length |
| `passwordMinUpperCase` | Minimum number of upper case letters |
| `passwordMinLowerCase` | Minimum number of lower case letters |
| `passwordMinDigits` | Minimum number of digits |
| `passwordMinSymbols` | Minimum number of other characters (symbols, spaces, accents…) |

Load them once (they are usually already in the application store for the registration page), validate the password on
the client with the same rules (`checkPassword()` in the assets) and display a checklist under the input, each rule
turning green when satisfied. The backend checks again and answers `400 user-profile-password-not-valid`.

Always ask for a **confirmation** input; the confirmation is a front-end check only, it is not sent.

---

## Feature 1: self password change

**Where**: profile page, *Security* card, and the forced change step of the login flow.
**API**: `PUT /users/1.0/profile/password/change`, body `{ "password": "<new password>" }`.
**Access**: any logged user, including a partial login (`ROLE_LOGIN_1FA`, password expired or 2FA not yet
completed), so the forced change works before the session upgrade.

- Form: new password, confirmation, rules checklist, **Save** button disabled until valid.
- The current password is not requested by the API (the user is authenticated).
- On `200` (`user-profile-password-changed`): success toast, clear the form. In the forced change flow, continue the
  login process (session upgrade) as described in the login skill.
- Errors: `400 user-profile-password-not-valid` (rules), `400 user-profile-change-failed` (technical failure, retry
  later), `403 user-profile-no-access` / `user-profile-user-not-found` (session problem: sign out).
- The self change keeps the current session.

---

## Feature 2: admin password change

### Who can do it

| Requester | Users they can change |
|---|---|
| `ROLE_GOD_ADMIN` | Every user |
| `ROLE_ALL_USER_ADMIN` | Every user |

- The API requires a **complete login** (`ROLE_LOGIN_COMPLETE`, 2FA done) and one of the global roles
  `ROLE_GOD_ADMIN`, `ROLE_USER_ADMIN`, `ROLE_ALL_USER_ADMIN`. API key sessions are refused.
- Show the action only to users having one of these roles (same condition as the user administration menu). The
  backend verifies the right on the target user and answers `403 user-profile-no-access` when refused: the front-end
  can't know the group relationship, so do not try to compute it.
- An admin can't use this API on their own account (`400 user-profile-pwd-self-change`): hide the action on the
  admin's own line and use the self change instead.

### When the change is possible

The admin search APIs (`POST /users/1.0/admin/search`, `GET /users/1.0/admin/search`, `GET /users/1.0/admin/registered`,
`GET /users/1.0/admin/purgatory`) return `UserListElementResponse` items with `login`, `email`, `deletionDate`,
`isActive`, `isLocked`, `isPasswordExpired`, `isApiAccount`…

| User state | Action |
|---|---|
| `deletionDate > 0` (purgatory) | **Hide / disable** the action (refused: `user-profile-pwd-user-deleted`). Restore the user first |
| `isApiAccount` | **Hide** the action (API accounts sign in with API keys, they have no usable password) |
| Locked (`isLocked`) or inactive (`isActive` false) | Allowed: the password changes, the user still can't sign in until unlocked / activated. Show a warning (`user-ui-pwd-admin-locked-warn`) |
| Password expired (`isPasswordExpired`) | Allowed, the new password gets a new expiration date |
| Personal data not accessible (expired account) | Refused by the backend: `400 user-profile-pwd-no-secret`. The list does not expose this state: rely on the error |

When the backend refuses because of the user state, **nothing is changed** on the account.

### What the change does

- The password is replaced and all the personal data are re-encrypted with it; the caches of every backend instance
  are flushed.
- The password expiration date restarts (or is removed when expiration is disabled).
- **All the sessions of the user are closed**: the user must sign in again with the new password. Tell the admin
  (`user-ui-pwd-admin-sessions-closed`).
- 2FA, roles, groups, API keys are not changed.
- An audit entry `password_change` is recorded with the admin login.

### UI

Action **Change password** (icon `i-lucide-key-round`) in the actions column / menu of the user administration list
and on the user detail page. It opens a modal:

1. Title `user-ui-pwd-admin-title`, the target user email (as displayed in the list) to avoid any mistake.
2. Warning text `user-ui-pwd-admin-info`: the user will be signed out everywhere, the admin must give the password to
   the user through a secure channel.
3. New password and confirmation inputs (type password with a show / hide toggle), rules checklist.
4. Optional **Generate** button producing a random password respecting the rules (`generatePassword()` in the
   assets), shown in clear with a **Copy** button.
5. Buttons **Cancel** / **Change password** (disabled until valid, spinner while saving, never sent twice).

On success: close the modal, toast `user-profile-password-changed`, refresh the line (expiration flag). On error: keep
the modal open and show the translated message under the inputs, except `403` (toast and close).

### Errors

| HTTP | Slug | Behavior |
|---|---|---|
| 200 | `user-profile-password-changed` | Toast success, close the modal |
| 400 | `user-profile-password-not-valid` | Message under the password input |
| 400 | `user-profile-pwd-no-secret` | Message in the modal: the account data are not accessible, the user must use the *password lost* procedure or be recreated |
| 400 | `user-profile-pwd-user-deleted` | Message in the modal, refresh the list |
| 400 | `user-profile-pwd-self-change` | Message (should not happen when the action is hidden on the own account) |
| 400 | `user-profile-login-invalid` | Message (missing login, front-end bug) |
| 400 | `user-profile-change-failed` | Message, retry later |
| 403 | `user-profile-no-access` | Toast "not allowed for this user", close the modal |
| 403 | `user-profile-user-not-found` | Toast, close the modal and refresh the list |
| other / network | — | `user-ui-pwd-error-generic`, keep the modal |

---

## API endpoints

| Method | Endpoint | Body | Access | Success |
|---|---|---|---|---|
| GET | `/users/1.0/config` | — | public | `200` password rules |
| PUT | `/users/1.0/profile/password/change` | `{ password }` | logged (`ROLE_LOGIN_1FA`) | `200` `ActionResult` |
| PUT | `/users/1.0/admin/password` | `{ login, password }` | complete login + `ROLE_GOD_ADMIN` / `ROLE_USER_ADMIN` / `ROLE_ALL_USER_ADMIN`, no API key | `200` `ActionResult` |

All private calls need the `Authorization: Bearer <jwt>` header.

### Example: admin change

```http
PUT /users/1.0/admin/password
Authorization: Bearer eyJhbGciOiJIUzUxMiJ9...
Content-Type: application/json

{
  "login": "E5C35687AF2B...",
  "password": "N3w!Passw0rd-x"
}
```

```json
{ "status": "OK", "message": "user-profile-password-changed" }
```

`login` is the user login hash returned by the admin search APIs (`UserListElementResponse.login`), never the email.

## Security notes

- Never log, store or keep the password in the application store; clear the inputs when the modal closes.
- Do not prefill the inputs and set `autocomplete="new-password"`.
- The generated password is displayed only in the modal; the admin copies it.

## i18n

Keys are in [assets/i18n.md](assets/i18n.md): `user-ui-pwd-*` labels and every slug returned by these APIs.

## Acceptance checklist

- [ ] Rules loaded from `GET /users/1.0/config`, checklist and confirmation in both forms.
- [ ] Self change works from the profile page and from the forced change step of the login.
- [ ] Admin action visible only with `ROLE_GOD_ADMIN`, `ROLE_ALL_USER_ADMIN`.
- [ ] Admin action hidden on the admin's own line, on API accounts and on users in purgatory.
- [ ] Locked / inactive users: warning displayed, change allowed.
- [ ] Modal shows the target email, the sessions warning, generate / copy, and every error translated.
- [ ] `user-profile-pwd-no-secret` explained to the admin; nothing else happens.
- [ ] Inputs cleared on close; no password kept in memory or logs.
