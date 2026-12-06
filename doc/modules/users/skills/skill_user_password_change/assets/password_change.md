## Implementation guide for the password change features

## Data structures

```typescript
export interface ActionResult {
    status: string;
    message: string;          // i18n slug
}

/** Part of GET /users/1.0/config used for the password rules */
export interface PasswordRules {
    passwordMinSize: number;
    passwordMinUpperCase: number;
    passwordMinLowerCase: number;
    passwordMinDigits: number;
    passwordMinSymbols: number;
}

/** PUT /users/1.0/profile/password/change */
export interface UserPasswordChangeBody {
    password: string;
}

/** PUT /users/1.0/admin/password */
export interface UserAdminPasswordChangeBody {
    login: string;            // user login hash from the admin search APIs
    password: string;
}

/** Element of the admin user lists (fields used here) */
export interface UserListElement {
    login: string;
    email: string;
    deletionDate: number;     // > 0 when in purgatory
    isActive: boolean;
    isLocked: boolean;
    isPasswordExpired: boolean;
    isApiAccount: boolean;
}
```

## API client

`apiBase` and `authHeaders()` come from the application's existing API plugin.

```typescript
export const passwordApi = {
    rules: () =>
        $fetch<PasswordRules>(apiBase + '/users/1.0/config', { method: 'GET' }),

    changeSelf: (password: string) =>
        $fetch<ActionResult>(apiBase + '/users/1.0/profile/password/change',
            { method: 'PUT', body: { password } as UserPasswordChangeBody, headers: authHeaders() }),

    changeByAdmin: (login: string, password: string) =>
        $fetch<ActionResult>(apiBase + '/users/1.0/admin/password',
            { method: 'PUT', body: { login, password } as UserAdminPasswordChangeBody, headers: authHeaders() }),
};

export function apiErrorSlug(e: any): string {
    return e?.data?.message ?? 'user-ui-pwd-error-generic';
}

export function apiErrorStatus(e: any): number {
    return e?.response?.status ?? e?.statusCode ?? 0;
}
```

## Password rules check (same algorithm as the backend)

The backend counts each character in one class: upper case, else lower case, else digit, else symbol.

```typescript
export interface RuleState { key: string; params: Record<string, number>; ok: boolean }

export function checkPassword(pwd: string, r: PasswordRules): RuleState[] {
    let upper = 0, lower = 0, digits = 0, symbols = 0;
    for (const c of pwd) {
        if (c !== c.toLowerCase() && c === c.toUpperCase()) upper++;
        else if (c !== c.toUpperCase() && c === c.toLowerCase()) lower++;
        else if (c >= '0' && c <= '9') digits++;
        else symbols++;
    }
    return [
        { key: 'user-ui-pwd-rule-size',    params: { n: r.passwordMinSize },      ok: pwd.length >= r.passwordMinSize },
        { key: 'user-ui-pwd-rule-upper',   params: { n: r.passwordMinUpperCase }, ok: upper >= r.passwordMinUpperCase },
        { key: 'user-ui-pwd-rule-lower',   params: { n: r.passwordMinLowerCase }, ok: lower >= r.passwordMinLowerCase },
        { key: 'user-ui-pwd-rule-digits',  params: { n: r.passwordMinDigits },    ok: digits >= r.passwordMinDigits },
        { key: 'user-ui-pwd-rule-symbols', params: { n: r.passwordMinSymbols },   ok: symbols >= r.passwordMinSymbols },
    ].filter(s => s.params.n > 0);
}

export function isPasswordValid(pwd: string, confirm: string, r: PasswordRules): boolean {
    return pwd.length > 0 && pwd === confirm && checkPassword(pwd, r).every(s => s.ok);
}
```

## Random password generation (admin modal)

```typescript
const UPPER = 'ABCDEFGHJKLMNPQRSTUVWXYZ';
const LOWER = 'abcdefghijkmnopqrstuvwxyz';
const DIGITS = '23456789';
const SYMBOLS = '!@#$%^&*-_=+?';

function pick(set: string): string {
    const a = new Uint32Array(1);
    crypto.getRandomValues(a);
    return set[a[0] % set.length];
}

/** Random password respecting the rules, at least 16 characters */
export function generatePassword(r: PasswordRules): string {
    const chars: string[] = [];
    for (let i = 0; i < Math.max(1, r.passwordMinUpperCase); i++) chars.push(pick(UPPER));
    for (let i = 0; i < Math.max(1, r.passwordMinLowerCase); i++) chars.push(pick(LOWER));
    for (let i = 0; i < Math.max(1, r.passwordMinDigits); i++) chars.push(pick(DIGITS));
    for (let i = 0; i < Math.max(1, r.passwordMinSymbols); i++) chars.push(pick(SYMBOLS));
    const all = UPPER + LOWER + DIGITS + SYMBOLS;
    while (chars.length < Math.max(16, r.passwordMinSize)) chars.push(pick(all));
    // Shuffle (Fisher-Yates with crypto random)
    for (let i = chars.length - 1; i > 0; i--) {
        const a = new Uint32Array(1);
        crypto.getRandomValues(a);
        const j = a[0] % (i + 1);
        [chars[i], chars[j]] = [chars[j], chars[i]];
    }
    return chars.join('');
}
```

## Admin action visibility

```typescript
const ADMIN_ROLES = ['ROLE_GOD_ADMIN', 'ROLE_USER_ADMIN', 'ROLE_ALL_USER_ADMIN'];

export function isUserAdmin(myRoles: string[]): boolean {
    return myRoles.some(r => ADMIN_ROLES.includes(r));
}

/** Show the "Change password" action on a line of the admin user list */
export function canShowAdminPasswordChange(u: UserListElement, myLogin: string, myRoles: string[]): boolean {
    if (!isUserAdmin(myRoles)) return false;
    if (u.login === myLogin) return false;          // self change has its own page
    if (u.isApiAccount) return false;
    if (u.deletionDate > 0) return false;           // purgatory: restore first
    return true;                                     // the backend checks the group relationship
}

/** Warning displayed in the modal: the user still can't sign in */
export function needsLockedWarning(u: UserListElement): boolean {
    return u.isLocked || !u.isActive;
}
```

## Admin modal save flow

```typescript
const MODAL_SLUGS = [
    'user-profile-password-not-valid', 'user-profile-pwd-no-secret', 'user-profile-pwd-user-deleted',
    'user-profile-pwd-self-change', 'user-profile-login-invalid', 'user-profile-change-failed',
];

const saving = ref(false);
const errorSlug = ref<string | null>(null);
const password = ref('');
const confirm = ref('');

async function submit(target: UserListElement) {
    if (saving.value || !isPasswordValid(password.value, confirm.value, rules.value)) return;
    saving.value = true;
    errorSlug.value = null;
    try {
        const r = await passwordApi.changeByAdmin(target.login, password.value);
        toast.add({ title: t('users.' + r.message), description: t('users.user-ui-pwd-admin-sessions-closed'), color: 'success' });
        close();
        await refreshList();
    } catch (e: any) {
        const slug = apiErrorSlug(e);
        if (apiErrorStatus(e) === 403) {
            toast.add({ title: t('users.' + slug), color: 'error' });
            close();
            if (slug === 'user-profile-user-not-found') await refreshList();
        } else if (MODAL_SLUGS.includes(slug)) {
            errorSlug.value = slug;                                   // displayed in the modal
            if (slug === 'user-profile-pwd-user-deleted') await refreshList();
        } else {
            errorSlug.value = 'user-ui-pwd-error-generic';
        }
    } finally {
        saving.value = false;
    }
}

/** Never keep a password once the modal is closed */
function close() {
    password.value = '';
    confirm.value = '';
    errorSlug.value = null;
    open.value = false;
}
```

## Self change flow

```typescript
async function submitSelf() {
    if (saving.value || !isPasswordValid(password.value, confirm.value, rules.value)) return;
    saving.value = true;
    errorSlug.value = null;
    try {
        const r = await passwordApi.changeSelf(password.value);
        toast.add({ title: t('users.' + r.message), color: 'success' });
        password.value = '';
        confirm.value = '';
        // In the forced change flow (expired password), continue with the session upgrade (login skill)
    } catch (e: any) {
        const slug = apiErrorSlug(e);
        if (apiErrorStatus(e) === 403) await signOut();             // session not valid anymore
        else errorSlug.value = slug;
    } finally {
        saving.value = false;
    }
}
```
