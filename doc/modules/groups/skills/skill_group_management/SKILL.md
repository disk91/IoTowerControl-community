---
name: skill_group_management
description: A skill to build the group management page (hierarchical tree of the accessible groups, root group and sub-group creation, group modification including the default device family). Explains the group model, the hierarchy and the rights. Based on IoT Tower Control backend.
license: GPL-3.0
metadata:
  author: "disk91"
  version: "1.0.0"
---

# Group Management

## Overview

A **group** is the administrative unit of the platform: devices and other objects are attached to groups, and the
rights of the users are given on groups. Groups are **hierarchical**: a right on a group gives the same right on all
its sub-groups. This skill builds the **group management page**:

1. A **tree** of the groups accessible to the user (own groups, groups received through ACLs, personal group).
2. **Creation** of a root group or of a sub-group under a node of the tree.
3. **Modification** of a group: name, description, alert flag and **default device family**.

**Deletion is not available**: the backend has no group deletion API (it is planned as a deactivation with cascade
and is not implemented). Do not display any delete action. Moving a group to another parent is not available either.

Data structures, an API client and helper functions (tree flattening, rights computation, validation, save flow) are
given in [assets/group_management.md](assets/group_management.md). Translation keys (UI labels and API error messages)
are in [assets/i18n.md](assets/i18n.md).

## When to use this skill

When you need the screen allowing users to organize their groups, or another screen needs to display the group tree
or to know whether the user can create / modify a given group (the rights helper can be reused).

## How to use this skill

Examples are written in TypeScript for Nuxt 4 / Nuxt UI but can be adapted to any framework. Every API error returns
the `ActionResult` structure `{ "status": "...", "message": "<i18n slug>" }`; the `message` is always an i18n key of
[assets/i18n.md](assets/i18n.md) and must be displayed translated. Keep the HTTP status as well, it drives the behavior.

### Integration checklist (read first)

Follow the conventions of the host application (its `CLAUDE.md` / development guide) and reuse what exists: one type
file, one API plugin, one i18n file pair and one components folder for the module, page built like the other
management pages.

1. **Translation files before configuration.** Create the module translation file for **every** locale (e.g.
   `i18n/en/groups.json`, `i18n/fr/groups.json`) **before** registering it in the i18n configuration; a running dev
   server crashes with `ENOENT` on a missing locale file and stays stuck until restarted.
2. **Same key set in every locale**; keys contain dashes, build them as `t('groups.' + slug)`.
3. **Reuse the existing hierarchical group component** (the group picker used by other pages, e.g. device family
   sharing) for the tree rendering if it can display a single-selection tree; otherwise build the tree with the
   framework tree component. Grep the `t('…')` keys of any reused component and add the missing ones.
4. **Role flags.** The page needs the user profile (`GET /users/1.0/profile/basic`): its `roles` and `acls`. Load it
   (or reuse the copy in the application store) with the group tree; **do not** rely on JWT roles only, the ACL roles
   are only in the profile.
5. **Menu entry.** Visible to every logged user having at least one group to manage (see *Menu visibility*), next to
   the other administration entries, with an icon (e.g. `i-lucide-folder-tree`) and the label in the common
   translation file of every locale.
6. **Personal group name.** The personal (virtual) group arrives with the name `groups-default-group` and the
   description `groups-default-group-description`: these are i18n keys, translate them.
7. **Type check** the new files (e.g. `npx vue-tsc --noEmit`).

---

## How groups work

### Group structure (as returned to the front-end)

`GET /users/1.0/groups` returns a list of **trees** (`GroupHierarchy[]`); each node is:

| Field | Type | Description |
|---|---|---|
| `shortId` | string | Unique group identifier (6 alphanumeric characters, or `user_<login>` for the personal group) |
| `name` | string | Group name (for an ACL head: the **local name** the user gave to the ACL, see below) |
| `description` | string | Group description |
| `alertGroup` | boolean | The group is suitable to receive alerts |
| `defaultFamily` | string | Default device family id for the devices created in this group, `""` when not set |
| `roles` | string[] | Roles of the user on this group **only on ACL heads**, empty elsewhere |
| `children` | GroupHierarchy[] | Sub-groups (only active groups are returned) |

There is no "get one group" API: the tree carries everything the forms need.

### Where the groups of a user come from

The trees are returned in this order, each item being the **head** of a hierarchy:

1. **Personal group** `user_<login>`: a virtual group that exists for every user, not stored in database. It can't be
   renamed or modified, and by default no sub-group can be created under it (backend option
   `groups.virtual.allows.sub`, `false` by default).
2. **Own groups**: the groups listed in the user profile (`groups`), typically the root groups the user created.
   The rights on them are the user's **global roles** (`profile.roles`).
3. **ACL groups**: groups owned by someone else and shared with the user through an ACL (`profile.acls`:
   `{ group, localName, roles }`). The rights on them are the **ACL roles only** (the global roles do not apply). The
   node `name` is the ACL `localName`, a private alias of the user, not the real group name.

A head is identified as follows: `shortId` starts with `user_` → personal; `shortId` is the `group` of one of
`profile.acls` → ACL; otherwise → own group.

### Hierarchy

- A sub-group is attached to a parent at creation and can't be moved. The hierarchy depth is limited by the backend
  (`groups.max.depth`, 16 by default): beyond, the creation is refused with `groups-group-hierarchy-too-deep`.
- A right on a group applies to **all its sub-groups**, at any depth. The front-end computes the rights of a node from
  the head of the tree it belongs to (see below).
- A group can belong to several hierarchies, so **the same `shortId` can appear several times** in the trees (under
  two heads, or as a head and as a sub-group). Use the **path** (`head/…/shortId`) as the tree node key, never the
  `shortId` alone. A modification of one occurrence changes all of them: reload the tree after a save.
- Groups are never deleted, an inactive group is not returned.

### Default device family

`defaultFamily` is the device family proposed by default when a device is created in this group. It is optional. When
it is set or changed, the backend verifies the user can use the family:

- **public** family: always accepted;
- **shared** family: accepted when it is shared with one of the groups the user can access (sub-groups included);
- **personal** family: accepted only when owned by the user. **Being god admin does not change this rule.**

Otherwise the save fails with `403 groups-default-family-refused`. The picker (see *Default family picker*) lists the
families the user can read, which is the same set except for a god admin.

When the value is unchanged, it is not verified again: a group keeping a family that the user can't see anymore can
still be modified. A family deleted after being set is not removed from the group: display it as *unavailable*.

---

## Roles and rights

| Action | Required right |
|---|---|
| See the page and the tree | Logged in (`ROLE_LOGIN_COMPLETE`) |
| Create a **root** group | Global role `ROLE_GROUP_ADMIN` |
| Create a **sub-group** under node N | `ROLE_GROUP_ADMIN` or `ROLE_GROUP_LADMIN` on the head of N's tree* |
| **Modify** node N | `ROLE_GROUP_ADMIN` or `ROLE_GROUP_LADMIN` on the head of N's tree* (head included) |
| Set a default family | The modify right **and** the family rule above |
| Delete | Not available |

\* "on the head" means: for an **own group** head, the role is in the user's global `profile.roles`; for an **ACL**
head, the role is in that ACL's `roles`; a **personal** head gives no right (personal group not modifiable, sub-group
creation refused unless the backend allows it). When the same `shortId` appears under several heads, the user has
the right if **any** occurrence grants it.

- `ROLE_GROUP_LADMIN` (local group admin) manages the groups they own and their sub-groups, but can't create root groups.
- `ROLE_GOD_ADMIN` alone gives **no** right here: a god admin also needs one of the group roles.
- The front-end computes `canCreateSub` / `canEdit` per node only to show or hide actions
  (`computeRights()` in the assets); the backend always verifies and answers `403` when refused.
- After a **root** creation, the backend adds the group to the user profile: it becomes an own-group head.
- After a **sub-group** creation, the user profile is not changed: the group is visible through its parent.

### Menu visibility

Show the menu entry to every logged user: the page is useful to see the tree. Show the creation and edition actions
only where the rights allow it. If you prefer to hide the entry for users who can't change anything, display it when
the user has `ROLE_GROUP_ADMIN` or `ROLE_GROUP_LADMIN` globally, or in one of their ACLs.

---

## Page: group management

**Route**: e.g. `{base}/groups`. **Access**: logged user.

### Layout

Two panes (stacked on small screens):

1. **Left: the tree.**
   - Header: title, a **New root group** button (only with global `ROLE_GROUP_ADMIN`), a search input filtering the
     tree by name (client-side, keeps the ancestors of matching nodes visible), a refresh button.
   - Each node shows: an icon depending on its origin (personal / own / ACL), the name (translated for the personal
     group), a bell badge when `alertGroup` is true, a small badge when a `defaultFamily` is set, and for ACL heads a
     tooltip with the ACL roles.
   - Node actions (icon buttons or a context menu): **Add sub-group** (when `canCreateSub`), **Edit** (when
     `canEdit`). Clicking a node selects it and shows it in the right pane.
   - The tree is expanded on the first level by default; keep the expansion state across reloads (by path).
2. **Right: the detail / form pane.**
   - Nothing selected: a hint (`groups-ui-select-hint`).
   - Node selected without edit right: read-only presentation (name, description, `shortId` with a copy button,
     alert flag, default family name, parent path, origin).
   - Node selected with edit right: the **edit form** (below), pre-filled from the node.
   - **Creation mode** (new root or new sub-group): the **creation form**, showing the parent path for a sub-group.

`GET /users/1.0/groups` answers `403` with `user-group-missing-elements` when one of the user's groups is missing in
database: show the translated message and an empty tree, not a crash.

### Creation form

| Field | Control | Rules |
|---|---|---|
| Parent | Read-only path (sub-group only) | Set from the node the action was started from |
| Name | Text input | Required, trimmed, 1..100 characters (front-end limit, the backend only refuses empty) |
| Description | Text area | Optional, 0..500 characters (front-end limit) |
| Alert group | Switch | Default `false`; explain with `groups-ui-alert-help` |
| Default family | Family picker | Optional |

Call `POST /groups/1.0/creation` with `parentId` set for a sub-group and absent (or `""`) for a root group.
**The response does not contain the new `shortId`**: on `201`, show the success toast, **reload the tree**, expand the
parent and select the new node by matching name under the parent (first match).

### Edit form

| Field | Control | Rules |
|---|---|---|
| Name | Text input | Required, trimmed, 1..100 characters |
| Description | Text area | 0..500 characters |
| Alert group | Switch | |
| Default family | Family picker with a clear button | Clear sends `""` (removes it) |

Call `PUT /groups/1.0/update/{shortId}` with **only the changed fields** (`null` / absent = unchanged): this avoids a
re-verification of an unchanged default family and limits the overwrite of a concurrent change (there is no version
check, last write wins). Disable **Save** while nothing changed or while the form is invalid.

**ACL head rename**: for an ACL head, the node `name` is the user's local alias, and the API renames the **real** group
(seen by every member). In the edit form of an ACL head, leave the name field empty with the placeholder
`groups-ui-acl-name-hint` and only send `name` when the user typed one; after the save the tree still shows the local
alias (changing the alias is done in the user profile ACLs, out of this skill).

The personal group never shows the edit form.

### Default family picker

Reuse the device family search when available (see the device family skill), otherwise:

- Input with autocompletion calling `POST /devices/1.0/family/search` with `{ name: <typed text>, page: 0, size: 20 }`
  (debounced 300 ms). `204` means no result. Each option shows the family name, its scope badge and its hierarchy
  (`vendor / model`).
- These search APIs only need a logged user (no device admin role).
- For a **god admin** the search returns every family, including personal families of other users that would be
  refused: the list element has no owner, so let the backend refuse (`403 groups-default-family-refused`).
- To display the current value of a node, call `GET /devices/1.0/family/{id}` (cache the names per id):
  - `200`: show the name;
  - `403` (`dev-family-read-forbidden`): show `groups-ui-family-not-accessible` (the family is kept unless changed);
  - `404` (`dev-family-not-found`): show `groups-ui-family-unavailable` and suggest clearing it.

### Save and error handling

| HTTP | Slug | Behavior |
|---|---|---|
| 201 | `groups-group-creation-success` | Toast success, reload the tree, select the new group |
| 200 | `groups-group-update-success` | Toast success, reload the tree, keep the selection (by path) |
| 400 | `groups-default-family-invalid` | Error on the family field |
| 400 / 404 | `groups-default-family-unknown` | Error on the family field (creation answers 400, update 404) |
| 403 | `groups-default-family-refused` | Error on the family field, keep the other values |
| 403 | `groups-group-creation-right-refused` | Toast; reload the tree (rights may have changed) |
| 403 | `groups-group-update-refused` | Toast; reload the tree |
| 400 | `groups-update-invalid-name` | Error on the name field |
| 400 | `groups-group-hierarchy-too-deep` | Toast, the parent is too deep |
| 400 | `groups-get-not-found` (update: 404) | Toast, reload the tree (the group disappeared) |
| 400 | `groups-update-virtual-group`, `groups-update-invalid-request`, `groups-creation-with-parentid-set`, `groups-invalid-user-request` | Toast (should not happen with a correct front-end) |
| other / network | — | Toast `groups-ui-error-generic`, keep the form |

While saving: disable the form and the buttons, show a spinner on **Save**; never send twice.

---

## API endpoints

| Method | Endpoint | Body | Success | Errors |
|---|---|---|---|---|
| GET | `/users/1.0/groups` | — | `200` `GroupHierarchy[]` | `403` |
| GET | `/users/1.0/profile/basic` | — | `200` profile with `roles`, `acls` | `400` |
| POST | `/groups/1.0/creation` | `GroupCreationBody` | `201` `ActionResult` | `400`, `403` |
| PUT | `/groups/1.0/update/{shortId}` | `GroupUpdateBody` | `200` `ActionResult` | `400`, `403`, `404` |
| POST | `/devices/1.0/family/search` | `{ name, page, size }` | `200` page / `204` | `400` |
| GET | `/devices/1.0/family/{id}` | — | `200` family | `403`, `404` |

All calls need the `Authorization: Bearer <jwt>` header of a complete login.

### GroupCreationBody

```json
{
  "name": "Building A",
  "description": "Sensors of building A",
  "parentId": "Xy12Ab",
  "alertGroup": true,
  "defaultFamily": "665f1c2e8a4b2a6d3c9e0f12"
}
```

`parentId` absent or `""` creates a root group (requires `ROLE_GROUP_ADMIN`). `defaultFamily` absent or `""`: none.

### GroupUpdateBody

```json
{
  "name": "Building A - floor 1",
  "description": null,
  "alertGroup": null,
  "defaultFamily": ""
}
```

Every field is optional, `null` / absent keeps the current value; `defaultFamily: ""` removes the default family.

### Example: tree response

```json
[
  { "shortId": "user_9f2c…", "name": "groups-default-group", "description": "groups-default-group-description",
    "alertGroup": true, "defaultFamily": "", "roles": [], "children": [] },
  { "shortId": "Xy12Ab", "name": "Company", "description": "", "alertGroup": false, "defaultFamily": "",
    "roles": [], "children": [
      { "shortId": "Qw34Er", "name": "Building A", "description": "Sensors of building A", "alertGroup": true,
        "defaultFamily": "665f1c2e8a4b2a6d3c9e0f12", "roles": [], "children": [] }
  ] },
  { "shortId": "Zt56Yu", "name": "Customer site (my alias)", "description": "", "alertGroup": false,
    "defaultFamily": "", "roles": ["ROLE_GROUP_LADMIN", "ROLE_DEVICE_READ"], "children": [] }
]
```

---

## Validation rules (client-side summary)

- Name: required after trim, 1..100 characters.
- Description: 0..500 characters.
- Default family: a 24 hexadecimal characters id coming from the picker, or empty.
- Update body: only changed fields; nothing changed → Save disabled.

## i18n

All keys are in [assets/i18n.md](assets/i18n.md): `groups-ui-*` labels for the page and every slug the APIs of this
skill can return (`groups-*`, `user-group-missing-elements`, `dev-family-read-forbidden`, `dev-family-not-found`).
French UI uses "groupe" / "sous-groupe" and "famille d'objets" for device family.

## Acceptance checklist

- [ ] The tree shows the personal group (translated name), the own groups and the ACL groups with their sub-groups.
- [ ] A group present under two heads is displayed twice without key collision.
- [ ] *New root group* is visible only with global `ROLE_GROUP_ADMIN`.
- [ ] *Add sub-group* / *Edit* follow `computeRights()`: global roles for own groups, ACL roles for ACL groups,
      nothing on the personal group.
- [ ] Creation of a root group and of a sub-group, the tree is reloaded and the new group selected.
- [ ] Edition sends only the changed fields; clearing the default family sends `""`.
- [ ] Default family picker searches the families, shows the current one, handles inaccessible / deleted families.
- [ ] `403 groups-default-family-refused` is displayed on the family field.
- [ ] Every error message is translated; no delete action anywhere.
- [ ] Every key exists in every locale; type check passes.
