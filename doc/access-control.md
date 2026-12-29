# Access Control

Wombat can optionally restrict access to the UI and REST endpoints using OpenID Connect.
It works with any compliant provider (Keycloak, Microsoft Entra ID, Okta, Auth0, Google, etc.).

Authentication is disabled by default, you can enable it with the `oidc` profile.

> 🚨 Without the `oidc` profile, every caller holds every permission, even anonymous ones.
> This includes managing secrets if you've enabled a writable secret store (`database` or `vault` write mode), so keep authentication enabled on reachable deployments (see [secret management](secret-management.md)).

## Provider

All shared OIDC settings live in [`application-oidc.yaml`](../src/main/resources/application-oidc.yaml): protected paths, scopes, callback path, proxy headers.
You only need to enable the `oidc` profile and set what is specific to your provider:

```sh
QUARKUS_PROFILE=prod,oidc
QUARKUS_OIDC_AUTH_SERVER_URL=https://your-idp.example.com   # issuer URL
QUARKUS_OIDC_CLIENT_ID=<client-id>
QUARKUS_OIDC_CREDENTIALS_SECRET=<client-secret>
```

Here are the values for the most common providers:

| Provider           | `auth-server-url`                                           | Notes                                                                                                                                                                      |
|--------------------|-------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Keycloak           | `https://<host>/realms/<realm>`                             | Roles: `QUARKUS_OIDC_ROLES_ROLE_CLAIM_PATH=realm_access/roles` and `QUARKUS_OIDC_ROLES_SOURCE=accesstoken` (realm roles are not in the ID token by default)                |
| AWS Cognito        | `https://cognito-idp.<region>.amazonaws.com/<user-pool-id>` | Roles: `QUARKUS_OIDC_ROLES_ROLE_CLAIM_PATH=cognito:groups`                                                                                                                 |
| Microsoft Entra ID | `https://login.microsoftonline.com/<tenant-id>/v2.0`        | Roles: `roles` (app roles) or `groups`                                                                                                                                     |
| Okta               | `https://<org>.okta.com/oauth2/default`                     | Roles: `groups` (add a groups claim to the authorization server)                                                                                                           |
| Google             | `https://accounts.google.com`                               | No roles and no logout endpoint: map roles with emails or `"*"` and restrict with `AUTH_ALLOWED_EMAIL_DOMAINS`, set `QUARKUS_OIDC_AUTHENTICATION_USER_INFO_REQUIRED=true`. |

You will also need to register these URLs with your provider:
* redirect URI: `https://<wombat-host>/auth/callback`
* post-logout redirect URI: `https://<wombat-host>/logout/done`

A few things to note:
* any property of `application-oidc.yaml` can be overridden the usual way, e.g. `QUARKUS_OIDC_ROLES_ROLE_CLAIM_PATH`
* pure OAuth2 providers such as GitHub are not OpenID Connect, and are not supported

> 🚨 The profile trusts `X-Forwarded-*` headers, so that redirect URIs use the external `https` URL behind a TLS-terminating proxy or ingress.
> If clients can reach Wombat directly, disable this with `QUARKUS_HTTP_PROXY_PROXY_ADDRESS_FORWARDING=false`.

### In dev mode

By default, `./mvnw quarkus:dev` runs without authentication.

If you want to sign in, use the [`application-dev.yaml.dist`](../src/main/resources/application-dev.yaml.dist) template: point its `"%oidc"` block to your provider, and uncomment the lines making `oidc` the parent of the `dev` profile (`quarkus.config.profile.parent`).

## Roles and permissions

Every user needs a Wombat role, mapped from the roles or groups that your provider puts in the role claim (`QUARKUS_OIDC_ROLES_ROLE_CLAIM_PATH`, see the table above).
Users without any mapped role get a `403`.

```sh
AUTH_ROLES_ADMIN=wombat-admins,alice@example.com   # comma-separated provider roles or emails granting "admin"
AUTH_ROLES_USER=wombat-users                       # "*" grants the role to every authenticated user
AUTH_ROLES_API_KEY_MANAGER=wombat-key-managers     # sees and revokes every user's API keys
```

Each `AUTH_ROLES_<ROLE>` (or `auth.roles.<role>`) maps one role. If you use an unknown role name, Wombat won't start, so a typo can't silently leave a role unmapped.

There are three roles:
* `user` can read the report and manage their own API keys
* `api-key-manager` can do the same, and manage every user's API keys
* `admin` holds every permission

### Mapping emails

Some providers don't send roles (e.g. Google), so you can also give a role to specific people: an entry containing `@` is matched against the user's email (`AUTH_EMAIL_CLAIM`, case-insensitive).

The email only counts if the provider flags it as verified (`email_verified`), unless you set `AUTH_REQUIRE_VERIFIED_EMAIL=false`.
Entra ID doesn't send that claim, so use app roles there.

### Permissions

Endpoints check permissions, and each role grants a fixed set of them:

| Permission             | admin | user | api-key-manager |
|------------------------|-------|------|-----------------|
| `ui.dashboard.read`    | ✓    | ✓   | ✓              |
| `ui.apikeys.manage`    | ✓    | ✓   | ✓              |
| `ui.users.read`        | ✓    |      |                 |
| `ui.environments.read` | ✓    | ✓   | ✓              |
| `ui.environments.manage` | ✓  |      |                 |
| `ui.modules.read`      | ✓    | ✓   | ✓              |
| `ui.modules.manage`    | ✓    |      |                 |
| `ui.simulations.read`  | ✓    | ✓   | ✓              |
| `ui.simulations.manage` | ✓   |      |                 |
| `ui.encyclopaedia.read` | ✓   | ✓   | ✓              |
| `ui.workspaces.manage` | ✓    |      |                 |
| `ui.workers.read`      | ✓    |      |                 |
| `ui.secrets.manage`    | ✓    |      |                 |
| `api.impact.read`      | ✓    | ✓   | ✓              |
| `api.simulation.read`  | ✓    | ✓   | ✓              |
| `api.simulation.write` | ✓    |      |                 |
| `api.environment.read` | ✓    | ✓   | ✓              |
| `api.environment.write`| ✓    |      |                 |
| `api.asset.read`       | ✓    | ✓   | ✓              |
| `api.asset.write`      | ✓    |      |                 |
| `api.metric.write`     | ✓    |      |                 |
| `api.module.read`      | ✓    | ✓   | ✓              |
| `api.module.manage`    | ✓    |      |                 |
| `api.term.read`        | ✓    | ✓   | ✓              |
| `api.workspace.read`   | ✓    | ✓   | ✓              |
| `api.workspace.manage` | ✓    |      |                 |
| `api.worker.read`      | ✓    |      |                 |
| `api.apikey.manage`    | ✓    | ✓   | ✓              |
| `api.apikey.admin`     | ✓    |      | ✓              |
| `api.user.manage`      | ✓    |      |                 |
| `api.user.read`        | ✓    |      |                 |
| `api.secret.read`      | ✓    |      |                 |
| `api.secret.manage`    | ✓    |      |                 |

### Managing users

Wombat records every user who signs in, from their requests (at most every 5 minutes, and whenever their roles change).
Admins can see them on the **Users** page (`/users`, in the **Settings** menu), and grant them more roles there, e.g. to promote someone to admin.

A user holds both the roles mapped above and those granted in Wombat, starting from their next request:
* roles from the provider or `AUTH_ROLES_*` show a lock, they can only be removed at their source
* granted roles can be removed from the page, except an admin's own admin role

You can only grant a role to someone who has signed in once, and the first admin has to come from the provider or `AUTH_ROLES_ADMIN`.

This is also available in the API:
* `GET /api/users` lists the users (requires `api.user.read`)
  * `q` filters them by name or email
  * `offset` and `limit` return a page, and `status.metadata.total` counts the matches
* `PUT` and `DELETE /api/users/{user-id}/roles/{role}` change their roles (requires `api.user.manage`)

## Workspaces

Workspaces organize the environments and simulations of an instance, and decide who can read and edit them.
Anything that isn't in a workspace is in the default one.

The API uses the workspace given by the `workspace` parameter (or the default one), and the pages of a named workspace live under `/w/<workspace>/`.

Note that environment and simulation ids are global, so they have to be unique across workspaces.

### Members

The roles above apply to the default workspace and to the instance's own pages.
For the other workspaces, `admin` holds in all of them, while `user` and `api-key-manager` see none.

Admins can make other users members of a workspace, from its page or through `PUT` and `DELETE /api/workspaces/{id}/members/{user-id}` (`{"role": "user"}`, requires `api.workspace.manage`):

| Workspace role | Permissions in the workspace |
|----------------|------------------------------|
| `user`         | reads its report, environments, assets and simulations |
| `admin`        | also edits them, and the workspace's name, description and icon; reads its members |

Members of any workspace can also read the modules, the terms and the encyclopaedia, and manage their own API keys.
They don't need any of the roles above for that: they sign in once to be recorded, then an admin makes them a member.

An API key works wherever its owner has the permissions: on the instance, and in each workspace they are a member of.

> 🚨 Workspace admins can edit asset definitions, i.e. which stored secrets they use and where those are sent.
> This means that like an `admin`, a workspace admin can use every stored secret.

### Moving things around

As ids are global, moving an environment or a simulation to another workspace doesn't change its id. There are three ways to do it:
* `POST /api/workspaces/move` moves the ones you pick, all or none, from the request's `workspace` (`{"to": "team-b", "environments": [...], "simulations": [...]}`)
* `POST /api/workspaces/{id}/move` moves everything a workspace holds (`{"to": "team-b"}`)
* `POST /api/workspaces/{id}/merge` also makes its members join the target workspace (with the higher role for those in both), then deletes it. This one is for admins only

You need write access in both workspaces, so only admins can move something to the default workspace (which every role on the instance can read).
Provisioned environments can't be moved that way, only through their declaration.

### Moving simulations

A simulation reads the activity of the assets it copied, so it has to stay in the same workspace as the environments they come from (and as its source environment). As a result:
* you can only copy assets from the simulation's own workspace
* a move that would separate a simulation from one of these environments is refused with a `409` saying why

If moving them all together is possible, you'll find that move in `status.metadata.joint` (`{"environments": [...], "simulations": [...]}`).
Otherwise, the simulation also has copies from environments that stay: remove those copies first, or move the whole workspace.

When a declaration moves a provisioned environment, the simulations left behind are unlinked from it: they keep their copies, but these can't be synced nor read its activity anymore.

## Access rules

You can restrict access further with the `auth` rules. If you set several of them, all have to pass:

```sh
AUTH_ALLOWED_EMAIL_DOMAINS=example.com       # comma-separated
AUTH_EMAIL_CLAIM=email                       # claim checked against the allowed domains
AUTH_REQUIRE_VERIFIED_EMAIL=true             # requires the email_verified claim to be true (also for emails in AUTH_ROLES_*)
AUTH_DISPLAY_NAME_CLAIMS=email,name,preferred_username  # first claim found is shown in the header
AUTH_IDP_LOGOUT=true                         # also ends the provider session when it exposes an end_session_endpoint
```

Here is what callers get when they are denied:
* unauthenticated browsers are redirected to the provider
* unauthenticated REST calls get a `401`
* authenticated callers failing a rule get a `403`

Some paths stay public:
* `/q/health` and `/q/metrics`
* `/logout` and the `/signed-out` page
* `/api/app`, which reports an anonymous user when there is no session, without the version, the mode nor the secret write mode of the instance
* the frontend bundle (`/assets/*`, `/icons/*`, `/favicon.png`)

Everything else is protected by the `quarkus.http.auth.permission` entries of [`application-oidc.yaml`](../src/main/resources/application-oidc.yaml).

### Pages

The UI is a single-page app, but its page paths are still checked on the server before it is served, after the rules above (with the `wombat-ui-page` policy, bound in [`application.yaml`](../src/main/resources/application.yaml)):

| Page                                 | Permission                                         |
|--------------------------------------|----------------------------------------------------|
| `/`, `/impact/*`                     | `ui.dashboard.read`                                |
| `/environments`, `/environments/*`   | `ui.environments.read`                             |
| `/environments/new`                  | `ui.environments.manage`                           |
| `/simulations`, `/simulations/*`     | `ui.simulations.read`                              |
| `/simulations/new`                   | `ui.simulations.manage`                            |
| `/modules`, `/modules/*`             | `ui.modules.read`                                  |
| `/encyclopaedia`, `/encyclopaedia/*` | `ui.encyclopaedia.read`                            |
| `/workspaces`, `/workspaces/*`       | `ui.workspaces.manage`                             |
| `/users`                             | `ui.users.read`                                    |
| `/workers`                           | `ui.workers.read`                                  |
| `/secrets`                           | `ui.secrets.manage`                                |
| `/api-keys`                          | `ui.apikeys.manage`                                |
| `/w/<workspace>/…`                   | the permission of the same page, in that workspace |
| `/w/<workspace>/settings`            | `api.workspace.manage` in that workspace           |

The app also hides the links and pages you can't open, based on the permissions returned by `GET /api/app`.

Requests sent by the app carry `X-Requested-With: JavaScript`, so an expired session answers `499` instead of a redirect to the provider. The app then reloads the page to sign in again.

## API keys

Users can create API keys for their scripts and CI, from the **API keys** page (`/api-keys`, in the **Settings** menu) or the API:

```sh
curl -X POST https://<wombat-host>/api/keys -H 'Content-Type: application/json' --cookie <session> \
  -d '{"name": "ci", "permissions": ["api.impact.read"], "expiresAt": "2027-01-30T00:00:00Z"}'
curl https://<wombat-host>/api/impact/environments -H 'X-API-Key: <key>'
```

A key belongs to the user who created it, is sent in the `X-API-Key` header, and can be given any of the `api.*` permissions its owner holds.
The exceptions are the permissions on keys, users, secrets and workspace management, as well as the `ui.*` ones. If you ask for a permission you don't have, you'll get a `403`.

Note that the key is only returned once. Wombat stores its SHA-256 hash, so a lost key can't be recovered, only revoked and replaced.

### Managing keys

* `GET /api/keys` lists your keys
  * `q` filters them by name or owner's name
  * `active=true` only keeps those that are neither expired nor revoked
  * `offset` and `limit` return a page, and `status.metadata.total` counts the matches
* `DELETE /api/keys/{id}` revokes one of them

Admins and API key managers (`api.apikey.admin`) can also list everyone's keys with `GET /api/keys?all=true` (or the **All users** switch on the page), and revoke any of them.

### Expiry

A key works until it expires or is revoked. You can change what is allowed for new keys:

```sh
AUTH_API_KEYS_MAX_LIFETIME=365d            # longest expiry a key can be given
AUTH_API_KEYS_ALLOW_NEVER_EXPIRING=false   # true lets keys be created without "expiresAt"
```

A key never grants more than what its owner currently holds: its permissions are checked against the owner's roles on each call, so it stops working if they lose them.

These roles are those granted in Wombat, plus those mapped at the owner's last request (recorded at most every 5 minutes):
* if you remove a granted role, it applies to the owner's keys at once
* if you remove a role at the provider, it only applies once the owner signs in again

> 🚨 Someone who left never signs in again, so their keys keep working: revoke them from the **All users** view, and prefer keys that expire.

### Key format

Keys are opaque random strings starting with `wmb_` (256 random bits), not JWTs:
* there is no signing key to configure, and keys survive restarts
* the prefix lets secret scanners spot leaked keys
* they work the same with every provider, as Wombat never has to call it

Note that a key sent as `Authorization: Bearer` is rejected, that header is left to the identity provider.

## Logout

`/logout` clears the Wombat session. What happens next depends on your provider:
* if it advertises an `end_session_endpoint` (Keycloak, Entra ID, Okta, Auth0, etc.), Wombat also ends the provider session, and the provider sends the user back to `/logout/done`
* if it doesn't (Google), only the Wombat session is cleared

Either way, users end up on the `/signed-out` page, which says whether the provider session was ended too.
